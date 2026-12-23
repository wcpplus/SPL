package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.dto.package_dto.PerfPackageFormat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 方案包完整性指纹（导出写入/导入核验共用同一规范化规则）。
 * <p>
 * 背景：方案包跨系统下载、拷贝、传输过程中可能发生截断、编码事故或手工误改。
 * 导出收尾对「除指纹字段外的整个包」做 canonical 序列化后算 SHA-256，连同各顶层段
 * 数量写入 manifest.integrity；导入端移除指纹后按同一规则重算比对。
 * <p>
 * 边界：本机制防意外损坏与误改，不防恶意篡改——指纹与包同体，篡改者可重算指纹；
 * 防篡改需非对称签名，跨客户环境无密钥分发体系，v1 不做。
 * 老包（无 integrity 字段）核验时静默跳过，保持向后兼容。
 *
 * @author farm2-perf
 */
public final class PerfPackageIntegrity {

    private static final String MANIFEST = PerfPackageFormat.MANIFEST;
    private static final String INTEGRITY = "integrity";
    private static final String ALGORITHM = "SHA-256";

    /** 参与数量核对的顶层段（testData 为可选段，缺席按 0） */
    private static final List<String> COUNTED_SEGMENTS = List.of(
            PerfPackageFormat.GROUPS, PerfPackageFormat.RATER_GROUPS, PerfPackageFormat.GITEMS,
            PerfPackageFormat.UNITS, PerfPackageFormat.REF_LINES, PerfPackageFormat.RULES,
            PerfPackageFormat.INDICATORS, PerfPackageFormat.TEST_DATA);

    private PerfPackageIntegrity() {
    }

    /**
     * 导出收尾：计算指纹并写入 manifest.integrity。
     * 注意必须在指纹字段尚不存在时计算哈希，先算后写，避免自引用。
     */
    public static void sign(Map<String, Object> pkg) {
        Object manifestNode = pkg.get(MANIFEST);
        if (!(manifestNode instanceof Map)) {
            throw new RuntimeException("方案包缺少 manifest 段，无法写入完整性指纹");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> manifest = (Map<String, Object>) manifestNode;

        Map<String, Object> counts = new LinkedHashMap<>();
        for (String seg : COUNTED_SEGMENTS) {
            counts.put(seg, sizeOf(pkg.get(seg)));
        }
        Map<String, Object> integrity = new LinkedHashMap<>();
        integrity.put("algorithm", ALGORITHM);
        integrity.put("hash", sha256(JSON.toJSONString(pkg)));
        integrity.put("counts", counts);
        manifest.put(INTEGRITY, integrity);
    }

    /**
     * 导入核验：指纹缺失=老包兼容跳过；哈希不符或段数量不符往 issues 追加机器码+中文原因。
     * 核验期间临时移除指纹字段，结束后恢复，不改变入参内容。
     */
    public static void verify(JSONObject root, List<PerfPackageIssue> issues) {
        JSONObject manifest = root.getJSONObject(MANIFEST);
        if (manifest == null) {
            return;//缺 manifest 由结构校验负责
        }
        JSONObject integrity = manifest.getJSONObject(INTEGRITY);
        if (integrity == null) {
            return;//老包无指纹，兼容跳过
        }
        Object saved = manifest.remove(INTEGRITY);
        try {
            String actualHash = sha256(JSON.toJSONString(root));
            List<String> countDiffs = countDiffs(root, integrity.getJSONObject("counts"));
            if (!integrity.getString("hash").equalsIgnoreCase(actualHash)) {
                if (countDiffs.isEmpty()) {
                    issues.add(PerfPackageIssue.of(PerfPackageErrorCode.PKG_INTEGRITY_FINGERPRINT,
                            "方案包完整性校验失败：指纹不一致，文件内容可能已损坏或被修改，请重新导出"));
                } else {
                    issues.add(PerfPackageIssue.of(PerfPackageErrorCode.PKG_INTEGRITY_COUNT,
                            "方案包完整性校验失败：" + String.join("；", countDiffs)
                                    + "，文件可能已损坏，请重新导出"));
                }
            }
        } finally {
            manifest.put(INTEGRITY, saved);
        }
    }

    private static List<String> countDiffs(JSONObject root, JSONObject expectedCounts) {
        List<String> diffs = new ArrayList<>();
        if (expectedCounts == null) {
            return diffs;
        }
        for (String seg : COUNTED_SEGMENTS) {
            int expected = expectedCounts.getIntValue(seg, 0);
            int actual = sizeOf(root.get(seg));
            if (expected != actual) {
                diffs.add(seg + " 段数量不一致（期望 " + expected + "，实际 " + actual + "）");
            }
        }
        return diffs;
    }

    private static int sizeOf(Object node) {
        return node instanceof List<?> list ? list.size() : 0;
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance(ALGORITHM);
            byte[] raw = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("当前 JDK 不支持 " + ALGORITHM, e);
        }
    }
}
