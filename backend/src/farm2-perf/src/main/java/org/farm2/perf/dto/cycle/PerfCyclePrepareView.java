package org.farm2.perf.dto.cycle;

import lombok.Data;
import org.farm2.perf.dto.PerfValidateReport;

import java.math.BigDecimal;
import java.util.List;

/**
 * 启动向导预览（P4-F1-4，prepare 出参）：第二步默认期间名 + 第三步校验报告 +
 * 第四步花名册/360 组规模/窗口/两级闸。纯只读，不预占活动周期守卫。
 *
 * @author farm2-perf
 */
@Data
public class PerfCyclePrepareView {

    private ProjectBrief project;
    /** 不定期型 defaults=null（名称手输，suggestName 给预填建议） */
    private Defaults defaults;
    /** 不定期型名称建议值 */
    private String suggestName;
    private PerfValidateReport validate;

    private List<RosterRow> roster;
    private List<GroupStat> groups;
    private List<WindowRow> windows;
    private Stats stats;
    /** none/warn/block；block 时禁止启动 */
    private String gate;

    @Data
    public static class ProjectBrief {
        private String id;
        private String name;
        /** 0周/1月/2季/3半年/4年/5不定期 */
        private String cycletype;
        private String cycleanchor;
        /** 1=启动后进目标确认（sheet SSTATE=1/周期 CSTATE=2） */
        private String needconfirm;
        /** 目标确认期限（工作日，仅展示） */
        private Integer confirmdays;
    }

    @Data
    public static class Defaults {
        private String name;
        private String begindate;
        private String enddate;
    }

    /**
     * 花名册行（每人一张待建考核表）。
     * flags：NO_MANAGER 无直属上级（只能管理员强制确认）/NO_MAIN_POST 无主岗（临时加人）/
     * MULTI_MAIN_POST 主岗数据异常已按最新任职快照
     */
    @Data
    public static class RosterRow {
        private String loginname;
        private String name;
        private String orgid;
        private String orgname;
        private String postid;
        private String postname;
        private String mgrkey;
        private String mgrname;
        private BigDecimal coef = BigDecimal.ONE;
        private List<String> flags;
    }

    /** 360 组规模（仅被 6 型单元引用的组） */
    @Data
    public static class GroupStat {
        private String id;
        private String name;
        /** 1直接发卷/2HR圈定 */
        private String pickmode;
        /** 评价人数 N（空=全员） */
        private Integer ratercount;
        /** 最少有效票 */
        private Integer minvotes;
        /** 引用该组的 6 型单元数 */
        private int refUnitCount;
        /** 组候选人数（排除离职停用后） */
        private int candidateCount;
        /** 本周期将冻结的名单行数（Σ 每人候选−本人） */
        private long freezeRows;
        /** 预计评价任务数（直接发卷=中签/全员人数×引用单元×表；HR圈定=0，待圈定） */
        private long etaskEstimate;
        /** 候选不足最少有效票的考核表数（直接发卷） */
        private int shortageSheets;
        /** HR 圈定档：true=启动后需人工圈定，不做下限预检 */
        private boolean needPick;
    }

    @Data
    public static class WindowRow {
        /** F2c-2 主维度：评价人单元 ID */
        private String unitId;
        private String unitName;
        /** 冗余：单元所属评价组 */
        private String groupId;
        private String groupName;
        /** yyyyMMddHHmmss */
        private String winBegin;
        /** yyyyMMddHHmmss */
        private String winEnd;
    }

    @Data
    public static class Stats {
        private int sheetCount;
        private long raterListRows;
        private long etaskEstimate;
        /** 无直属上级人数（黄标汇总） */
        private int noManagerCount;
        /** 无主岗人数 */
        private int noMainPostCount;
        /** 多主岗异常人数 */
        private int multiMainPostCount;
        /** 候选不足下限的台账预计条数（=shortageSheets×引用单元 求和） */
        private int resolveFailEstimate;
    }
}
