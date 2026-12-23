package org.farm2.social.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 事件消息规则
 *
 * @author cbtg自动生成  2026-5-12 21:35:52
 */
@Data
@NoArgsConstructor
public class EmsgEventDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法

    private String id;

    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String name;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 128, message = "{farm2.validate.template.size}")
    private String objecttype;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 128, message = "{farm2.validate.template.size}")
    private String actiontype;
    //允许留空：标题留空时通知兜底事件主题
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String msgtitle;
    //允许留空：内容留空时通知兜底事件描述；两者均空且事件无描述则不发送
    @Size(min = 0, max = 65535, message = "{farm2.validate.template.size}")
    private String msgcontent;


    private List<EmsgUserDto> users;
}