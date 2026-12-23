package org.farm2.llm.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**模型角色 
 * @author cbtg自动生成  2025-3-5 11:20:07 
 */
@Data
@NoArgsConstructor
public class LlmClientRoleDto {
    //@RegExValidator(type = ValidType.loginName)//自定义校验方法
   
    private String id;
   
    private String rolekey;
   
    private String rolename;
   
    private String clientid;
}