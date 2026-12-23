package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 考核项目复制 DTO（入参）。
 * <p>
 * 同库单事务整体克隆（P2-详设 §九 冻结设计的落地，补入 F7 后新增定义表）：
 * 新项目名/新 PROKEY 必传且 PROKEY 走全局查重；分类缺省跟随源项目；
 * copyTdata=true 时连环评试算样本（perf_tdata 两表，可能含人员档案）一起克隆，默认不带。
 * 副本恒为草稿态，不复制任何运行时数据（周期/考核表/评分/任务/申诉）与审计日志。
 *
 * @author farm2-perf
 */
@Data
public class PerfProjectCopyDto {

    /** 新项目名称（trim 后必填） */
    @NotBlank
    @Size(max = 256)
    private String name;

    /** 新项目 PROKEY（小写规则+保留词，全局唯一；后端硬校验+查重） */
    @NotBlank
    @Size(max = 64)
    private String prokey;

    /** 副本分类，空/缺省=源项目同分类；NONE=未分类 */
    @Size(max = 32)
    private String categoryid;

    /** 是否同时复制环评试算样本（perf_tdata 两表）；缺省 false，样本启用标记复制后统一重置为未启用 */
    private Boolean copyTdata;
}
