package org.farm2.aiflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**智能组件 
 * @author cbtg自动生成  2026-3-9 12:11:46 
 */
@Data
@NoArgsConstructor
public class AiflowAppComponentDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
   
    private String ctime;
   
    private String etime;
   
    private String euserkey;
   
    private String cuserkey;
   
    private String state;
   
    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String name;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 2048, message = "{farm2.validate.template.size}")
    private String classkey;
   
    @Size(min = 0, max = 65535, message = "{farm2.validate.template.size}")
    private String paras;
   
    private Integer sucnum;
   
    private Integer errnum;
   
    private String appid;

   /**
    * 所属应用名称（展示层字段，不入库）
    * 由 AiflowAppComponentController.queryAll 在返回前批量 JOIN 查询并填充；
    * 用于"从同类型组件复用"抽屉列表展示该组件属于哪个智能应用。
    * appid 为空（全局组件）时为 null，前端显示"全局组件"占位。
    */
   private String appname;
}