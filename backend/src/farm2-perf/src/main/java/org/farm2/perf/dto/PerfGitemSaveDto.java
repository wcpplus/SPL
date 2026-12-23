package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 挂接指标新建/编辑统一入参（P2-F4a；创建与编辑同一配置抽屉）。
 * <p>
 * 新建：groupid/indid 必填（挂接只挂评价组，同组同指标唯一 uk(GROUPID,INDID)，创建后 INDID 锁定——
 * "换指标"=删行重挂）；编辑：groupid/indid 由路径 id 对应已存行决定，入参里这两个字段忽略。
 * sortcode 仅编辑可带（非空=目标位次，同组 FarmSortUtils 重排；新建落末位）。
 * <p>
 * F4b 开放字段（2026-10-29）：mapjson/veto+vetojson。
 * MAPJSON 恒空（批量挂接默认行）不校验，提供即全量校验（档分必填+活选项全覆盖，P2-24/25）；
 * VETO 空=0，关闭态对应 JSON 强制空。
 *
 * @author farm2-perf
 */
@Data
public class PerfGitemSaveDto {
    /** 所属评价组（新建必填；编辑忽略） */
    @Size(max = 32)
    private String groupid;
    /** 指标 ID（新建必填，仅 STATE=1 指标可挂；编辑忽略） */
    @Size(max = 32)
    private String indid;
    /** 组内权重（%）0~100，≤2 位小数；空=未配（按 0 出 warning） */
    private BigDecimal weight;
    /** 动态加行 1/0；=1 时 aggrfunc 必填 */
    @NotBlank
    @Size(max = 1)
    private String dynamicadd;
    /** 动态行聚合 sum/avg/max/min（expr: 本批拒收）；dynamicadd=0 时强制空 */
    private String aggrfunc;
    /** 三级目标值 {valuekey:{base,target,stretch}}，仅数字型值；空串/null=无 */
    private String targetjson;
    /** 选项档分覆盖 {valuekey:{opt_value:{score,bars}}}（F4b；空=未配走指标默认档分，F6 兜底） */
    private String mapjson;
    /** 否决开关 1/0（F4b；空=0） */
    private String veto;
    /** 否决配置（F4b §5.5 分数操作模型；veto=1 必填） */
    private String vetojson;
    /** R13 挂接级得分公式覆盖（P3-F2）：非空=本挂接专用，空=用指标库公式；≤2048 */
    @Size(max = 2048)
    private String scoreformula;
    /** 目标位次（1 起）；仅编辑非空时同组重排 */
    private Integer sortcode;
}
