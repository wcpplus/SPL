package org.farm2.flow.engine.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 人工节点业务参数（flow_node.PARAS JSON；与前端 flowTypes.ts 的 FlowNodeParas 对齐）。
 *
 * @author SPL
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class NodeParas {
    private String formKey;
    private String formName;
    private String formDefineId;
    /** 办理按钮；默认单按钮 提交=1（由服务层补默认） */
    private List<NodeAction> actions;
    /** 按钮模板选择 SUBMIT|APPROVE|CUSTOM（持久化；重开据此回显，不按 value 猜测；v0.13.0） */
    private String actionTpl;
    /** 指派规则 USER|ROLE|POSITION|MANAGER|STARTER|DUTY_UPORG；默认 MANAGER */
    private String assigneeRule;
    /** USER=登录名 / ROLE=角色KEYID / POSITION=hr_position.ID */
    private List<String> assigneeKeys;
    /** DUTY_UPORG 用 hr_duty.ID */
    private String dutyid;
    /** 1允许转交、0不允许 */
    private String allowTransfer;
    /** 字段绑定：key=fieldkey */
    private Map<String, FieldBind> fieldBinds;
    /** 明细数据源绑定：key=groupkey */
    private Map<String, FieldBind> detailBinds;

    /* ===== 会签（USER_FORM 专用；'1'=会签模式，空/0=普通 or-sign） ===== */
    /** 会签开关：'1' 启用——同节点派给多人各自独立办理，按完成条件收口 */
    private String countersign;
    /** 完成条件模式：VETO 一票否决(默认) / ALL 全员收齐 / ANY 任一 / RATIO 比例 / CUSTOM 自定义表达式 */
    private String csMode;
    /** RATIO 通过比例（百分数整数 1~100；如 67 表示 2/3） */
    private String csRatio;
    /** CUSTOM 通过表达式（Aviator；引用 cs.total/cs.approveCount/cs.rejectCount/cs.pending） */
    private String csPassExpr;
    /** CUSTOM 否决表达式（可空；空=不单独判否决） */
    private String csRejectExpr;
    /** 顺序会签预留位（v0.11 仅存字段不实现逻辑；唯一支持形态=parallel MI） */
    private String csSequential;

    /* ===== 结束节点（END）专用：结果模板 ===== */
    /** 结果模板（带 {变量key} 占位；办结时渲染固化；可空=展示结束节点名） */
    private String resultTemplate;

    /** MANAGER/DUTY_UPORG 规则的基准人上下文变量 key（U 型；不填=相对发起人）；
     *  与 anchorPositionVar 二选一 */
    private String anchorUserVar;
    /** MANAGER/DUTY_UPORG 规则的基准岗位上下文变量 key（P 型；与 anchorUserVar 二选一）。
     *  MANAGER：岗位当前在任者的直属上级；DUTY_UPORG：岗位所属机构起向上找目标职务 */
    private String anchorPositionVar;

    /* ===== 任务预警 SLA（v0.18.0；从任务派发起算，自然小时支持小数；0/空=不启用；两档独立可单配） ===== */
    /** 临期时长（小时）：派发后经该时长仍未办，发 FLOW_TASK.WARN 事件（通知由事件消息规则配置） */
    private Double warnHours;
    /** 超期时长（小时）：派发后经该时长仍未办，发 FLOW_TASK.DUE 事件；双配时要求 warnHours≤dueHours */
    private Double dueHours;

    /* ===== 业务动作节点（BIZ_ACTION）专用 ===== */
    /** 业务动作标识（FlowBizActionHandler getActionKey） */
    private String actionKey;
    /** 动作参数 → 上下文变量 key 映射：key=动作参数名，value=上下文变量 key */
    private Map<String, String> paramMap;
    /** 动态字段映射（仅动作声明 getDynamicSchema 时有效；source 空=未绑定不写入） */
    private List<org.farm2.flow.node.FlowBizMapping> dynamicMappings;

    /* ===== AI 节点（AI_NODE）专用 ===== */
    /** AI 形态：APP=智能应用 / CHAT=简单问答（直调模型） */
    private String aiMode;
    /** APP：智能应用 key（aiflow_app.KEYID） */
    private String appId;
    /** APP 输入模板：key=AI 应用侧槽位（MSG_FROM_USER/BG_INFO_FROM_USER），value=模板文本（{变量key} 占位；
     *  未配置的槽位不出现；渲染为空不灌槽） */
    private Map<String, String> inputs;
    /** CHAT：模型客户端 ID（或 AUTO） */
    private String llmClientId;
    /** CHAT：系统提示词（可空；{变量key} 占位） */
    private String sysPrompt;
    /** CHAT：用户提示词（必填；{变量key} 占位） */
    private String userPrompt;
    /** 输出模式：TEXT=整段文本声明式输出 / JSON=按 JSON 模板提取 */
    private String outputMode;
    /** TEXT 模式：动态输出声明行 */
    private List<AiOutputDecl> outputs;
    /** JSON 模式：JSON 样例模板（key 限一层；类型由样例值推断） */
    private String jsonTemplate;
    /** JSON 容错档节点级覆盖：strict/standard/lenient；空=走 farm 参数全局默认 */
    private String tolerance;
    /** 同步超时秒数节点级覆盖（正数）；空=走 farm 参数 ai.node.timeout 全局默认 */
    private String nodeTimeout;

    /* ===== 变量工具节点（VAR_SET）专用 ===== */
    /** 赋值规则（零规则=纯流转：节点仅作连线引导/接线柱） */
    private List<VarRule> varRules;

    /* ===== 事件触发节点（EVENT_TRIGGER）专用 ===== */
    /** 事件对象码（空=默认 SYSTEM） */
    private String eventObject;
    /** 事件动作码（空=默认 NOTIFY） */
    private String eventAction;
    /** 对象ID模板（{变量key} 渲染；空=FLOW_INSTANCE/SYSTEM 取流程实例ID，其他对象必填） */
    private String objectIdTpl;
    /** 操作人模板（可直接填用户key或 {变量key} 渲染；空=当前驱动流程的办理人） */
    private String operatorVar;
    /** 对象归属人模板（可直接填用户key或 {变量key} 渲染；空=对象自身属主） */
    private String objectOwnerVar;
    /** 事件主题模板（空=事件侧默认主题） */
    private String eventSubjectTpl;
    /** 事件内容模板（空=无内容） */
    private String eventContentTpl;
    /** 事件参数 → 上下文变量 key 绑定：key=事件参数名，value=上下文变量 key */
    private Map<String, String> eventParamMap;

    /* ===== 定时等待节点（TIMER）专用 ===== */
    /** 定时模式（四选一，平级）：DELAY 延时等待 / DATETIME 指定日期时间 / DAILY 每日时刻 / TEMPLATE 时间模板 */
    private String timerMode;
    /** DELAY：延时数值模板（字面正数或 {变量key}，渲染后须为正数） */
    private String delayTpl;
    /** DELAY：延时单位（M 分钟 / H 小时 / D 天；固定选项，不支持变量） */
    private String delayUnit;
    /** DATETIME：指定日期时间 yyyyMMddHHmmss（内联选择器给出） */
    private String atTimeTpl;
    /** DAILY：每日时刻 HHmm（0000~2359；引擎算该时刻下一次） */
    private String dailyTime;
    /** TEMPLATE：开放式时间模板（字面 yyyyMMddHHmmss 或 {变量key}，渲染后严格格式校验） */
    private String timeTemplate;
}
