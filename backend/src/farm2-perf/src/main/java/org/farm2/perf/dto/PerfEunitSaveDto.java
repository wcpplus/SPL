package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 评分单元新建/编辑统一入参（2026-10-26 真机拍板：创建一步填全，创建与修改同一弹窗）。
 * <p>
 * 新建：groupid/unitkey 必填（单元挂评价组，UNITKEY 项目内唯一且与 GRPKEY 跨表查重，创建后锁定）；
 * 编辑：groupid/unitkey 由路径 id 对应已存行决定，入参里这两个字段忽略。
 * sortcode 仅编辑可带（非空=目标位次，同组 FarmSortUtils 重排；新建落末位）。
 *
 * @author farm2-perf
 */
@Data
public class PerfEunitSaveDto {
    /** 所属评价组（新建必填；编辑忽略） */
    @Size(max = 32)
    private String groupid;
    /** 单元 key（新建必填，小写规则+保留词；编辑忽略） */
    @Size(max = 16)  // R28 长度上限
    private String unitkey;
    @NotBlank
    @Size(max = 128)
    private String name;
    /** 评价人解析型 1~7 */
    @NotBlank
    @Size(max = 2)
    private String evaltype;
    /** 评价人引用 JSON（七型结构，见 PerfEvalRefUtils） */
    private String evalref;
    /** 解析失败降级：1跳过 2回退直属上级 3转人工；6/7 型只许 1/3 */
    @NotBlank
    private String failsafe;
    /** 只读回显 UNITKEY JSON 数组（同评价组、位次在本单元之前、不含自身）；空串/null=无 */
    private String showunits;
    /** 单元内聚合 avg/trimmean/median/count_ratio */
    @NotBlank
    private String unitaggr;
    /** 票内汇总（指标→本单元票）：weighted_sum/avg/sum/formula；空按 weighted_sum */
    private String itemagg;
    /** 指标汇总公式（itemagg=formula 必填）；空串/null=无 */
    private String formulaItem;
    /** 匿名 1/0；1/2/5 型强制 0 */
    @NotBlank
    @Size(max = 1)
    private String anonymous;
    /** 单元权重（%）0~100，≤2 位小数；空=未配（按 0 出 warning）；新建时组内首个单元默认 100 */
    private BigDecimal weight;
    /** 字段级共填 {gitemId:{values[]}}=本单元填写宇宙（F4b 起开放读写；空串/null=独立填写全值可评） */
    private String ratablejson;
    /** 回显字段 {gitemId:{values[]}}（P4-echo：只读看前排，全类型，与 ratablejson 独立可重叠；空串/null=无） */
    private String showvaluejson;
    /** 锁行 1/0（P4-echo：动态指标禁增删行；置 1 必须配 SHOWUNITS）；空按 0 */
    private String showrowlock;
    /**
     * 评价窗口（F2c-1 从评价组下沉）：{"start":"D-5","end":"D+10"} JSON 串，
     * 相对考核结束日 D±N；空串/null=不配窗（不自动建行，管理员手动建窗）
     */
    private String windjson;
    /** 目标位次（1 起）；仅编辑非空时同组重排 */
    private Integer sortcode;
}
