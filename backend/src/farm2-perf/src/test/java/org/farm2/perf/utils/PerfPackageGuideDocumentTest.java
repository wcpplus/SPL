package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AI 方案包说明书资源测试：防资源缺失、防文档与契约/校验口径漂移。
 * 关键守护：说明书第 7 节的完整样例必须能通过共享结构校验且零 32 位 ID，
 * 否则文档教给 AI 的第一个样例就是坏包。
 *
 * @author farm2-perf
 */
class PerfPackageGuideDocumentTest {

    private static final Pattern HEX32 = Pattern.compile("(?<![0-9a-f])[0-9a-f]{32}(?![0-9a-f])");

    @Test
    void guideLoadsAsUtf8AndBytesRoundTrip() {
        String text = PerfPackageGuideDocument.loadUtf8();
        assertFalse(text.isBlank());
        assertEquals(text, new String(PerfPackageGuideDocument.loadBytes(), StandardCharsets.UTF_8));
    }

    @Test
    void guideMentionsEveryTopLevelSegmentAndHardRules() {
        String text = PerfPackageGuideDocument.loadUtf8();
        for (String seg : List.of("manifest", "project", "ptypePath", "groups", "raterGroups",
                "gitems", "units", "refLines", "rules", "indicators", "testData", "diagnostics")) {
            assertTrue(text.contains(seg), "说明书缺少顶层段说明:" + seg);
        }
        assertTrue(text.contains("formatVersion"));
        assertTrue(text.contains("NONE"));
        //铁律：指纹/测试数据禁出、仅 1/2/6 型、key 正则
        assertTrue(text.contains("integrity"), "须说明禁止输出 integrity");
        assertTrue(text.contains("testData"), "须说明禁止输出 testData");
        assertTrue(text.contains("1/2/6"), "须说明仅支持的评价单元类型");
        assertTrue(text.contains("^[a-z][a-z0-9_]"), "须给出 key 命名正则");
    }

    @Test
    void guideKeepsRealValidatorMessagesAsErrorTableAnchors() {
        String text = PerfPackageGuideDocument.loadUtf8();
        //报错对照表必须引用系统真实报错片段，文案改版时强制同步文档
        for (String anchor : List.of(
                "方案包不是合法 JSON 文件",
                "方案包含未翻译的库内 ID",
                "在包内不存在",
                "指纹不一致",
                "不是 v1 支持的 1/2/6 型",
                "在目标库已存在")) {
            assertTrue(text.contains(anchor), "报错对照表缺少真实报错锚点:" + anchor);
        }
    }

    @Test
    void fullSampleInGuidePassesStructureValidatorAndZeroIdGate() {
        JSONObject sample = extractFullSample();
        //样例本身不带指纹/测试数据（铁律 9 的示范）
        assertFalse(sample.containsKey("testData"));
        assertFalse(sample.getJSONObject("manifest").containsKey("integrity"));
        //零 32 位 ID 闸（与导入 parseRoot 同口径）
        Matcher m = HEX32.matcher(sample.toJSONString());
        boolean leaked = m.find();
        assertFalse(leaked, "说明书样例存在 32 位库内 ID 形态串");
        //共享结构校验必须通过
        List<PerfPackageIssue> errors = PerfPackageStructureValidator.validate(sample);
        assertTrue(errors.isEmpty(), "说明书完整样例结构不自洽:" + errors);
    }

    /** 抽取说明书中带 formatVersion 的完整 JSON 样例（第 7 节；第 2 节骨架含省略号不可解析） */
    private JSONObject extractFullSample() {
        String text = PerfPackageGuideDocument.loadUtf8();
        for (String block : text.split("```")) {
            String trimmed = block.strip();
            if (trimmed.startsWith("json") && trimmed.contains("\"formatVersion\": 1")) {
                String json = trimmed.substring("json".length()).strip();
                return JSON.parseObject(json);
            }
        }
        throw new AssertionError("说明书中未找到完整 JSON 样例块");
    }
}
