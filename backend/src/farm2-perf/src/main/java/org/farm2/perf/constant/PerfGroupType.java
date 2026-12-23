package org.farm2.perf.constant;

import java.util.Set;

/**
 * 考核方案分组类型（perf_group.GROUPTYPE）。
 *
 * <p>F7 起四分类（界面正式名见各文档，技术标识恒为数字码）：
 * <ul>
 *   <li>1 聚合组：结构节点，可挂子组，根组恒为本型；</li>
 *   <li>2 环评组：每人一票 perf_score，票内/票间/下级三层聚合（原“评价组”，行为零变化）；</li>
 *   <li>3 引用组：从其他项目已完成周期收集总分；</li>
 *   <li>4 共评组：全组共填一张当前表 perf_shared_score，项分一次汇总到组（F7 新增）。</li>
 * </ul>
 *
 * <p>2 与 4 同为“可挂评价人单元/挂接指标的评价类叶组”，大量定义层校验同口径，
 * 用 {@link #isEvalLike(String)} 统一判定；仅环评成立的差异点（只读引用、单元权重合计、
 * 来源回显等）用 {@link #isEnv(String)} 收窄。常量不放 domain（SuperDao 反射会把静态常量当表列）。
 *
 * @author farm2-perf
 */
public final class PerfGroupType {

    /** 聚合组（含根组） */
    public static final String AGGREGATE = "1";
    /** 环评组（每人一票） */
    public static final String ENV = "2";
    /** 引用组 */
    public static final String REF = "3";
    /** 共评组（全组共填一张当前表） */
    public static final String SHARED = "4";

    /** 全部分类（保存期白名单） */
    public static final Set<String> ALL = Set.of(AGGREGATE, ENV, REF, SHARED);
    /** 评价类叶组：可挂评分单元与挂接指标（环评组 + 共评组） */
    public static final Set<String> EVAL_LIKE = Set.of(ENV, SHARED);

    /** 填写模式：环评老票链（一人一票 perf_score） */
    public static final String FILLMODE_TICKET = "ticket";
    /** 填写模式：共评合填（全组共填一张 perf_shared_score 当前表） */
    public static final String FILLMODE_SHARED = "shared";

    private PerfGroupType() {
    }

    /**
     * 按组型派生填写模式（F7-S3 刀6 列表富化口径）：4 型=shared，其余（含组型缺失的防御兜底）=ticket。
     * FILLMODE 不是实体列，全工程由组型现算，禁止落库。
     */
    public static String fillModeOf(String groupType) {
        return SHARED.equals(groupType) ? FILLMODE_SHARED : FILLMODE_TICKET;
    }

    /** 是否环评组（2 型，每人一票） */
    public static boolean isEnv(String type) {
        return ENV.equals(type);
    }

    /** 是否共评组（4 型，共填当前表） */
    public static boolean isShared(String type) {
        return SHARED.equals(type);
    }

    /** 是否评价类叶组（2 环评或 4 共评；可挂单元/挂接） */
    public static boolean isEvalLike(String type) {
        return ENV.equals(type) || SHARED.equals(type);
    }
}
