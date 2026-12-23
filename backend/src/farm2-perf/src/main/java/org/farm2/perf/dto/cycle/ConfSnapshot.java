package org.farm2.perf.dto.cycle;

import lombok.Data;
import org.farm2.perf.engine.model.Scheme;

import java.util.List;

/**
 * CONFJSON v4 周期结构快照：周期启动时冻结进 perf_cycle.CONFJSON。
 *
 * <p>结构段（groups/units/gitems/refs/paramDefs）直接复用 {@link Scheme} 内部类形状，
 * 但不序列化 Scheme 顶层的便捷索引 Map；units 段在 Loader 周期装配时已补
 * evaltype/evalref/failsafe/anonymous 与 6 型 minrater 回填。raterGroups/windows
 * 为周期装配独有段；运行时开窗以本快照为准，此后改方案定义不影响本场考核。
 *
 * @author farm2-perf
 */
@Data
public class ConfSnapshot {

    /** 快照版本：v4=P5 结果规则、公示/申诉天数与机构分段成员冻结 */
    private int version = 4;
    /** 冻结时刻 yyyyMMddHHmmss */
    private String frozenAt;

    private Project project;
    private List<Scheme.Group> groups;
    private List<Scheme.Unit> units;
    private List<Scheme.Gitem> gitems;
    private List<Scheme.RefLine> refs;
    private List<Scheme.ParamDef> paramDefs;
    private List<RaterGroup> raterGroups;
    private List<Window> windows;
    /** P5 结果规则冻结段，发布时不再读取活规则表 */
    private List<ResultRule> rrules;

    /** 项目段（Scheme 只存 projectId/prokey，名称等在此补齐） */
    @Data
    public static class Project {
        private String id;
        private String prokey;
        private String name;
        /** 1=不定档 */
        private boolean noGrade;
        /** 等次配置信封原文 */
        private String gradeJson;
        /** 结果公示工作日，启动时冻结 */
        private Integer publishDays;
        /** 申诉受理工作日，启动时冻结 */
        private Integer appealDays;
        /** F1b：周期启动时是否走目标确认（NEEDCONFIRM=1）；老快照缺字段，parser 兜底 false */
        private Boolean needConfirm;
        /** F1b：是否需要上级复核（NEEDMGRCONFIRM=1）；老快照缺字段，parser 兜底 true 保双签老语义 */
        private Boolean needMgrConfirm;
        /** R4F：0不自动安排/1按冻结直接上级/2统一指定人员；老快照缺省0 */
        private String interviewMode;
        private String interviewKey;
        private String interviewName;

        /**
         * 语义化读取（null 安全）：是否走目标确认。四个反序列化点（ConfSnapshotParser + 三个私有
         * parseConf）都可能不经 parser 归一，消费处一律调本方法而非自行拆箱，杜绝老快照 NPE。
         */
        public boolean isNeedConfirm() {
            return Boolean.TRUE.equals(needConfirm);
        }

        /**
         * 语义化读取（null 安全）：是否需要上级复核。null/TRUE 都按双签处理（保老语义），
         * 仅显式 FALSE 表示仅本人确认模式。
         */
        public boolean isNeedMgrConfirm() {
            return !Boolean.FALSE.equals(needMgrConfirm);
        }
    }

    /** 结果规则：当次/连续 N 次/累计 N 次命中后发送的事件及静态参数 */
    @Data
    public static class ResultRule {
        private String id;
        private String grade;
        private String triggerType;
        private Integer trigNum;
        private String actionType;
        private String parasJson;
        private Integer sortCode;
    }

    /** 360 评价人组快照（字段名对齐 §四 JSON 形态） */
    @Data
    public static class RaterGroup {
        private String id;
        private String name;
        private String scopeJson;
        /** 1直接发卷/2HR圈定 */
        private String pickMode;
        /** 评价人数 N：空=全员 */
        private Integer raterCount;
        /** 最少有效票（算分闸，空=不限） */
        private Integer minVotes;
    }

    /**
     * 物化窗口（v3 起每配窗评价人单元一行，与 perf_cycle_window 待开行同值两处都写，详设 §2.2）。
     * unitId=评价人单元 ID（新唯一键维度）；groupId 冗余供按组折叠展示与 SQL 过滤。
     */
    @Data
    public static class Window {
        private String unitId;
        private String groupId;
        /** yyyyMMddHHmmss */
        private String winBegin;
        /** yyyyMMddHHmmss */
        private String winEnd;
    }
}
