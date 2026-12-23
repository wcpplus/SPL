package org.farm2.flow.engine;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowMiBatchDao;
import org.farm2.flow.dao.FlowTaskDao;
import org.farm2.flow.dao.FlowVariableDao;
import org.farm2.flow.domain.FlowMiBatch;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeAction;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.flow.service.FlowSegmentServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowCountersignRuntime 真实收口路径（非 Service 侧 mock 那层）：
 * beginVote 拦截 + assessAndClose 五动作。<b>M2b 曾因 runtime 被 mock 放过
 * "非 RATIO 模式急切解析比例"缺陷，由真实联调冒烟抓出——本组用例防回归。</b>
 */
class FlowCountersignRuntimeTest {

    private FlowMiBatchDao miBatchDao;
    private FlowTaskDao taskDao;
    private FlowVariableDao variableDao;
    private FlowSegmentServiceInter segmentService;
    private org.farm2.flow.dao.FlowTaskWarnDao taskWarnDao;
    private FlowCountersignRuntime runtime;

    @BeforeEach
    void setUp() {
        miBatchDao = mock(FlowMiBatchDao.class);
        taskDao = mock(FlowTaskDao.class);
        variableDao = mock(FlowVariableDao.class);
        segmentService = mock(FlowSegmentServiceInter.class);
        taskWarnDao = mock(org.farm2.flow.dao.FlowTaskWarnDao.class);
        //真实条件求值器（同一 Aviator 沙箱，无状态可 new）
        runtime = new FlowCountersignRuntime(miBatchDao, taskDao, variableDao,
                new FlowConditionEvaluator(new FlowExpressionEngine()), segmentService, taskWarnDao);
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("u1");
        user.setName("张三");
        FarmUserContextLoader.put(user);
    }

    private FlowMiBatch batch(String mikey, String state) {
        FlowMiBatch b = new FlowMiBatch();
        b.setInstanceid("ins1");
        b.setNodeid("cs");
        b.setMikey(mikey);
        b.setState(state);
        return b;
    }

    private FlowRuntimeTask task(String id, String assignee, String state, String decision) {
        FlowRuntimeTask t = new FlowRuntimeTask();
        t.setId(id);
        t.setAssigneekey(assignee);
        t.setState(state);
        t.setDecision(decision);
        t.setBranchedge("NONE");
        return t;
    }

    private FlowGraphNode csNode(String mode, String ratio) {
        NodeParas p = new NodeParas();
        p.setCountersign("1");
        p.setCsMode(mode);
        if (ratio != null) {
            p.setCsRatio(ratio);
        }
        NodeAction ok = new NodeAction();
        ok.setLabel("同意");
        ok.setValue("1");
        ok.setVote("approve");
        NodeAction no = new NodeAction();
        no.setLabel("拒绝");
        no.setValue("2");
        no.setVote("reject");
        p.setActions(List.of(ok, no));
        FlowGraphNode n = new FlowGraphNode();
        n.setId("cs");
        n.setType("USER_FORM");
        n.setParas(p);
        return n;
    }

    private FlowRuntimeInstance instance() {
        FlowRuntimeInstance i = new FlowRuntimeInstance();
        i.setId("ins1");
        i.setState("1");
        return i;
    }

    @Test
    void vetoAllApproveClosesWithAggregatesAndSingleEnqueue() {
        //回归（冒烟缺陷）：VETO 模式 csRatio 为空，不得因急切解析比例而抛错
        when(miBatchDao.lockByMikey("mk")).thenReturn(batch("mk", "0"));
        when(taskDao.lockByMikey("ins1", "mk")).thenReturn(List.of(
                task("t1", "u1", "2", "1"),
                task("t2", "u2", "2", "1"),
                task("t3", "u3", "2", "1")));
        when(miBatchDao.closeByMikey("mk")).thenReturn(1);

        var view = runtime.beginVote("ins1", "mk");
        var result = runtime.assessAndClose(instance(), csNode("VETO", null),
                view, task("t3", "u3", "2", "1"), "1");

        assertEquals(CsVoteAssessment.Outcome.PASS, result.outcome());
        //聚合变量：总决策 + total/approveCount/rejectCount/votesJson
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<FlowRuntimeVariable>> vc =
                ArgumentCaptor.forClass((Class) List.class);
        verify(variableDao).upsert(eq("ins1"), vc.capture());
        List<FlowRuntimeVariable> agg = vc.getValue();
        assertTrue(agg.stream().anyMatch(v ->
                "node.cs.result".equals(v.getVkey()) && "1".equals(v.getVvalue())));
        assertTrue(agg.stream().anyMatch(v ->
                "countersign.cs.mk.total".equals(v.getVkey()) && "3".equals(v.getVvalue())));
        assertTrue(agg.stream().anyMatch(v ->
                v.getVkey().endsWith("votesJson") && v.getVvalue().contains("u2")));
        verify(taskDao).voidByMikey("ins1", "mk",
                org.farm2.flow.dao.FlowTaskMapper.VOID_REASON_SHORT_CIRCUIT);
        //v0.18.0 SLA：被作废剩余票的待发预警联动作废（审查修复 M2）
        verify(taskWarnDao).cancelPendingByInstanceNode("ins1", "cs");
        verify(segmentService, times(1)).enqueue(eq("ins1"), eq("COMPLETE"),
                eq("cs"), any(), any(), any(), eq("NONE"));
    }

    @Test
    void vetoPendingContinuesWithoutClose() {
        when(miBatchDao.lockByMikey("mk")).thenReturn(batch("mk", "0"));
        when(taskDao.lockByMikey("ins1", "mk")).thenReturn(List.of(
                task("t1", "u1", "2", "1"),
                task("t2", "u2", "1", null)));

        var view = runtime.beginVote("ins1", "mk");
        var result = runtime.assessAndClose(instance(), csNode("VETO", null),
                view, task("t1", "u1", "2", "1"), "1");

        assertEquals(CsVoteAssessment.Outcome.CONTINUE, result.outcome());
        assertNull(result.exprError());
        verify(variableDao, never()).upsert(any(), anyList());
        verify(taskDao, never()).voidByMikey(any(), any(), any());
        verify(segmentService, never()).enqueue(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void vetoRejectShortCircuits() {
        when(miBatchDao.lockByMikey("mk")).thenReturn(batch("mk", "0"));
        when(taskDao.lockByMikey("ins1", "mk")).thenReturn(List.of(
                task("t1", "u1", "2", "1"),
                task("t2", "u2", "2", "2"),//已拒绝
                task("t3", "u3", "1", null)));
        when(miBatchDao.closeByMikey("mk")).thenReturn(1);

        var view = runtime.beginVote("ins1", "mk");
        var result = runtime.assessAndClose(instance(), csNode("VETO", null),
                view, task("t2", "u2", "2", "2"), "2");

        assertEquals(CsVoteAssessment.Outcome.REJECT, result.outcome());
        verify(taskDao).voidByMikey("ins1", "mk",
                org.farm2.flow.dao.FlowTaskMapper.VOID_REASON_SHORT_CIRCUIT);
    }

    @Test
    void customPassExprUsesCsFrameAndSurfacesError() {
        when(miBatchDao.lockByMikey("mk")).thenReturn(batch("mk", "0"));
        //2同意1待办：cs.approveCount==2 → 通过
        when(taskDao.lockByMikey("ins1", "mk")).thenReturn(List.of(
                task("t1", "u1", "2", "1"),
                task("t2", "u2", "2", "1"),
                task("t3", "u3", "1", null)));
        when(miBatchDao.closeByMikey("mk")).thenReturn(1);
        FlowGraphNode node = csNode("CUSTOM", null);
        node.getParas().setCsPassExpr("cs.approveCount >= 2");

        var view = runtime.beginVote("ins1", "mk");
        var result = runtime.assessAndClose(instance(), node,
                view, task("t2", "u2", "2", "1"), "1");

        assertEquals(CsVoteAssessment.Outcome.PASS, result.outcome());
        assertNull(result.exprError());

        //坏表达式：异常不收口 + exprError 透传
        when(taskDao.lockByMikey("ins1", "mk")).thenReturn(List.of(
                task("t1", "u1", "2", "1"),
                task("t3", "u3", "1", null)));
        FlowGraphNode bad = csNode("CUSTOM", null);
        bad.getParas().setCsPassExpr("cs.approveCount >>>");
        var view2 = runtime.beginVote("ins1", "mk");
        var result2 = runtime.assessAndClose(instance(), bad,
                view2, task("t1", "u1", "2", "1"), "1");
        assertEquals(CsVoteAssessment.Outcome.CONTINUE, result2.outcome());
        assertTrue(result2.exprError() != null);
    }

    @Test
    void beginVoteRejectsClosedAndMissingBatch() {
        when(miBatchDao.lockByMikey("closed")).thenReturn(batch("closed", "1"));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> runtime.beginVote("ins1", "closed"));
        assertTrue(e.getMessage().contains("已收口"));

        when(miBatchDao.lockByMikey("gone")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> runtime.beginVote("ins1", "gone"));
    }

    @Test
    void openBatchInsertsOpenRowAndReturnsMikey() {
        String mikey = runtime.openBatch(instance(), "cs");
        assertEquals(32, mikey.length());
        ArgumentCaptor<FlowMiBatch> bc = ArgumentCaptor.forClass(FlowMiBatch.class);
        verify(miBatchDao).insert(bc.capture());
        assertEquals("0", bc.getValue().getState());
        assertEquals(mikey, bc.getValue().getMikey());
    }

    @Test
    void ratioModeUsesCeilThreshold() {
        //3 票 66%：needed=ceil(198/100)=2；2 同意即通过
        when(miBatchDao.lockByMikey("mk")).thenReturn(batch("mk", "0"));
        when(taskDao.lockByMikey("ins1", "mk")).thenReturn(List.of(
                task("t1", "u1", "2", "1"),
                task("t2", "u2", "2", "1"),
                task("t3", "u3", "1", null)));
        when(miBatchDao.closeByMikey("mk")).thenReturn(1);

        var view = runtime.beginVote("ins1", "mk");
        var result = runtime.assessAndClose(instance(), csNode("RATIO", "66"),
                view, task("t2", "u2", "2", "1"), "1");
        assertEquals(CsVoteAssessment.Outcome.PASS, result.outcome());
    }
}
