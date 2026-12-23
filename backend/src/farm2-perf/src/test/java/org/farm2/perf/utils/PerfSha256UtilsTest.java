package org.farm2.perf.utils;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F6-2 批次指纹工具单测：规范化口径（键序无关、行序敏感、无空白）与 SHA-256 确定性。
 */
class PerfSha256UtilsTest {

    @Test
    void sha256Hex_isDeterministicAndLowercase64() {
        String h1 = PerfSha256Utils.sha256Hex("abc");
        String h2 = PerfSha256Utils.sha256Hex("abc");
        assertEquals(h1, h2);
        assertEquals(64, h1.length());
        assertTrue(h1.matches("[0-9a-f]{64}"), "应为小写 hex：" + h1);
        //JDK 已知向量
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", h1);
    }

    @Test
    void canonicalJson_ignoresMapKeyOrder() {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("batchId", "b1");
        a.put("value", "10");
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("value", "10");
        b.put("batchId", "b1");
        //同内容不同键序→规范化字符串与指纹都一致（重放幂等的可比基础）
        assertEquals(PerfSha256Utils.canonicalJson(a), PerfSha256Utils.canonicalJson(b));
        assertEquals(PerfSha256Utils.sha256OfCanonical(a), PerfSha256Utils.sha256OfCanonical(b));
    }

    @Test
    void canonicalJson_isSensitiveToLineOrder() {
        Map<String, Object> line1 = Map.of("lineNo", 1, "v", "a");
        Map<String, Object> line2 = Map.of("lineNo", 2, "v", "b");
        //List 顺序是批次语义，换序必须得到不同指纹，否则跨行重放会误判同批
        assertNotEquals(
                PerfSha256Utils.sha256OfCanonical(List.of(line1, line2)),
                PerfSha256Utils.sha256OfCanonical(List.of(line2, line1)));
    }

    @Test
    void canonicalJson_hasNoWhitespace() {
        String json = PerfSha256Utils.canonicalJson(Map.of("a", 1, "b", "x"));
        assertTrue(json.contains("\"a\":1"), "紧凑序列化无空格：" + json);
        assertTrue(!json.contains(" ") && !json.contains("\n"));
    }

    @Test
    void nullInputs_areHandledExplicitly() {
        assertEquals("null", PerfSha256Utils.canonicalJson(null));
        assertThrows(IllegalArgumentException.class, () -> PerfSha256Utils.sha256Hex(null));
    }
}
