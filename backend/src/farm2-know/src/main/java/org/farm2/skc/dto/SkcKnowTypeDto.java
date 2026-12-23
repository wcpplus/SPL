package org.farm2.skc.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**知识分类 
 * @author cbtg自动生成  2025-4-1 16:11:08 
 */
@Data
@NoArgsConstructor
public class SkcKnowTypeDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
   
    private String state;
   
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
   
    private String knowid;
   
    private String typeid;
}