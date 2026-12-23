package org.farm2.flow.service.impl;

import org.farm2.flow.engine.FlowAssigneeResolver;
import org.farm2.flow.engine.FlowAssigneeRule;
import org.farm2.flow.engine.FlowConditionEvaluator;
import org.farm2.flow.dto.FlowAssigneeResolveDto;
import org.farm2.flow.dto.FlowAssigneeTestDto;
import org.farm2.flow.dto.FlowVarTreeDto;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionOutput;
import org.farm2.flow.node.FlowBizActionRegistry;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.domain.LocalUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * FlowNodeServiceImpl.resolveAssignees：执行人测试（复用解析器 + 姓名补全）。
 */
@ExtendWith(MockitoExtension.class)
class FlowNodeServiceImplTest {

    @Mock private FlowNodeDao flowNodeDao;
    @Mock private FlowVersionDao flowVersionDao;
    @Mock private FormDefineServiceInter formDefineServiceImpl;
    @Mock private FormVersionServiceInter formVersionServiceImpl;
    @Mock private FlowAssigneeResolver assigneeResolver;
    @Mock private LocalUserDao localUserDao;
    @Mock private FlowBizActionRegistry bizActionRegistry;
    @Mock private FlowConditionEvaluator conditionEvaluator;
    @InjectMocks private FlowNodeServiceImpl service;

    @Test
    void resolveEnrichesLoginnameWithName() {
        FlowAssigneeTestDto req = new FlowAssigneeTestDto();
        req.setRule("MANAGER");
        req.setStarterKey("u0");
        //服务走 trace 版（结果同源），桩同步切 resolveWithTrace
        when(assigneeResolver.resolveWithTrace(eq(FlowAssigneeRule.MANAGER), any(), any(),
                eq("u0"), any(), any()))
                .thenReturn(new FlowAssigneeResolver.ResolvedAssignees(List.of("u1"), List.of()));
        LocalUser holder = new LocalUser();
        holder.setName("张三");
        when(localUserDao.findByLoginname("u1")).thenReturn(holder);

        FlowAssigneeResolveDto out = service.resolveAssignees(req);

        assertEquals(1, out.getAssignees().size());
        assertEquals("u1", out.getAssignees().get(0).getLoginname());
        assertEquals("张三", out.getAssignees().get(0).getName());
        assertTrue(out.getTrace().isEmpty());
    }

    @Test
    void resolveEmptyResultSkipsNameLookup() {
        FlowAssigneeTestDto req = new FlowAssigneeTestDto();
        req.setRule("DUTY_UPORG");
        when(assigneeResolver.resolveWithTrace(any(), any(), any(), any(), any(), any()))
                .thenReturn(new FlowAssigneeResolver.ResolvedAssignees(List.of(),
                        List.of("未解析出任何候选人")));

        FlowAssigneeResolveDto out = service.resolveAssignees(req);

        assertTrue(out.getAssignees().isEmpty());
        verify(localUserDao, never()).findByLoginname(any());
        assertEquals(1, out.getTrace().size());
    }

    @Test
    void nullRequestThrows() {
        assertThrows(RuntimeException.class, () -> service.resolveAssignees(null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void bizActionOutputsAppearInVarTree() {
        //画布含一个 BIZ_ACTION 节点（actionKey=HR_TRANSFER），其声明输出须进入变量树
        FlowVarTreeDto.Node node = new FlowVarTreeDto.Node();
        node.setNodeid("b1");
        node.setNodetype("BIZ_ACTION");
        node.setTitle("调岗");
        node.setParas("{\"actionKey\":\"HR_TRANSFER\"}");
        FlowVarTreeDto req = new FlowVarTreeDto();
        req.setDefineid("def1");
        req.setNodes(List.of(node));

        FlowBizActionHandler handler = org.mockito.Mockito.mock(FlowBizActionHandler.class);
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(handler);
        when(handler.getOutputs()).thenReturn(List.of(
                new FlowBizActionOutput("HR_TRANSFER.newPositionId", "S", "新任职记录 ID")));

        List<java.util.Map<String, Object>> groups = service.loadAllVars(req);

        //找到该动作节点分组（key=node:b1），其 children 含声明输出
        java.util.Map<String, Object> group = groups.stream()
                .filter(g -> "node:b1".equals(g.get("key"))).findFirst().orElseThrow();
        List<java.util.Map<String, Object>> children =
                (List<java.util.Map<String, Object>>) group.get("children");
        assertEquals(2, children.size());
        //失败原因（节点级 node.b1.error）列在前；成功输出声明在后
        assertEquals("node.b1.error", children.get(0).get("key"));
        assertEquals("失败原因", children.get(0).get("label"));
        assertEquals("S", children.get(0).get("vtype"));
        assertEquals("调岗", children.get(0).get("source"));
        assertEquals("HR_TRANSFER.newPositionId", children.get(1).get("key"));
        assertEquals("S", children.get(1).get("vtype"));
        assertEquals("调岗", children.get(1).get("source"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sysGroupContainsStarterUserAndStartDate() {
        //sys 组常量清单：U 型发起人（业务动作"目标员工"等 U 型参数直绑）+ 8 位发起日期；
        //startTime 标签须注明 14 位，防误绑 yyyyMMdd 场景
        FlowVarTreeDto req = new FlowVarTreeDto();
        req.setNodes(List.of());

        List<java.util.Map<String, Object>> groups = service.loadAllVars(req);
        java.util.Map<String, Object> sysGroup = groups.stream()
                .filter(g -> "sys".equals(g.get("key"))).findFirst().orElseThrow();
        List<java.util.Map<String, Object>> children =
                (List<java.util.Map<String, Object>>) sysGroup.get("children");
        java.util.Map<String, String> vtypeByKey = new java.util.HashMap<>();
        java.util.Map<String, String> labelByKey = new java.util.HashMap<>();
        for (java.util.Map<String, Object> c : children) {
            vtypeByKey.put((String) c.get("key"), (String) c.get("vtype"));
            labelByKey.put((String) c.get("key"), (String) c.get("label"));
        }
        assertEquals("U", vtypeByKey.get("sys.starter"));
        assertEquals("S", vtypeByKey.get("sys.startDate"));
        assertTrue(labelByKey.get("sys.startDate").contains("yyyyMMdd"));
        assertTrue(labelByKey.get("sys.startTime").contains("yyyyMMddHHmmss"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void varSetDeclaredBizVtypeHangsInVarTree() {
        //VAR_SET 新目标按规则声明的 vtype 挂出：U/P/O 声明后下游 U 型参数可绑（发布校验同口径放行）
        FlowVarTreeDto.Node node = new FlowVarTreeDto.Node();
        node.setNodeid("v1");
        node.setNodetype("VAR_SET");
        node.setTitle("赋值");
        node.setParas("""
                {"varRules":[
                  {"targetKey":"emp","mode":"COPY","sourceKey":"form_a.f001","vtype":"U"},
                  {"targetKey":"days","mode":"CONST","value":"3","vtype":"N"}]}
                """);
        FlowVarTreeDto req = new FlowVarTreeDto();
        req.setNodes(List.of(node));

        List<java.util.Map<String, Object>> groups = service.loadAllVars(req);
        List<java.util.Map<String, Object>> children =
                (List<java.util.Map<String, Object>>) groups.stream()
                        .filter(g -> "node:v1".equals(g.get("key")))
                        .findFirst().orElseThrow().get("children");
        java.util.Map<String, String> vtypeByKey = new java.util.HashMap<>();
        for (java.util.Map<String, Object> c : children) {
            vtypeByKey.put((String) c.get("key"), (String) c.get("vtype"));
        }
        assertEquals("U", vtypeByKey.get("emp"));
        assertEquals("N", vtypeByKey.get("days"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aiNodeTextOutputsAppearInVarTree() {
        //AI 节点 TEXT：失败原因 + 声明输出（ai.ai1.*）
        FlowVarTreeDto.Node node = new FlowVarTreeDto.Node();
        node.setNodeid("ai1");
        node.setNodetype("AI_NODE");
        node.setTitle("AI 评审");
        node.setParas("""
                {"outputMode":"TEXT","outputs":[
                  {"name":"advice","vtype":"S","note":"建议"},
                  {"name":"score","vtype":"N","note":"分数"}]}
                """);
        FlowVarTreeDto req = new FlowVarTreeDto();
        req.setNodes(List.of(node));

        List<java.util.Map<String, Object>> groups = service.loadAllVars(req);
        List<java.util.Map<String, Object>> children =
                (List<java.util.Map<String, Object>>) groups.stream()
                        .filter(g -> "node:ai1".equals(g.get("key")))
                        .findFirst().orElseThrow().get("children");

        assertEquals(3, children.size());
        assertEquals("node.ai1.error", children.get(0).get("key"));
        assertEquals("ai.ai1.advice", children.get(1).get("key"));
        assertEquals("S", children.get(1).get("vtype"));
        assertEquals("ai.ai1.score", children.get(2).get("key"));
        assertEquals("N", children.get(2).get("vtype"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void countersignLeavesAppearOnlyForCountersignNodes() {
        //会签节点：result 标签为会签口径 + 3 个票数叶子；普通人工节点：无票数叶子
        FlowVarTreeDto.Node csNode = new FlowVarTreeDto.Node();
        csNode.setNodeid("cs1");
        csNode.setNodetype("USER_FORM");
        csNode.setTitle("部门会签");
        csNode.setParas("""
                {"countersign":"1","actions":[
                  {"label":"同意","value":"1","vote":"approve"},
                  {"label":"拒绝","value":"2","vote":"reject"}]}
                """);
        FlowVarTreeDto.Node plainNode = new FlowVarTreeDto.Node();
        plainNode.setNodeid("u1");
        plainNode.setNodetype("USER_FORM");
        plainNode.setTitle("主管审批");
        plainNode.setParas("""
                {"actions":[
                  {"label":"同意","value":"1"},
                  {"label":"拒绝","value":"2"}]}
                """);
        FlowVarTreeDto req = new FlowVarTreeDto();
        req.setNodes(List.of(csNode, plainNode));

        List<java.util.Map<String, Object>> groups = service.loadAllVars(req);

        List<java.util.Map<String, Object>> csChildren =
                (List<java.util.Map<String, Object>>) groups.stream()
                        .filter(g -> "node:cs1".equals(g.get("key")))
                        .findFirst().orElseThrow().get("children");
        assertEquals(4, csChildren.size());
        assertEquals("node.cs1.result", csChildren.get(0).get("key"));
        assertEquals("会签结果（1通过/2否决）", csChildren.get(0).get("label"));
        assertEquals("node.cs1.csTotal", csChildren.get(1).get("key"));
        assertEquals("N", csChildren.get(1).get("vtype"));
        assertEquals("node.cs1.csApproveCount", csChildren.get(2).get("key"));
        assertEquals("node.cs1.csRejectCount", csChildren.get(3).get("key"));

        List<java.util.Map<String, Object>> plainChildren =
                (List<java.util.Map<String, Object>>) groups.stream()
                        .filter(g -> "node:u1".equals(g.get("key")))
                        .findFirst().orElseThrow().get("children");
        assertEquals(1, plainChildren.size());
        assertEquals("node.u1.result", plainChildren.get(0).get("key"));
        assertEquals("办理结果（同意=1/拒绝=2）", plainChildren.get(0).get("label"));
    }

    // ---------------- 连线条件试编译（公式构造模式校验按钮） ----------------

    @Test
    void conditionCheckBlankSkipsEngineAndPasses() {
        //空串/空白/null=无条件边，直接通过且不调引擎（严格打桩下 verifyNoInteractions 锁死）
        assertNull(service.checkConditionSyntax(""));
        assertNull(service.checkConditionSyntax("   "));
        assertNull(service.checkConditionSyntax(null));
        verifyNoInteractions(conditionEvaluator);
    }

    @Test
    void conditionCheckValidReturnsNull() {
        doNothing().when(conditionEvaluator).validateSyntax("a > 1");
        assertNull(service.checkConditionSyntax("a > 1"));
        verify(conditionEvaluator).validateSyntax("a > 1");
    }

    @Test
    void conditionCheckSyntaxErrorReturnsFallbackMessage() {
        doThrow(new RuntimeException("条件表达式语法错误：「days > 」 缺少操作数")).when(conditionEvaluator)
                .validateSyntax(any());
        assertEquals("条件表达式语法错误：「days > 」 缺少操作数",
                service.checkConditionSyntax("days > "));
    }

    @Test
    void conditionCheckBlankExceptionMessageGetsGenericFallback() {
        doThrow(new RuntimeException("")).when(conditionEvaluator).validateSyntax(any());
        assertTrue(service.checkConditionSyntax("!!").contains("请检查表达式"));
    }

    @Test
    void conditionCheckOverLengthRejectedWithoutEngine() {
        //超长（>2048）直接回消息且不调引擎，防直连灌入 Aviator 无界编译缓存
        String overlong = "a".repeat(2049);
        String msg = service.checkConditionSyntax(overlong);
        assertTrue(msg != null && msg.contains("2048"));
        verifyNoInteractions(conditionEvaluator);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aiNodeJsonTemplateKeysAppearInVarTree() {
        //AI 节点 JSON：模板 key 挂树，类型由样例值推断
        FlowVarTreeDto.Node node = new FlowVarTreeDto.Node();
        node.setNodeid("ai1");
        node.setNodetype("AI_NODE");
        node.setTitle("AI 评审");
        node.setParas("""
                {"outputMode":"JSON",
                 "jsonTemplate":"{\\"riskLevel\\":\\"\\",\\"score\\":0,\\"pass\\":false}"}
                """);
        FlowVarTreeDto req = new FlowVarTreeDto();
        req.setNodes(List.of(node));

        List<java.util.Map<String, Object>> groups = service.loadAllVars(req);
        List<java.util.Map<String, Object>> children =
                (List<java.util.Map<String, Object>>) groups.stream()
                        .filter(g -> "node:ai1".equals(g.get("key")))
                        .findFirst().orElseThrow().get("children");

        //失败原因 + 3 个模板 key
        assertEquals(4, children.size());
        assertEquals("ai.ai1.riskLevel", children.get(1).get("key"));
        assertEquals("S", children.get(1).get("vtype"));
        assertEquals("ai.ai1.score", children.get(2).get("key"));
        assertEquals("N", children.get(2).get("vtype"));
        assertEquals("ai.ai1.pass", children.get(3).get("key"));
        assertEquals("B", children.get(3).get("vtype"));
    }
}
