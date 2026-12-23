package org.farm2.aiflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**智能应用 
 * @author cbtg自动生成  2026-3-7 11:49:06 
 */
@Data
@NoArgsConstructor
public class AiflowAppDto {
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
   
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String keyid;
   
    @Size(min = 0, max = 65535, message = "{farm2.validate.template.size}")
    private String flowjson;

    private String imgid;
    private Integer sortcode;
}