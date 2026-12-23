package org.farm2.base.event.registry;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.EventDefinition;
import org.farm2.base.event.EventGroup;
import org.farm2.base.event.EventKey;
import org.farm2.base.event.EventLevel;
import org.farm2.base.event.EventParamSpec;
import org.farm2.base.event.dto.EventCascadeActionDto;
import org.farm2.base.event.dto.EventCascadeGroupDto;
import org.farm2.base.event.dto.EventCascadeObjectDto;
import org.farm2.base.event.dto.EventParamMetaDto;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.enums.F2EParamT;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 事件定义注册表：全系统唯一事件目录。
 * <p>
 * 每个实际使用的 (对象类型, 动作类型) 对在此登记级别与参数规格；
 * 启动期对账：枚举中存在但注册表未使用的值会被列出（僵尸值，应清理或退役）。
 */
@Slf4j
public class EventDefinitionRegistry {

    private static final Map<EventKey, EventDefinition> DEFINITIONS = new LinkedHashMap<>();

    static {
        // ================= 用户（审计类） =================
        register(F2EObjectT.USER, F2EActionT.ADD, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.UPDATE, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.UPDATE_PASSWORD, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.LOGIN, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.LOGOUT, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.ONBOARD, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.REGULARIZE, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.LEAVE, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.RETIRE, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.PURGE, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.PROFILE_EDIT, EventLevel.AUDIT);
        register(F2EObjectT.USER, F2EActionT.SYNC, EventLevel.AUDIT);
        //调岗（v0.18.0）：HrEmpPositionServiceImpl.transfer() 成功路径发出（流程 HR_TRANSFER 与任职台账手工调岗共用发射点）；
        //对象属主=调岗员工；参数类型与 emit 调用同版钉死（错型=build() 抛异常：扫描器场景静默丢失，transfer() 场景直接回滚调岗主流程）
        Map<String, EventParamSpec> transferParams = new LinkedHashMap<>();
        transferParams.put("emp_name", spec("emp_name", "员工姓名", F2EParamT.TEXT));
        transferParams.put("from_position", spec("from_position", "原岗位名称", F2EParamT.TEXT));
        transferParams.put("to_position", spec("to_position", "目标岗位名称", F2EParamT.TEXT));
        transferParams.put("start_date", spec("start_date", "生效日期", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.USER, F2EActionT.TRANSFER),
                EventLevel.AUDIT, null, null, transferParams));
        //生日提醒（v0.20.0）：HrEmpBirthdayRemindScanner 按 T-7/T-1 两档发出（uk(USERKEY,YEAR,TIER) 锚占位防重）；
        //生日来源=档案发布模板 FIELDKEY='birthday' 的日期字段；对象属主=寿星（接收人/文案由事件消息规则配置）；
        //参数类型与扫描器 emit 调用同版钉死（错型=build() 抛异常=该档提醒静默丢失）
        Map<String, EventParamSpec> birthdayParams = new LinkedHashMap<>();
        birthdayParams.put("emp_name", spec("emp_name", "员工姓名", F2EParamT.TEXT));
        birthdayParams.put("birth_date", spec("birth_date", "生日（当年生日日期）", F2EParamT.DATETIME));
        birthdayParams.put("days", spec("days", "距生日天数", F2EParamT.INT));
        birthdayParams.put("tier", spec("tier", "提醒档位（7/1）", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.USER, F2EActionT.BIRTHDAY),
                EventLevel.NORMAL, null, null, birthdayParams));

        // ================= 组织机构（审计类） =================
        register(F2EObjectT.ORG, F2EActionT.ADD, EventLevel.AUDIT);
        register(F2EObjectT.ORG, F2EActionT.UPDATE, EventLevel.AUDIT);
        register(F2EObjectT.ORG, F2EActionT.MOVE, EventLevel.AUDIT);
        register(F2EObjectT.ORG, F2EActionT.DELETE, EventLevel.AUDIT);

        // ================= 知识（审计类） =================
        register(F2EObjectT.KNOW, F2EActionT.ADD, EventLevel.AUDIT);
        register(F2EObjectT.KNOW, F2EActionT.UPDATE, EventLevel.AUDIT);
        register(F2EObjectT.KNOW, F2EActionT.DELETE, EventLevel.AUDIT);

        // ================= 知识（普通交互） =================
        register(F2EObjectT.KNOW, F2EActionT.VISITE, EventLevel.NORMAL);
        register(F2EObjectT.KNOW, F2EActionT.JOIN, EventLevel.NORMAL);
        register(F2EObjectT.KNOW, F2EActionT.JOIN_UN, EventLevel.NORMAL);
        register(F2EObjectT.KNOW, F2EActionT.COMMENT, EventLevel.NORMAL);
        register(F2EObjectT.KNOW, F2EActionT.COMMENT_REPLY, EventLevel.NORMAL);
        //评价：参数 point=本次评分
        register(new EventDefinition(new EventKey(F2EObjectT.KNOW, F2EActionT.EVALU), EventLevel.NORMAL,
                null, null, Map.of("point", spec("point", "评分", F2EParamT.INT))));
        //分享：按最终收件人逐人发事件（动作执行人=收件人，接收人选"事件触发者"）
        Map<String, EventParamSpec> shareParams = new LinkedHashMap<>();
        shareParams.put("sharer", spec("sharer", "分享人登录名", F2EParamT.TEXT));
        shareParams.put("sharer_name", spec("sharer_name", "分享人姓名", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.KNOW, F2EActionT.SHARE),
                EventLevel.NORMAL, null, null, shareParams));

        // ================= 知识版本 =================
        register(F2EObjectT.KNOW_VERSION, F2EActionT.UPDATE, EventLevel.AUDIT);

        // ================= 知识分类（审计类） =================
        register(F2EObjectT.TYPE, F2EActionT.ADD, EventLevel.AUDIT);
        register(F2EObjectT.TYPE, F2EActionT.UPDATE, EventLevel.AUDIT);
        register(F2EObjectT.TYPE, F2EActionT.DELETE, EventLevel.AUDIT);

        // ================= 知识分类（瞬态） =================
        register(F2EObjectT.TYPE, F2EActionT.REFRESH, EventLevel.EPHEMERAL);
        register(F2EObjectT.TYPE, F2EActionT.UPDATE_TYPE_KNOW_NUM, EventLevel.EPHEMERAL);

        // ================= 分类标签（瞬态） =================
        register(F2EObjectT.TYPE_TAG, F2EActionT.REFRESH, EventLevel.EPHEMERAL);

        // ================= 标签（审计类） =================
        register(F2EObjectT.TAG, F2EActionT.ADD, EventLevel.AUDIT);
        register(F2EObjectT.TAG, F2EActionT.UPDATE, EventLevel.AUDIT);
        register(F2EObjectT.TAG, F2EActionT.DELETE, EventLevel.AUDIT);

        // ================= 标签（普通/瞬态） =================
        register(F2EObjectT.TAG, F2EActionT.VISITE, EventLevel.NORMAL);
        register(F2EObjectT.TAG, F2EActionT.JOIN, EventLevel.NORMAL);
        register(F2EObjectT.TAG, F2EActionT.JOIN_UN, EventLevel.NORMAL);
        register(F2EObjectT.TAG, F2EActionT.REFRESH, EventLevel.EPHEMERAL);

        // ================= 业务授权（瞬态） =================
        register(F2EObjectT.PERMISSION, F2EActionT.REFRESH, EventLevel.EPHEMERAL);

        // ================= 附件（瞬态） =================
        register(F2EObjectT.FILE, F2EActionT.SUBMIT_FILE, EventLevel.EPHEMERAL);
        register(F2EObjectT.FILE, F2EActionT.CANCEL_FILE, EventLevel.EPHEMERAL);
        register(F2EObjectT.FILE, F2EActionT.EXTEND_FILE, EventLevel.EPHEMERAL);

        // ================= AI模型客户端（瞬态） =================
        register(F2EObjectT.LLM_CLIENT, F2EActionT.REFRESH, EventLevel.EPHEMERAL);

        // ================= AI 智能助手 =================
        register(F2EObjectT.AI, F2EActionT.RUN, EventLevel.NORMAL);

        // ================= 表单版本 =================
        register(F2EObjectT.FORM_VERSION, F2EActionT.PROFILE_PUBLISH, EventLevel.AUDIT);

        // ================= 定时任务 =================
        register(F2EObjectT.SCHEDULED_TASK, F2EActionT.RUN, EventLevel.NORMAL);

        // ================= 未知对象批量操作 =================
        register(F2EObjectT.SKC_OBJ, F2EActionT.UPDATE, EventLevel.AUDIT);

        // ================= 系统错误 =================
        register(F2EObjectT.ERROR, F2EActionT.ERROR, EventLevel.NORMAL);

        // ================= 流程实例（审批与待办） =================
        //人工待办：source=来源(NEW新到/APPEND追加/TRANSFER转交)，动作执行人=待办执行人（接收人按"事件触发者"路由）
        Map<String, EventParamSpec> waitUserParams = new LinkedHashMap<>();
        waitUserParams.put("source", spec("source", "待办来源", F2EParamT.TEXT));
        waitUserParams.put("starter", spec("starter", "发起人登录名", F2EParamT.TEXT));
        waitUserParams.put("starter_name", spec("starter_name", "发起人姓名", F2EParamT.TEXT));
        waitUserParams.put("node_title", spec("node_title", "节点名称", F2EParamT.TEXT));
        waitUserParams.put("task_id", spec("task_id", "待办任务ID", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.FLOW_INSTANCE, F2EActionT.WAIT_USER),
                EventLevel.NORMAL, null, null, waitUserParams));
        //流程终止：通知发起人（接收人按"对象作者"路由），无自定义参数
        register(F2EObjectT.FLOW_INSTANCE, F2EActionT.STOP, EventLevel.NORMAL);
        //流程完结：通知发起人（动作执行人=发起人），携带最后办理人与完结结果文本
        Map<String, EventParamSpec> finishParams = new LinkedHashMap<>();
        finishParams.put("finisher", spec("finisher", "完结办理人登录名", F2EParamT.TEXT));
        finishParams.put("finisher_name", spec("finisher_name", "完结办理人姓名", F2EParamT.TEXT));
        finishParams.put("result_text", spec("result_text", "完结结果文本", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.FLOW_INSTANCE, F2EActionT.FINISH),
                EventLevel.NORMAL, null, null, finishParams));
        //流程异常终结：通知发起人（接收人按"对象作者"路由），管理员可另配指定角色接收介入；
        //trigger=触发作业操作人（可能为 SYSTEM），from_node/to_node=失败节点，error_reason 收敛 512
        Map<String, EventParamSpec> abortParams = new LinkedHashMap<>();
        abortParams.put("trigger", spec("trigger", "触发者登录名", F2EParamT.TEXT));
        abortParams.put("from_node", spec("from_node", "失败起始节点ID", F2EParamT.TEXT));
        abortParams.put("to_node", spec("to_node", "失败目标节点ID", F2EParamT.TEXT));
        abortParams.put("error_reason", spec("error_reason", "异常原因", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.FLOW_INSTANCE, F2EActionT.ABORT),
                EventLevel.NORMAL, null, null, abortParams));

        // ================= 流程任务（v0.18.0 预警 SLA） =================
        //临期/超期：FlowTaskWarnScanner 到点逐行发出；动作执行人=办理人（接收人按"事件触发者"路由），
        //HR/经理接收由 emsg 规则配置；参数类型与扫描器 emit 调用同版钉死
        Map<String, EventParamSpec> taskWarnParams = new LinkedHashMap<>();
        taskWarnParams.put("task_id", spec("task_id", "任务ID", F2EParamT.TEXT));
        taskWarnParams.put("instance_id", spec("instance_id", "实例ID", F2EParamT.TEXT));
        taskWarnParams.put("instance_title", spec("instance_title", "流程标题", F2EParamT.TEXT));
        taskWarnParams.put("node_title", spec("node_title", "节点名称", F2EParamT.TEXT));
        taskWarnParams.put("flow_key", spec("flow_key", "流程KEY", F2EParamT.TEXT));
        taskWarnParams.put("flow_name", spec("flow_name", "流程名称", F2EParamT.TEXT));
        taskWarnParams.put("assignee", spec("assignee", "办理人登录名", F2EParamT.TEXT));
        taskWarnParams.put("assignee_name", spec("assignee_name", "办理人姓名", F2EParamT.TEXT));
        taskWarnParams.put("deadline", spec("deadline", "超期时刻", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.FLOW_TASK, F2EActionT.WARN),
                EventLevel.NORMAL, null, null, taskWarnParams));
        register(new EventDefinition(new EventKey(F2EObjectT.FLOW_TASK, F2EActionT.DUE),
                EventLevel.NORMAL, null, null, taskWarnParams));

        // ================= 系统（通用通知） =================
        //预发送通知：无固定参数规格，主题/内容由触发方提供；整体通用事件，流程"事件触发"节点默认选中
        register(F2EObjectT.SYSTEM, F2EActionT.NOTIFY, EventLevel.NORMAL);

        // ================= 合同（v0.16.0 合同台账） =================
        //到期提醒：T-60/T-30 扫描器逐行发出；对象属主=合同员工（接收人按"对象作者"路由给员工本人），
        //HR 侧由规则配置指定角色接收；参数类型与扫描器 emit 调用同版钉死（错型=build() 抛异常=提醒静默丢失）
        Map<String, EventParamSpec> contractExpireParams = new LinkedHashMap<>();
        contractExpireParams.put("emp_name", spec("emp_name", "员工姓名", F2EParamT.TEXT));
        contractExpireParams.put("ct_no", spec("ct_no", "合同编号", F2EParamT.TEXT));
        contractExpireParams.put("end_date", spec("end_date", "到期日期", F2EParamT.DATETIME));
        contractExpireParams.put("days", spec("days", "剩余天数", F2EParamT.INT));
        contractExpireParams.put("tier", spec("tier", "提醒档位", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.CONTRACT, F2EActionT.EXPIRE),
                EventLevel.NORMAL, null, null, contractExpireParams));

        // ================= 绩效（farm2-perf） =================
        //目标实质变更（v0.0.6）：PerfTargetServiceImpl.edit 成功路径发出——提醒下游复核
        //（受影响面=子孙目标+绑定指标，top-50+总数截断；对齐目标参数 P1-F3 补上；接收人走事件消息规则配置）
        Map<String, EventParamSpec> targetUpdateParams = new LinkedHashMap<>();
        targetUpdateParams.put("target_name", spec("target_name", "目标名称", F2EParamT.TEXT));
        targetUpdateParams.put("version", spec("version", "新版本号", F2EParamT.TEXT));
        targetUpdateParams.put("reason", spec("reason", "变更原因", F2EParamT.TEXT));
        targetUpdateParams.put("children_num", spec("children_num", "子孙目标数", F2EParamT.INT));
        targetUpdateParams.put("children_top", spec("children_top", "子孙目标（前50，顿号分隔）", F2EParamT.TEXT));
        targetUpdateParams.put("align_num", spec("align_num", "对齐目标数", F2EParamT.INT));
        targetUpdateParams.put("align_top", spec("align_top", "对齐目标（前50，顿号分隔）", F2EParamT.TEXT));
        targetUpdateParams.put("indicator_num", spec("indicator_num", "绑定指标数", F2EParamT.INT));
        targetUpdateParams.put("indicator_top", spec("indicator_top", "绑定指标（前50，顿号分隔）", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.TARGET, F2EActionT.UPDATE),
                EventLevel.NORMAL, null, null, targetUpdateParams));

        // ================= 绩效 F5 扫描器（farm2-perf，v0.0.6；D-79/D-80） =================
        //纪律：参数名/类型与扫描器/Service 的 emit 调用同版钉死，错型=build() 抛异常=提醒静默丢失；
        //逐人事件（WINDOW_OPEN/WARN/CLOSE）发射时显式 objectOwner=raterKey，接收人按"对象作者"路由；
        //匿名单元 rater_name 不传（参数少传合法），content/参数禁带评价人姓名。
        //①周期启动（审计级，每次启动 1 条，与 perf_audit 永久轨双轨并存）
        Map<String, EventParamSpec> perfCycleStartParams = new LinkedHashMap<>();
        perfCycleStartParams.put("proj_name", spec("proj_name", "项目名称", F2EParamT.TEXT));
        perfCycleStartParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        perfCycleStartParams.put("roster_count", spec("roster_count", "花名册人数", F2EParamT.INT));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.START),
                EventLevel.AUDIT, null, null, perfCycleStartParams));
        //②周期强停（审计级，每次强停 1 条；新造 TERMINATE 动作，不复用 STOP 避免"流程终止"歧义）
        Map<String, EventParamSpec> perfCycleTerminateParams = new LinkedHashMap<>();
        perfCycleTerminateParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        perfCycleTerminateParams.put("reason", spec("reason", "强停原因", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.TERMINATE),
                EventLevel.AUDIT, null, null, perfCycleTerminateParams));
        //③开窗（普通级，P8-3 起每单元 1 条携带评价人群名单：receiverKeys 不进参数；
        //  补派三路径复用本身份，source 区分来源；NONE 占位不发，claim 0 幂等路径不发）
        Map<String, EventParamSpec> perfWindowOpenParams = new LinkedHashMap<>();
        perfWindowOpenParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        perfWindowOpenParams.put("group_name", spec("group_name", "评价组名称", F2EParamT.TEXT));
        perfWindowOpenParams.put("unit_name", spec("unit_name", "评价单元名称", F2EParamT.TEXT));
        perfWindowOpenParams.put("win_begin", spec("win_begin", "窗口开始时刻", F2EParamT.DATETIME));
        perfWindowOpenParams.put("win_end", spec("win_end", "窗口截止时刻", F2EParamT.DATETIME));
        perfWindowOpenParams.put("source", spec("source", "来源（WINDOW_OPEN 开窗/FAIL_ASSIGN 台账指派/RECONCILE 名单对账/REOPEN 纠错重开）", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.WINDOW_OPEN),
                EventLevel.NORMAL, null, null, perfWindowOpenParams));
        //③-b P8-2 阶段进入事件（全 NORMAL 级广播，携带花名册 receiverKeys 名单，名单不进参数/不入库）：
        //每进入一个活动阶段发 1 条；参数只留全组公共款，少传合法（如不限期项目无 confirm_deadline）
        Map<String, EventParamSpec> confirmEnterParams = new LinkedHashMap<>();
        confirmEnterParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        confirmEnterParams.put("confirm_deadline", spec("confirm_deadline", "确认截止时刻（不限期不传）", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.CONFIRM_ENTER),
                EventLevel.NORMAL, null, null, confirmEnterParams));
        Map<String, EventParamSpec> executionEnterParams = new LinkedHashMap<>();
        executionEnterParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        executionEnterParams.put("begin_date", spec("begin_date", "周期开始日（8 位）", F2EParamT.TEXT));
        executionEnterParams.put("end_date", spec("end_date", "周期结束日（8 位）", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.EXECUTION_ENTER),
                EventLevel.NORMAL, null, null, executionEnterParams));
        Map<String, EventParamSpec> evalEnterParams = new LinkedHashMap<>();
        evalEnterParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.EVAL_ENTER),
                EventLevel.NORMAL, null, null, evalEnterParams));
        Map<String, EventParamSpec> calibrationEnterParams = new LinkedHashMap<>();
        calibrationEnterParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.CALIBRATION_ENTER),
                EventLevel.NORMAL, null, null, calibrationEnterParams));
        Map<String, EventParamSpec> publicityEnterParams = new LinkedHashMap<>();
        publicityEnterParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        publicityEnterParams.put("publicity_end", spec("publicity_end", "公示截止时刻", F2EParamT.DATETIME));
        publicityEnterParams.put("appeal_end", spec("appeal_end", "申诉截止时刻", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.PUBLICITY_ENTER),
                EventLevel.NORMAL, null, null, publicityEnterParams));
        Map<String, EventParamSpec> cyclePublishParams = new LinkedHashMap<>();
        cyclePublishParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        cyclePublishParams.put("publish_time", spec("publish_time", "发布时刻", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.CYCLE_PUBLISH),
                EventLevel.NORMAL, null, null, cyclePublishParams));
        //④催办（普通级，P8-3 起每窗口聚合 1 条携带未交评价人名单；WARNED 条件认领防重保留在扫描器）
        Map<String, EventParamSpec> perfTaskWarnParams = new LinkedHashMap<>();
        perfTaskWarnParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        perfTaskWarnParams.put("group_name", spec("group_name", "评价组名称", F2EParamT.TEXT));
        perfTaskWarnParams.put("unit_name", spec("unit_name", "评价单元名称", F2EParamT.TEXT));
        perfTaskWarnParams.put("win_end", spec("win_end", "窗口截止时刻", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_TASK, F2EActionT.WARN),
                EventLevel.NORMAL, null, null, perfTaskWarnParams));
        //⑤未交关闭（普通级，P8-3 起每单元聚合 1 条携带被关闭任务评价人名单，先查名单后批量关）
        Map<String, EventParamSpec> perfTaskCloseParams = new LinkedHashMap<>();
        perfTaskCloseParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        perfTaskCloseParams.put("unit_name", spec("unit_name", "评价单元名称", F2EParamT.TEXT));
        perfTaskCloseParams.put("win_end", spec("win_end", "窗口截止时刻", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_TASK, F2EActionT.CLOSE),
                EventLevel.NORMAL, null, null, perfTaskCloseParams));
        //⑥外部数据注入（普通级，F6-3 PerfDataInjectHandle 消费入池；五个业务参数全 TEXT，
        //  定位只认 regKey，value 按 A11 走字符串传输由 Handle parse BigDecimal，全量程不丢精度；
        //  pool_emitted 是入池后的出站标记，事件仍落日志，但 Handle 不再消费，防自激）
        Map<String, EventParamSpec> perfValueInjectParams = new LinkedHashMap<>();
        perfValueInjectParams.put("regname", spec("regname", "注册名称（展示用）", F2EParamT.TEXT));
        perfValueInjectParams.put("regkey", spec("regkey", "注册 key（定位用，如 P-i011-value）", F2EParamT.TEXT));
        perfValueInjectParams.put("occur_date", spec("occur_date", "业务发生日 yyyyMMdd", F2EParamT.TEXT));
        perfValueInjectParams.put("subjectkey", spec("subjectkey", "主体键（公司=NONE）", F2EParamT.TEXT));
        perfValueInjectParams.put("value", spec("value", "值（数字字符串或选项 value）", F2EParamT.TEXT));
        perfValueInjectParams.put("pool_emitted", spec("pool_emitted", "内部出站标记（1=已入池，只通知不再消费）", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_VALUE, F2EActionT.INJECT),
                EventLevel.NORMAL, null, null, perfValueInjectParams));

        // ================= P5-R3 绩效申诉（farm2-perf，v0.0.7；D5 五身份） =================
        //纪律同 F5：只发事件不直发消息；发射点 try/catch 吞异常只记 error，不连累提单/撤回主事务；
        //objectOwner 显式带被考核人 loginname，管理员按"对象作者"配接收人即可送达本人。
        //SUBMIT/FINISH/TERMINATE 复用既有动作枚举（语义即提交/完结/终止，@Deprecated 仅针对原答卷发送点），
        //PROXY/ASSIGN 为 R3 新造。ASSIGN 注册 R3c 补登（R3b 发送点先行，未注册仅致规则页不可配、不拦发射）；
        //FINISH 注册与 R3c 端点 18 发送点同批。
        //⑦申诉提交（普通级；P8-5 起 receiverKeys 携带被考核人，撤 obj_name 人名参数）
        Map<String, EventParamSpec> appealSubmitParams = new LinkedHashMap<>();
        appealSubmitParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        appealSubmitParams.put("appeal_id", spec("appeal_id", "申诉单 ID", F2EParamT.TEXT));
        appealSubmitParams.put("deadline", spec("deadline", "受理截止时刻（可少传）", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_APPEAL, F2EActionT.SUBMIT),
                EventLevel.NORMAL, null, null, appealSubmitParams));
        //⑧受理台代登记（P8-5 起撤 obj_name/proxy_name 人名参数；代录事实由 PerfAppealLog 审计留痕）
        Map<String, EventParamSpec> appealProxyParams = new LinkedHashMap<>();
        appealProxyParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        appealProxyParams.put("contact_way", spec("contact_way", "联系渠道", F2EParamT.TEXT));
        appealProxyParams.put("deadline", spec("deadline", "受理截止时刻（可少传）", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_APPEAL, F2EActionT.PROXY),
                EventLevel.NORMAL, null, null, appealProxyParams));
        //⑨申诉终止（撤回/作废/强停三渠道共用，cancel_source 区分；P8-5 撤 obj_name）
        Map<String, EventParamSpec> appealTerminateParams = new LinkedHashMap<>();
        appealTerminateParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        appealTerminateParams.put("cancel_source", spec("cancel_source", "终止来源 SELF/DESK/STOP", F2EParamT.TEXT));
        appealTerminateParams.put("reason", spec("reason", "终止原因", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_APPEAL, F2EActionT.TERMINATE),
                EventLevel.NORMAL, null, null, appealTerminateParams));
        //⑩申诉分派/改派（P8-5 起 receiverKeys 携带处理人，撤 obj_name/resolver_name 人名参数）
        Map<String, EventParamSpec> appealAssignParams = new LinkedHashMap<>();
        appealAssignParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        appealAssignParams.put("reassigned", spec("reassigned", "是否改派 0/1", F2EParamT.TEXT));
        appealAssignParams.put("deadline", spec("deadline", "受理截止时刻（可少传）", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_APPEAL, F2EActionT.ASSIGN),
                EventLevel.NORMAL, null, null, appealAssignParams));
        //⑪申诉办结（R3c；P8-5 起 1+N 合并为 1 条聚合事件，receiverKeys=被考核人 union 受影响人。
        //参数只带周期/工单号/时间，不带他人申诉内容）
        Map<String, EventParamSpec> appealFinishParams = new LinkedHashMap<>();
        appealFinishParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        appealFinishParams.put("appeal_id", spec("appeal_id", "申诉单 ID", F2EParamT.TEXT));
        appealFinishParams.put("finish_time", spec("finish_time", "办结时刻", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_APPEAL, F2EActionT.FINISH),
                EventLevel.NORMAL, null, null, appealFinishParams));

        // ================= 开放平台接入层（farm2-openplatform） =================
        //打卡流水事件出口：开放平台模块拉取到第三方打卡流水后发出（辅助通道，主通道是 OpenApiDataHandle 回调）；
        //级别 NORMAL（非 AUDIT），避免模块自身产生事件日志落库；对象ID=渠道名（WECOM/DINGTALK）；
        //参数类型与 emit 调用同版钉死（错型=build() 抛异常=该次事件出口静默丢失）
        Map<String, EventParamSpec> checkinParams = new LinkedHashMap<>();
        checkinParams.put("source", spec("source", "来源渠道", F2EParamT.TEXT));
        checkinParams.put("count", spec("count", "本次打卡流水条数", F2EParamT.INT));
        checkinParams.put("window_from", spec("window_from", "打卡时间窗起", F2EParamT.DATETIME));
        checkinParams.put("window_to", spec("window_to", "打卡时间窗止", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.OPEN_PLATFORM, F2EActionT.CHECKIN),
                EventLevel.NORMAL, null, null, checkinParams));

        // ================= P5-R4c 绩效结果（farm2-perf，v0.0.9；七身份全 AUDIT 级） =================
        //命中结果规则后由 rrun 派发器发出；文案统一"命中某结果规则，建议/触发后续处理"，不写"已调薪/已降岗"。
        //被考核人走 objectOwner 路由，不进静态参数；公共参数规格七事件同版钉死，派发器按 paramSpecs 过滤装配。
        Map<String, EventParamSpec> perfResultParams = new LinkedHashMap<>();
        perfResultParams.put("exec_key", spec("exec_key", "执行记录幂等键 RULEID:CYCLEID:SHEETID", F2EParamT.TEXT));
        perfResultParams.put("cycle_id", spec("cycle_id", "周期 ID", F2EParamT.TEXT));
        perfResultParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        perfResultParams.put("project_key", spec("project_key", "项目 key", F2EParamT.TEXT));
        perfResultParams.put("sheet_id", spec("sheet_id", "考核表 ID", F2EParamT.TEXT));
        perfResultParams.put("score", spec("score", "综合得分", F2EParamT.DECIMAL));
        perfResultParams.put("coef", spec("coef", "考核系数", F2EParamT.DECIMAL));
        perfResultParams.put("grade", spec("grade", "本次等次 key", F2EParamT.TEXT));
        perfResultParams.put("origrade", spec("origrade", "校准前等次 key", F2EParamT.TEXT));
        perfResultParams.put("exempt_type", spec("exempt_type", "特殊处理类型（0 正常）", F2EParamT.TEXT));
        perfResultParams.put("publish_time", spec("publish_time", "发布时刻", F2EParamT.DATETIME));
        for (F2EActionT resultAction : List.of(F2EActionT.BONUS_COEF, F2EActionT.SALARY_STEP,
                F2EActionT.PROMO_FREEZE, F2EActionT.PIP, F2EActionT.DEMOTE,
                F2EActionT.DISMISS, F2EActionT.HONOR)) {
            register(new EventDefinition(new EventKey(F2EObjectT.PERF_RESULT, resultAction),
                    EventLevel.AUDIT, null, null, new LinkedHashMap<>(perfResultParams)));
        }

        // ================= P8-4 目标确认任务与点评面谈（farm2-perf，全 NORMAL 级，名单走 receiverKeys） =================
        //①目标确认派活：仅需确认项目启动时 1 条，名单=待确认员工 union 双签经理（NONE/空白剔除）
        Map<String, EventParamSpec> confirmTaskParams = new LinkedHashMap<>();
        confirmTaskParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        confirmTaskParams.put("confirm_deadline", spec("confirm_deadline", "确认截止时刻（不限期不传）", F2EParamT.DATETIME));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.CONFIRM_TASK),
                EventLevel.NORMAL, null, null, confirmTaskParams));
        //②点评面谈派活：自动建档/手工指派/重开三来源，source 区分；全 missing（无有效点评人）不发
        Map<String, EventParamSpec> interviewAssignParams = new LinkedHashMap<>();
        interviewAssignParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        interviewAssignParams.put("source", spec("source", "来源（GENERATE 自动建档/MANUAL 手工指派/REOPEN 重开）", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_INTERVIEW, F2EActionT.ASSIGN),
                EventLevel.NORMAL, null, null, interviewAssignParams));
        //③点评面谈完成：告知被点评人结果窗可查看
        Map<String, EventParamSpec> interviewFinishParams = new LinkedHashMap<>();
        interviewFinishParams.put("cycle_name", spec("cycle_name", "周期名称", F2EParamT.TEXT));
        register(new EventDefinition(new EventKey(F2EObjectT.PERF_INTERVIEW, F2EActionT.FINISH),
                EventLevel.NORMAL, null, null, interviewFinishParams));

        reconcile();
    }

    /**
     * 构造参数规格（参数名 + 中文名 + 类型）
     */
    private static EventParamSpec spec(String name, String title, F2EParamT type) {
        return new EventParamSpec(name, title, type);
    }

    /**
     * 登记事件定义
     */
    public static void register(EventDefinition definition) {
        DEFINITIONS.put(definition.getKey(), definition);
    }

    /**
     * 登记事件定义（无默认主题/参数规格）
     */
    public static void register(F2EObjectT objectType, F2EActionT actionType, EventLevel level) {
        register(new EventDefinition(new EventKey(objectType, actionType), level));
    }

    /**
     * 按事件身份获取定义，未登记返回 null
     */
    public static EventDefinition get(EventKey key) {
        return DEFINITIONS.get(key);
    }

    /**
     * 全部定义（只读）
     */
    public static List<EventDefinition> all() {
        return Collections.unmodifiableList(new ArrayList<>(DEFINITIONS.values()));
    }

    /**
     * 构建事件级联：分组 → 对象 → 绑定动作。
     * 用于事件消息注册等场景：已退役（@Deprecated）对象与 EPHEMERAL（瞬态，无通知意义）
     * 事件均不出现；仅保留当前有可用事件的分组（空分组自动隐藏）。
     */
    public static List<EventCascadeGroupDto> cascade() {
        //group → object → actions，用 LinkedHashMap 保留首次出现顺序
        Map<EventGroup, Map<String, EventCascadeObjectDto>> groups = new LinkedHashMap<>();

        for (EventDefinition definition : DEFINITIONS.values()) {
            if (definition.getLevel() == EventLevel.EPHEMERAL) {
                continue;
            }
            F2EObjectT objectType = definition.getKey().getObjectType();
            if (isRetired(F2EObjectT.class, objectType.name())) {
                continue;
            }
            EventGroup group = EventObjectGroups.groupOf(objectType);
            if (group == null) {
                //未登记分组的对象不进入级联（新增对象须先在 EventObjectGroups 归属）
                continue;
            }
            F2EActionT actionType = definition.getKey().getActionType();
            Map<String, EventCascadeObjectDto> objects =
                    groups.computeIfAbsent(group, k -> new LinkedHashMap<>());
            EventCascadeObjectDto objectDto = objects.computeIfAbsent(objectType.name(),
                    k -> new EventCascadeObjectDto(objectType.name(), objectType.getTitle(), new ArrayList<>()));
            //动作携带自定义参数元数据（中文名+类型），供前端模板"插入变量"点选
            List<EventParamMetaDto> paramMetas = definition.getParamSpecs().values().stream()
                    .map(s -> new EventParamMetaDto(s.getName(), s.getTitle(), s.getType().name()))
                    .toList();
            objectDto.getActions().add(
                    new EventCascadeActionDto(actionType.getTitle(), actionType.name(), paramMetas));
        }

        List<EventCascadeGroupDto> result = new ArrayList<>();
        for (Map.Entry<EventGroup, Map<String, EventCascadeObjectDto>> entry : groups.entrySet()) {
            EventGroup group = entry.getKey();
            result.add(new EventCascadeGroupDto(group.name(), group.getTitle(),
                    new ArrayList<>(entry.getValue().values())));
        }
        return result;
    }

    /**
     * 启动期对账：列出枚举中存在但未被任何定义使用的僵尸值
     */
    private static void reconcile() {
        EnumSet<F2EActionT> usedActions = EnumSet.noneOf(F2EActionT.class);
        EnumSet<F2EObjectT> usedObjects = EnumSet.noneOf(F2EObjectT.class);
        for (EventKey key : DEFINITIONS.keySet()) {
            usedActions.add(key.getActionType());
            usedObjects.add(key.getObjectType());
        }
        for (F2EActionT action : EnumSet.complementOf(usedActions)) {
            if (isRetired(F2EActionT.class, action.name())) {
                continue;//已显式退役（@Deprecated），不再告警
            }
            log.warn("[事件目录对账] 动作枚举[{}]无任何定义（僵尸值，应在注册表登记或@Deprecated退役）", action.name());
        }
        for (F2EObjectT object : EnumSet.complementOf(usedObjects)) {
            if (isRetired(F2EObjectT.class, object.name())) {
                continue;
            }
            log.warn("[事件目录对账] 对象枚举[{}]无任何定义（僵尸值，应在注册表登记或@Deprecated退役）", object.name());
        }
    }

    /**
     * 枚举常量是否标 @Deprecated（已退役）
     */
    private static boolean isRetired(Class<? extends Enum<?>> enumClass, String name) {
        try {
            return enumClass.getField(name).isAnnotationPresent(Deprecated.class);
        } catch (NoSuchFieldException e) {
            return false;
        }
    }
}
