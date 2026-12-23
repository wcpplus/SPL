package org.farm2.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**事件日志 
 * @author cbtg自动生成  2026-2-23 18:43:15 
 */
@Data
@NoArgsConstructor
public class EventStatsDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 128, message = "{farm2.validate.template.size}")
    private String actiontype;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 128, message = "{farm2.validate.template.size}")
    private String objtype;
   
    private String ymd;
   
    private String ym;
   
    private String y;
   
    private Integer eventcount;
   
    private String etime;
}