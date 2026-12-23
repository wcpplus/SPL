package org.farm2.perf.engine.model;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 单人算分输出（P3 §2.2）。computable=false 时 totalScore=null、
 * pendingReason 给出原因，节点树能算多少算多少供查看，人不进定档 roster。
 *
 * @author farm2-perf
 */
@Data
public class EngineOutput {

    private String personKey;
    /** 分段键：1→ALL；2→orgid；3→postid；4→orgid|postid */
    private String segmentKey;

    private boolean computable = true;
    /**
     * NO_VOTE（无有效样本）/NO_SCORABLE（纯收集组：挂接均无计分值，本就不出分，良性）/
     * MIN_RATER/COUNT_RATIO_NO_MAXSCORE/BLOCKED_PARAM/BLOCKED_REF（引用缺失）/
     * FORMULA_CHILD_MISSING（公式引用的子组未出分）/
     * FORMULA_CHILD_NON_SCORABLE（公式引用了结构上永不出分的纯收集子组，warning 点名；配置期本应 E5 硬拦）/
     * INCOMPLETE_SHARED（F7-S2 共评组 N20：必需值槽未填齐，整组待完善，不重新归一伪装正常分）/
     * TOTAL_NULL（根组无分且无更具体原因——结构/权重/公式无法求值）
     */
    private String pendingReason;

    /** grpkey → 组分（raw=VETO/钳制前，score=最终） */
    private Map<String, GroupScore> groupTotals;
    /** "grpkey.unitkey" → 单元分 */
    private Map<String, UnitScore> unitScores;
    /** 诊断：每票每指标项分（试算下钻；正式运行可裁剪） */
    private List<ItemScoreDetail> itemScores;
    private List<TicketScoreDetail> ticketScores;

    /** 边界统一 setScale(4,HALF_UP)；pending 时 null */
    private BigDecimal totalScore;

    /**
     * R46：根组非公式聚合时自动参与总分的系数（乘在 VETO/clamp 前）；
     * null=未自动乘（根组公式模式由 {sheet.coef} 显式控制，或 coef=1 无需乘）。
     * 前端据此在根组行显影「原分 × 系数」。
     */
    private BigDecimal coefApplied;

    /** F4 分档树结果（F2 留空） */
    private GradeResult grade;

    private List<VetoFlag> vetoFlags;
    private List<Warning> warnings;

    /** R47：逐节点算分留痕（仅 EngineInput.traceEnabled=true 时非空）：实例化公式/处理步骤/钳制取整 */
    private List<CalcTrace> traces;

    @Data
    public static class GroupScore {
        private BigDecimal raw;
        private BigDecimal score;
        private BigDecimal maxscore;
        private BigDecimal initscore;
        private BigDecimal plusDelta;
        private BigDecimal minusDelta;
        private boolean settoMarked;
        /** vetoMark=命中任意 setto(0)（F3 起填充） */
        private boolean vetoMark;
    }

    @Data
    public static class UnitScore {
        private BigDecimal score;
        private int voterCount;
        /** trimmean 票数不足降级 avg */
        private boolean trimmedFallback;
        /** null=正常出分；MIN_RATER/COUNT_RATIO_NO_MAXSCORE=无法出分（调用方上抛 pending） */
        private String pendingReason;
    }

    @Data
    public static class ItemScoreDetail {
        private String groupId;
        private String unitId;
        /**R26：产出本明细的票在其单元内的序号（0 起）——树形明细按票归属挂载用 */
        private int seq;
        private String gitemId;
        private String indkey;
        private String dynId;
        private BigDecimal score;
    }

    @Data
    public static class TicketScoreDetail {
        private String unitId;
        /**R26：本票在其单元内的序号（0 起），与 ItemScoreDetail.seq 对齐 */
        private int seq;
        /**R26：评价人标识（匿名单元为空），树形明细展示用 */
        private String raterKey;
        private BigDecimal score;
    }

    @Data
    public static class VetoFlag {
        private String gitemId;
        private String scopeGrpkey;
        private String triggerDesc;
        private boolean reviewOnly;
        private boolean vetoMark;
        /** R43：执行动作（reviewOnly 规则为 null）：setto 置分 / add 加减分 */
        private String op;
        /** R43：实际生效值——setto=目标分（如 0）；add=带符号增量（封顶后实际生效部分，如 +11/−9） */
        private java.math.BigDecimal actionValue;
        /** R43：规则配置原值（add 带符号；setto=目标分）；与 actionValue 不同=被组级封顶截断 */
        private java.math.BigDecimal actionValueRaw;
    }

    @Data
    public static class Warning {
        private String code;
        private String message;
    }

    /** F4 填充（F2 占位）；非 R0（未出分/免考/离职）人员不填本对象 */
    @Data
    public static class GradeResult {
        /** 事件降级双值：事件函数恒假/0 重跑得到的档（R6；GRADE/ORIGRADE 落库映射归 P5） */
        private String gradeByScoreOnly;
        private String finalGrade;
        /** true=在 R0 内但树未承接（区间缺口/条件穷尽失败/名额无兜底），finalGrade=null */
        private boolean notEntered;
        /** 走到的最深路径（中文生成式标签，F6b 时间线消费） */
        private List<String> notEnteredPath;
        /** R0 内竞赛排名（同分并列 1,1,3） */
        private Long rankNo;
        /** 所属分段 R0 人数（比例名额分母） */
        private Integer rosterSize;
        private List<TimelineStep> timeline;
        private List<QuotaRow> quotaRows;
    }

    @Data
    public static class TimelineStep {
        private String nodePath;
        /** ENTER/RATIO_KEEP/RATIO_PRESS/LAST_DROP/QUAL_SKIP/TIED_OVERFLOW/TIED_LAST */
        private String action;
        private String fromGrade;
        private String toGrade;
        private String reason;
        /** RATIO_ZERO 的结构化名额证据，供结果页用白话还原 0 名额流向 */
        private QuotaEvidence quotaEvidence;
    }

    @Data
    public static class QuotaEvidence {
        private String gradeKey;
        private BigDecimal ratio;
        private Integer base;
        private String rounding;
        private Integer quota;
    }

    @Data
    public static class QuotaRow {
        private String nodePath;
        private String gradeKey;
        /**名额类型：ratio 比例/last 末位/rest 兜底（R43：rest 也出账，段台账按档列全）*/
        private String slotType;
        private String quotaBase;
        /**名额数；rest 兜底名额无上限=null*/
        private Integer quota;
        private int actual;
        private boolean tiedOverflow;
    }
}
