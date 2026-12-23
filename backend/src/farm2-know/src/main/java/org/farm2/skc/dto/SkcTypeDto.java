package org.farm2.skc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 知识分类
 *
 * @author cbtg自动生成  2025-4-1 10:04:12
 */
@Data
@NoArgsConstructor
public class SkcTypeDto {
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
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String name;
    private Integer sortcode;
    private String parentid;
    private String treecode;
    private Integer knownum;
    private String sortmodel;
    private String viewmodel;
    private String stylekey;
    private String imgid;
}