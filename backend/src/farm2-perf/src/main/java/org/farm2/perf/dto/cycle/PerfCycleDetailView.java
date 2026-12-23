package org.farm2.perf.dto.cycle;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 周期详情视图（P4-F1-5，详设 §5.3 四区）：周期概要 + 进度/窗口/360 名单/台账统计，
 * 分页明细（花名册/名单/台账行）由 /api/perfsheet/*、/api/perfcycle/fails 分页拉取。
 * 组名/单元名取自 CONFJSON 冻结值（改方案定义不影响本场展示），ID 兜底由前端处理。
 *
 * @author farm2-perf
 */
@Data
public class PerfCycleDetailView {

    private CycleBrief cycle;

    /** 进度总览：考核表按表态计数 */
    private SheetStats sheetStats;
    /** 窗口区：全部评价组 × 运行态行（未建行的组也列出，供手动建窗） */
    private List<WindowRow> windows;
    /** 圈定工作台（F1-5 只读）：360 组名单态分布 */
    private List<RaterStat> raterStats;
    /** 失败台账统计 */
    private FailStats failStats;
    /**
     * F2a-3 进度看板：评价组×评价人单元逐行计数（F6-5 起含 7 型数据提取单元，
     * 人工列与采集态列分行内共存）。扁平行，组名/单元名取冻结快照，前端按评价组分组展示。
     */
    private List<ProgressRow> progress = new java.util.ArrayList<>();
    /** 组名映射（CONFJSON 冻结值；失败台账/单元展示用） */
    private Map<String, String> groupNames = new LinkedHashMap<>();
    /** 单元名映射（CONFJSON 冻结值） */
    private Map<String, String> unitNames = new LinkedHashMap<>();
    /**
     * F1b 目标确认窗口卡片数据（扩2）：仅快照 needConfirm=true 的周期装配，其余为 null，
     * 卡片零新端点——与详情同请求返回，前端不再另发统计请求。
     */
    private org.farm2.perf.dto.confirm.ConfirmStatsView confirmStats;

    @Data
    public static class CycleBrief {
        private String id;
        private String name;
        private String projectid;
        private String projectName;
        private String begindate;
        private String enddate;
        private String cstate;
        private String islatest;
        private String ctime;
        /** F1b 确认截止日 yyyyMMdd（PERF_CYCLE.CONFIRMDEADLINE）；null=不限期 */
        private String confirmdeadline;
        /** F1b 快照开关：本周期是否走目标确认（控制确认卡片显隐） */
        private boolean needConfirm;
        /** F1b 快照开关：true=双签，false=仅本人确认（控制卡片/下钻文案与无上级黄标） */
        private boolean needMgrConfirm;
        /** R2c 公示双期限（仅 6/7 有值，阶段状态卡消费，均 yyyyMMddHHmmss） */
        private String publishBegin;
        private String publishEnd;
        private String appealEnd;
        /** R2c 完成校准时刻（非空=直接校准入口锁定，阶段状态卡消费） */
        private String calibtime;
        /** R2c 全场结果版本号（乐观锁版本，阶段状态卡校准区展示） */
        private Integer resultRev;
        /** R2c 预演公示/申诉截止（仅校准中 5 装配，按快照工作日现算，开始公示后转实际期限） */
        private String projectedPublishEnd;
        private String projectedAppealEnd;
    }

    @Data
    public static class SheetStats {
        private int total;
        /** 特殊处理（EXEMPTTYPE≠0）人数 */
        private int exempt;
        /** 已保存进 PERF_PUBLIC 的真实公示名单人数；不能用 SSTATE=6 的考核表数代替 */
        private int publicityTotal;
        private List<StateCount> bySstate = List.of();
    }

    @Data
    public static class StateCount {
        private String state;
        private int count;

        public StateCount() {
        }

        public StateCount(String state, int count) {
            this.state = state;
            this.count = count;
        }
    }

    @Data
    public static class WindowRow {
        /** F2c-2 主维度：评价人单元 ID */
        private String unitId;
        private String unitName;
        /** 冗余：单元所属评价组（按组折叠展示用） */
        private String groupId;
        private String groupName;
        /** WINDJSON 配置单元（启动即建待开行）；false=无配置单元，靠手动建行 */
        private boolean configured;
        /** 运行态行起止（yyyyMMddHHmmss）；未建行=null */
        private String winbegin;
        private String winend;
        /** 1待开/2已开/3已关；null=未建行 */
        private String wstate;
        private String opentime;
        private String closetime;
        /**
         * F2b-2 开窗前合规闸（F2c-2 单元维度）：6 型单元引用的 360 组在所有考核表上均合规=true；
         * 非 6 型单元恒 true。仅 360 名单口径，不预测汇报链/账号停用类解析失败。
         */
        private boolean pickReady = true;
        /** 未达标被评人姓名（强确认弹窗列名；全合规为空列表） */
        private List<String> unreadyNames = new java.util.ArrayList<>();
        /** F2c-2 前置软提醒：全部前置单元窗已关（WSTATE=3）=true；无前置恒 true */
        private boolean prereqReady = true;
        /** 未就绪前置单元全限定名全集（「组名/单元名」，E1+E2 合并去重，跨组同名不合并；tooltip 明细用） */
        private List<String> prereqNames = new java.util.ArrayList<>();
        /** E1 回显边（SHOWUNITS）：尚有窗未关的回显源单元名，前端打「回显：xx」标签 */
        private List<String> prereqEchoNames = new java.util.ArrayList<>();
        /** E2 引用边（REFGROUPS）：组内尚有单元窗未关的引用组名（按组去重），前端打「引用：xx」标签 */
        private List<String> prereqRefGroupNames = new java.util.ArrayList<>();
    }

    @Data
    public static class RaterStat {
        private String groupId;
        private String groupName;
        /** 1直接发卷/2HR圈定 */
        private String pickmode;
        /** 评价人数 N（空=全员） */
        private Integer ratercount;
        /** 最少有效票（空=不限） */
        private Integer minvotes;
        private int total;
        private int l1;
        private int l2;
        private int l3;
        /** 被评人数（组内 distinct 考核表数，F2b 页签聚合） */
        private int sheetCount;
        /** 合规被评人数（过三级合规线：M→N→候选总数；与表格合规列同尺） */
        private int readyCount;
        /** 未达标被评人姓名（页签悬停展示；全合规为空列表） */
        private List<String> unreadyNames = new java.util.ArrayList<>();
        /**
         * F2b-2 有效名单中当前已停用/离职/非启用账号的评价人姓名（开窗前提醒，
         * 合规统计只看名单态预测不到账号异动）；全员档含候选态、其他档看选中态。
         */
        private List<String> disabledNames = new java.util.ArrayList<>();
        /**
         * F2c-2 冻结闸：引用本组的 6 型评价单元任一已关窗（WSTATE=3）即为 true，
         * 圈定工作台只读（与写操作 assertGroupNotFrozen 同口径，后端硬闸不变，本字段供界面收口）。
         */
        private boolean frozen;
        /** 导致冻结的关窗单元名（警示条点名；未冻结为空列表） */
        private List<String> frozenUnitNames = new java.util.ArrayList<>();
    }

    @Data
    public static class FailStats {
        private int total;
        /** 待处理（FSTATE=1） */
        private int pending;
        /** 已结案（FSTATE=4 已废弃 + FSTATE=3 系统自动跳过）：默认视图隐藏，走开关查看 */
        private int closed;
        private List<StateCount> byFstate = List.of();
    }

    /**
     * F2a-3 进度看板行（评价组×评价人单元；详设 §6.4）。
     * 应评=待评+已交+关闭的真人任务数（关闭任务仍是应评事实）；跳过=NONE 占位行数；
     * 待处理台账=同键 FSTATE=1 行数。F6-5 起 7 型数据提取单元同行展示，
     * 人工列（expected/pending 等）留 0，采集态看 extracted/blocked/defval/skipped/staleFrozen 五列。
     */
    @Data
    public static class ProgressRow {
        private String groupId;
        private String groupName;
        private String unitId;
        private String unitName;
        /** 评价人解析型 1~7（7=数据提取） */
        private String evaltype;
        /** 1 匿名、0 实名 */
        private String anonymous;
        /** 应评（真人任务总数，含待评/已交/关闭；7 型恒 0） */
        private int expected;
        /** 待评价（TSTATE=1 真人任务；7 型恒 0） */
        private int pending;
        /** 已提交（TSTATE=2；7 型恒 0） */
        private int submitted;
        /** 已关闭（TSTATE=4 关闭任务；7 型恒 0） */
        private int closed;
        /** 跳过占位（NONE，TSTATE=3；7 型恒 0，提取跳过看 skippedLedgers） */
        private int exempt;
        /** 待处理台账（FSTATE=1） */
        private int pendingFails;
        /** F3-4 待再关闭（REOPENFLAG=1 且仍待评 TSTATE=1 的任务数，D-61 看板计数列；残留标记不计） */
        private int reopenCnt;

        /*---------------- F6-5 数据提取（7 型）四态+定格来源失效；1~6 型人工行以下恒默认值 ----------------*/

        /** 已采系统票数（SRCIDS 非空，有真实池行支撑；跨全周期考核表累计） */
        private int extractedTickets;
        /** 默认值系统票数（SRCIDS 空串：零行时按空值策略写的默认值票） */
        private int defvalTickets;
        /** 缺采票位数（已开窗考核表的预期指标−实际系统票差异，逐人逐指标累计；未开窗不计） */
        private int blockedTickets;
        /** 跳过台账数（FAILTYPE=7、FSTATE=3：零行+跳过策略，整单元不产出票） */
        private int skippedLedgers;
        /** 定格来源失效票数（FROZEN=1 且 SRCIDS 含已作废/已物理删除池行；知情不改分，重采可纠错） */
        private int staleFrozenTickets;
        /** 缺采明细（悬浮下钻：哪个人的哪个指标没采到，仅 blockedTickets>0 时非空） */
        private List<BlockedDetail> blockedDetails = new java.util.ArrayList<>();

        /*---------------- F7-S4 共评组 7 型（perf_shared_score 口径） ----------------*/

        /**
         * 人工覆盖槽数：该单元 EVALREF 接管槽中当前来源为人工（mod.source=manual，含人工救场/修正）的槽数，
         * 跨周期内考核表累计；自动取数不覆盖这些槽，仅手动重采可反向覆盖。环评组 7 型恒 0。
         */
        private int manualOverrideTickets;
        /**
         * 最近取数时间 yyyyMMddHHmmss，从未取到数为 null。
         * 共评行=系统槽痕迹 mod.time 的最大值（人工覆盖槽 source=manual 不贡献）；
         * 环评行=系统票 ETIME 的最大值（每次取数/重取刷新；校准期若人工改过该系统票，ETIME 反映最后写入时间）。
         */
        private String lastExtractTime;
    }

    /** F6-5 看板缺采明细：一张考核表（一个考核对象）的一个预期指标缺系统票 */
    @Data
    public static class BlockedDetail {
        private String sheetId;
        /** 考核对象姓名（PERF_SHEET.OBJNAME 冻结值） */
        private String sheetName;
        /** 指标键（Scheme.Gitem.INDKEY） */
        private String indkey;
        /** 指标名（Scheme.Gitem.INDNAME 快照值，缺失时前端退化显 indkey） */
        private String indname;

        public BlockedDetail() {
        }

        public BlockedDetail(String sheetId, String sheetName, String indkey, String indname) {
            this.sheetId = sheetId;
            this.sheetName = sheetName;
            this.indkey = indkey;
            this.indname = indname;
        }
    }
}
