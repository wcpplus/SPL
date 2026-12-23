package org.farm2.flow.domain;

import lombok.Data;

/**
 * 流程业务分组（UI 标签"业务类型"，即流程定义 portalTypes 的动态来源；
 * v0.0.5 起取代写死枚举 FlowPortalTypeEnum）。对应表 flow_biztype。
 * <p>
 * 流程定义 flow_define.PORTALTYPES 逗号串存本表 TYPEKEY（FIND_IN_SET 匹配）；
 * ISSYS=1 为系统保留行（onboard/regular/leave 种子）：禁删、TYPEKEY 锁定，但可禁用/改名/改样式。
 *
 * @author SPL
 */
@Data
public class FlowBiztype {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1启用、0禁用（禁用=关闭新入口：不可新打标/不可直启/驾驶舱不出组；存量标签保留显示） */
    private String state;
    /** 描述（门户待办分组副标题等展示用） */
    private String note;
    /** 分组名称 */
    private String name;
    /** 分组标识（小写字母开头的字母/数字/下划线 2~32 位；全局唯一，创建后不可改） */
    private String typekey;
    /** Element Plus 图标组件名（PascalCase，如 Promotion）；空=门户用兜底图标 */
    private String icon;
    /** 级别：URGENT紧急/IMPORTANT重要/NORMAL普通（门户待办组徽标） */
    private String plevel;
    /** 1系统保留（种子，禁删）、0自建（有流程引用时禁删） */
    private String issys;
    /** 排序号（位次制，作用域=全表，1 起连续） */
    private Integer sortcode;
}
