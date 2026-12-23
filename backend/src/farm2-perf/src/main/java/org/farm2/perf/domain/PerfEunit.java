package org.farm2.perf.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 评分单元（P2-F3）：评价人解析通道+单元内聚合配置，挂在评价类叶组（环评组 GROUPTYPE=2 / 共评组 4）下。
 * 对应表 perf_eunit；PROJECTID 按 GROUPID 查组冗余回填（uk 物理可建，/design 按项目全量）。
 * UNITKEY 小写法+黑名单，项目内唯一且与 GRPKEY 跨表联合查重，创建后锁定。
 *
 * @author farm2-perf
 */
@Data
public class PerfEunit {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 所属项目（按 GROUPID 查组冗余回填） */
    private String projectid;
    /** 所属评价类叶组（单元只挂环评组 2 / 共评组 4） */
    private String groupid;
    /** 单元 key（小写规则+保留词），项目内唯一，创建后锁定 */
    private String unitkey;
    /** 单元名（如：自评、直属领导评） */
    private String name;
    /** 评价人解析型：1本人、2直属上级、3上级某岗位、4上级某职务、5指定人、6 360评价人组、7数据提取 */
    private String evaltype;
    /** 评价人引用 JSON（七型结构见 PerfEvalRefUtils；1/2 存 NONE，6={raterGroupId,name}，7 含 name） */
    private String evalref;
    /** 解析失败降级：1跳过、2回退直属上级、3转人工；6/7 型只许 1/3 */
    private String failsafe;
    /** 只读回显（P2-13）：同评价组位次在本单元之前的单元 UNITKEY JSON 数组（不可含自身/后排） */
    private String showunits;
    /** 单元内聚合：avg/trimmean/median/count_ratio（expr: 自定义随 F5/P3） */
    private String unitaggr;
    /** 票内汇总（P4-F0 从 perf_group 下沉：组内多指标→本单元一张票分）：weighted_sum/avg/sum/formula */
    private String itemagg;
    /** 指标汇总公式（ITEMAGG=formula 生效；P4-F0 从组下沉）：多指标→一张票分 */
    private String formulaItem;
    /** 匿名评价：1匿名、0实名；1/2/5 型禁用强制 0 */
    private String anonymous;
    /** 单元权重（%），下级汇总=加权综合时生效；NULL 按 0 出 warning；单单元组默认 100 */
    private BigDecimal weight;
    /**
     * 字段级共填（P2-17/P2-26）：{gitemId:{values[]}}=本单元填写宇宙；缺省=独立填写全值可评。
     * F4b 起开放读写（评价人单元弹窗配置+删挂接同事务清理本键）。
     */
    private String ratablejson;
    /**
     * 回显字段（P4-echo，2026-11-03）：{gitemId:{values[]}}=填表时只读看到前排单元的值（全类型）。
     * 与 ratablejson 独立、可重叠；SHOWUNITS 为空时必空；引擎按源单元分组装配 echoRows。
     */
    private String showvaluejson;
    /** 锁行（P4-echo）：1=动态指标禁增删行，仅在回显源行上操作（跨单元按行序号对齐） */
    private String showrowlock;
    /**
     * 评价窗口（F2c-1 从评价组下沉）：{"start":"D-5","end":"D+10"} 相对考核结束日的天偏移；
     * null=不自动建行，管理员手动建窗。周期启动时物化为 perf_cycle_window 待开行（F2c-2 接线）。
     */
    private String windjson;
    /** 位次（作用域=GROUPID 同组内） */
    private Integer sortcode;
}
