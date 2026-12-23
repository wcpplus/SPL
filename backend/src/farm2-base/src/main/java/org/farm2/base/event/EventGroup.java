package org.farm2.base.event;

/**
 * 事件对象分组：面向 HR 业务的领域划分，供"事件消息注册"等需要选择事件的功能
 * 收敛选项（先按分组浏览对象，再按对象限定动作）。
 * <p>
 * 新业务域接入时：新增对象类型并在 {@code EventObjectGroups} 归入对应分组即可，
 * 空分组自动不在级联中显示。
 */
public enum EventGroup {
    /**
     * 员工与组织：员工全生命周期、组织机构、岗位/职级/编制（未来：合同）
     */
    EMP_ORG("员工与组织"),
    /**
     * 考勤管理：打卡/补卡、请假、加班、排班
     */
    ATTENDANCE("考勤管理"),
    /**
     * 薪酬绩效：薪资、社保公积金、个税、绩效考核
     */
    PAY_PERF("薪酬绩效"),
    /**
     * 审批与待办：工作流运行期事件（待办/催办/驳回/抄送/结束）
     */
    APPROVAL("审批与待办"),
    /**
     * 系统与知识库：知识库、权限、AI，及表单/流程的设计期事件
     */
    SYSTEM_KB("系统与知识库");

    private final String title;

    EventGroup(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
