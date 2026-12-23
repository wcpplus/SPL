package org.farm2.flow.domain;

import lombok.Data;

/**
 * 流程定义（一行=一个可被业务发起的流程；业务按 FLOWKEY 发起，如 HR_TRANSFER_APPLY）
 * 对应表 flow_define。
 *
 * @author SPL
 */
@Data
public class FlowDefine {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1启用、0停用（停用不影响在途实例）、9删除 */
    private String state;
    private String note;
    /** 流程名称 */
    private String name;
    /** 流程标识，全局唯一，创建后不可改 */
    private String flowkey;
    /** 发起范围：0全体、1角色、2HR岗位 */
    private String scopetype;
    /** 发起范围目标（JSON 数组：角色 key 或 HR 岗位 id；SCOPETYPE=0 时为空） */
    private String scopekeys;
    /** 发起资格-任职状态码逗号串（0未入职/1试用/2正式/3离职/4退休；空=不限制），与发起范围是"与"关系 */
    private String empstatus;
    /** 实例标题模板（占位符从上下文取值，如 {sys.starterName}的请假申请-{days}天） */
    private String titletpl;
    /** 所属分类 flow_category.ID，无关联填 NONE */
    private String categoryid;
    /** Element Plus 图标组件名（PascalCase，如 Promotion）；空=前端按名称启发式 */
    private String icon;
    /** 业务类型（UI 标签；门户 HR 待办分组用），逗号分隔内置枚举 key（onboard/regular/leave）；空=普通流程 */
    private String portalTypes;
    /** 发起前展示介绍页：1展示/0不展示（默认；介绍页=流程图+基本信息+描述，定义级开关不进版本快照） */
    private String startintro;
    /** 排序号（发起中心/快捷发起同分类组内升序，越小越靠前，同号按创建时间递补） */
    private Integer sortcode;
}
