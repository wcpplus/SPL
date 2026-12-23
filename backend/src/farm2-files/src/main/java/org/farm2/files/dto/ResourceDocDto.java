package org.farm2.files.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 富文档
 *
 * @author cbtg自动生成  2026-1-23 15:12:38
 */
@Data
@NoArgsConstructor
public class ResourceDocDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法

    private String id;

    private String ctime;

    private String etime;

    private String euserkey;

    private String cuserkey;

    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String name;

    private String appid;

    private String appmodel;

    private String fileid;
    private String html;
}