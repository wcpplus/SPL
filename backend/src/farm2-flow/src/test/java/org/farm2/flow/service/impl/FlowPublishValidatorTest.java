package org.farm2.flow.service.impl;

import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.flow.dto.FlowVarLeaf;
import org.farm2.flow.engine.FlowConditionEvaluator;
import org.farm2.flow.engine.FlowExpressionEngine;
import org.farm2.flow.face.AiAppRunFace;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionRegistry;
import org.farm2.flow.node.FlowDynamicFieldRegistry;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 流程发布结构校验单测：合法图通过；各类非法图拦截且报错信息可读。
 *
 * @author SPL
 */
class FlowPublishValidatorTest {

    /** 与生产同一沙箱（无状态可直接 new） */
    private static final FlowConditionEvaluator EVALUATOR =
            new FlowConditionEvaluator(new FlowExpressionEngine());

    private static void validate(String json) {
        FlowPublishValidator.validate(json, EVALUATOR, List.of(), null,
                new org.farm2.flow.node.FlowBizActionRegistry(List.of()),
                new org.farm2.flow.node.FlowDynamicFieldRegistry(List.of()),
                Map.of(), false);
    }

    /** 拼一个最小合法图：START → USER_FORM → END（USER_FORM 单出线无需兜底） */
    private static String validJson() {
        return """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"USER_FORM","data":{"label":"审批"}},
                  {"id":"n3","type":"END","data":{"label":"结束"}}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n2","target":"n3"}]}
                """;
    }

    /** 条件分支合法图：START 双出线（一条条件边+一条无条件兜底边） */
    private static String validBranchJson() {
        return """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"USER_FORM","data":{"label":"经理审批"}},
                  {"id":"n3","type":"USER_FORM","data":{"label":"总监审批"}},
                  {"id":"n4","type":"END","data":{"label":"结束"}}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2","data":{"condition":"leave.days > 3"}},
                  {"id":"e2","source":"n1","target":"n3"},
                  {"id":"e3","source":"n2","target":"n4"},
                  {"id":"e4","source":"n3","target":"n4"}]}
                """;
    }

    @Test
    void validGraphPasses() {
        assertDoesNotThrow(() -> validate(validJson()));
        assertDoesNotThrow(() -> validate(validBranchJson()));
    }

    @Test
    void rejectsInvalidJson() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validate("not-json"));
        assertTrue(e.getMessage().contains("JSON"));
    }

    @Test
    void rejectsEmptyGraph() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validate("{\"nodes\":[],\"edges\":[]}"));
        assertTrue(e.getMessage().contains("为空"));
    }

    @Test
    void rejectsZeroOrTwoStart() {
        String noStart = """
                {"nodes":[{"id":"n1","type":"END"}],"edges":[]}
                """;
        assertThrows(RuntimeException.class, () -> validate(noStart));

        String twoStart = """
                {"nodes":[
                  {"id":"n1","type":"START"},{"id":"n2","type":"START"},{"id":"n3","type":"END"}],
                 "edges":[{"id":"e1","source":"n1","target":"n3"},{"id":"e2","source":"n2","target":"n3"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validate(twoStart));
        assertTrue(e.getMessage().contains("恰有 1 个启动节点"));
    }

    @Test
    void rejectsNoEnd() {
        String json = """
                {"nodes":[{"id":"n1","type":"START"},{"id":"n2","type":"USER_FORM"}],
                 "edges":[{"id":"e1","source":"n1","target":"n2"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validate(json));
        assertTrue(e.getMessage().contains("结束节点"));
    }

    @Test
    void rejectsStartWithIncoming() {
        String json = """
                {"nodes":[
                  {"id":"n1","type":"START"},{"id":"n2","type":"USER_FORM"},{"id":"n3","type":"END"}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n2","target":"n3"},
                  {"id":"e3","source":"n2","target":"n1"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validate(json));
        assertTrue(e.getMessage().contains("入线"));
    }

    @Test
    void rejectsEndWithOutgoing() {
        String json = """
                {"nodes":[
                  {"id":"n1","type":"START"},{"id":"n2","type":"END"},{"id":"n3","type":"END"}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n2","target":"n3"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validate(json));
        assertTrue(e.getMessage().contains("出线"));
    }

    @Test
    void rejectsMultiOutWithoutDefault() {
        //START 两条出线都带条件，无兜底
        String json = """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"USER_FORM"},{"id":"n3","type":"END"}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2","data":{"condition":"a > 1"}},
                  {"id":"e2","source":"n1","target":"n3","data":{"condition":"a > 2"}},
                  {"id":"e3","source":"n2","target":"n3"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validate(json));
        assertTrue(e.getMessage().contains("兜底"));
    }

    @Test
    void errorEdgeDoesNotCountAsDefault() {
        //失败分支（result='error'）不充当无条件兜底
        String json = """
                {"nodes":[
                  {"id":"n1","type":"BIZ_ACTION","data":{"label":"动作"}},
                  {"id":"n0","type":"START"},
                  {"id":"n2","type":"USER_FORM"},{"id":"n3","type":"END"}],
                 "edges":[
                  {"id":"e0","source":"n0","target":"n1"},
                  {"id":"e1","source":"n1","target":"n2","data":{"result":"error"}},
                  {"id":"e2","source":"n1","target":"n3","data":{"condition":"a > 1"}},
                  {"id":"e3","source":"n2","target":"n3"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validate(json));
        assertTrue(e.getMessage().contains("兜底"));
    }

    @Test
    void rejectsUnreachableNode() {
        String json = """
                {"nodes":[
                  {"id":"n1","type":"START"},{"id":"n2","type":"USER_FORM","data":{"label":"游离审批"}},
                  {"id":"n3","type":"END"}],
                 "edges":[{"id":"e1","source":"n1","target":"n3"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validate(json));
        assertTrue(e.getMessage().contains("不可达"));
    }

    @Test
    void rejectsNodeCannotReachEnd() {
        //n2 自循环，永远到不了 END
        String json = """
                {"nodes":[
                  {"id":"n1","type":"START"},{"id":"n2","type":"USER_FORM","data":{"label":"死循环"}},
                  {"id":"n3","type":"END"}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n1","target":"n3"},
                  {"id":"e3","source":"n2","target":"n2"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validate(json));
        assertTrue(e.getMessage().contains("无法到达任何结束节点"));
    }

    @Test
    void rejectsConditionSyntaxError() {
        //结构合法（条件边+兜底边），但条件表达式语法错，发布被拦
        String json = """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"USER_FORM"},{"id":"n3","type":"END"}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2","data":{"condition":"a >"}},
                  {"id":"e2","source":"n1","target":"n3"},
                  {"id":"e3","source":"n2","target":"n3"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class, () -> validate(json));
        assertTrue(e.getMessage().contains("语法错误"));
    }

    @Test
    void ignoresSyntaxErrorOnErrorEdge() {
        //失败边上的条件运行时忽略：即使语法错也不拦截发布
        String json = """
                {"nodes":[
                  {"id":"n0","type":"START"},
                  {"id":"n1","type":"BIZ_ACTION","data":{"label":"动作"}},
                  {"id":"n2","type":"USER_FORM"},{"id":"n3","type":"END"}],
                 "edges":[
                  {"id":"e0","source":"n0","target":"n1"},
                  {"id":"e1","source":"n1","target":"n2","data":{"result":"error","condition":"((("}},
                  {"id":"e2","source":"n1","target":"n3"},
                  {"id":"e3","source":"n2","target":"n3"}]}
                """;
        //BIZ_ACTION 补合法节点参数（节点 PARAS 缺失本就不可发布）
        FlowBizActionHandler handler = mock(FlowBizActionHandler.class);
        when(handler.getActionKey()).thenReturn("MY_TEST");
        when(handler.getParams()).thenReturn(List.of());
        when(handler.getDynamicSchema()).thenReturn(null);
        FlowBizActionRegistry bizReg = new FlowBizActionRegistry(List.of(handler));
        FlowNodeDto bizDto = new FlowNodeDto();
        bizDto.setNodeid("n1");
        bizDto.setNodetype("BIZ_ACTION");
        bizDto.setParas("{\"actionKey\":\"MY_TEST\",\"paramMap\":{}}");
        assertDoesNotThrow(() -> FlowPublishValidator.validate(json, EVALUATOR,
                List.of(bizDto), null, bizReg, emptyDynamicRegistry(), Map.of(), false));
    }

    //------------------------------------------------------------- 业务动作节点（v0.12.0）

    /** 图：START(n1) → BIZ_ACTION(n2) → END(n3) */
    private static String bizGraphJson() {
        return """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"BIZ_ACTION","data":{"label":"动作"}},
                  {"id":"n3","type":"END","data":{"label":"结束"}}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n2","target":"n3"}]}
                """;
    }

    private static FlowNodeDto bizDto(String paras) {
        FlowNodeDto dto = new FlowNodeDto();
        dto.setNodeid("n2");
        dto.setNodetype("BIZ_ACTION");
        dto.setParas(paras);
        return dto;
    }

    /** Mock 动作（dynamic=true 声明动态 schema；params 固定为 userkey 必填） */
    private FlowBizActionHandler profileMockHandler(boolean dynamic, boolean requiredParam) {
        FlowBizActionHandler h = mock(FlowBizActionHandler.class);
        when(h.getActionKey()).thenReturn("HR_PROFILE_SAVE");
        when(h.getParams()).thenReturn(requiredParam
                ? List.of(new org.farm2.flow.node.FlowBizActionParam(
                        "userkey", true, "U", "目标员工登录名"))
                : List.of());
        when(h.getDynamicSchema()).thenReturn(dynamic ? "HR_EMP_PROFILE" : null);
        return h;
    }

    /** 档案字段提供者（给定字段清单） */
    private FlowDynamicFieldRegistry profileFieldRegistry(
            org.farm2.flow.node.FlowDynamicField... fields) {
        org.farm2.flow.node.FlowDynamicFieldProvider provider =
                mock(org.farm2.flow.node.FlowDynamicFieldProvider.class);
        when(provider.getSchemaKey()).thenReturn("HR_EMP_PROFILE");
        when(provider.getFields()).thenReturn(List.of(fields));
        return new FlowDynamicFieldRegistry(List.of(provider));
    }

    private static org.farm2.flow.node.FlowDynamicField targetField(String key, String type) {
        boolean multi = "6".equals(type) || "7".equals(type) || "12".equals(type);
        return new org.farm2.flow.node.FlowDynamicField(key, key, type, false, multi, "");
    }

    private static FlowVarLeaf sourceLeaf(String key, String vtype,
                                          boolean multi, String multiType) {
        return new FlowVarLeaf(key, vtype, multi, multiType);
    }

    private static Map<String, FlowVarLeaf> leafMap(FlowVarLeaf... leaves) {
        Map<String, FlowVarLeaf> map = new HashMap<>();
        for (FlowVarLeaf leaf : leaves) {
            map.put(leaf.getKey(), leaf);
        }
        return map;
    }

    /** 执行业务动作节点校验 */
    private void validateBizNode(String paras, FlowBizActionRegistry bizReg,
                                 FlowDynamicFieldRegistry dynReg,
                                 Map<String, FlowVarLeaf> leaves) {
        FlowPublishValidator.validate(bizGraphJson(), EVALUATOR,
                List.of(bizDto(paras)), null, bizReg, dynReg, leaves, false);
    }

    private FlowBizActionRegistry bizRegistryWith(FlowBizActionHandler h) {
        return new FlowBizActionRegistry(List.of(h));
    }

    @Test
    void bizNodeValidMappingsPass() {
        //附件目标 + 同类 multi 源；未绑定行并存，均放行
        String paras = """
                {"actionKey":"HR_PROFILE_SAVE","paramMap":{},"dynamicMappings":[
                  {"target":"f_contract","source":"form1.contract","mode":"OVERWRITE","abortOnEmpty":false},
                  {"target":"f_note","source":"","mode":"OVERWRITE"}]}
                """;
        FlowBizActionRegistry bizReg = bizRegistryWith(profileMockHandler(true, false));
        FlowDynamicFieldRegistry dynReg = profileFieldRegistry(
                targetField("f_contract", "7"), targetField("f_note", "1"));
        Map<String, FlowVarLeaf> leaves = leafMap(
                sourceLeaf("form1.contract", "S", true, "7"));
        assertDoesNotThrow(() -> validateBizNode(paras, bizReg, dynReg, leaves));
    }

    @Test
    void bizNodeAppendMultiPasses() {
        String paras = """
                {"actionKey":"HR_PROFILE_SAVE","paramMap":{},"dynamicMappings":[
                  {"target":"f_contract","source":"form1.contract","mode":"APPEND"}]}
                """;
        FlowBizActionRegistry bizReg = bizRegistryWith(profileMockHandler(true, false));
        FlowDynamicFieldRegistry dynReg = profileFieldRegistry(targetField("f_contract", "7"));
        Map<String, FlowVarLeaf> leaves = leafMap(
                sourceLeaf("form1.contract", "S", true, "7"));
        assertDoesNotThrow(() -> validateBizNode(paras, bizReg, dynReg, leaves));
    }

    @Test
    void bizNodeBlankActionRejected() {
        //设计器允许未选动作先保存（先规划后配置），发布期须给出专属文案而非"不存在或已注销：null"
        String paras = "{\"paramMap\":{}}";
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateBizNode(paras, new FlowBizActionRegistry(List.of()),
                        emptyDynamicRegistry(), Map.of()));
        assertTrue(e.getMessage().contains("未选择业务动作"));
    }

    @Test
    void bizNodeUnknownActionRejected() {
        String paras = "{\"actionKey\":\"GHOST\",\"paramMap\":{}}";
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateBizNode(paras, new FlowBizActionRegistry(List.of()),
                        emptyDynamicRegistry(), Map.of()));
        assertTrue(e.getMessage().contains("动作不存在或已注销"));
    }

    @Test
    void bizNodeMissingRequiredParamRejected() {
        String paras = "{\"actionKey\":\"HR_PROFILE_SAVE\",\"paramMap\":{}}";
        FlowBizActionRegistry bizReg = bizRegistryWith(profileMockHandler(false, true));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateBizNode(paras, bizReg, emptyDynamicRegistry(), Map.of()));
        assertTrue(e.getMessage().contains("未绑定变量"));
    }

    @Test
    void bizNodeUnknownTargetRejected() {
        String paras = """
                {"actionKey":"HR_PROFILE_SAVE","paramMap":{},"dynamicMappings":[
                  {"target":"f_gone","source":"form1.contract"}]}
                """;
        FlowBizActionRegistry bizReg = bizRegistryWith(profileMockHandler(true, false));
        FlowDynamicFieldRegistry dynReg = profileFieldRegistry(targetField("f_contract", "7"));
        Map<String, FlowVarLeaf> leaves = leafMap(
                sourceLeaf("form1.contract", "S", true, "7"));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateBizNode(paras, bizReg, dynReg, leaves));
        assertTrue(e.getMessage().contains("映射目标字段不存在"));
    }

    @Test
    void bizNodeDuplicateTargetRejected() {
        String paras = """
                {"actionKey":"HR_PROFILE_SAVE","paramMap":{},"dynamicMappings":[
                  {"target":"f_contract","source":"form1.contract"},
                  {"target":"f_contract","source":"form1.contract2"}]}
                """;
        FlowBizActionRegistry bizReg = bizRegistryWith(profileMockHandler(true, false));
        FlowDynamicFieldRegistry dynReg = profileFieldRegistry(targetField("f_contract", "7"));
        Map<String, FlowVarLeaf> leaves = leafMap(
                sourceLeaf("form1.contract", "S", true, "7"),
                sourceLeaf("form1.contract2", "S", true, "7"));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateBizNode(paras, bizReg, dynReg, leaves));
        assertTrue(e.getMessage().contains("目标字段重复映射"));
    }

    @Test
    void bizNodeSourceTypeMismatchRejected() {
        //标量文本源绑附件目标：类型不兼容
        String paras = """
                {"actionKey":"HR_PROFILE_SAVE","paramMap":{},"dynamicMappings":[
                  {"target":"f_contract","source":"form1.title"}]}
                """;
        FlowBizActionRegistry bizReg = bizRegistryWith(profileMockHandler(true, false));
        FlowDynamicFieldRegistry dynReg = profileFieldRegistry(targetField("f_contract", "7"));
        Map<String, FlowVarLeaf> leaves = leafMap(
                sourceLeaf("form1.title", "S", false, null));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateBizNode(paras, bizReg, dynReg, leaves));
        assertTrue(e.getMessage().contains("类型不兼容"));
    }

    @Test
    void bizNodeMultiKindMismatchRejected() {
        //字典多选源（multiType 6）绑附件目标（7）：同类 multi 但子型不同
        String paras = """
                {"actionKey":"HR_PROFILE_SAVE","paramMap":{},"dynamicMappings":[
                  {"target":"f_contract","source":"form1.tags"}]}
                """;
        FlowBizActionRegistry bizReg = bizRegistryWith(profileMockHandler(true, false));
        FlowDynamicFieldRegistry dynReg = profileFieldRegistry(targetField("f_contract", "7"));
        Map<String, FlowVarLeaf> leaves = leafMap(
                sourceLeaf("form1.tags", "S", true, "6"));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateBizNode(paras, bizReg, dynReg, leaves));
        assertTrue(e.getMessage().contains("类型不兼容"));
    }

    @Test
    void bizNodeAppendOnScalarRejected() {
        String paras = """
                {"actionKey":"HR_PROFILE_SAVE","paramMap":{},"dynamicMappings":[
                  {"target":"f_note","source":"form1.note","mode":"APPEND"}]}
                """;
        FlowBizActionRegistry bizReg = bizRegistryWith(profileMockHandler(true, false));
        FlowDynamicFieldRegistry dynReg = profileFieldRegistry(targetField("f_note", "1"));
        Map<String, FlowVarLeaf> leaves = leafMap(
                sourceLeaf("form1.note", "S", false, null));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateBizNode(paras, bizReg, dynReg, leaves));
        assertTrue(e.getMessage().contains("不是多值字段"));
    }

    @Test
    void bizNodeUnknownSourceRejected() {
        String paras = """
                {"actionKey":"HR_PROFILE_SAVE","paramMap":{},"dynamicMappings":[
                  {"target":"f_note","source":"form1.missing"}]}
                """;
        FlowBizActionRegistry bizReg = bizRegistryWith(profileMockHandler(true, false));
        FlowDynamicFieldRegistry dynReg = profileFieldRegistry(targetField("f_note", "1"));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateBizNode(paras, bizReg, dynReg, Map.of()));
        assertTrue(e.getMessage().contains("绑定的变量不存在"));
    }

    //------------------------------------------------------------- AI 节点（B.5）

    /** 最小 AI 图：START(n1) → AI(n2) → END(n3)；withErrorEdge 时 n2 另有失败边到 n4 */
    private static String aiGraph(boolean withErrorEdge) {
        String nodes = """
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"AI_NODE","data":{"label":"AI"}},
                  {"id":"n3","type":"END"}\
                """ + (withErrorEdge ? ",\n                  {\"id\":\"n4\",\"type\":\"END\"}" : "");
        String edges = """
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n2","target":"n3"}\
                """ + (withErrorEdge
                        ? ",\n                  {\"id\":\"e4\",\"source\":\"n2\",\"target\":\"n4\",\"data\":{\"result\":\"error\"}}"
                        : "");
        return "{\"nodes\":[\n" + nodes + "\n],\"edges\":[\n" + edges + "\n]}";
    }

    private static FlowNodeDto aiDto(String paras) {
        FlowNodeDto dto = new FlowNodeDto();
        dto.setNodeid("n2");
        dto.setNodetype("AI_NODE");
        dto.setParas(paras);
        return dto;
    }

    private static void validateAi(String flowjson, FlowNodeDto dto, AiAppRunFace face) {
        FlowPublishValidator.validate(flowjson, EVALUATOR, List.of(dto), face,
                emptyBizRegistry(), emptyDynamicRegistry(), Map.of(), false);
    }

    private static AiAppRunFace faceAppExists(boolean exists) {
        AiAppRunFace face = mock(AiAppRunFace.class);
        when(face.appExists("APPKEY")).thenReturn(exists);
        return face;
    }

    @Test
    void validAiAppPasses() {
        String paras = """
                {"aiMode":"APP","appId":"APPKEY","outputMode":"JSON",
                 "jsonTemplate":"{\\"riskLevel\\":\\"\\",\\"score\\":0}"}
                """;
        assertDoesNotThrow(() -> validateAi(aiGraph(true), aiDto(paras), faceAppExists(true)));
        //face 缺席：跳过存在性检查，其余仍校验
        assertDoesNotThrow(() -> validateAi(aiGraph(true), aiDto(paras), null));
    }

    @Test
    void rejectsAiModeMissing() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto("{\"outputMode\":\"TEXT\"}"), null));
        assertTrue(e.getMessage().contains("类型"), e.getMessage());
    }

    @Test
    void rejectsAiAppIdMissing() {
        String paras = """
                {"aiMode":"APP","outputMode":"JSON",
                 "jsonTemplate":"{\\"riskLevel\\":\\"\\"}"}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto(paras), null));
        assertTrue(e.getMessage().contains("智能应用"), e.getMessage());
    }

    @Test
    void rejectsAiAppNotExists() {
        String paras = """
                {"aiMode":"APP","appId":"APPKEY","outputMode":"JSON",
                 "jsonTemplate":"{\\"riskLevel\\":\\"\\"}"}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(true), aiDto(paras), faceAppExists(false)));
        assertTrue(e.getMessage().contains("不存在"), e.getMessage());
    }

    @Test
    void validAiChatPasses() {
        String paras = """
                {"aiMode":"CHAT","llmClientId":"client-1",
                 "userPrompt":"请判断","outputMode":"TEXT",
                 "outputs":[{"name":"result","vtype":"S"}]}
                """;
        assertDoesNotThrow(() -> validateAi(aiGraph(true), aiDto(paras), null));
    }

    @Test
    void rejectsAiChatMissingFields() {
        String noClient = """
                {"aiMode":"CHAT","userPrompt":"x","outputMode":"TEXT",
                 "outputs":[{"name":"r","vtype":"S"}]}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto(noClient), null))
                .getMessage().contains("模型客户端"));

        String noPrompt = """
                {"aiMode":"CHAT","llmClientId":"c1","outputMode":"TEXT",
                 "outputs":[{"name":"r","vtype":"S"}]}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto(noPrompt), null))
                .getMessage().contains("用户提示词"));
    }

    @Test
    void rejectsTextOutputInvalid() {
        String noOutputs = """
                {"aiMode":"CHAT","llmClientId":"c1","userPrompt":"x","outputMode":"TEXT"}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto(noOutputs), null))
                .getMessage().contains("未声明任何输出"));

        String badVtype = """
                {"aiMode":"CHAT","llmClientId":"c1","userPrompt":"x","outputMode":"TEXT",
                 "outputs":[{"name":"r","vtype":"X"}]}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto(badVtype), null))
                .getMessage().contains("类型非法"));

        String badName = """
                {"aiMode":"CHAT","llmClientId":"c1","userPrompt":"x","outputMode":"TEXT",
                 "outputs":[{"name":"bad-name","vtype":"S"}]}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto(badName), null))
                .getMessage().contains("非法输出名"));
    }

    @Test
    void rejectsJsonTemplateInvalid() {
        String notJson = """
                {"aiMode":"CHAT","llmClientId":"c1","userPrompt":"x",
                 "outputMode":"JSON","jsonTemplate":"not json"}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto(notJson), null))
                .getMessage().contains("JSON 模板"));

        String badKey = """
                {"aiMode":"CHAT","llmClientId":"c1","userPrompt":"x",
                 "outputMode":"JSON","jsonTemplate":"{\\"bad-key\\":\\"\\"}"}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto(badKey), null))
                .getMessage().contains("非法 key"));
    }

    @Test
    void rejectsInvalidNodeTimeoutAndTolerance() {
        String badTimeout = """
                {"aiMode":"CHAT","llmClientId":"c1","userPrompt":"x","outputMode":"TEXT",
                 "outputs":[{"name":"r","vtype":"S"}],"nodeTimeout":"0"}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto(badTimeout), null))
                .getMessage().contains("超时配置非法"));

        String badTolerance = """
                {"aiMode":"CHAT","llmClientId":"c1","userPrompt":"x","outputMode":"TEXT",
                 "outputs":[{"name":"r","vtype":"S"}],"tolerance":"bad"}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(false), aiDto(badTolerance), null))
                .getMessage().contains("容错档配置非法"));
    }

    @Test
    void collectsFailureEdgeWarnings() {
        assertEquals(0, FlowPublishValidator.collectWarnings(aiGraph(true)).size());
        List<String> warnings = FlowPublishValidator.collectWarnings(aiGraph(false));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("失败分支"));
    }

    @Test
    void rejectsInvalidSlotInputs() {
        //槽位非法
        String badSlot = """
                {"aiMode":"APP","appId":"APPKEY","outputMode":"JSON",
                 "jsonTemplate":"{\\"riskLevel\\":\\"\\"}",
                 "inputs":{"BAD_SLOT":"模板内容"}}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(true), aiDto(badSlot), null))
                .getMessage().contains("目标槽位非法"));

        //配置了槽位但模板为空
        String tplEmpty = """
                {"aiMode":"APP","appId":"APPKEY","outputMode":"JSON",
                 "jsonTemplate":"{\\"riskLevel\\":\\"\\"}",
                 "inputs":{"MSG_FROM_USER":" "}}
                """;
        assertTrue(assertThrows(RuntimeException.class,
                () -> validateAi(aiGraph(true), aiDto(tplEmpty), null))
                .getMessage().contains("未填写模板内容"));
    }

    @Test
    void validSlotInputsPass() {
        //合法：两槽位各配一段模板（可只配其一，未配槽位不出现）
        String paras = """
                {"aiMode":"APP","appId":"APPKEY","outputMode":"JSON",
                 "jsonTemplate":"{\\"riskLevel\\":\\"\\"}",
                 "inputs":{
                   "MSG_FROM_USER":"请评估 {form.reason} 的风险",
                   "BG_INFO_FROM_USER":"员工 {sys.starterName} 提交的申请"}}
                """;
        assertDoesNotThrow(() -> validateAi(aiGraph(true), aiDto(paras), faceAppExists(true)));
    }

    //------------------------------------------------------------- 事件触发节点（EVENT_TRIGGER）

    /** 图：START(n1) → 事件触发(n2) → END(n3) */
    private static String eventGraphJson() {
        return """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"EVENT_TRIGGER","data":{"label":"事件"}},
                  {"id":"n3","type":"END","data":{"label":"结束"}}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n2","target":"n3"}]}
                """;
    }

    private static FlowNodeDto eventNodeDto(String paras) {
        FlowNodeDto dto = new FlowNodeDto();
        dto.setNodeid("n2");
        dto.setNodetype("EVENT_TRIGGER");
        dto.setParas(paras);
        return dto;
    }

    private static void validateEvent(String paras, Set<String> varKeys) {
        FlowPublishValidator.validate(eventGraphJson(), EVALUATOR,
                List.of(eventNodeDto(paras)), null, emptyBizRegistry(),
                emptyDynamicRegistry(), FlowPublishValidator.leavesOfKeys(varKeys), false);
    }

    @Test
    void validNotifyPasses() {
        //显式选择 SYSTEM.NOTIFY + 内容模板（事件不再默认）
        String paras = """
                {"eventObject":"SYSTEM","eventAction":"NOTIFY",
                 "eventContentTpl":"您有一条新通知：{know.title}"}
                """;
        assertDoesNotThrow(() -> validateEvent(paras, Set.of("know.title")));
    }

    @Test
    void rejectsBlankEvent() {
        //未选择事件（事件不再默认，先于其他校验拒发）
        RuntimeException e = assertThrows(RuntimeException.class,
            () -> validateEvent("{\"eventContentTpl\":\"x\"}", Set.of()));
        assertTrue(e.getMessage().contains("请选择事件"));
    }

    @Test
    void rejectsEventParasMissing() {
        RuntimeException e = assertThrows(RuntimeException.class, () ->
                FlowPublishValidator.validate(eventGraphJson(), EVALUATOR, List.of(), null,
                        emptyBizRegistry(), emptyDynamicRegistry(), Map.of(), false));
        assertTrue(e.getMessage().contains("缺少业务参数"));
    }

    @Test
    void rejectsInvalidEventIdentity() {
        String paras = """
                {"eventObject":"SYSTEM","eventAction":"NOPE","eventContentTpl":"x"}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateEvent(paras, Set.of()));
        assertTrue(e.getMessage().contains("选择的事件不存在"));
    }

    @Test
    void rejectsLifecycleEvent() {
        String paras = """
                {"eventObject":"FLOW_INSTANCE","eventAction":"FINISH"}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateEvent(paras, Set.of()));
        assertTrue(e.getMessage().contains("生命周期事件"));
    }

    @Test
    void rejectsObjectIdTplMissing() {
        //KNOW.EVALU：对象非 FLOW_INSTANCE/SYSTEM，对象ID模板必填（先于参数校验）
        String paras = """
                {"eventObject":"KNOW","eventAction":"EVALU",
                 "eventParamMap":{"point":"know.point"}}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateEvent(paras, Set.of("know.point")));
        assertTrue(e.getMessage().contains("对象ID模板"));
    }

    @Test
    void rejectsEventParamUnbound() {
        String paras = """
                {"eventObject":"KNOW","eventAction":"EVALU","objectIdTpl":"{know.id}"}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateEvent(paras, Set.of("know.id")));
        assertTrue(e.getMessage().contains("未绑定上下文变量"));
    }

    @Test
    void rejectsBoundVarNotExist() {
        String paras = """
                {"eventObject":"KNOW","eventAction":"EVALU","objectIdTpl":"{know.id}",
                 "eventParamMap":{"point":"no.such"}}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateEvent(paras, Set.of("know.id")));
        assertTrue(e.getMessage().contains("绑定的变量不存在"));
    }

    @Test
    void literalUserKeyOrTplPasses() {
        //操作人=字面用户key、归属人=模板：人员位不做变量存在性校验，均放行
        String paras = """
                {"eventObject":"SYSTEM","eventAction":"NOTIFY","eventContentTpl":"x",
                 "operatorVar":"u1","objectOwnerVar":"{u.manager}"}
                """;
        assertDoesNotThrow(() -> validateEvent(paras, Set.of()));
    }

    @Test
    void rejectsNotifyContentMissing() {
        //已选 SYSTEM.NOTIFY 但无内容模板
        String paras = """
                {"eventObject":"SYSTEM","eventAction":"NOTIFY"}
                """;
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateEvent(paras, Set.of()));
        assertTrue(e.getMessage().contains("预发送通知需要内容模板"));
    }

    @Test
    void validFullyBoundEventPasses() {
        //KNOW.EVALU：对象ID模板 + 参数 point 全部绑定，变量均存在
        String paras = """
                {"eventObject":"KNOW","eventAction":"EVALU","objectIdTpl":"{know.id}",
                 "eventParamMap":{"point":"know.point"}}
                """;
        assertDoesNotThrow(() -> validateEvent(paras, Set.of("know.id", "know.point")));
    }

    //------------------------------------------------------------- 业务流转节点（VAR_SET）

    /** 图：START(n1) → VAR_SET(n2) → END(n3) */
    private static String varSetGraphJson() {
        return """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"VAR_SET","data":{"label":"流转"}},
                  {"id":"n3","type":"END","data":{"label":"结束"}}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n2","target":"n3"}]}
                """;
    }

    private static FlowNodeDto varSetDto(String paras) {
        FlowNodeDto dto = new FlowNodeDto();
        dto.setNodeid("n2");
        dto.setNodetype("VAR_SET");
        dto.setParas(paras);
        return dto;
    }

    private static void validateVarSet(String paras) {
        FlowPublishValidator.validate(varSetGraphJson(), EVALUATOR,
                List.of(varSetDto(paras)), null, emptyBizRegistry(),
                emptyDynamicRegistry(), Map.of(), false);
    }

    /** 空业务动作注册表（发布校验静态调用用） */
    private static org.farm2.flow.node.FlowBizActionRegistry emptyBizRegistry() {
        return new org.farm2.flow.node.FlowBizActionRegistry(List.of());
    }

    private static org.farm2.flow.node.FlowDynamicFieldRegistry emptyDynamicRegistry() {
        return new org.farm2.flow.node.FlowDynamicFieldRegistry(List.of());
    }

    @Test
    void varSetUppercaseKeyAndNumberTypePasses() {
        //大写已有 key（系统表单 key）不再误报；vtype=N 合法
        String paras = """
                {"varRules":[
                  {"targetKey":"FLOW_DEMO_HHH_NMUWS26PF1.f001","mode":"CONST","vtype":"N","value":"1"}]}
                """;
        assertDoesNotThrow(() -> validateVarSet(paras));
    }

    @Test
    void varSetInvalidVtypeRejected() {
        String paras = """
                {"varRules":[
                  {"targetKey":"k1","mode":"CONST","vtype":"X","value":"1"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class, () -> validateVarSet(paras));
        assertTrue(e.getMessage().contains("目标变量类型非法"));
    }

    @Test
    void varSetBizVtypesAccepted() {
        //U 用户/P 岗位/O 机构 放行（类型标注，值按文本承载）：字符串 userkey 可经 COPY 转 U 供业务动作绑定
        String paras = """
                {"varRules":[
                  {"targetKey":"emp","mode":"COPY","vtype":"U","sourceKey":"form_a.f001"},
                  {"targetKey":"pos","mode":"COPY","vtype":"P","sourceKey":"form_a.f002"},
                  {"targetKey":"org","mode":"COPY","vtype":"O","sourceKey":"form_a.f003"}]}
                """;
        assertDoesNotThrow(() -> validateVarSet(paras));
    }

    @Test
    void varSetBlankVtypeDefaultsText() {
        //vtype 缺省（老数据）=文本，放行
        String paras = """
                {"varRules":[
                  {"targetKey":"k1","mode":"COPY","sourceKey":"form_a.f001"}]}
                """;
        assertDoesNotThrow(() -> validateVarSet(paras));
    }

    //------------------------------------------------------------- 定时等待节点（TIMER）

    /** 图：START(n1) → TIMER(n2) → END(n3) */
    private static String timerGraphJson() {
        return """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"TIMER","data":{"label":"定时"}},
                  {"id":"n3","type":"END","data":{"label":"结束"}}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n2","target":"n3"}]}
                """;
    }

    private static FlowNodeDto timerDto(String paras) {
        FlowNodeDto dto = new FlowNodeDto();
        dto.setNodeid("n2");
        dto.setNodetype("TIMER");
        dto.setParas(paras);
        return dto;
    }

    private static void validateTimer(String paras) {
        validateTimer(paras, false);
    }

    private static void validateTimer(String paras, boolean testMode) {
        FlowPublishValidator.validate(timerGraphJson(), EVALUATOR,
                List.of(timerDto(paras)), null, emptyBizRegistry(),
                emptyDynamicRegistry(), Map.of(), testMode);
    }

    @Test
    void validDelayPasses() {
        String paras = """
                {"timerMode":"DELAY","delayTpl":"3","delayUnit":"D"}
                """;
        assertDoesNotThrow(() -> validateTimer(paras));
    }

    @Test
    void delayTemplateSkipsLiteralCheck() {
        //含 {变量}：发布期跳过数值字面校验（运行期渲染后再校验）
        String paras = """
                {"timerMode":"DELAY","delayTpl":"{form.days}","delayUnit":"D"}
                """;
        assertDoesNotThrow(() -> validateTimer(paras));
    }

    @Test
    void rejectsDelayBlankZeroNegativeAndNonNumber() {
        RuntimeException e1 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DELAY\",\"delayTpl\":\"\",\"delayUnit\":\"D\"}"));
        assertTrue(e1.getMessage().contains("delayTpl"));

        RuntimeException e2 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DELAY\",\"delayTpl\":\"0\",\"delayUnit\":\"D\"}"));
        assertTrue(e2.getMessage().contains("正数"));

        RuntimeException e3 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DELAY\",\"delayTpl\":\"-2\",\"delayUnit\":\"D\"}"));
        assertTrue(e3.getMessage().contains("正数"));

        RuntimeException e4 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DELAY\",\"delayTpl\":\"abc\",\"delayUnit\":\"D\"}"));
        assertTrue(e4.getMessage().contains("整数"));
    }

    @Test
    void rejectsDelayBadUnit() {
        RuntimeException e = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DELAY\",\"delayTpl\":\"3\",\"delayUnit\":\"X\"}"));
        assertTrue(e.getMessage().contains("延时单位"));
    }

    @Test
    void rejectsSecondsUnitForPublish() {
        //秒单位仅试运行有效：正式发布必须改回分/时/天
        RuntimeException e = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DELAY\",\"delayTpl\":\"30\",\"delayUnit\":\"S\"}"));
        assertTrue(e.getMessage().contains("秒"));
        assertTrue(e.getMessage().contains("试运行"));
    }

    @Test
    void secondsUnitPassesInTestMode() {
        //试运行模式：秒单位放行（其余 delayTpl 数值校验照常），供快进测试
        assertDoesNotThrow(() -> validateTimer(
                "{\"timerMode\":\"DELAY\",\"delayTpl\":\"30\",\"delayUnit\":\"S\"}", true));
    }

    @Test
    void validDateTimePasses() {
        String paras = """
                {"timerMode":"DATETIME","atTimeTpl":"20261231235959"}
                """;
        assertDoesNotThrow(() -> validateTimer(paras));
    }

    @Test
    void rejectsDateTimeBlankWrongLengthAndOutOfRange() {
        RuntimeException e1 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DATETIME\",\"atTimeTpl\":\"\"}"));
        assertTrue(e1.getMessage().contains("日期时间"));

        RuntimeException e2 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DATETIME\",\"atTimeTpl\":\"20261231\"}"));
        assertTrue(e2.getMessage().contains("14 位数字"));

        RuntimeException e3 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DATETIME\",\"atTimeTpl\":\"20260230120000\"}"));
        assertTrue(e3.getMessage().contains("不可解析"));
    }

    @Test
    void validDailyPasses() {
        assertDoesNotThrow(() -> validateTimer(
                "{\"timerMode\":\"DAILY\",\"dailyTime\":\"0900\"}"));
    }

    @Test
    void rejectsDailyBlankAndBadFormat() {
        RuntimeException e1 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DAILY\",\"dailyTime\":\"\"}"));
        assertTrue(e1.getMessage().contains("每日时刻"));

        RuntimeException e2 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"DAILY\",\"dailyTime\":\"2400\"}"));
        assertTrue(e2.getMessage().contains("HHmm"));
    }

    @Test
    void validTemplateLiteralPasses() {
        assertDoesNotThrow(() -> validateTimer(
                "{\"timerMode\":\"TEMPLATE\",\"timeTemplate\":\"20261231235959\"}"));
    }

    @Test
    void templateWithVariableSkipsLiteralCheck() {
        assertDoesNotThrow(() -> validateTimer(
                "{\"timerMode\":\"TEMPLATE\",\"timeTemplate\":\"{form.expireDate}\"}"));
    }

    @Test
    void rejectsTemplateBlankAndBadLiteral() {
        RuntimeException e1 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"TEMPLATE\",\"timeTemplate\":\"\"}"));
        assertTrue(e1.getMessage().contains("timeTemplate"));

        RuntimeException e2 = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"TEMPLATE\",\"timeTemplate\":\"2026\"}"));
        assertTrue(e2.getMessage().contains("14 位数字"));
    }

    @Test
    void rejectsTimerModeMissing() {
        RuntimeException e = assertThrows(RuntimeException.class, () -> validateTimer(
                "{\"timerMode\":\"X\",\"delayTpl\":\"3\",\"delayUnit\":\"D\"}"));
        assertTrue(e.getMessage().contains("定时模式"));
    }

    //------------------------------------------------------------- 实线并行块（v0.10.0）

    /** 合法并行图：START→fork(n2) 实线×2→b1/b2 实线汇合 j→虚线→END */
    private static String validParallelJson() {
        return """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"USER_FORM","data":{"label":"分支"}},
                  {"id":"b1","type":"USER_FORM","data":{"label":"支路一"}},
                  {"id":"b2","type":"USER_FORM","data":{"label":"支路二"}},
                  {"id":"j","type":"USER_FORM","data":{"label":"汇合"}},
                  {"id":"n6","type":"END","data":{"label":"结束"}}],
                 "edges":[
                  {"id":"e0","source":"n1","target":"n2"},
                  {"id":"s1","source":"n2","target":"b1","parallel":true},
                  {"id":"s2","source":"n2","target":"b2","parallel":true},
                  {"id":"m1","source":"b1","target":"j","parallel":true},
                  {"id":"m2","source":"b2","target":"j","parallel":true},
                  {"id":"e5","source":"j","target":"n6"}]}
                """;
    }

    @Test
    void validParallelGraphPasses() {
        assertDoesNotThrow(() -> validate(validParallelJson()));
    }

    @Test
    void rejectsParallelGraphDashedIntoJoin() {
        //进入汇合点的连线为虚线：无候选 join，交集 {j,n6} ≥2 → 发布拒，
        //j 可明确识别，直接指明"进入 j 的连线开并行开关"
        String json = """
                {"nodes":[
                  {"id":"n1","type":"START"},
                  {"id":"n2","type":"USER_FORM","data":{"label":"分支"}},
                  {"id":"b1","type":"USER_FORM"},{"id":"b2","type":"USER_FORM"},
                  {"id":"j","type":"USER_FORM","data":{"label":"汇合"}},
                  {"id":"n6","type":"END"}],
                 "edges":[
                  {"id":"e0","source":"n1","target":"n2"},
                  {"id":"s1","source":"n2","target":"b1","parallel":true},
                  {"id":"s2","source":"n2","target":"b2","parallel":true},
                  {"id":"m1","source":"b1","target":"j"},
                  {"id":"m2","source":"b2","target":"j"},
                  {"id":"e5","source":"j","target":"n6"}]}
                """;
        RuntimeException e = assertThrows(RuntimeException.class, () -> validate(json));
        assertTrue(e.getMessage().contains("开启并行开关"), e.getMessage());
    }

    @Test
    void collectsParallelWarnings() {
        //单实线出边：不经 blocks 的独立扫描，警告改普通连线
        String singleSolid = """
                {"nodes":[
                  {"id":"n1","type":"START"},
                  {"id":"n2","type":"USER_FORM","data":{"label":"分支"}},
                  {"id":"b1","type":"USER_FORM"},{"id":"b2","type":"USER_FORM"},
                  {"id":"n6","type":"END"}],
                 "edges":[
                  {"id":"e0","source":"n1","target":"n2"},
                  {"id":"s1","source":"n2","target":"b1","parallel":true},
                  {"id":"d1","source":"n2","target":"b2"},
                  {"id":"e1","source":"b1","target":"n6"},
                  {"id":"e2","source":"b2","target":"n6"}]}
                """;
        List<String> single = FlowPublishValidator.collectWarnings(singleSolid, List.of());
        assertTrue(single.stream().anyMatch(w -> w.contains("仅配置 1 条并行连线")),
                single.toString());

        //变量写冲突：两支路表单字段绑定写出同一 key → 警告
        FlowNodeDto dtoB1 = new FlowNodeDto();
        dtoB1.setNodeid("b1");
        dtoB1.setNodetype("USER_FORM");
        dtoB1.setParas("{\"fieldBinds\":{\"f001\":{\"bind\":\"form.shared\"}}}");
        FlowNodeDto dtoB2 = new FlowNodeDto();
        dtoB2.setNodeid("b2");
        dtoB2.setNodetype("USER_FORM");
        dtoB2.setParas("{\"fieldBinds\":{\"f001\":{\"bind\":\"form.shared\"}}}");
        List<String> conflicts = FlowPublishValidator.collectWarnings(
                validParallelJson(), List.of(dtoB1, dtoB2));
        assertTrue(conflicts.stream().anyMatch(w -> w.contains("写同一上下文变量")),
                conflicts.toString());
    }

    @Test
    void branchTailSolidIntoJoinGivesNoSingleSolidWarning() {
        //标准写法：支路任务节点各以唯一实线出边进入 join——是密封模型必需
        //（末段虚线会被"进入 join 必须实线"拒绝），不得警告"单条并行建议改普通连线"
        List<String> warnings =
                FlowPublishValidator.collectWarnings(validParallelJson(), List.of());

        assertFalse(warnings.stream().anyMatch(w -> w.contains("仅配置 1 条并行连线")),
                warnings.toString());
    }

    //------------------------------------------------------------- 会签节点（v0.11.0）

    /** 会签节点最小图：START → n2(USER_FORM) → END */
    private static String csJson() {
        return """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"USER_FORM","data":{"label":"会签"}},
                  {"id":"n3","type":"END","data":{"label":"结束"}}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n2","target":"n3"}]}
                """;
    }

    private static FlowNodeDto csDto(String paras) {
        FlowNodeDto dto = new FlowNodeDto();
        dto.setNodeid("n2");
        dto.setNodetype("USER_FORM");
        dto.setParas(paras);
        return dto;
    }

    private static void validateCs(String paras) {
        FlowPublishValidator.validate(csJson(), EVALUATOR, List.of(csDto(paras)), null,
                emptyBizRegistry(), emptyDynamicRegistry(), Map.of(), false);
    }

    /** 同意/否决按钮（含归类） */
    private static String approveRejectActions() {
        return "[{\"label\":\"同意\",\"value\":\"1\",\"vote\":\"approve\"},"
                + "{\"label\":\"拒绝\",\"value\":\"2\",\"vote\":\"reject\"}]";
    }

    /**
     * @param extra 模式专用字段（RATIO 的 csRatio / CUSTOM 的表达式）；null=无
     */
    private static String csParas(String mode, String extra) {
        return "{\"countersign\":\"1\",\"csMode\":\"" + mode + "\","
                + "\"assigneeRule\":\"USER\",\"assigneeKeys\":[\"u1\"],"
                + (extra == null ? "" : extra)
                + "\"actions\":" + approveRejectActions() + "}";
    }

    @Test
    void countersignValidModesPass() {
        assertDoesNotThrow(() -> validateCs(csParas("VETO", null)));
        assertDoesNotThrow(() -> validateCs(csParas("ALL", null)));
        assertDoesNotThrow(() -> validateCs(csParas("ANY", null)));
        assertDoesNotThrow(() -> validateCs(csParas("RATIO", "\"csRatio\":\"67\",")));
        assertDoesNotThrow(() -> validateCs(csParas("CUSTOM",
                "\"csPassExpr\":\"cs.approveCount >= 1\",")));
        //空 csMode=默认 VETO，放行
        String defaultMode = csParas("VETO", null).replace("\"csMode\":\"VETO\",", "");
        assertDoesNotThrow(() -> validateCs(defaultMode));
    }

    @Test
    void countersignRejectsInvalidMode() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateCs(csParas("BOGUS", null)));
        assertTrue(e.getMessage().contains("完成条件模式"));
    }

    @Test
    void countersignRejectsRatioBadValue() {
        for (String bad : new String[]{"", "0", "101", "abc"}) {
            String extra = "\"csRatio\":\"" + bad + "\",";
            assertThrows(RuntimeException.class,
                    () -> validateCs(csParas("RATIO", extra)));
        }
    }

    @Test
    void countersignRejectsCustomMissingOrBadPassExpr() {
        //无通过表达式
        assertThrows(RuntimeException.class, () -> validateCs(csParas("CUSTOM", null)));
        //语法错误
        RuntimeException syntax = assertThrows(RuntimeException.class,
                () -> validateCs(csParas("CUSTOM", "\"csPassExpr\":\">>>\",")));
        assertTrue(syntax.getMessage().contains("语法"));
    }

    @Test
    void countersignRejectsCustomVariableRootOutsideWhitelist() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> validateCs(csParas("CUSTOM",
                        "\"csPassExpr\":\"evilVar == 1\",")));
        assertTrue(e.getMessage().contains("不允许的变量"), e.getMessage());
    }

    @Test
    void countersignRejectsReservedAndDuplicateButtonValue() {
        String reserved = csParas("ALL", null).replace("\"value\":\"2\"", "\"value\":\"VOID\"");
        RuntimeException e = assertThrows(RuntimeException.class, () -> validateCs(reserved));
        assertTrue(e.getMessage().contains("保留字"));

        String dup = csParas("ALL", null).replace("\"value\":\"2\"", "\"value\":\"1\"");
        RuntimeException d = assertThrows(RuntimeException.class, () -> validateCs(dup));
        assertTrue(d.getMessage().contains("重复"));
    }

    @Test
    void countersignRejectsNoApproveButton() {
        String noApprove = csParas("ALL", null).replace("\"vote\":\"approve\"", "\"vote\":\"reject\"");
        RuntimeException e = assertThrows(RuntimeException.class, () -> validateCs(noApprove));
        assertTrue(e.getMessage().contains("同意类按钮"));
    }

    @Test
    void countersignRejectsVetoWithoutRejectButton() {
        //VETO 模式但无否决类按钮（ALL 形态同配置放行——纯签署语义）
        String noReject = csParas("VETO", null).replace("\"vote\":\"reject\"", "\"vote\":\"approve\"");
        RuntimeException e = assertThrows(RuntimeException.class, () -> validateCs(noReject));
        assertTrue(e.getMessage().contains("否决类按钮"));
        assertDoesNotThrow(() -> validateCs(noReject.replace("\"csMode\":\"VETO\"", "\"csMode\":\"ALL\"")));
    }

    @Test
    void countersignRejectsUnclassifiedButton() {
        //第三按钮无归类（自定义加按钮漏选）→ 发布拒，提示按钮名
        String actions = approveRejectActions().replace("]",
                ",{\"label\":\"弃权\",\"value\":\"3\"}]");
        String paras = csParas("ALL", null).replace(approveRejectActions(), actions);
        RuntimeException e = assertThrows(RuntimeException.class, () -> validateCs(paras));
        assertTrue(e.getMessage().contains("未归类"));
        assertTrue(e.getMessage().contains("弃权"));
    }

    @Test
    void countersignRejectsUserRuleWithoutAssignees() {
        String noUsers = csParas("VETO", null).replace("\"assigneeKeys\":[\"u1\"]", "\"assigneeKeys\":[]");
        RuntimeException e = assertThrows(RuntimeException.class, () -> validateCs(noUsers));
        assertTrue(e.getMessage().contains("未配置"));
    }
}
