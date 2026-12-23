package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONWriter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * F6-2 推送批次指纹工具（farm2-base 仅有 FarmMd5Utils，SHA-256 按本刀方案新写，JDK MessageDigest 封装）。
 *
 * <p>批次 BODYHASH 的两道工序：
 * <ol>
 *   <li>{@link #canonicalJson} 规范化 JSON——Map 键按字典序、无空白，保证字段顺序不同的同一批数据
 *       指纹一致（重放幂等的可比基础）；</li>
 *   <li>{@link #sha256Hex} 对规范化字符串算 SHA-256，输出小写 hex。</li>
 * </ol>
 * 调用方一般直接用 {@link #sha256OfCanonical(Object)}；两个基础方法拆开暴露便于单测分别锁定。
 *
 * @author farm2-perf
 */
public final class PerfSha256Utils {

    private PerfSha256Utils() {
    }

    /**
     * 规范化 JSON：Map 键字典序、无空白；List 顺序保留（行序本身是批次语义的一部分）。
     * 注意 fastjson2 的 MapSortField 偏 Bean 字段排序，Map 条目排序须用 SortMapEntriesByKeys（实测）。
     */
    public static String canonicalJson(Object obj) {
        if (obj == null) {
            return "null";
        }
        return JSON.toJSONString(obj, JSONWriter.Feature.SortMapEntriesByKeys);
    }

    /** SHA-256 小写 hex（64 位）；SHA-256 是 JDK 标配算法，NoSuchAlgorithmException 理论不可达 */
    public static String sha256Hex(String input) {
        if (input == null) {
            throw new IllegalArgumentException("指纹输入不能为 null");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256", e);
        }
    }

    /** 规范化后取指纹，批次 BODYHASH 统一入口 */
    public static String sha256OfCanonical(Object obj) {
        return sha256Hex(canonicalJson(obj));
    }
}
