package org.farm2.llm.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**大模型接口 
 * @author cbtg自动生成  2025-2-13 22:00:30 
 */
@Data
@NoArgsConstructor
public class LlmClientDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
   
    private String state;
   
    private String note;
   
    private String etime;
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String name;
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String implclass;
   
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String apikey;
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String baseurl;
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String modelkey;
   
    private Integer tokensize;
   
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String proxyip;
   
    private Integer proxyport;

    private String appkeys;//指令类型，业务功能优先模型
    private String title;
    private String funckey;//模型类型，如：对话模型，向量模型
    private Integer modellevel;//自动选择优先级：组件配置"自动适配"模型时优先选高档接口，取值0:低/1:中/2:高，空值视为0(低)
    private Integer dimensions;//向量尺寸，如1024
    private String enformat;//编码格式，如float
    private String thinkable;//深度思考类型
    private String toolable;//支持工具调用：1支持/0不支持
}