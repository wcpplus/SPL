package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 分组面板编辑入参（显式保存；白名单字段，防"新字段漏加"）。
 * GRPKEY/GROUPTYPE/PARENTID/PROJECTID 锁定不走本口（parentid 走 /move）；
 * WINDJSON/REFGROUPS 随 F4 进白名单（仅评价组可配）；FORMULA/PARAMJSON 随 F5。
 *
 * @author farm2-perf
 */
@Data
public class PerfGroupEditDto {
    @NotBlank
    @Size(max = 256)
    private String name;
    /** 在父聚合组眼中的权重（%），0~100，≤2 位小数；空=未配（按 0+warning）；根组恒强制空 */
    private BigDecimal weight;
    /** 组上限分，空=不限；≥0，≤2 位小数 */
    private BigDecimal maxscore;
    /** 组下限分（R43）：空/0=最低 0 分；负数=允许组分扣到该分；≤2 位小数，不大于上限分 */
    private BigDecimal minscore;
    /** 正向加减分累计上限（R5/F3 ⑦VETO 双线封顶），空=不限；≥0，≤2 位小数 */
    private BigDecimal capplus;
    /** 负向加减分累计上限（绝对值），空=不限；≥0，≤2 位小数 */
    private BigDecimal capminus;
    /** 起始分，≥0，≤2 位小数，空按 0 */
    private BigDecimal initscore;
    /** 下级汇总：weighted_sum 权重加权和（默认）/avg 取平均/sum 累加；formula 随 F5（本期保存拒） */
    @NotBlank
    private String childaggr;
    /** 只读他组 GRPKEY JSON 数组（仅评价组；同项目存在、不含自身；空串/null=无）。
     *  F2c-2：评价窗口改在 perf_eunit.windjson 配置，本 DTO 不再含 windjson */
    private String refgroups;
    /** 单元/子组/引用汇总公式（F5）：childaggr=formula 时必填，§3.2-B 静态校验；切回枚举时清空 */
    private String formula;
    /** 外部参数声明（F5，仅评价组）：[{key,source,prokey,defaultValue,missing}]，空串/null=无 */
    private String paramjson;
    /** 目标位次（同父内上移/下移，1 起）；空=不调整。FarmSortUtils 同组重排，根组忽略 */
    private Integer sortcode;
}
