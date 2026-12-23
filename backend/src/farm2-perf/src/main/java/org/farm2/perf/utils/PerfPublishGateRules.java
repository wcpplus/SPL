package org.farm2.perf.utils;

/**
 * 发布闸判定纯函数（R3d 刀3，详设 §6.3/§6.4）。
 *
 * <p>冻结"双期限 × 未办结申诉"的 2×2×2 口径，无 now()、无 IO，便于全组合单测。
 * 本类只覆盖发布闸前三道（①公示展示到期、②申诉受理到期、③已提申诉全部办结）；
 * 第④道结果完整性闸与发布动作本身留 R4，{@link #isTimeAndAppealReady} 不代表最终可发布。
 *
 * @author farm2-perf
 */
public final class PerfPublishGateRules {

    private PerfPublishGateRules() {
    }

    /**
     * 期限到期判定：详设 §6.3 要求 {@code now > deadline} 才满足发布条件，
     * 同一秒 {@code now == deadline} 仍算未到期（避免截止瞬间既受理新申诉又发布）。
     * 期限为 null/空白（周期未进入公示或无冻结期限）一律视为未到期。
     */
    public static boolean isExpired(String deadline14, String now14) {
        if (deadline14 == null || deadline14.isBlank() || now14 == null || now14.isBlank()) {
            return false;
        }
        return now14.compareTo(deadline14) > 0;
    }

    /** 申诉闸放行：未办结工单（ASTATE 1/2/3）数量为 0；状态集合由查询层 OPEN_ASTATES 单点保证。 */
    public static boolean appealGateOpen(int openAppealCount) {
        return openAppealCount == 0;
    }

    /**
     * 前三道闸综合（2×2×2 真值表唯一放行组合：双期限均到期且无未办结申诉）。
     * 不含结果完整性闸，R4 发布服务在此基础上再校第④道并锁内重查。
     */
    public static boolean isTimeAndAppealReady(boolean publishExpired, boolean appealExpired,
                                               int openAppealCount) {
        return publishExpired && appealExpired && appealGateOpen(openAppealCount);
    }
}
