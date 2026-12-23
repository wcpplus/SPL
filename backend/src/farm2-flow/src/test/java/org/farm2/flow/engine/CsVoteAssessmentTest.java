package org.farm2.flow.engine;

import org.farm2.flow.domain.FlowRuntimeTask;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * CsVoteAssessment 票批计数 + 五模式完成条件评估单测（v0.11.0）。
 *
 * @author SPL
 */
class CsVoteAssessmentTest {

    private final FlowConditionEvaluator evaluator = mock(FlowConditionEvaluator.class);

    private FlowRuntimeTask task(String id, String state,
                                 String assigneekey, String decision) {
        FlowRuntimeTask t = new FlowRuntimeTask();
        t.setId(id);
        t.setState(state);
        t.setAssigneekey(assigneekey);
        t.setDecision(decision);
        return t;
    }

    /** 按钮 value → 归类 */
    private Map<String, String> decisionVote() {
        Map<String, String> m = new HashMap<>();
        m.put("1", "approve");
        m.put("2", "reject");
        return m;
    }

    //------------------------------------------------------------- count

    @Test
    void countMixedBatchExcludesTransfer() {
        //own=t1(同意)；t2 pending；t3 TRANSFER 排除；t4 否决
        List<FlowRuntimeTask> tasks = List.of(
                task("t1", "1", "u1", null),
                task("t2", "1", "u2", null),
                task("t3", "2", "u3", "TRANSFER"),
                task("t4", "2", "u4", "2"));

        CsVoteAssessment.Counts c = CsVoteAssessment.count(
                tasks, "t1", "1", decisionVote());

        assertEquals(1, c.approve);
        assertEquals(1, c.reject);
        assertEquals(1, c.pending);
        assertEquals(3, c.total());
    }

    @Test
    void countUnclassifiedDecisionThrows() {
        //STATE=2 但 DECISION=99 未被任何按钮归类 → 口径破损抛错
        List<FlowRuntimeTask> tasks = List.of(
                task("t1", "1", "u1", null),
                task("t2", "2", "u2", "99"));
        assertThrows(RuntimeException.class,
                () -> CsVoteAssessment.count(tasks, "t1", "1", decisionVote()));
    }

    //------------------------------------------------------------- assess 五模式

    private CsVoteAssessment.Counts counts(long approve, long reject, long pending) {
        CsVoteAssessment.Counts c = new CsVoteAssessment.Counts();
        c.approve = approve;
        c.reject = reject;
        c.pending = pending;
        return c;
    }

    private CsVoteAssessment.Outcome assess(String mode, long ratio,
                                           CsVoteAssessment.Counts c) {
        return CsVoteAssessment.assess(mode, ratio, c, null, null, evaluator).outcome();
    }

    @Test
    void vetoModeShortCircuitsOnReject() {
        assertEquals(CsVoteAssessment.Outcome.REJECT, assess("VETO", 0, counts(1, 1, 1)));
        assertEquals(CsVoteAssessment.Outcome.PASS, assess("VETO", 0, counts(3, 0, 0)));
        assertEquals(CsVoteAssessment.Outcome.CONTINUE, assess("VETO", 0, counts(1, 0, 1)));
    }

    @Test
    void allModeWaitsForEveryVote() {
        //ALL：有拒绝但 pending>0 → 继续（不短路，收齐意见）
        assertEquals(CsVoteAssessment.Outcome.CONTINUE, assess("ALL", 0, counts(1, 1, 1)));
        assertEquals(CsVoteAssessment.Outcome.REJECT, assess("ALL", 0, counts(1, 1, 0)));
        assertEquals(CsVoteAssessment.Outcome.PASS, assess("ALL", 0, counts(2, 0, 0)));
    }

    @Test
    void anyModePassesOnFirstApprove() {
        assertEquals(CsVoteAssessment.Outcome.PASS, assess("ANY", 0, counts(1, 1, 1)));
        assertEquals(CsVoteAssessment.Outcome.REJECT, assess("ANY", 0, counts(0, 2, 0)));
        assertEquals(CsVoteAssessment.Outcome.CONTINUE, assess("ANY", 0, counts(0, 1, 1)));
    }

    @Test
    void ratioModeUsesCeilThreshold() {
        //3 人配 66 → needed=ceil(198/100)=2；配 67 → needed=3
        //approve=2 pending=1, ratio=66：2>=2 PASS
        assertEquals(CsVoteAssessment.Outcome.PASS, assess("RATIO", 66, counts(2, 0, 1)));
        //approve=1 pending=1：approve+pending=2>=2 CONTINUE
        assertEquals(CsVoteAssessment.Outcome.CONTINUE, assess("RATIO", 66, counts(1, 0, 1)));
        //approve=1 reject=2：1<2 REJECT
        assertEquals(CsVoteAssessment.Outcome.REJECT, assess("RATIO", 66, counts(1, 2, 0)));
        //配 67 needed=3：approve=2 pending=1 CONTINUE；approve=2 reject=1 REJECT；3 同意 PASS
        assertEquals(CsVoteAssessment.Outcome.CONTINUE, assess("RATIO", 67, counts(2, 0, 1)));
        assertEquals(CsVoteAssessment.Outcome.REJECT, assess("RATIO", 67, counts(2, 1, 0)));
        assertEquals(CsVoteAssessment.Outcome.PASS, assess("RATIO", 67, counts(3, 0, 0)));
    }

    @Test
    void customModePassRejectAndDefaultReject() {
        CsVoteAssessment.Counts c = counts(1, 0, 1);
        when(evaluator.evaluateOutcome(eq("passExpr"), any()))
                .thenReturn(new FlowConditionEvaluator.EvalOutcome(true, null));
        assertEquals(CsVoteAssessment.Outcome.PASS,
                CsVoteAssessment.assess("CUSTOM", 0, c, "passExpr", "rejectExpr", evaluator).outcome());

        when(evaluator.evaluateOutcome(eq("passExpr"), any()))
                .thenReturn(new FlowConditionEvaluator.EvalOutcome(false, null));
        when(evaluator.evaluateOutcome(eq("rejectExpr"), any()))
                .thenReturn(new FlowConditionEvaluator.EvalOutcome(true, null));
        assertEquals(CsVoteAssessment.Outcome.REJECT,
                CsVoteAssessment.assess("CUSTOM", 0, c, "passExpr", "rejectExpr", evaluator).outcome());

        //两式皆 false 且 pending=0 → 默认否决 + 收口原因（含两式与总数）
        when(evaluator.evaluateOutcome(any(), any()))
                .thenReturn(new FlowConditionEvaluator.EvalOutcome(false, null));
        CsVoteAssessment.Result r = CsVoteAssessment.assess("CUSTOM", 0,
                counts(1, 1, 0), "passExpr", "rejectExpr", evaluator);
        assertEquals(CsVoteAssessment.Outcome.REJECT, r.outcome());
        assertNotNull(r.closeReason());
        assertTrue(r.closeReason().contains("均未命中"));
        assertTrue(r.closeReason().contains("passExpr"));
        assertTrue(r.closeReason().contains("rejectExpr"));
        assertTrue(r.closeReason().contains("全员 2 人已办结"));

        //否决式命中的 REJECT（上面第二段）不带收口原因
        //未配置否决式 → 原因注明
        CsVoteAssessment.Result noRejectExpr = CsVoteAssessment.assess("CUSTOM", 0,
                counts(1, 0, 0), "passExpr", null, evaluator);
        assertEquals(CsVoteAssessment.Outcome.REJECT, noRejectExpr.outcome());
        assertTrue(noRejectExpr.closeReason().contains("未配置否决式"));
    }

    @Test
    void customExprErrorSurfacesAndDoesNotHang() {
        //通过表达式异常：pending=0 → 默认否决 + exprError；pending=1 → CONTINUE + exprError
        when(evaluator.evaluateOutcome(eq("passExpr"), any()))
                .thenReturn(new FlowConditionEvaluator.EvalOutcome(false, "bad expr"));
        CsVoteAssessment.Result closed = CsVoteAssessment.assess("CUSTOM", 0,
                counts(0, 0, 0), "passExpr", null, evaluator);
        assertEquals(CsVoteAssessment.Outcome.REJECT, closed.outcome());
        assertTrue(closed.exprError().contains("bad expr"));

        CsVoteAssessment.Result waiting = CsVoteAssessment.assess("CUSTOM", 0,
                counts(0, 0, 1), "passExpr", null, evaluator);
        assertEquals(CsVoteAssessment.Outcome.CONTINUE, waiting.outcome());
        assertTrue(waiting.exprError().contains("bad expr"));
    }
}
