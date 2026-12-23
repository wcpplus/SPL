package org.farm2.base.event.enums;

/**
 * 事件对象类型
 */
public enum F2EObjectT {
    USER("用户"),
    ORG("组织机构"),
    @Deprecated //退役：无事件发送点（v0.9.0）；保留以兼容历史解码
    PARAMETER("参数"),
    @Deprecated //退役：无事件发送点（v0.9.0）；保留以兼容历史解码
    ACTIONS("权限菜单"),
    FILE("附件"),
    KNOW("知识"),
    KNOW_VERSION("知识版本"),
    TYPE("知识分类"),
    TYPE_TAG("分类标签"),//在分类上绑定的标签
    ERROR("错误"),
    TAG("标签"),
    LLM_CLIENT("AI模型客户端"),
    @Deprecated //退役：无事件发送点（v0.9.0）；保留以兼容历史解码
    OTHER("其他"),
    SCHEDULED_TASK("定时任务"),
    PERMISSION("业务授权"),
    SKC_OBJ("未知对象"),
    AI("智能助手"),
    @Deprecated //退役：档案模板已演进为通用表单 FORM_VERSION，无事件发送点（v0.9.0）
    HR_PROFILE_TEMPLATE("档案模板"),//v0.5.0 用户档案模板
    FORM_VERSION("表单版本"),//v0.6.0 通用表单引擎（farm2-form）
    FLOW_INSTANCE("流程实例"),//v0.9.0 工作流运行时（farm2-flow）
    FLOW_TASK("流程任务"),//v0.18.0 人工任务预警（farm2-flow；FLOW_TASK.WARN/DUE）
    SYSTEM("系统"),//v0.9.1 通用/技术类对象（跨业务域；SYSTEM.NOTIFY 预发送通知）
    CONTRACT("合同"),//v0.16.0 劳动合同台账（farm2-hr；CONTRACT.EXPIRE 到期提醒）
    TARGET("目标"),//v0.0.6 绩效目标（farm2-perf；TARGET.UPDATE 实质变更提醒下游复核）
    PERF_CYCLE("绩效周期"),//v0.0.6 F5 扫描器（farm2-perf；周期启动/开窗/终止）
    PERF_TASK("绩效评价任务"),//v0.0.6 F5 扫描器（farm2-perf；催办/未交关闭，逐评价人）
    PERF_VALUE("绩效数据值"),//v0.0.6 F6-2 数据注册事件入口（farm2-perf；INJECT 外部事件入池，F6-3 接 Handle）
    PERF_APPEAL("绩效申诉"),//v0.0.7 P5-R3 申诉工单（farm2-perf；提交/代登记/分派/办结/终止五身份）
    PERF_RESULT("绩效结果"),//v0.0.9 P5-R4c 结果规则命中事件（farm2-perf；奖金系数/调薪/冻结晋升/PIP/降岗/解聘/荣誉七动作）
    PERF_INTERVIEW("绩效点评面谈"),//P8-4 点评面谈任务（farm2-perf；ASSIGN 派活/FINISH 完成告知）
    OPEN_PLATFORM("开放平台"),//v0.0.6 开放平台接入层（farm2-openplatform；OPEN_PLATFORM.CHECKIN 打卡流水事件出口）
    ;
    private String title;

    F2EObjectT(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
