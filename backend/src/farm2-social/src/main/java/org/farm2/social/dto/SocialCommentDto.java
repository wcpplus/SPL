package org.farm2.social.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**评论表 
 * @author cbtg自动生成  2025-4-21 11:09:29 
 */
@Data
@NoArgsConstructor
public class SocialCommentDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
   
    private String cuserkey;
   
    private String state;
   
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
   
    private String ctime;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 2048, message = "{farm2.validate.template.size}")
    private String content;
   
    private Integer upnum;
   
    private Integer downnum;
   
    private String parentid;
   
    private String rid;
   
    private String appid;
   
    private String appmodel;
}