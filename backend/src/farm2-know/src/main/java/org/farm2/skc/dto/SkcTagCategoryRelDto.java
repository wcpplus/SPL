package org.farm2.skc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**标签类别多对多 
 * @author cbtg自动生成  2025-9-4 19:18:19 
 */
@Data
@NoArgsConstructor
public class SkcTagCategoryRelDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
   
    private String ctime;
   
    private String cuserkey;
   
    private String state;
   
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
   
    private String tagid;
   
    private String categoryid;
}