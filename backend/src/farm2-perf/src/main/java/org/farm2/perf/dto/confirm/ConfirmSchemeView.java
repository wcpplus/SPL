package org.farm2.perf.dto.confirm;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 目标确认知情卡只读视图（F1b D-67/D-74，GET confirm-scheme 响应）。
 *
 * <p>语义权威=周期冻结快照（CONFJSON），活表仅补指标说明/填写提示/目标名称等展示件，
 * 中期改方案不影响本卡。整卡零写入、零可评宇宙/回显等评分面概念，服务"签字前知情"。
 * 便捷索引 Map 禁止整体序列化，本类为唯一出库形状。
 *
 * @author farm2-perf
 */
@Data
public class ConfirmSchemeView {

    /** 卡片头部：周期/截止日/两签当前状态/确认模式 */
    private Header header;
    /** 目标空态文案（非 null 表示本方案指标未关联战略目标，targets 必为空） */
    private String targetHint;
    /** D-74 指标反推目标树（命中目标及其祖先链组成的森林，按 SORTCODE 序） */
    private List<TargetNode> targets;
    /**
     * 分区树（2026-11-15 树形改版）：完整保留快照的聚合/评价类叶组两层结构。
     * 聚合组为内部节点；环评组（2）展开评价人→指标项，共评组（4）直接展开指标项。
     * 共评评价人仅作为指标/值的编辑授权标签。无聚合层的老快照此列表即评价类叶组平铺。
     */
    private List<GroupNode> sections;
    /** 全局知情提示（如评价人"以开窗时在职为准"） */
    private List<String> notices;

    /**
     * 组树节点（兼容聚合组、环评组与共评组等快照组型）。
     * 聚合组：section=true、children 非空；
     * 环评组：units 承载评价单元及过滤后的指标；共评组：gitems 直接承载指标及编辑授权标签。
     */
    @Data
    public static class GroupNode {
        private String groupId;
        private String groupName;
        /** 1=聚合组，2=环评组，3=引用组，4=共评组；2/4 可挂评价单元与指标 */
        private String grouptype;
        /** 父组 ID（根聚合组为 NONE） */
        private String parentId;
        /** 组排序码 */
        private Integer sortcode;
        /** 组权重（%，聚合组为其在父聚合下的权重） */
        private BigDecimal weight;
        /** 下级汇总机制中文（加权和/平均/累加…，聚合组用） */
        private String childAggrText;
        /** 组公式原文（聚合组用，无公式为 null） */
        private String formula;
        /** 聚合组子节点（评价组或下级聚合组，按 sortcode 序） */
        private List<GroupNode> children;
        /** 环评组：参与评价的单元（每个单元带评价人解析视图及按填写模式过滤后的指标）；共评组为空 */
        private List<UnitBlock> units;
        /** 共评组：直接挂接的指标项；评价人编辑权限下沉为指标/值上的 editors 标签 */
        private List<GitemBlock> gitems;
    }

    @Data
    public static class Header {
        private String sheetId;
        private String cycleId;
        private String cycleName;
        /** 冻结快照中的考核项目名称；老快照缺字段时为 null */
        private String projectName;
        private String beginDate;
        private String endDate;
        /** 确认截止日 yyyyMMdd，null=不限期 */
        private String confirmDeadline;
        /** 是否已过截止日（deadline 非空且早于服务器当天） */
        private boolean overdue;
        /** 被考核人姓名 */
        private String objName;
        /** 直属上级登录名快照，NONE=无上级 */
        private String mgrKey;
        private String mgrName;
        /** 本人签字位/时间 */
        private String selfConfirm;
        private String selfConfirmTime;
        /** 上级复核位/时间（仅本人模式下 MGRCONFIRM 启动即占位 1、时间恒 null） */
        private String mgrConfirm;
        private String mgrConfirmTime;
        /** 考核表表态 1~9 */
        private String sstate;
        /** true=本人+上级双签，false=仅本人确认 */
        private boolean mgrMode;
    }

    /** 战略目标树节点（四级 1企业/2部门/3岗位/4个人，可跳层） */
    @Data
    public static class TargetNode {
        private String id;
        private String name;
        private String tgtlevel;
        private String parentId;
        /** 目标标签名（由 TAGKEY 解析，缺失标签安全跳过） */
        private List<String> tags;
        private List<TargetNode> children;
    }

    @Data
    public static class UnitBlock {
        private String unitId;
        private String unitName;
        /** 评价人型 1~7 */
        private String evaltype;
        /** 评价人型中文 */
        private String evaltypeText;
        private BigDecimal weight;
        /** 多人评价结果汇总机制中文（平均/中位数/截尾平均/计数占比…，无配置为 null） */
        private String unitAggrText;
        /** 票内指标汇总机制中文（加权求和/平均/累加/自定义公式，无配置为 null） */
        private String itemAggrText;
        /** 1匿名/0实名 */
        private String anonymous;
        /** 解析失败策略中文（跳过/回退直属/转人工） */
        private String failsafeText;
        /** 本单元评价人知情信息 */
        private RaterView rater;
        /** 环评单元指标明细；values 已按 RATABLEJSON 的“填写”白名单过滤；共评不使用本层 */
        private List<GitemBlock> gitems;
    }

    /** 评价人解析知情视图（七型统一，纯展示不吐登录名给匿名单元） */
    @Data
    public static class RaterView {
        /** BUILD 已解析到人/SKIP 跳过/MANUAL 转人工/EXTRACT 数据提取无人工 */
        private String status;
        /** 实名评价人姓名（匿名单元/非 BUILD 为空） */
        private List<String> names;
        /** 统一展示文案：匿名评价人/待 HR 圈定/转人工原因/数据自动提取等 */
        private String displayText;
        /** 失败原因（SKIP/MANUAL 时有值） */
        private String failText;
        /** 1~5/7 型活体解析标记，前端附"以开窗时在职为准" */
        private boolean liveResolution;
    }

    @Data
    public static class GitemBlock {
        private String gitemId;
        private String indkey;
        private String indname;
        /** 指标说明富文本（活表 CONTENT 补展示） */
        private String tipHtml;
        private BigDecimal weight;
        /** 1=动态加行指标 */
        private String dynamicadd;
        /** 共评指标行：至少有一个值可填写的评价人通道名称；环评不使用 */
        private List<String> editors;
        private List<ValueBlock> values;
        /** 跨级加减分/档分/公式等规则知情（无规则为 null） */
        private RuleBlock rule;
    }

    @Data
    public static class ValueBlock {
        private String valuekey;
        private String name;
        /** 3数字/11选项/1文本/2长文本/4日期/7附件 */
        private String valuetype;
        private String valuetypeText;
        /** 1=佐证值（留痕不计分） */
        private boolean assist;
        private String unit;
        private Integer scale;
        private BigDecimal minval;
        private BigDecimal maxval;
        private String inputtip;
        private Integer validlen;
        private String exnames;
        /** 共评值级分工：允许填写本值的评价人通道名称；环评不使用 */
        private List<String> editors;
        /** 选项档（选项型；档分覆盖在 score，null=默认计分） */
        private List<OptionBlock> options;
    }

    @Data
    public static class OptionBlock {
        private String label;
        private String value;
        private BigDecimal score;
    }

    /** 规则知情：公式占位符已转中文标题；档分/加减分配置原文保留用于管理员核对 */
    @Data
    public static class RuleBlock {
        /** 档分覆盖原文 MAPJSON（无则 null） */
        private String mapJson;
        /** 1=带跨级加减分规则 */
        private String veto;
        /** 跨级加减分规则原文 VETOJSON */
        private String vetoJson;
        /** 指标得分公式（已把占位 KEY 转成中文标题）；覆盖公式优先，其次冻结的指标库公式 */
        private String scoreFormula;
        /** 公式来源：挂接覆盖/指标库；无公式时为 null */
        private String scoreFormulaSource;
        /** 无公式时的默认计分说明 */
        private String defaultScoreText;
        /** 动态指标的行聚合方式（含已中文化的自定义行模板）；非动态为 null */
        private String dynamicAggrText;
    }
}
