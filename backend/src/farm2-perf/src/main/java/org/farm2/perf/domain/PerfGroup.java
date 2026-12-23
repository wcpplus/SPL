package org.farm2.perf.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 项目内分组树：聚合组（GROUPTYPE=1）/环评组（2）/引用组（3）/共评组（4，F7）。
 * 对应表 perf_group；每项目恰一个根组（PARENTID='NONE'，GRPKEY 固定 g001（R28），
 * 建项目同事务生成，不可删/移/改型，WEIGHT 恒 NULL）。
 * 所有树查询/移动/排序必须带 PROJECTID 谓词（防跨项目重排）。
 *
 * @author farm2-perf
 */
@Data
public class PerfGroup {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 所属项目 */
    private String projectid;
    /** 父组 ID，根组填 NONE */
    private String parentid;
    /** 树路径码（项目内祖先ID链拼接，每节 32 位） */
    private String treecode;
    /** 位次（作用域=同父组） */
    private Integer sortcode;
    /** 分组 key（小写规则+保留词），项目内唯一，创建后锁定 */
    private String grpkey;
    /** 分组名（根组默认"总分"，可改名） */
    private String name;
    /** 组类型：1聚合组、2环评组、3引用组、4共评组（F7）；根组恒 1 */
    private String grouptype;
    /** 在父聚合组眼中的权重（%）；根组恒 NULL；NULL 按 0 入合计并出 warning */
    private BigDecimal weight;
    /** 组上限分，NULL=不限 */
    private BigDecimal maxscore;
    /** 组下限分（R43）：默认 0=最低 0 分不倒扣；配负数=允许组分扣到该分（扣分业务）；与上限分组成允许区间 */
    private BigDecimal minscore;
    /** 正向加减分累计上限（R5/F3 ⑦VETO 双线封顶），NULL=不限 */
    private BigDecimal capplus;
    /** 负向加减分累计上限（绝对值；R5/F3），NULL=不限 */
    private BigDecimal capminus;
    /** 起始分 */
    private BigDecimal initscore;
    /** 单元/子组/引用汇总公式（CHILDAGGR=formula 生效：评价组=单元汇总、聚合组=子组汇总、引用组=引用行汇总；F5；P2 静态校验 P3 执行） */
    private String formula;
    /** 下级汇总（P2-16）：weighted_sum 权重加权和（默认）/avg 取平均/formula 公式（F5）。
     *  票内汇总 ITEMAGG/FORMULAITEM 已于 P4-F0 下沉到 perf_eunit */
    private String childaggr;
    /** 只读他组 GRPKEY JSON 数组；仅评价组（F2c-2 起评价窗口已下沉 perf_eunit.WINDJSON） */
    private String refgroups;
    /** 外部参数声明数组 JSON；声明位=评价组，项目级命名空间（P2-12） */
    private String paramjson;
}
