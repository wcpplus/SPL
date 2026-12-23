package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 战略目标
 *
 * @author farm2-perf
 */
@Data
@NoArgsConstructor
public class PerfTargetDto {

    private String id;

    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String parentid;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String name;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String tgtlevel;

    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String orgid;

    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String postid;

    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String ownerkey;

    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String cycletype;

    @Size(min = 0, max = 8, message = "{farm2.validate.template.size}")
    private String begindate;

    @Size(min = 0, max = 8, message = "{farm2.validate.template.size}")
    private String enddate;

    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String visrange;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String tags;

    private String content;

    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;

    /** 排序号（位次制，作用域=同级）：≥1 目标位次，0/缺省排末尾 */
    private Integer sortcode;

    /** 变更原因（触版本字段变更时必填；仅编辑用，不落 perf_target 列） */
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String reason;

    /** 绑定对象名称（非表列；详情回填：2机构名/3岗位名/4人员名，其他层级空） */
    private String bindName;

    /** 直属绑定指标数（非表列；详情回填，不累计子孙） */
    private Integer indicatorCount;
}
