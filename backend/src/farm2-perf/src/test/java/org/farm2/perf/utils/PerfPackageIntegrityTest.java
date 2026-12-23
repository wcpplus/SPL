package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.dto.package_dto.PerfPackageFormat;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 方案包完整性指纹测试：签名/核验往返、篡改识别、段数量核对、老包兼容。
 *
 * @author farm2-perf
 */
class PerfPackageIntegrityTest {

    /** 最小 Map 形态包（导出装配产物同构：LinkedHashMap+ArrayList） */
    private Map<String, Object> samplePackage() {
        Map<String, Object> pkg = new LinkedHashMap<>();
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("formatVersion", 1);
        manifest.put("sourceProkey", "pro_1");
        pkg.put(PerfPackageFormat.MANIFEST, manifest);
        pkg.put(PerfPackageFormat.PROJECT, Map.of("prokey", "pro_1", "name", "测试项目"));

        Map<String, Object> g1 = new LinkedHashMap<>();
        g1.put("grpkey", "g001");
        g1.put("parentGrpkey", "NONE");
        pkg.put(PerfPackageFormat.GROUPS, new ArrayList<>(List.of(g1)));
        pkg.put(PerfPackageFormat.GITEMS, new ArrayList<>(List.of(Map.of("grpkey", "g001", "indkey", "i001"))));
        pkg.put(PerfPackageFormat.INDICATORS, new ArrayList<>(List.of(Map.of("indkey", "i001", "name", "态度"))));
        return pkg;
    }

    /** 模拟文件流转一道：Map 包→签名→序列化字节→解析为 JSONObject（导入端形态） */
    private JSONObject signAndRoundTrip(Map<String, Object> pkg) {
        PerfPackageIntegrity.sign(pkg);
        return JSON.parseObject(JSON.toJSONString(pkg));
    }

    @Test
    void signThenVerifyRoundTripPasses() {
        JSONObject root = signAndRoundTrip(samplePackage());
        JSONObject integrity = root.getJSONObject("manifest").getJSONObject("integrity");
        assertEquals("SHA-256", integrity.getString("algorithm"));
        //SHA-256 hex 固定 64 位小写
        assertTrue(integrity.getString("hash").matches("[0-9a-f]{64}"));
        assertEquals(1, integrity.getJSONObject("counts").getIntValue("groups"));

        List<PerfPackageIssue> errors = new ArrayList<>();
        PerfPackageIntegrity.verify(root, errors);
        assertTrue(errors.isEmpty(), "往返指纹应一致:" + errors);
    }

    @Test
    void tamperedContentFailsVerification() {
        JSONObject root = signAndRoundTrip(samplePackage());
        //改一个指标名（段数量不变，纯内容篡改）
        root.getJSONArray(PerfPackageFormat.INDICATORS).getJSONObject(0).put("name", "被篡改的名字");
        List<PerfPackageIssue> errors = new ArrayList<>();
        PerfPackageIntegrity.verify(root, errors);
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).message().contains("完整性校验失败"));
        assertEquals(PerfPackageErrorCode.PKG_INTEGRITY_FINGERPRINT, errors.get(0).code());
    }

    @Test
    void missingSegmentReportsCountMismatch() {
        JSONObject root = signAndRoundTrip(samplePackage());
        //删掉唯一分组：hash 与 counts 同时不符，报错应点名 groups 段与期望/实际数
        root.put(PerfPackageFormat.GROUPS, new JSONArray());
        List<PerfPackageIssue> errors = new ArrayList<>();
        PerfPackageIntegrity.verify(root, errors);
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).message().contains("groups"));
        assertTrue(errors.get(0).message().contains("期望 1"));
        assertTrue(errors.get(0).message().contains("实际 0"));
        assertEquals(PerfPackageErrorCode.PKG_INTEGRITY_COUNT, errors.get(0).code());
    }

    @Test
    void legacyPackageWithoutIntegritySkipsVerification() {
        //老包：manifest 无 integrity 字段，静默兼容不报错
        JSONObject root = JSON.parseObject(JSON.toJSONString(samplePackage()));
        List<PerfPackageIssue> errors = new ArrayList<>();
        PerfPackageIntegrity.verify(root, errors);
        assertTrue(errors.isEmpty());
    }

    @Test
    void verifyDoesNotMutatePackage() {
        JSONObject root = signAndRoundTrip(samplePackage());
        String before = root.toJSONString();
        PerfPackageIntegrity.verify(root, new ArrayList<>());
        assertEquals(before, root.toJSONString(), "核验临时移除指纹后必须恢复，包内容不变");
    }
}
