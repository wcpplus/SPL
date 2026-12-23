package org.farm2.skc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**系统标签 
 * @author cbtg自动生成  2025-2-11 15:32:01 
 */
@Data
@NoArgsConstructor
public class SkcTagDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
    private String id;
   
    private String ctime;
   
    private String etime;
   
    private String euserkey;
   
    private String cuserkey;

    private String categoryId;
   
    private String state;
   
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String name;
   
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String tagkey;
   
    private Integer sortcode;
   
    private String haspop;
   
    private String hastemt;
    private String imgid;
}