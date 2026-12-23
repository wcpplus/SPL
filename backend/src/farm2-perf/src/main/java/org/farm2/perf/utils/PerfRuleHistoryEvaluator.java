package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.dto.cycle.ConfSnapshot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 结果规则历史求值纯函数（P5-R4b，详设 §8.2）。
 *
 * <p>无 now()、无 IO、无 Spring 依赖：输入＝冻结规则 {@link ConfSnapshot.ResultRule} 与一条按时序排好的
 * 周期参与序列（历史已发布周期在前、当前周期在末），输出＝是否命中＋命中证据 MATCHJSON。
 * 三种触发：1 当次（只比本次等次）、2 连续 N 次（末尾连续 N 个有效参与且全命中，空档即断）、
 * 3 累计 N 次（全部有效参与中命中总数≥N，空档不计数不清零不打断）。
 *
 * <p>序列的"有效参与"判定由调用方按 publishedParticipant 口径预算进 {@link Slot#participated()}，
 * 本类只消费该标志，不重复 resigned/特殊处理判定，保证纯函数可被黄金用例完整覆盖。
 *
 * @author farm2-perf
 */
public final class PerfRuleHistoryEvaluator {

    /** 触发类型：1 当次 */
    public static final String TRIGGER_CURRENT = "1";
    /** 触发类型：2 连续 N 次 */
    public static final String TRIGGER_CONTINUOUS = "2";
    /** 触发类型：3 累计 N 次 */
    public static final String TRIGGER_CUMULATIVE = "3";

    private PerfRuleHistoryEvaluator() {
    }

    /**
     * 一个考核周期内某人的参与槽位。历史空档周期 participated=false、grade/exemptType 为 null；
     * 当前周期由调用方按同一 publishedParticipant 口径构造，恒在序列末尾。
     */
    public record Slot(String cycleId, String cycleName, String endDate, String publishTime,
                       boolean participated, String grade, String exemptType) {
    }

    /** 求值结果：matched=是否命中；matchJson=命中证据（未命中为 null），落 perf_rrun.MATCHJSON。 */
    public record EvalResult(boolean matched, String matchJson) {
        static EvalResult miss() {
            return new EvalResult(false, null);
        }
    }

    /**
     * 单规则对单条序列求值。
     *
     * @param rule     冻结结果规则（grade/triggerType/trigNum）
     * @param sequence 时序周期槽（早→晚，末位为当前周期），非空
     */
    public static EvalResult evaluate(ConfSnapshot.ResultRule rule, List<Slot> sequence) {
        if (rule == null || sequence == null || sequence.isEmpty()) {
            return EvalResult.miss();
        }
        Slot current = sequence.get(sequence.size() - 1);
        return switch (rule.getTriggerType() == null ? "" : rule.getTriggerType()) {
            case TRIGGER_CURRENT -> evaluateCurrent(rule, current);
            case TRIGGER_CONTINUOUS -> evaluateContinuous(rule, sequence);
            case TRIGGER_CUMULATIVE -> evaluateCumulative(rule, sequence);
            default -> EvalResult.miss();
        };
    }

    /*--------------------------------- 当次 ---------------------------------*/

    private static EvalResult evaluateCurrent(ConfSnapshot.ResultRule rule, Slot current) {
        if (!gradeHit(rule, current)) {
            return EvalResult.miss();
        }
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("triggerType", "CURRENT");
        evidence.put("cycleId", current.cycleId());
        evidence.put("cycleName", current.cycleName());
        evidence.put("grade", current.grade());
        evidence.put("exemptType", current.exemptType());
        return new EvalResult(true, JSON.toJSONString(evidence));
    }

    /*--------------------------------- 连续 N 次 ---------------------------------*/

    private static EvalResult evaluateContinuous(ConfSnapshot.ResultRule rule, List<Slot> sequence) {
        int n = requiredN(rule);
        //从末尾向前数连续命中：当前周期未命中或中途空档/等次不符立即断
        int streak = 0;
        List<Slot> hitWindow = new ArrayList<>();
        for (int i = sequence.size() - 1; i >= 0; i--) {
            Slot slot = sequence.get(i);
            if (gradeHit(rule, slot)) {
                streak++;
                hitWindow.add(0, slot); //保持早→晚顺序
                if (streak >= n) {
                    break;
                }
            } else {
                break;
            }
        }
        if (streak < n) {
            return EvalResult.miss();
        }
        List<String> gapCycleIds = new ArrayList<>();
        for (Slot slot : sequence) {
            if (!slot.participated()) {
                gapCycleIds.add(slot.cycleId());
            }
        }
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("triggerType", "CONTINUOUS");
        evidence.put("requiredN", n);
        evidence.put("streak", streak);
        evidence.put("window", summarize(hitWindow));
        evidence.put("gapCycleIds", gapCycleIds);
        return new EvalResult(true, JSON.toJSONString(evidence));
    }

    /*--------------------------------- 累计 N 次 ---------------------------------*/

    private static EvalResult evaluateCumulative(ConfSnapshot.ResultRule rule, List<Slot> sequence) {
        int n = requiredN(rule);
        int hitCount = 0;
        int participatedCount = 0;
        List<String> hitCycleIds = new ArrayList<>();
        List<Map<String, Object>> hitSlots = new ArrayList<>();
        for (Slot slot : sequence) {
            if (!slot.participated()) {
                continue; //未参评不计数、不清零、不打断
            }
            participatedCount++;
            if (gradeHit(rule, slot)) {
                hitCount++;
                hitCycleIds.add(slot.cycleId());
                hitSlots.add(summarize(slot));
            }
        }
        if (hitCount < n) {
            return EvalResult.miss();
        }
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("triggerType", "CUMULATIVE");
        evidence.put("requiredN", n);
        evidence.put("hitCount", hitCount);
        evidence.put("participatedCount", participatedCount);
        evidence.put("hitCycleIds", hitCycleIds);
        evidence.put("hits", hitSlots);
        evidence.put("sequenceHash", PerfSha256Utils.sha256OfCanonical(summarize(sequence)));
        return new EvalResult(true, JSON.toJSONString(evidence));
    }

    /*--------------------------------- 共用判定 ---------------------------------*/

    /**
     * 该槽位是否命中规则等次：必须有效参与；规则等次=EXEMPT 时看特殊处理身份，否则比 GRADE 全等。
     */
    private static boolean gradeHit(ConfSnapshot.ResultRule rule, Slot slot) {
        if (slot == null || !slot.participated()) {
            return false;
        }
        if (PerfRruleUtils.EXEMPT.equals(rule.getGrade())) {
            return slot.exemptType() != null && !"0".equals(slot.exemptType());
        }
        return rule.getGrade() != null && rule.getGrade().equals(slot.grade());
    }

    /** 连续/累计的 N，配置期已保证 ≥1；防御性把缺失值归一为 1。 */
    private static int requiredN(ConfSnapshot.ResultRule rule) {
        return rule.getTrigNum() == null || rule.getTrigNum() < 1 ? 1 : rule.getTrigNum();
    }

    private static Map<String, Object> summarize(Slot slot) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("cycleId", slot.cycleId());
        m.put("cycleName", slot.cycleName());
        m.put("grade", slot.grade());
        m.put("exemptType", slot.exemptType());
        return m;
    }

    private static List<Map<String, Object>> summarize(List<Slot> slots) {
        List<Map<String, Object>> out = new ArrayList<>(slots.size());
        for (Slot slot : slots) {
            out.add(summarize(slot));
        }
        return out;
    }
}
