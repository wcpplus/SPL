package org.farm2.flow.engine;

import org.farm2.flow.domain.FlowRuntimeTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 会签票批计数 + 完成条件评估（v0.11.0，纯逻辑无 Spring 依赖，便于单测）。
 *
 * <p>计数口径：本批锁集（FOR UPDATE 当前读）——STATE=1 pending；STATE=2 且
 * DECISION=TRANSFER 的转交原票不计任何桶；其余 STATE=2 按按钮归类
 * （decisionVote：按钮 value → approve/reject）计入；未归类票为口径破损，抛错。
 * {@code total = approve + reject + pending}（转交不改变分母）。
 *
 * @author SPL
 */
public final class CsVoteAssessment {

    public enum Outcome { PASS, REJECT, CONTINUE }

    /**
     * 评估结果。
     *
     * @param outcome     PASS/REJECT/CONTINUE
     * @param exprError   CUSTOM 表达式异常信息（供返回前端非阻断提示）
     * @param closeReason CUSTOM 默认否决的收口原因（写流转记录备注；其余路径 null）
     */
    public record Result(Outcome outcome, String exprError, String closeReason) {
        /** 无收口原因路径（全部内置模式 + CUSTOM 非默认否决） */
        public Result(Outcome outcome, String exprError) {
            this(outcome, exprError, null);
        }
    }

    /** 票批计数（long：RATIO 交叉相乘防 int 溢出） */
    public static final class Counts {
        public long approve;
        public long reject;
        public long pending;

        public long total() {
            return approve + reject + pending;
        }
    }

    private CsVoteAssessment() {
    }

    /**
     * 从本批锁集计数。
     *
     * @param ownTaskId   本次刚提交任务（锁集读取时本人行仍是旧态，按新态算）
     * @param ownDecision 本次按钮 value
     * @param decisionVote 按钮 value → approve/reject 归类映射
     */
    public static Counts count(List<FlowRuntimeTask> locked, String ownTaskId,
                               String ownDecision, Map<String, String> decisionVote) {
        Counts c = new Counts();
        for (FlowRuntimeTask t : locked) {
            boolean isOwn = t.getId().equals(ownTaskId);
            String state = isOwn ? "2" : t.getState();
            String decision = isOwn ? ownDecision : t.getDecision();
            if ("1".equals(state)) {
                c.pending++;
                continue;
            }
            if (!"2".equals(state)) {
                continue;//STATE=9 已作废，不计
            }
            if ("TRANSFER".equals(decision)) {
                continue;//转交原票：不属任何桶，分母不变
            }
            String vote = decisionVote.get(decision);
            if ("approve".equals(vote)) {
                c.approve++;
            } else if ("reject".equals(vote)) {
                c.reject++;
            } else {
                //防御：STATE=2 但决策未被任何按钮归类——口径破损，绝不容静默
                throw new RuntimeException("会签票批存在未归类决策：" + decision);
            }
        }
        return c;
    }

    /** 完成条件模式常量（与 NodeParas/前端口径一致） */
    public static final String VETO = "VETO";
    public static final String ALL = "ALL";
    public static final String ANY = "ANY";
    public static final String RATIO = "RATIO";
    public static final String CUSTOM = "CUSTOM";

    /**
     * 完成条件评估。
     *
     * @param mode      完成条件模式（VETO/ALL/ANY/RATIO/CUSTOM）
     * @param ratioPct  RATIO 通过比例（1~100）
     * @param c         票批计数
     * @param passExpr  CUSTOM 通过表达式（可空）
     * @param rejectExpr CUSTOM 否决表达式（可空）
     * @param evaluator Aviator 条件求值器
     */
    public static Result assess(String mode, long ratioPct, Counts c,
                                String passExpr, String rejectExpr,
                                FlowConditionEvaluator evaluator) {
        long total = c.total();
        switch (mode) {
            case VETO -> {
                if (c.reject >= 1) {
                    return new Result(Outcome.REJECT, null);
                }
                if (c.pending == 0) {
                    return new Result(Outcome.PASS, null);
                }
                return new Result(Outcome.CONTINUE, null);
            }
            case ALL -> {
                if (c.pending == 0) {
                    return new Result(c.reject > 0 ? Outcome.REJECT : Outcome.PASS, null);
                }
                return new Result(Outcome.CONTINUE, null);
            }
            case ANY -> {
                if (c.approve >= 1) {
                    return new Result(Outcome.PASS, null);
                }
                if (c.pending == 0) {
                    return new Result(Outcome.REJECT, null);
                }
                return new Result(Outcome.CONTINUE, null);
            }
            case RATIO -> {
                //ceil 阈值：所需同意数 = ceil(total × ratio / 100)
                long needed = (total * ratioPct + 99) / 100;
                if (c.approve >= needed) {
                    return new Result(Outcome.PASS, null);
                }
                //剩余可能同意票（含当前待办）已不足阈值 → 否决
                if (c.approve + c.pending < needed) {
                    return new Result(Outcome.REJECT, null);
                }
                return new Result(Outcome.CONTINUE, null);
            }
            case CUSTOM -> {
                Map<String, Object> frame = csFrame(c);
                BoolResult passR = evalBoolean(passExpr, frame, evaluator);
                if (passR.value()) {
                    return new Result(Outcome.PASS, null);
                }
                BoolResult rejectR = null;
                if (rejectExpr != null && !rejectExpr.isBlank()) {
                    rejectR = evalBoolean(rejectExpr, frame, evaluator);
                    if (rejectR.value()) {
                        return new Result(Outcome.REJECT, null);
                    }
                }
                String error = passR.error();
                if (error == null && rejectR != null) {
                    error = rejectR.error();
                }
                //两式皆未触发且全员办完 → 默认否决（防永久挂起）；原因落流转记录，避免"无声否决"
                if (c.pending == 0) {
                    return new Result(Outcome.REJECT, error, defaultRejectReason(passExpr, rejectExpr, total));
                }
                return new Result(Outcome.CONTINUE, error);
            }
            default -> throw new RuntimeException("非法完成条件模式：" + mode);
        }
    }

    /** 默认否决原因（CUSTOM：两式均未命中且全员办结时写流转记录备注） */
    private static String defaultRejectReason(String passExpr, String rejectExpr, long total) {
        String pass = passExpr == null || passExpr.isBlank() ? "" : passExpr.trim();
        String reject = rejectExpr == null || rejectExpr.isBlank() ? "" : rejectExpr.trim();
        String middle = reject.isEmpty()
                ? "通过式（" + pass + "）未命中（未配置否决式）"
                : "通过式（" + pass + "）与否决式（" + reject + "）均未命中";
        return "会签自定义收口：" + middle + "，全员 " + total + " 人已办结，按否决处理";
    }

    /** 构造 CUSTOM 求值帧：cs.total/approveCount/rejectCount/pending（long） */
    public static Map<String, Object> csFrame(Counts c) {
        Map<String, Object> cs = new HashMap<>();
        cs.put("total", c.total());
        cs.put("approveCount", c.approve);
        cs.put("rejectCount", c.reject);
        cs.put("pending", c.pending);
        Map<String, Object> frame = new HashMap<>();
        frame.put("cs", cs);
        return frame;
    }

    /** 布尔求值结果（值 + 异常信息；异常按 false，信息回传前端非阻断提示） */
    private record BoolResult(boolean value, String error) {}

    private static BoolResult evalBoolean(String expr, Map<String, Object> frame,
                                         FlowConditionEvaluator evaluator) {
        if (expr == null || expr.isBlank()) {
            return new BoolResult(false, null);
        }
        //evaluateOutcome：异常按不成立且带出错误信息（evaluate 会吞异常丢信息）
        var o = evaluator.evaluateOutcome(expr, new HashMap<>(frame));
        return new BoolResult(o.value(), o.error());
    }
}
