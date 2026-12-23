package org.farm2.perf.engine.model;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 算分留痕（R47）：单个树节点（指标项/样本票/评价单元/分组）本次求值的可审计过程。
 * 试算（trycalc/trygrade）随 EngineOutput 带出，供测试抽屉点分数下钻；
 * 正式批算可关 traceEnabled 不产出，零构串成本。
 *
 * <p>四类节点的定位字段：group=groupId；unit=unitId；ticket=unitId+seq；item=unitId+seq+gitemId。
 *
 * @author farm2-perf
 */
@Data
public class CalcTrace {

    /** 阶段：item 指标项 / ticket 样本票 / unit 评价单元 / group 分组 */
    private String stage;

    private String groupId;
    private String unitId;
    /** 票在单元内序号（0 起；ticket/item 阶段有值） */
    private Integer seq;
    /** 挂接指标 ID（item 阶段有值） */
    private String gitemId;

    /**
     * 机制键：
     * item：direct_number（数字直录）/option_map（选项映射档分）/score_formula（指标得分公式）/
     *       row_expr（动态行模板）/row_aggr（动态行裸聚合）/none（无计分值）；
     * ticket/unit/group：weighted_sum/avg/sum/formula，unit 另含 median/trimmean/count_ratio。
     */
    private String mechanism;
    /** 机制中文名（弹窗直显） */
    private String mechanismName;

    /** 公式原文（公式类机制：score_formula/row_expr/formula） */
    private String formula;
    /** 实例化公式：占位符替换为本次实际取值，缺失坐标显〈未出分〉 */
    private String formulaBound;
    /** R47 补：非公式机制的原始公式（变量坐标形式，如 ({grp.a.total}×{grp.a.weight})÷({grp.a.weight})）；单元层=数学定义式 */
    private String formulaTemplate;
    /** 引擎生成算式（非公式机制，代入本次取值，如 (80×60+90×40)÷100=84） */
    private String expression;

    /** 参与成员（实际进入本次求值的变量/子节点） */
    private List<Member> members = new ArrayList<>();
    /** 处理步骤时间线（聚合→初始分→系数→规则→钳制→取整，按发生序） */
    private List<Step> steps = new ArrayList<>();
    /** 备注（降级/执行失败原因等） */
    private List<String> notes = new ArrayList<>();

    /** 本节点最终分（null=未出分） */
    private BigDecimal score;

    @Data
    public static class Member {
        /** 展示名（指标名/单元名/组名/值名） */
        private String name;
        /** 变量坐标原文（如 {grp.g005.total}、{ind.ia}），非公式机制可空 */
        private String token;
        /** 实际取值（missing=true 时为 null） */
        private BigDecimal value;
        /** 权重（百分制；无权重语义为 null） */
        private BigDecimal weight;
        /** true=引用存在但本次未出分/缺失 */
        private boolean missing;
    }

    @Data
    public static class Step {
        /** 动作键：aggregate/init/coef/rule_setto/rule_add/clamp_min/clamp_max/round */
        private String act;
        /** 人话描述（弹窗直显） */
        private String text;
        /** 动作前值（首步聚合前为 null） */
        private BigDecimal before;
        /** 动作后值 */
        private BigDecimal after;
    }
}
