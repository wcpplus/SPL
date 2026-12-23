package org.farm2.perf.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R3d 刀3：发布闸前三道判定的 2×2×2 口径冻结（详设 §6.3/§6.4）。
 */
class PerfPublishGateRulesTest {

    private static final String NOW = "20261130120000";

    @Test
    void isExpired_strictlyAfterDeadline_equalSecondNotExpired() {
        //now > deadline 才到期；同一秒相等未到期（避免截止瞬间既受理新申诉又发布）
        assertFalse(PerfPublishGateRules.isExpired("20261130120000", NOW), "相等时刻未到期");
        assertTrue(PerfPublishGateRules.isExpired("20261130115959", NOW), "晚于截止=到期");
        assertFalse(PerfPublishGateRules.isExpired("20261130120001", NOW), "早于截止=未到期");
    }

    @Test
    void isExpired_blankDeadlineOrNow_neverExpired() {
        assertFalse(PerfPublishGateRules.isExpired(null, NOW));
        assertFalse(PerfPublishGateRules.isExpired("", NOW));
        assertFalse(PerfPublishGateRules.isExpired("20261130120000", null));
        assertFalse(PerfPublishGateRules.isExpired("20261130120000", " "));
    }

    @Test
    void appealGateOpen_onlyZeroCount() {
        assertTrue(PerfPublishGateRules.appealGateOpen(0));
        assertFalse(PerfPublishGateRules.appealGateOpen(1));
        assertFalse(PerfPublishGateRules.appealGateOpen(99));
    }

    @Test
    void timeAndAppealReady_fullTwoByTwoByTwoTruthTable() {
        //唯一放行组合：双期限均到期且无未办结申诉
        assertTrue(PerfPublishGateRules.isTimeAndAppealReady(true, true, 0));

        //其余 7 组合全部不放行（2×2×2=8，逐组钉死防口径漂移）
        assertFalse(PerfPublishGateRules.isTimeAndAppealReady(false, false, 0));
        assertFalse(PerfPublishGateRules.isTimeAndAppealReady(true, false, 0));
        assertFalse(PerfPublishGateRules.isTimeAndAppealReady(false, true, 0));
        assertFalse(PerfPublishGateRules.isTimeAndAppealReady(true, true, 1));
        assertFalse(PerfPublishGateRules.isTimeAndAppealReady(false, false, 2));
        assertFalse(PerfPublishGateRules.isTimeAndAppealReady(true, false, 3));
        assertFalse(PerfPublishGateRules.isTimeAndAppealReady(false, true, 4));
    }
}
