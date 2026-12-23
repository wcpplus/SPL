//------------------------------------------------------------------------------------
//流程设计器共享类型（画布/参数弹窗/条件弹窗/设计器窗口）

/**连线业务数据（vue-flow edge.data；条件窗读写） */
export interface FlowEdgeData {
  /**画布标签名 */
  name?: string;
  /**条件 Aviator 表达式（空=无条件） */
  condition?: string;
  /**多条件组关系 */
  groupRelation?: 'or' | 'and';
  /**系统语义：error 失败分支 / noassignee 无人分支 */
  result?: string;
  /**v0.10.0 并行实线（与条件正交；系统边恒为 false） */
  parallel?: boolean;
  [key: string]: unknown;
}

/**节点类型元数据（GET api/flownode/types；enabled=false 不渲染） */
export interface FlowNodeTypeMeta {
  type: string;         // START/USER_FORM/AI_NODE/BIZ_ACTION/EVENT_TRIGGER/TIMER/END
  title: string;
  icon: string;         // Element Plus 图标名
  className: string;    // start-node/end-node/primary/event-trigger...
  enabled: boolean;
}

/**节点业务参数行（落 flow_node 表；FlowDraftDto.nodes 元素） */
export interface FlowNodeParamRow {
  nodeid: string;
  nodetype: string;
  paras: string;        // JSON 字符串
}

/**办理按钮（办理动作=点按钮完成任务；≥2 个按钮时返回值写决策变量 node.<节点ID>.result 供条件连线判断） */
export interface FlowNodeAction {
  label: string;        // 按钮名（如 提交/同意/拒绝）
  value: string;        // 返回值（字母/数字/下划线；默认阿拉伯数字 1/2/3…，配条件右值好填；会签下不得 TRANSFER/VOID/NONE）
  /**v0.11.0 会签投票归类：approve 同意类 / reject 否决类（仅会签节点使用） */
  vote?: 'approve' | 'reject';
}

/**节点 PARAS 结构（JSON.parse(paras) 后的形态；START/END 只用其中部分） */
export interface FlowNodeParas {
  formKey?: string;
  formName?: string;      // 展示冗余（绑定表单名称）
  formDefineId?: string;  // 设计表单入口（formversion/draft?defineid=）
  actions?: FlowNodeAction[]; // 办理按钮（USER_FORM；默认单按钮提交）
  /**按钮模板选择 SUBMIT|APPROVE|CUSTOM（持久化；重开据此回显，v0.13.0） */
  actionTpl?: string;
  assigneeRule?: string;  // USER/ROLE/POSITION/MANAGER/STARTER/DUTY_UPORG
  assigneeKeys?: string[];// USER=登录名 / ROLE=角色KEYID / POSITION=hr_position.ID
  dutyid?: string;        // DUTY_UPORG 的职务 ID
  allowTransfer?: string; // 1/0
  fieldBinds?: { [fieldkey: string]: { bind?: string; default?: string } };
  /**明细分组数据源绑定：groupkey → 上下文变量（M4.2 装配时取该变量行数组填入明细；回显分组自动写入） */
  detailBinds?: { [groupkey: string]: { bind?: string } };
  /**END 节点：结果模板（带 {变量key} 占位；办结时渲染固化，可空） */
  resultTemplate?: string;
  /* ===== 任务预警 SLA（v0.18.0；USER_FORM 专用；从任务派发起算，自然小时支持小数；两档可单配） ===== */
  /**临期时长（小时）：到点发 FLOW_TASK.WARN 事件（通知由事件消息规则配置）；0/空=不启用 */
  warnHours?: number;
  /**超期时长（小时）：到点发 FLOW_TASK.DUE 事件；双配时要求 warnHours≤dueHours（发布校验） */
  dueHours?: number;
  /**MANAGER/DUTY_UPORG 规则的基准人上下文变量 key（U 型；不填=相对发起人）；
   *与 anchorPositionVar 二选一*/
  anchorUserVar?: string;
  /**MANAGER/DUTY_UPORG 规则的基准岗位上下文变量 key（P 型；与 anchorUserVar 二选一）*/
  anchorPositionVar?: string;

  /* ===== 会签（v0.11.0；USER_FORM 专用） ===== */
  /**会签开关：'1'=同节点多人各自独立办理，按完成条件收口（空/0=普通或签：任一办理即作废其余） */
  countersign?: string;
  /**完成条件模式：VETO 一票否决(默认) / ALL 全员收齐意见 / ANY 任一同意 / RATIO 比例 / CUSTOM 自定义表达式 */
  csMode?: string;
  /**RATIO 通过比例（百分数整数 1~100；3人2票通过应配 66） */
  csRatio?: string;
  /**CUSTOM 通过表达式（Aviator；可用 cs.total/cs.approveCount/cs.rejectCount/cs.pending） */
  csPassExpr?: string;
  /**CUSTOM 否决表达式（空=不单独判否决；两式未触发且全员办完默认否决） */
  csRejectExpr?: string;
  /**顺序会签预留位（当前版本不实现；仅 parallel 会签） */
  csSequential?: string;
  /**BIZ_ACTION 节点：业务动作标识（FlowBizActionHandler actionKey） */
  actionKey?: string;
  /**动作参数 → 上下文变量 key 映射：key=动作参数名，value=变量 key */
  paramMap?: { [paramName: string]: string };
  /**动态字段映射（动作声明 dynamicSchema 时；source 空=未绑定不写入） */
  dynamicMappings?: FlowBizMappingRow[];

  /* ===== AI 节点（AI_NODE） ===== */
  /**AI 形态：APP=智能应用 / CHAT=简单问答 */
  aiMode?: string;
  /**APP：智能应用 key */
  appId?: string;
  /**APP 输入模板：key=槽位(MSG_FROM_USER/BG_INFO_FROM_USER)，value=模板文本（{变量key} 占位；
   *  未配置槽位不出现；渲染为空不灌槽） */
  inputs?: { [slot: string]: string };
  /**CHAT：模型客户端 ID（或 AUTO） */
  llmClientId?: string;
  /**CHAT：系统提示词（可空，{变量key} 占位） */
  sysPrompt?: string;
  /**CHAT：用户提示词（必填，{变量key} 占位） */
  userPrompt?: string;
  /**输出模式：TEXT=整段文本声明输出 / JSON=按模板提取 */
  outputMode?: string;
  /**TEXT：动态输出声明行 */
  outputs?: AiOutputDeclRow[];
  /**JSON：样例模板（key 一层） */
  jsonTemplate?: string;
  /**容错档节点级覆盖：strict/standard/lenient；空=全局默认 */
  tolerance?: string;
  /**同步超时秒数节点级覆盖；空=全局默认 60 */
  nodeTimeout?: string;

  /* ===== 变量工具节点（VAR_SET） ===== */
  /**赋值规则（零规则=纯流转：节点仅作连线引导/接线柱） */
  varRules?: VarRuleRow[];

  /* ===== 事件触发节点（EVENT_TRIGGER） ===== */
  /**事件对象码（空=默认 SYSTEM） */
  eventObject?: string;
  /**事件动作码（空=默认 NOTIFY） */
  eventAction?: string;
  /**对象ID模板（{变量key} 渲染；空=FLOW_INSTANCE/SYSTEM 取实例ID，其他对象必填） */
  objectIdTpl?: string;
  /**操作人模板：可直接填用户key或 {变量key} 渲染；空=当前驱动流程的办理人 */
  operatorVar?: string;
  /**对象归属人模板：可直接填用户key或 {变量key} 渲染；空=对象自身属主 */
  objectOwnerVar?: string;
  /**事件主题模板（空=事件侧默认主题） */
  eventSubjectTpl?: string;
  /**事件内容模板（空=无内容） */
  eventContentTpl?: string;
  /**事件参数 → 上下文变量 key 绑定：key=事件参数名，value=变量 key */
  eventParamMap?: { [paramName: string]: string };

  /* ===== 定时等待节点（TIMER） ===== */
  /**定时模式（平级四选一）：DELAY 延时等待 / DATETIME 指定日期时间 / DAILY 每日时刻 / TEMPLATE 时间模板 */
  timerMode?: string;
  /**DELAY：延时数值（正整数或 {变量key}，渲染后须为正数） */
  delayTpl?: string;
  /**DELAY：延时单位 S 秒（仅试运行，发布拦截）/ M 分 / H 时 / D 天（固定选项，不支持变量） */
  delayUnit?: string;
  /**DATETIME：指定日期时间 yyyyMMddHHmmss（内联选择器） */
  atTimeTpl?: string;
  /**DAILY：每日时刻 HHmm（0000~2359） */
  dailyTime?: string;
  /**TEMPLATE：开放式时间模板（yyyyMMddHHmmss 字面量或 {变量key}，渲染后严格格式校验） */
  timeTemplate?: string;
}

/**业务动作动态字段映射行：目标档案 fieldkey ← 流程上下文变量 */
export interface FlowBizMappingRow {
  /**目标字段 fieldkey */
  target: string;
  /**来源上下文变量 key（点号路径；空=未绑定） */
  source?: string;
  /**OVERWRITE 覆盖（默认）/ APPEND 追加（仅多值字段） */
  mode?: string;
  /**source 运行时为空时 true=中止实例；false/空=跳过该字段 */
  abortOnEmpty?: boolean;
}

/**变量工具节点的单条赋值规则：COPY=复制源变量 / TPL=模板生成 / CONST=常量 */
export interface VarRuleRow {
  targetKey: string;   // 目标变量 key（字母开头，字母/数字/下划线/点号；可选已有大写 key）
  mode: 'COPY' | 'TPL' | 'CONST';
  /**目标变量值类型 S 文本 / N 数字 / B 布尔（默认 S；运行时按此转换写回） */
  vtype: string;
  sourceKey?: string;  // COPY：源变量 key
  tpl?: string;        // TPL：模板文本（{变量key} 占位）
  value?: string;      // CONST：常量值
}

/**AI 节点 TEXT 模式动态输出声明行 */
export interface AiOutputDeclRow {
  name: string;         // 输出名（ai.<节点id>.name 末段）
  vtype: string;        // S/N/B
  note?: string;
}

/**画布实时节点（POST api/flownode/loadAllVars 入参元素；变量树与画布即时一致的载体） */
export interface FlowLiveNode {
  nodeid: string;
  nodetype: string;
  title: string;
  paras: string;        // JSON 字符串（后端按文本解析，不在前端序列化两遍）
}

/**提供画布实时节点的函数签名（弹窗/变量选择器 prop；调用时取当时最新内存图） */
export type FlowLiveNodesProvider = () => FlowLiveNode[];

/**新拖入节点的默认参数（决策：执行人规则默认直属上级；办理按钮默认单按钮提交） */
export const defaultParas = (nodetype: string): FlowNodeParas => {
  if (nodetype === 'USER_FORM') {
    return {
      actions: [{ label: '提交', value: '1' }],
      assigneeRule: 'MANAGER', allowTransfer: '0',
    };
  }
  if (nodetype === 'BIZ_ACTION') {
    return { actionKey: '', paramMap: {}, dynamicMappings: [] };
  }
  if (nodetype === 'AI_NODE') {
    return {
      aiMode: 'APP', inputs: {}, outputMode: 'TEXT',
      outputs: [{ name: 'result', vtype: 'S', note: '' }],
    };
  }
  if (nodetype === 'VAR_SET') {
    return { varRules: [] };
  }
  if (nodetype === 'EVENT_TRIGGER') {
    //事件不默认：留空由用户显式点选；操作人留空=当前办理人
    return { eventParamMap: {} };
  }
  if (nodetype === 'TIMER') {
    //默认延时模式、单位天；其余模式配置留待用户
    return {
      timerMode: 'DELAY', delayTpl: '', delayUnit: 'D',
      atTimeTpl: '', dailyTime: '', timeTemplate: '',
    };
  }
  return {};
};
