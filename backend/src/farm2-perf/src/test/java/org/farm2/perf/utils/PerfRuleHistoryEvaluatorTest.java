package org.farm2.perf.utils;

import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 结果规则历史求值纯函数黄金用例（P5-R4b，详设 §13.1 结果规则全行）。
 * 参与口径（SSTATE=8/特殊 9/resigned）由 Mapper SQL 与 Service 预算进 Slot.participated，
 * 本类只钉三种触发类型在给定时序上的判定与 MATCHJSON 证据形状。
 */
class PerfRuleHistoryEvaluatorTest {

    private static PerfRuleHistoryEvaluator.Slot slot(String cycleId, boolean participated,
                                                       String grade, String exemptType) {
        return new PerfRuleHistoryEvaluator.Slot(
                cycleId, "周期-" + cycleId, "20260131", "20260201120000",
                participated, grade, exemptType);
    }

    private static PerfRuleHistoryEvaluator.Slot gap(String cycleId) {
        return slot(cycleId, false, null, null);
    }

    private static ConfSnapshot.ResultRule rule(String grade, String triggerType, Integer trigNum) {
        ConfSnapshot.ResultRule r = new ConfSnapshot.ResultRule();
        r.setId("rule-1");
        r.setGrade(grade);
        r.setTriggerType(triggerType);
        r.setTrigNum(trigNum);
        r.setActionType("PERF_RESULT.HONOR");
        return r;
    }

    /*--------------------------------- 当次 type=1 ---------------------------------*/

    @Test
    void current_matchesWhenCurrentGradeEqualsRule() {
        List<PerfRuleHistoryEvaluator.Slot> seq = List.of(slot("c1", true, "A", "0"),
                slot("c2", true, "A", "0"));
        PerfRuleHistoryEvaluator.EvalResult r =
                PerfRuleHistoryEvaluator.evaluate(rule("A", "1", null), seq);
        assertTrue(r.matched());
        assertNotNull(r.matchJson());
        assertTrue(r.matchJson().contains("CURRENT"));
    }

    @Test
    void current_missesWhenGradeDiffersOrNotParticipated() {
        assertFalse(PerfRuleHistoryEvaluator.evaluate(rule("A", "1", null),
                List.of(slot("c1", true, "B", "0"))).matched());
        //当前周期未参评（空档），即使历史全是 A 也不命中当次
        assertFalse(PerfRuleHistoryEvaluator.evaluate(rule("A", "1", null),
                List.of(slot("c1", true, "A", "0"), gap("c2"))).matched());
    }

    @Test
    void current_exemptRuleHitsOnSpecialExemptType() {
        //规则等次=EXEMPT：看特殊处理身份而非 GRADE
        assertTrue(PerfRuleHistoryEvaluator.evaluate(rule(PerfRruleUtils.EXEMPT, "1", null),
                List.of(slot("c1", true, null, "2"))).matched());
        assertFalse(PerfRuleHistoryEvaluator.evaluate(rule(PerfRruleUtils.EXEMPT, "1", null),
                List.of(slot("c1", true, "A", "0"))).matched());
    }

    /*--------------------------------- 连续 N 次 type=2 ---------------------------------*/

    @Test
    void continuous_matchesWhenLastNAllHit() {
        List<PerfRuleHistoryEvaluator.Slot> seq = List.of(
                slot("c1", true, "B", "0"), slot("c2", true, "A", "0"), slot("c3", true, "A", "0"));
        PerfRuleHistoryEvaluator.EvalResult r =
                PerfRuleHistoryEvaluator.evaluate(rule("A", "2", 2), seq);
        assertTrue(r.matched());
        assertTrue(r.matchJson().contains("CONTINUOUS"));
        assertTrue(r.matchJson().contains("c3"));
    }

    @Test
    void continuous_brokenByGapInMiddle_restartsFromCurrent() {
        //A/空档/A：末尾连续仅 1，连续 2 次不命中（断连续）
        List<PerfRuleHistoryEvaluator.Slot> seq = List.of(
                slot("c1", true, "A", "0"), gap("c2"), slot("c3", true, "A", "0"));
        assertFalse(PerfRuleHistoryEvaluator.evaluate(rule("A", "2", 2), seq).matched());
        //同样序列 N=1 只要求本次命中
        assertTrue(PerfRuleHistoryEvaluator.evaluate(rule("A", "2", 1), seq).matched());
    }

    @Test
    void continuous_brokenByDifferentGradeEvenWhenParticipated() {
        //中间周期参评但等次不符，同样断连续
        List<PerfRuleHistoryEvaluator.Slot> seq = List.of(
                slot("c1", true, "A", "0"), slot("c2", true, "B", "0"), slot("c3", true, "A", "0"));
        assertFalse(PerfRuleHistoryEvaluator.evaluate(rule("A", "2", 2), seq).matched());
    }

    @Test
    void continuous_gapCycleIdsRecordedInEvidence() {
        List<PerfRuleHistoryEvaluator.Slot> seq = List.of(
                gap("c0"), slot("c1", true, "A", "0"), slot("c2", true, "A", "0"));
        PerfRuleHistoryEvaluator.EvalResult r =
                PerfRuleHistoryEvaluator.evaluate(rule("A", "2", 2), seq);
        assertTrue(r.matched());
        assertTrue(r.matchJson().contains("gapCycleIds"));
        assertTrue(r.matchJson().contains("c0"));
    }

    /*--------------------------------- 累计 N 次 type=3 ---------------------------------*/

    @Test
    void cumulative_matchesWhenTotalHitsReachN() {
        List<PerfRuleHistoryEvaluator.Slot> seq = List.of(
                slot("c1", true, "A", "0"), slot("c2", true, "B", "0"), slot("c3", true, "A", "0"));
        PerfRuleHistoryEvaluator.EvalResult r =
                PerfRuleHistoryEvaluator.evaluate(rule("A", "3", 2), seq);
        assertTrue(r.matched());
        assertTrue(r.matchJson().contains("CUMULATIVE"));
        assertTrue(r.matchJson().contains("\"hitCount\":2"));
        assertTrue(r.matchJson().contains("sequenceHash"));
    }

    @Test
    void cumulative_gapNeitherCountsNorResetsNorBreaks() {
        //A/空档/A：累计 2 次仍凑够，空档不计数不清零不打断
        List<PerfRuleHistoryEvaluator.Slot> seq = List.of(
                slot("c1", true, "A", "0"), gap("c2"), slot("c3", true, "A", "0"));
        PerfRuleHistoryEvaluator.EvalResult r =
                PerfRuleHistoryEvaluator.evaluate(rule("A", "3", 2), seq);
        assertTrue(r.matched());
        assertTrue(r.matchJson().contains("\"participatedCount\":2"));
    }

    @Test
    void cumulative_missesWhenHitsBelowN() {
        List<PerfRuleHistoryEvaluator.Slot> seq = List.of(
                slot("c1", true, "A", "0"), gap("c2"), slot("c3", true, "B", "0"));
        assertFalse(PerfRuleHistoryEvaluator.evaluate(rule("A", "3", 2), seq).matched());
    }

    @Test
    void cumulative_countsAcrossYearsWithoutGrouping() {
        //不按自然年分组：跨年序列照常累计（Slot 时序由调用方保证，求值器不切年）
        List<PerfRuleHistoryEvaluator.Slot> seq = new ArrayList<>();
        for (int y = 2024; y <= 2026; y++) {
            seq.add(slot("c" + y, true, "A", "0"));
        }
        assertTrue(PerfRuleHistoryEvaluator.evaluate(rule("A", "3", 3), seq).matched());
    }

    /*--------------------------------- 防御与边界 ---------------------------------*/

    @Test
    void nullRuleOrEmptySequence_returnsMissWithoutError() {
        assertFalse(PerfRuleHistoryEvaluator.evaluate(null, List.of(slot("c1", true, "A", "0"))).matched());
        assertFalse(PerfRuleHistoryEvaluator.evaluate(rule("A", "1", null), List.of()).matched());
        assertFalse(PerfRuleHistoryEvaluator.evaluate(rule("A", "1", null), null).matched());
    }

    @Test
    void unknownTriggerType_returnsMiss() {
        assertFalse(PerfRuleHistoryEvaluator.evaluate(rule("A", "9", 1),
                List.of(slot("c1", true, "A", "0"))).matched());
    }

    @Test
    void missReturnsNullMatchJson() {
        PerfRuleHistoryEvaluator.EvalResult r = PerfRuleHistoryEvaluator.evaluate(
                rule("A", "3", 5), List.of(slot("c1", true, "A", "0")));
        assertFalse(r.matched());
        assertNull(r.matchJson());
    }

    @Test
    void continuousNullTrigNumDefensiveAsOne() {
        //配置期已保证连续/累计 trigNum≥1；求值器对缺失值防御归一为 1
        assertTrue(PerfRuleHistoryEvaluator.evaluate(rule("A", "2", null),
                List.of(slot("c1", true, "A", "0"))).matched());
    }

    @Test
    void gradeHitRequiresParticipatedEvenWhenGradePresent() {
        //空档槽位即便带了 grade 字段也不算命中（participated=false 是硬条件）
        PerfRuleHistoryEvaluator.Slot fakeGap =
                new PerfRuleHistoryEvaluator.Slot("c1", "n", "20260131", "20260201120000",
                        false, "A", "0");
        assertEquals(0, countHits(rule("A", "3", 1), List.of(fakeGap)));
    }

    private int countHits(ConfSnapshot.ResultRule rule, List<PerfRuleHistoryEvaluator.Slot> seq) {
        //累计 N=1 命中与否等价于序列中是否存在任一命中槽，借此间接验证 participated 硬条件
        return PerfRuleHistoryEvaluator.evaluate(rule, seq).matched() ? 1 : 0;
    }
}
