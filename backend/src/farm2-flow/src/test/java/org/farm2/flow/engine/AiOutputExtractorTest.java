package org.farm2.flow.engine;

import org.farm2.flow.engine.model.AiOutputDecl;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AiOutputExtractor 测试：TEXT 声明输出与 JSON 修复阶梯①~⑥、缺 key、类型失败、模板非法。
 */
class AiOutputExtractorTest {

    //------------------------------------------------------------- TEXT

    private AiOutputDecl decl(String name, String vtype) {
        AiOutputDecl d = new AiOutputDecl();
        d.setName(name);
        d.setVtype(vtype);
        return d;
    }

    @Test
    void textStringOutputWritesWholeText() {
        AiExtractResult r = AiOutputExtractor.extractText(
                List.of(decl("content", "S")), "审批建议全文");
        assertEquals(0, r.getRecoveredLevel());
        assertEquals("审批建议全文", r.getValues().get("content"));
    }

    @Test
    void textNumberAndBooleanCoercion() {
        AiExtractResult n = AiOutputExtractor.extractText(
                List.of(decl("score", "N")), "87");
        assertEquals(87L, n.getValues().get("score"));
        AiExtractResult b = AiOutputExtractor.extractText(
                List.of(decl("pass", "B")), "true");
        assertEquals(Boolean.TRUE, b.getValues().get("pass"));
    }

    @Test
    void textCoercionFailureThrows() {
        assertThrows(AiOutputExtractor.ExtractException.class,
                () -> AiOutputExtractor.extractText(List.of(decl("score", "N")), "高"));
        assertThrows(AiOutputExtractor.ExtractException.class,
                () -> AiOutputExtractor.extractText(List.of(decl("pass", "B")), "maybe"));
    }

    @Test
    void textWithoutOutputsThrows() {
        assertThrows(AiOutputExtractor.ExtractException.class,
                () -> AiOutputExtractor.extractText(List.of(), "x"));
    }

    //------------------------------------------------------------- JSON 阶梯

    private static final String TEMPLATE =
            "{\"riskLevel\":\"\",\"score\":0,\"pass\":false}";

    @Test
    void level1DirectParse() {
        AiExtractResult r = AiOutputExtractor.extractJson(TEMPLATE,
                "{\"riskLevel\":\"高\",\"score\":87,\"pass\":true}", "standard");
        assertEquals(1, r.getRecoveredLevel());
        assertEquals("高", r.getValues().get("riskLevel"));
        assertEquals(87L, r.getValues().get("score"));
        assertEquals(Boolean.TRUE, r.getValues().get("pass"));
    }

    @Test
    void level2FencedBlock() {
        String text = "好的，结论如下：\n```json\n"
                + "{\"riskLevel\":\"高\",\"score\":87,\"pass\":true}\n```\n请审阅";
        AiExtractResult r = AiOutputExtractor.extractJson(TEMPLATE, text, "strict");
        assertEquals(2, r.getRecoveredLevel());
        assertEquals("高", r.getValues().get("riskLevel"));
    }

    @Test
    void level3BracePairScan() {
        //代码块外的多余字符，JSON 本体在中间
        String text = "答案如下：{\"riskLevel\":\"高\",\"score\":87,\"pass\":true}希望有帮助";
        AiExtractResult r = AiOutputExtractor.extractJson(TEMPLATE, text, "standard");
        assertEquals(3, r.getRecoveredLevel());
        assertEquals(87L, r.getValues().get("score"));
    }

    @Test
    void level4LenientParse() {
        //单引号 + 键名无引号 + 尾逗号
        String text = "{riskLevel: '高', score: 87,}";
        AiExtractResult r = AiOutputExtractor.extractJson(TEMPLATE, text, "standard");
        assertEquals(4, r.getRecoveredLevel());
        assertEquals("高", r.getValues().get("riskLevel"));
        //strict 档拒绝
        assertThrows(AiOutputExtractor.ExtractException.class,
                () -> AiOutputExtractor.extractJson(TEMPLATE, text, "strict"));
    }

    @Test
    void level5TruncationRepair() {
        //AI 达 max token 被切断，尾部裸值 tr 不完整 → 补 null；pass 缺值不写入
        String text = "{\"riskLevel\":\"高\",\"score\":87,\"pass\":tr";
        AiExtractResult r = AiOutputExtractor.extractJson(TEMPLATE, text, "standard");
        assertEquals(5, r.getRecoveredLevel());
        assertEquals("高", r.getValues().get("riskLevel"));
        assertEquals(87L, r.getValues().get("score"));
        assertFalse(r.getValues().containsKey("pass"));
    }

    @Test
    void level6RegexSalvage() {
        //结构整体破碎，但键值局部可辨认
        String text = "乱码一堆 \"riskLevel\":\"高\" 文字 \"score\": 87 末尾";
        AiExtractResult r = AiOutputExtractor.extractJson(TEMPLATE, text, "lenient");
        assertEquals(6, r.getRecoveredLevel());
        assertEquals("高", r.getValues().get("riskLevel"));
        assertEquals(87L, r.getValues().get("score"));
        assertFalse(r.getValues().containsKey("pass"));
        //standard 档不做打捞 → 失败
        assertThrows(AiOutputExtractor.ExtractException.class,
                () -> AiOutputExtractor.extractJson(TEMPLATE, text, "standard"));
    }

    @Test
    void totalFailureUnderStandardThrows() {
        AiOutputExtractor.ExtractException ex = assertThrows(
                AiOutputExtractor.ExtractException.class,
                () -> AiOutputExtractor.extractJson(TEMPLATE,
                        "完全不是json的一堆文字没有任何键", "standard"));
        assertTrue(ex.getMessage().contains("无法解析"));
    }

    @Test
    void valueTypeMismatchThrows() {
        //score 声明 N，实际给字符串"高"：语法正常但值语义不符 → 失败
        assertThrows(AiOutputExtractor.ExtractException.class,
                () -> AiOutputExtractor.extractJson(TEMPLATE,
                        "{\"riskLevel\":\"高\",\"score\":\"高\",\"pass\":true}",
                        "standard"));
    }

    @Test
    void missingKeyIsSkipped() {
        AiExtractResult r = AiOutputExtractor.extractJson(TEMPLATE,
                "{\"riskLevel\":\"高\"}", "standard");
        assertEquals("高", r.getValues().get("riskLevel"));
        assertFalse(r.getValues().containsKey("score"));
        assertFalse(r.getValues().containsKey("pass"));
    }

    @Test
    void userScenarioResultReasonSuggest() {
        //用户实测场景：模板三 key（result/reason/suggest）——AI 返回完整 → 三变量全出；
        //AI 只返回部分（常见：模型未按结构输出）→ 只出已有的，缺 key 跳过不算失败
        String tpl = "{\"result\":\"1|0\",\"reason\":\"一句话总结\",\"suggest\":\"审批建议\"}";
        AiExtractResult full = AiOutputExtractor.extractJson(tpl,
                "{\"result\":\"1\",\"reason\":\"材料齐全\",\"suggest\":\"同意\"}", "standard");
        assertEquals("1", full.getValues().get("result"));
        assertEquals("材料齐全", full.getValues().get("reason"));
        assertEquals("同意", full.getValues().get("suggest"));

        AiExtractResult partial = AiOutputExtractor.extractJson(tpl,
                "{\"result\":\"1\"}", "standard");
        assertEquals(1, partial.getValues().size());
        assertEquals("1", partial.getValues().get("result"));
        assertFalse(partial.getValues().containsKey("reason"));
        assertFalse(partial.getValues().containsKey("suggest"));
    }

    @Test
    void stringifiedJsonIsUnwrapped() {
        //模型把 JSON 作为字符串字面量输出（整体引号包裹+内部转义，用户实测形态）：
        //剥壳后正常提取；数字值给 S 型样例转文本
        AiExtractResult r = AiOutputExtractor.extractJson(
                "{\"result\":\"1|0\",\"reason\":\"\"}",
                "\"{\\\"result\\\":0,\\\"reason\\\":\\\"天数过长\\\"}\"", "standard");
        assertEquals("0", r.getValues().get("result"));
        assertEquals("天数过长", r.getValues().get("reason"));
        assertEquals(1, r.getRecoveredLevel());
    }

    @Test
    void invalidTemplateThrows() {
        assertThrows(AiOutputExtractor.ExtractException.class,
                () -> AiOutputExtractor.extractJson("not json", "{}", "standard"));
        assertThrows(AiOutputExtractor.ExtractException.class,
                () -> AiOutputExtractor.extractJson(
                        "{\"bad-key\":\"\"}", "{}", "standard"));
        assertThrows(AiOutputExtractor.ExtractException.class,
                () -> AiOutputExtractor.extractJson(
                        "{\"o\":{}}", "{}", "standard"));
    }
}
