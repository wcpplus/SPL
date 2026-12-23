package org.farm2.base.event.enums;

/**
 * 事件行为类型
 */
public enum F2EActionT {
    ADD("添加"),
    UPDATE("更新"),
    ERROR("错误"),
    REFRESH("数据刷新"),//列表刷新
    UPDATE_PASSWORD("修改密码"),
    DELETE("删除"),
    MOVE("移动"),
    LOGIN("登录"),
    JOIN("收藏"),
    JOIN_UN("取消收藏"),
    LOGOUT("登出"),
    VISITE("访问"),
    SUBMIT_FILE("注册附件"),
    CANCEL_FILE("注销附件"),
    UPDATE_TYPE_KNOW_NUM("分类知识数量变更"),
    EXTEND_FILE("扩展文件转换完成"),
    @Deprecated //退役：授权注册已改为 CurrentController 直接调用，无事件发送点（v0.9.0）；保留以兼容历史解码
    REGIST_DATE("注册系统时间"),//注册licess授权
    RUN("运行"),
    COMMENT("评论"),
    COMMENT_REPLY("回复评论"),
    EVALU("评价"),
    @Deprecated //退役：原工作任务归档动作，无发送点（v0.9.0）；保留以兼容历史解码
    ARCHIVE("归档"),
    @Deprecated //退役：原工作任务发布动作，无发送点（v0.9.0）；保留以兼容历史解码
    PUBLISH("发布"),
    @Deprecated //退役：原工作任务取消发布动作，无发送点（v0.9.0）；保留以兼容历史解码
    UN_PUBLISH("取消发布"),
    @Deprecated //退役：原json题目导入动作，无发送点（v0.9.0）；保留以兼容历史解码
    IMPORT("外部导入"),
    @Deprecated //退役：原答卷提交动作，无发送点（v0.9.0）；保留以兼容历史解码
    SUBMIT("提交"),
    SYNC("同步"),//v0.4.1 企微对接：拉取企微通讯录到本地（ADR 0021 D5.1）
    ONBOARD("入职"),//v0.4.1 员工生命周期：入职办理
    REGULARIZE("转正"),//v0.4.1 员工生命周期：转正
    LEAVE("离职"),//v0.4.1 员工生命周期：离职
    RETIRE("退休"),//v0.4.1 员工生命周期：退休
    PURGE("清理"),//v0.4.1 清空用户全部HR业务数据（审计留痕）
    PROFILE_EDIT("档案维护"),//v0.5.0 用户档案保存
    PROFILE_PUBLISH("模板发布"),//v0.5.0 档案模板发布新版本
    WAIT_USER("人工待办"),//v0.9.0 工作流：人工节点待办生成（新到/追加/转交，来源见参数source）
    STOP("流程终止"),//v0.9.0 工作流：实例被管理员停止
    SHARE("分享"),//v0.9.0 知识分享（原直连消息改事件）
    FINISH("流程完结"),//v0.9.0 流程正常办结
    NOTIFY("预发送通知"),//v0.9.1 通用事件：流程节点与业务均可发（主题/内容由触发方提供）
    EXPIRE("到期"),//v0.16.0 合同到期提醒（CONTRACT.EXPIRE，T-60/T-30 扫描器发出）
    TRANSFER("调岗"),//v0.18.0 员工调岗（farm2-hr；USER.TRANSFER，transfer() 成功路径发出）
    WARN("临期"),//v0.18.0 人工任务临期（farm2-flow；FLOW_TASK.WARN，FlowTaskWarnScanner 发出）
    DUE("超期"),//v0.18.0 人工任务超期（farm2-flow；FLOW_TASK.DUE，FlowTaskWarnScanner 发出）
    ABORT("异常"),//v0.19.0 业务对象异常中止（跨对象复用；首次用于 FLOW_INSTANCE：实例异常退出，试运行不发）
    BIRTHDAY("生日"),//v0.20.0 员工生日提醒（farm2-hr；USER.BIRTHDAY，HrEmpBirthdayRemindScanner 发出，T-7/T-1）
    CHECKIN("打卡"),//v0.0.6 开放平台接入层（farm2-openplatform；OPEN_PLATFORM.CHECKIN，打卡流水事件出口）
    START("启动"),//v0.0.6 F5 绩效周期启动（farm2-perf；PERF_CYCLE.START，审计级）
    WINDOW_OPEN("开窗"),//v0.0.6 F5 评价窗口开窗（farm2-perf；PERF_CYCLE.WINDOW_OPEN，逐评价人）
    CLOSE("关闭"),//v0.0.6 F5 未交评价任务关闭（farm2-perf；PERF_TASK.CLOSE，逐评价人）
    TERMINATE("终止"),//v0.0.6 F5 周期强停（farm2-perf；PERF_CYCLE.TERMINATE，审计级；不复用 STOP 避免"流程终止"歧义）
    INJECT("数据注入"),//v0.0.6 F6-2 外部数据事件入池（farm2-perf；PERF_VALUE.INJECT，F6-3 接 Handle）
    PROXY("代登记"),//v0.0.7 P5-R3 受理台代登记申诉（farm2-perf；PERF_APPEAL.PROXY）
    ASSIGN("分派"),//v0.0.7 P5-R3 申诉分派/改派（farm2-perf；PERF_APPEAL.ASSIGN，R3b 启用发送点）
    //P5-R4c 绩效结果七身份（farm2-perf；PERF_RESULT.*，全 AUDIT 级，命中结果规则后派发，文案只建议不冒称人事动作）
    BONUS_COEF("奖金系数"),
    SALARY_STEP("调薪档"),
    PROMO_FREEZE("晋升冻结"),
    PIP("绩效改进"),
    DEMOTE("降岗"),
    DISMISS("解聘"),
    HONOR("荣誉"),
    //P8-2 绩效周期阶段进入事件（farm2-perf；PERF_CYCLE.*，全 NORMAL 级广播，携带花名册名单）
    CONFIRM_ENTER("进入确认"),    //P8-2 周期启动进入目标确认（cstate=2）
    EXECUTION_ENTER("进入执行"),  //P8-2 进入执行中（cstate=3，五入口收口）
    EVAL_ENTER("进入评价"),       //P8-2 首次开窗进入评价中（cstate=4）
    CALIBRATION_ENTER("进入校准"),//P8-2 评价收口生成基线进入校准（cstate=5）
    PUBLICITY_ENTER("进入公示"),  //P8-2 进入公示/申诉窗口开放（cstate=6）
    CYCLE_PUBLISH("周期发布"),    //P8-2 正式发布（cstate=7；新造动作，不复用 @Deprecated PUBLISH）
    //P8-4 目标确认任务派活（farm2-perf；PERF_CYCLE.CONFIRM_TASK，员工+双签经理 union 名单）
    CONFIRM_TASK("确认任务")
    ;

    private String title;

    F2EActionT(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
