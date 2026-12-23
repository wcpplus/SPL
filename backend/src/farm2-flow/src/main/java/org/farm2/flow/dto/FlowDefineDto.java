package org.farm2.flow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 流程定义新增/修改入参
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class FlowDefineDto {

    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 128, message = "{farm2.validate.template.size}")
    private String name;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,63}$", message = "流程标识须为大写字母开头的字母/数字/下划线(2~64位)")
    private String flowkey;

    /** 发起范围：0全体、1角色、2HR岗位 */
    @Pattern(regexp = "^[012]$", message = "发起范围类型非法")
    private String scopetype;

    /** 发起范围目标（JSON 数组） */
    @Size(min = 0, max = 2048, message = "{farm2.validate.template.size}")
    private String scopekeys;

    /** 发起资格-任职状态码逗号串（0未入职/1试用/2正式/3离职/4退休）；空串=不限制 */
    @Pattern(regexp = "^$|^[0-4](,[0-4])*$", message = "任职状态配置非法（仅允许 0~4 状态码逗号串）")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String empstatus;

    /** 实例标题模板 */
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String titletpl;

    /** 所属分类 flow_category.ID，无关联填 NONE */
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String categoryid;

    /** 流程卡片图标：Element Plus 图标组件名（PascalCase），空=前端按名称启发式 */
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String icon;

    /** 业务类型（UI 标签；门户 HR 待办分组用），逗号分隔内置枚举 key（onboard/regular/leave）；空=普通流程。服务端白名单校验+规范化 */
    @Size(min = 0, max = 128, message = "{farm2.validate.template.size}")
    private String portalTypes;

    /** 发起前展示介绍页：1展示/0不展示（默认） */
    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String startintro;

    /** 排序号（发起中心/快捷发起同分类组内升序，越小越靠前） */
    private Integer sortcode;

    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
