package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 入职办理入参
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class LifecycleOnboardDto {

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String userkey;

    /** 入职日期 yyyyMMdd（同时作为定岗生效日） */
    /** 所属组织机构（必填；账号 ORGID 同步为该机构） */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String orgid;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 8, max = 8, message = "{farm2.validate.template.size}")
    private String eventdate;

    /** 入职岗位（可空；填写则同事务完成定岗，任职变动类型取 changetype） */
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String positionid;

    /** 定岗变动类型：1入职、9初始化；空默认 1入职 */
    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String changetype;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
