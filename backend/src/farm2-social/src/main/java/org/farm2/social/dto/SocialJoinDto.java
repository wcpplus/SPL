package org.farm2.social.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**用户收藏 
 * @author cbtg自动生成  2025-4-24 10:15:10 
 */
@Data
@NoArgsConstructor
public class SocialJoinDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
   
    private String ctime;
   
    private String state;
   
    private String cuserkey;
   
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
   
    private String appid;
   
    private String appmodel;
}