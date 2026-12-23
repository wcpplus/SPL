package org.farm2.perf.engine.model;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 算分方案快照（P3 §2.1）：一次算分所需的全部静态定义，与运行期数据（票/事件/人）分离。
 * 形状对齐 GET /design；P4 的 CONFJSON 与此同构（SchemeSnapshotLoader 装配）。
 * 注意：便捷索引 Map（groupById 等）为引擎运行期工作内存，fastjson2 会照 public
 * 字段序列化，<b>禁止整体 JSON.toJSONString(Scheme)</b>；周期快照走 ConfSnapshot
 * 显式八段 DTO（详设 §5.4）。
 *
 * @author farm2-perf
 */
@Data
public class Scheme {

    private String projectId;
    private String prokey;
    /** 1=不定档（引擎只算分，derive 跳过） */
    private boolean noGrade;
    /** GRADEJSON 原文（F4 分档树引擎使用，F2 只透传） */
    private String gradeJson;

    private List<Group> groups;
    private List<Unit> units;
    private List<Gitem> gitems;
    /** 引用行（引用组子节点；resolvedScores 在 RefLine 内） */
    private List<RefLine> refs;
    /** 数值引用参数定义（由各组 PARAMJSON 汇总；missingpolicy 仅 zero/block） */
    private List<ParamDef> paramDefs;

    /** 分组（聚合 1/评价 2/引用 3；根 g001 是 grouptype=1） */
    @Data
    public static class Group {
        private String id;
        private String grpkey;
        private String name;
        private String grouptype;
        private String parentId;
        private String treecode;
        private Integer sortcode;
        private BigDecimal weight;
        private BigDecimal maxscore;
        /** 下限分（R43）：null/0=最低 0 分；负数=允许组分扣到该分 */
        private BigDecimal minscore;
        private BigDecimal initscore;
        /** weighted_sum/avg/sum/formula */
        private String childaggr;
        /** CHILD 公式 */
        private String formula;
        /** R5 正/负加减分独立累计上限（null=不限） */
        private BigDecimal capPlus;
        private BigDecimal capMinus;
        /**
         * 只读引用他组 GRPKEY 列表（F2c-2：REFGROUPS 进快照，供运行期窗口依赖软提醒；
         * 试算链路不读本字段，P3 零影响）。仅评价组有值。
         */
        private List<String> refGroups;
    }

    /** 评分单元 */
    @Data
    public static class Unit {
        private String id;
        private String groupId;
        private String unitkey;
        private String name;
        private Integer sortcode;
        private BigDecimal weight;
        /** 裸 avg/median 或 {fn,params} JSON（avg/median/trimmean/count_ratio） */
        private String unitaggr;
        /** 票内汇总（P4-F0 从组下沉：多指标→本单元一张票）weighted_sum/avg/sum/formula */
        private String itemagg;
        /** 指标汇总公式（itemagg=formula 生效；P4-F0 从组下沉） */
        private String formulaItem;
        private Integer minrater;
        /** RATABLEJSON 原文 {gitemId:{values:[vkey]}}；缺省该 gitemId=全值可评 */
        private String ratablejson;
        /** 只读回显源单元 UNITKEY 列表（同组前排；P4-echo 多源，Loader 解析） */
        private java.util.List<String> showUnits;
        /** 回显字段 {gitemId→valuekey 集}（P4-echo；Loader 解析 SHOWVALUEJSON；全类型） */
        private java.util.Map<String, java.util.Set<String>> showValues;
        /** 锁行：动态指标禁增删行，仅在回显源行上操作（P4-echo） */
        private boolean showRowLock;
        /**
         * FAILSAFE 物化期判定该单元废弃（P4 钩子；试算可模拟）：不参与、剩余单元重归一化。
         * 纯运行期字段，不进 CONFJSON 快照（周期装配恒 false；fastjson2 序列化屏蔽）。
         */
        @com.alibaba.fastjson2.annotation.JSONField(serialize = false)
        private boolean skipped;
        /** 评价人解析型 1本人~7数据提取（试算不用；CONFJSON v4 周期装配必填，F1-4） */
        private String evaltype;
        /** 评价人配置：6型={raterGroupId,name}，7型=值级提取配置（CONFJSON v4 必填，F1-4） */
        private String evalref;
        /** 解析失败策略 1跳过/2回退直属/3转人工（CONFJSON v4 必填，F1-4） */
        private String failsafe;
        /** 1匿名/0实名（CONFJSON v4 必填，F1-4） */
        private String anonymous;
    }

    /** 挂接指标项 */
    @Data
    public static class Gitem {
        private String id;
        private String groupId;
        /** 关联指标定义（同组内挂接同一指标共享 IndicatorDef 实例，按 indid 去重） */
        private String indid;
        private String indkey;
        private String indname;
        private Integer sortcode;
        private BigDecimal weight;
        /** 1=动态加行 */
        private String dynamicadd;
        /** 裸 sum/avg/max/min 或 {fn:expr,aggr,tpl} JSON */
        private String aggrfunc;
        /** TARGETJSON {valuekey:{base,target,stretch}} */
        private String targetjson;
        /** MAPJSON {valuekey:{opt:{score,bars}}} 档分覆盖 */
        private String mapjson;
        /** 加减分规则开关：1=启用（F3 ⑦执行入口判据之一，0=显式关） */
        private String veto;
        /** VETOJSON 加减分规则 */
        private String vetojson;
        /** R13 挂接级 SCOREFORMULA 覆盖（null=用 indicator.scoreFormula） */
        private String scoreFormulaOverride;
        private Indicator indicator;
        /** /design 合并的值定义 */
        private List<ValueDef> values;
    }

    /** 指标定义（指标库快照） */
    @Data
    public static class Indicator {
        private String indid;
        private String indkey;
        private String scoreformula;
    }

    /** 指标值定义 */
    @Data
    public static class ValueDef {
        private String valuekey;
        private String name;
        /** 3 数字 / 11 选项单选 / 1 文本 / 2 长文本 / 4 日期 / 7 附件 */
        private String valuetype;
        /** R27 佐证值：录入留痕不参与得分（残票判定/无公式单值直取/多计分值判定均排除） */
        private boolean assist;
        private BigDecimal minval;
        private BigDecimal maxval;
        private Integer scale;
        private String unit;
        /** 附件扩展名白名单、必填标记、填写提示、文本长度上限；随 CONFJSON 冻结 */
        private String exnames;
        private String isrequired;
        private String inputtip;
        private Integer validlen;
        /** 新快照辅助元数据已冻结；旧 v4 缺少时结果阶段附件写口明确拒绝，不回读活表 */
        private boolean metaFrozen;
        /** 选项型：[{label,value,score}] */
        private List<OptionDef> options;
    }

    @Data
    public static class OptionDef {
        private String label;
        private String value;
        /** 指标层默认档分（挂接层 MAPJSON 可覆盖） */
        private BigDecimal score;
    }

    /** 引用组的一行外部项目得分（P3 夹具/试算直接给 resolvedScores；P4 做实例解析） */
    @Data
    public static class RefLine {
        private String groupId;
        /** 被引项目 prokey（诊断用） */
        private String prokey;
        /** 被引项目 ID，正式历史实例查询锚点 */
        private String refProjectId;
        /** avg/sum/last/max/min */
        private String instaggr;
        /** skip/zero/block */
        private String missingpolicy;
        private BigDecimal weight;
        /** 解析后的实例根组总分列表（last 需按时序有序） */
        private List<BigDecimal> resolvedScores;
    }

    /** 引用参数定义 */
    @Data
    public static class ParamDef {
        private String key;
        /** 被引项目 ID；等于本项目 ID 时取本人历史周期 */
        private String refProjectId;
        /** zero/block（skip 已取消） */
        private String missingpolicy;
        private String instaggr;
    }

    /** 便捷索引（ensureIndexes 幂等填充；TicketNormalizer 装配期与引擎求值都依赖） */
    public Map<String, Group> groupById;
    public Map<String, List<Unit>> unitsByGroup;
    public Map<String, List<Gitem>> gitemsByGroup;
    /** gitemId → Gitem */
    public Map<String, Gitem> gitemById;

    /** 根组判定：PARENTID 为 null/空白（夹具形态）或 NONE（perf_group 根组真实语义，P2-7） */
    public static boolean isRootGroup(Group g) {
        return g.getParentId() == null || g.getParentId().isBlank() || "NONE".equals(g.getParentId());
    }

    /** 幂等填充便捷索引（装配器构完 scheme 后、规范化票之前必须调一次） */
    public void ensureIndexes() {
        if (groupById != null) {
            return;
        }
        groupById = new LinkedHashMap<>();
        unitsByGroup = new LinkedHashMap<>();
        gitemsByGroup = new LinkedHashMap<>();
        gitemById = new LinkedHashMap<>();
        for (Group g : groups == null ? java.util.List.<Group>of() : groups) {
            groupById.put(g.getId(), g);
        }
        for (Unit u : units == null ? java.util.List.<Unit>of() : units) {
            unitsByGroup.computeIfAbsent(u.getGroupId(), k -> new ArrayList<>()).add(u);
        }
        for (Gitem gi : gitems == null ? java.util.List.<Gitem>of() : gitems) {
            gitemsByGroup.computeIfAbsent(gi.getGroupId(), k -> new ArrayList<>()).add(gi);
            gitemById.put(gi.getId(), gi);
        }
    }
}
