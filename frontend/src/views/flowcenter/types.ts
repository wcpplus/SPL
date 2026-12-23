/**
 * 流程中心使用的表单树类型（结构与后端 FormTreeDto / empprofile 渲染组件兼容）。
 * 渲染组件 profile_fields_render 按鸭子类型消费，此处定义最小结构。
 */

export interface FlowFormField {
  id?: string;
  fieldkey: string;
  name: string;
  /**1文本 2多行 3数字 4日期 5字典单选 6字典多选 7附件 8静态文本 14时间(HHmmss) */
  fieldtype: string;
  /**渲染组件 FieldDef 要求必填（后端给 "0"/"1"） */
  isrequired: string;
  readonly?: string;
  span: number;
  sortcode: number;
  dicid?: string;
  validreg?: string;
  validlen?: number | null;
  content?: string;
  /**内置选项清单 JSON [{label,value}]（fieldtype=11/12） */
  options?: string;
}

export interface FlowFormGroup {
  /**渲染组件 GroupDef 要求 id 必填（后端发布树分组均带 id） */
  id: string;
  name: string;
  /**1普通分组 2明细分组 */
  gtype?: string;
  groupkey?: string;
  greadonly?: string;
  sortcode?: number;
  fields: FlowFormField[];
}

/**附件元数据（结构兼容渲染组件 FileMeta） */
export interface FlowFileMeta {
  id: string;
  title?: string;
  filename?: string;
  exname?: string;
  filesize?: number;
}

export interface FlowFormTree {
  id?: string;
  version?: number;
  note?: string;
  groups: FlowFormGroup[];
}

/**办理按钮 */
export interface NodeAction {
  label: string;
  value: string;
  /**v0.11.0 会签投票归类 */
  vote?: 'approve' | 'reject';
}

/**v0.11.0 会签投票行*/
export interface CsVoteRowData {
  assigneekey: string;
  assigneename: string;
  state: string;
  decision: string | null;
  note: string | null;
  donetime: string | null;
}

/**v0.11.0 办理窗会签进度（后端 CsFormSummary） */
export interface CsFormSummaryData {
  mode: string;
  total: number;
  approveCount: number;
  rejectCount: number;
  pending: number;
  votes: CsVoteRowData[];
}

/**发起范围：'0'全体可发起 '1'角色限定 '2'岗位限定 */
export type FlowScopeType = '0' | '1' | '2';

/**发起中心：我可发起的流程卡片（小写字段，对应后端 FlowStartController /myflows） */
export interface StartableFlow {
  flowkey: string;
  name: string;
  scopetype: FlowScopeType;
  /**备注说明，后端可能为 null */
  note: string | null;
  /**所属流程分类 ID；'NONE'=未分类 */
  categoryid: string;
  /**配置的 EP 图标组件名（PascalCase）；空/非法时前端按名称关键词/hash 启发式 */
  icon?: string | null;
  /**排序号（后端已按 sortcode,ctime 排好序返回；同分类组内升序，越小越靠前） */
  sortcode?: number | null;
}

/**流程分类节点（全量扁平；GET /api/flowstart/categories） */
export interface FlowCategoryNode {
  id: string;
  name: string;
  /**父分类 ID；顶级='NONE' */
  parentid: string;
  sortcode?: number;
}

/**分类树选中事件：ALL=全部 / CAT=某分类(含子树 ids) / UNCAT=未分类 */
export type CategorySelection =
  | { mode: 'ALL' }
  | { mode: 'CAT'; ids: string[]; name: string }
  | { mode: 'UNCAT' };

/* ===== 试运行（Test Run） ===== */

/**节点进度状态 */
export type TestNodeState = 'done' | 'active' | 'pending' | 'error' | 'running' | 'waiting';

/**试运行节点状态项（GET /api/flowstart/test/status） */
export interface TestNodeStatus {
  id: string;
  title: string;
  /**START / USER_FORM / END*/
  type: string;
  state: TestNodeState;
  /**人工节点：按执行人规则解析出的目标执行人登录名列表（空=无执行人，通常配无人分支） */
  assignees?: string[];
  /**人工节点：岗位基准时的基准岗位变量 key（用于显示执行岗位） */
  anchorPositionVar?: string;
}

/**待决业务动作（暂停在 BIZ_ACTION 节点，等待测试人指示） */
export interface AwaitingAction {
  nodeId: string;
  nodeTitle: string;
  actionKey: string;
  actionTitle: string | null;
  /**动作输出声明：决策窗据此预填 key/vtype */
  outputs: { name: string; vtype: string; note: string }[];
  /**是否配置了失败分支（模拟失败前提示） */
  hasErrorEdge: boolean;
}

/**待触发定时等待（暂停在 TIMER 节点，等待扫描器到点推进） */
export interface AwaitingTimer {
  nodeId: string;
  nodeTitle: string;
  /**预算触发时间 yyyyMMddHHmmss */
  triggerTime: string;
}

/**当前活跃待办（v0.10.0：多支路可同时存在多个） */
export interface CurrentTask {
  id: string;
  /**待办所在节点（多支路各一） */
  nodeid: string;
}

/**试运行整体状态 */
export interface TestStatus {
  /**实例状态 1运行/2完成/5异常 */
  instanceState: string;
  currentNodeId: string | null;
  /**当前全部待办（多支路多个；空数组=无待办） */
  currentTasks: CurrentTask[];
  /**异常态（5）时最近一条 ERROR 留痕的原因，便于排查 */
  errorMessage: string | null;
  /**暂停等待决策的业务动作列表（无则空数组；多支路可多个） */
  awaitingActions: AwaitingAction[];
  /**挂起等待触发的定时节点列表（无则空数组） */
  awaitingTimers: AwaitingTimer[];
  /**全量节点状态（id→state；画布回显着色用，无序） */
  nodes: TestNodeStatus[];
  /**经过路径：按首次到达顺序排列的节点轨迹（面板列表用；重走保原位） */
  trail: TestNodeStatus[];
  /**实际走过的连线 id（过边留痕）；画布据此精确高亮，仅命中的条件边变绿 */
  pathEdges: string[];
  /**最近一条推进作业状态：0待执行/1执行中/2完成/3失败（无作业为空串） */
  jobState: string;
  /**是否有未结束的自动推进（待执行/执行中）；面板据此显示"处理中"并轮询 */
  processing: boolean;
  /**作业失败/等待重试时的最近原因（正常为 null） */
  jobFailReason: string | null;
}

/**流程上下文变量行（后端 flow_variable 有效行） */
export interface FlowContextVariable {
  /**变量名（表单 FIELDKEY 或 sys.* 系统变量） */
  vkey: string;
  /**变量中文名（表单字段名/输出说明/系统变量名；解析不到为 null） */
  vname?: string | null;
  /**值类型 S字符串（明细存 JSON 文本）/N数字/B布尔 */
  vtype: string;
  vvalue: string;
}

/**办理窗装配数据（后端 TaskFormDto） */
export interface TaskFormData {
  instanceid: string;
  instanceTitle: string;
  taskid: string;
  nodeid: string;
  nodename: string;
  flowkey: string;
  flowname: string;
  formTree: FlowFormTree;
  model: Record<string, unknown>;
  actions: NodeAction[];
  fileMetas: Record<string, FlowFileMeta[]>;
  allowTransfer: string;
  /**v0.11.0 会签进度（仅会签节点） */
  countersign?: CsFormSummaryData;
}
