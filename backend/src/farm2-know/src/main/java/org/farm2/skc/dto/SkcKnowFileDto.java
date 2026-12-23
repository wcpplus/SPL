package org.farm2.skc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**知识附件 
 * @author cbtg自动生成  2025-2-4 12:19:26 
 */
@Data
@NoArgsConstructor
public class SkcKnowFileDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
   
    private String fileid;
   
    private String knowid;
   
    private String versionid;
   
    private String type;
    private String exname;
    private String mark;
}