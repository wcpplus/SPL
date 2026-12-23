package org.farm2.social.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**事件消息接收人 
 * @author cbtg自动生成  2026-5-12 21:37:28 
 */
@Data
@NoArgsConstructor
public class EmsgUserDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;

    private String receivertype;

    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String receiverkey;

    private String emsgeventid;

    /**
     * 是否跳过操作人：1-跳过，0-不跳（默认，v0.9.0 起）
     */
    private String skipself;

    private String ctime;
    private String cuserkey;
}