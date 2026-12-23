package org.farm2.flow.enums;

/**
 * 流程业务分组系统保留种子（flow_biztype.ISSYS=1：禁删、TYPEKEY 锁定、可禁用）。
 * <p>
 * 由原写死枚举 FlowPortalTypeEnum 三值迁徙而来（v0.0.5 动态化），key 不变故存量
 * flow_define.PORTALTYPES 零迁移。HR 驾驶舱"发起入职"直启、"转正待处理"KPI、
 * 模板包安装检测按本枚举 key 硬引用；种子被禁用时消费端降级（计数归 0/回退发起中心），
 * 启动期检测到分组表为空会自动按本枚举补种（正常由增量 SQL 种入，自愈为双保险）。
 *
 * @author SPL
 */
public enum FlowBiztypeSeedEnum {

    /** 入职审批 */
    ONBOARD("onboard", "入职审批", "URGENT", 1, "新员工入职流程待审批"),
    /** 转正审批 */
    REGULAR("regular", "转正审批", "IMPORTANT", 2, "员工转正审批待处理"),
    /** 离职办理 */
    LEAVE("leave", "离职办理", "NORMAL", 3, "员工离职流程待处理");

    /** 存储值（小写，落库 flow_biztype.TYPEKEY；flow_define.PORTALTYPES 逗号串引用） */
    private final String key;
    /** 默认名称（种入后管理员可改） */
    private final String name;
    /** 级别（URGENT紧急/IMPORTANT重要/NORMAL普通） */
    private final String plevel;
    /** 默认排序号 */
    private final int sortcode;
    /** 默认描述（门户待办分组副标题） */
    private final String note;

    FlowBiztypeSeedEnum(String key, String name, String plevel, int sortcode, String note) {
        this.key = key;
        this.name = name;
        this.plevel = plevel;
        this.sortcode = sortcode;
        this.note = note;
    }

    public String getKey() {
        return key;
    }

    public String getName() {
        return name;
    }

    public String getPlevel() {
        return plevel;
    }

    public int getSortcode() {
        return sortcode;
    }

    public String getNote() {
        return note;
    }
}
