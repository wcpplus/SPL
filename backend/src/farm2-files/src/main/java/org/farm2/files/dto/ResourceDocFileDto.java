package org.farm2.files.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**富文档附件 
 * @author cbtg自动生成  2026-1-23 15:12:29 
 */
@Data
@NoArgsConstructor
public class ResourceDocFileDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
   
    private String fileid;
   
    private String type;
   
    private String exname;
   
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String mark;
   
    private String docid;
   
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
   
    private String name;
}