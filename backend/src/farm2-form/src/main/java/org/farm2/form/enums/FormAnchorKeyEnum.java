package org.farm2.form.enums;

/**
 * 表单锚点 KEY 注册表：具有特殊业务意义的表单绑定标识。
 * <p>
 * 锚点 KEY 是代码级契约——消费方（HR 档案、将来的工作流等）在后端按此 KEY 绑定表单定义，
 * 与消费代码同源共演进，故注册清单写死在本枚举而非数据库。
 * 业务模块引用：HrEmpProfileServiceImpl.PROFILE_FORM_KEY = HR_EMP_PROFILE.name()。
 *
 * @author SPL
 */
public enum FormAnchorKeyEnum {
    /** 员工档案：用户管理-档案编辑/详情展示，farm2-hr 按此 KEY 绑定 */
    HR_EMP_PROFILE("员工档案", "HR 员工档案表单。用户管理列表「档案」编辑窗与用户详情档案面板按此 KEY 取表单定义渲染；由 farm2-hr 绑定，种子数据预置");

    private final String title;
    private final String note;

    FormAnchorKeyEnum(String title, String note) {
        this.title = title;
        this.note = note;
    }

    public String getTitle() {
        return title;
    }

    public String getNote() {
        return note;
    }
}
