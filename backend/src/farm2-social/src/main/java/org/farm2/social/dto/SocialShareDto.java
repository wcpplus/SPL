package org.farm2.social.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**链接分享 
 * @author cbtg自动生成  2025-4-22 14:57:29 
 */
@Data
@NoArgsConstructor
public class SocialShareDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
   
    private String ctime;
   
    private String state;
   
    private String cuserkey;
   
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
   
    private String appid;
   
    private String appmodel;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String name;
   
    private String sharetype;
   
    private Integer sharelive;
   
    private Integer visitnum;
   
    private String sharekey;
   
    private String sharesecret;
}