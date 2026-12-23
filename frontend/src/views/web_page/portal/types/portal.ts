/**
 * 门户聚合接口 DTO（与后端 /api/portal/hr/summary、/api/portal/me/summary 对齐）。
 * 注意：这些是后端 @Data DTO，JSON 字段为小驼峰；区别于 DataResult 行的大写字段。
 */

/** 门户视图模式（第三刀扩 perf：绩效驾驶舱，PORTAL_PERF 门控） */
export type PortalViewMode = 'hr' | 'employee' | 'perf';

/* ---------------- HR 驾驶舱 ---------------- */

export interface PortalKpi {
  /** 在职员工总数（含正式推定） */
  activeTotal: number;
  /** 本月入职（事件流水） */
  entryThisMonth: number;
  /** 本月离职（含退休，事件流水） */
  leaveThisMonth: number;
  /** 转正待处理：转正类流程在途申请单数 */
  regularPending: number;
  /** 合同 30 天内到期（按涉及人数） */
  contractExpire30d: number;
}

export interface LifecycleStage {
  /** NOT_ONBOARD / PROBATION / REGULAR / LEAVE_THIS_MONTH / ARCHIVED */
  stage: string;
  stageName: string;
  count: number;
  /** 深链员工管理的 HR_STATUS 码（如 ["3","4"]；未入职为 ["0"]） */
  statusCodes: string[];
  /** 是否仅本月子集（离职/退休当月） */
  monthOnly?: boolean;
}

export interface SeriesItem {
  seriesid: string;
  seriesname: string;
  count: number;
}

export interface SeriesStructure {
  /** 各序列扇区之和（在职主岗口径） */
  total: number;
  items: SeriesItem[];
}

/** 待办紧急度展示规则（无优先级模型，一期由后端/配置给展示级别） */
export type TodoPriority = 'URGENT' | 'IMPORTANT' | 'NORMAL';
/** 待办来源：流程组 / 合同 / 绩效（P6-4 第二刀） */
export type TodoKind = 'FLOW' | 'CONTRACT' | 'PERF';
/** 流程业务分组标识（flow_biztype.TYPEKEY 动态值：种子 onboard/regular/leave + 管理员自建；
 *  string 别名——动态 key 无法编译期枚举） */
export type PortalFlowType = string;

export interface PortalTodoGroup {
  /** 组标识：流程组=分组标识大写（如 ONBOARD）；OTHER / CONTRACT_EXPIRE / PERF 为固定兜底组 */
  group: string;
  title: string;
  kind: TodoKind;
  count: number;
  priority: TodoPriority;
  /** 深链（后端下发，如 /system/flowinstance?portalType=regular、/system/hrcontract?EXPIRE_STATUS=2,3） */
  deepLink: string;
  /** 业务分组标识（仅 FLOW 动态组有值；原地弹窗直接用，免组名反查；OTHER/CONTRACT 组为空） */
  portalType?: string;
  /** 分组图标（EP 组件名，取分组表；空=前端兜底） */
  icon?: string;
  /** 分组描述（取分组表，卡片副标题；空=前端兜底文案） */
  note?: string;
}

export interface MonthlyChanges {
  entry: number;
  regular: number;
  transfer: number;
  leave: number;
}

export interface ContractRemind {
  /** 30 天窗口内最近到期日 yyyyMMdd，无则 null */
  nearestEnd: string | null;
}

/** 近 N 个自然月入职/离职趋势（lifecycle 事件按月 GROUP BY，真实可查） */
export interface MonthlyTrend {
  months: string[];
  entry: number[];
  leave: number[];
}

/** 档案维度分布项（性别/学历）：未填桶 code='' label='未填' */
export interface DistItem {
  code: string;
  label: string;
  count: number;
}

export interface HrPortalSummary {
  kpi: PortalKpi;
  monthlyTrend: MonthlyTrend;
  lifecycle: LifecycleStage[];
  seriesStructure: SeriesStructure;
  todoGroups: PortalTodoGroup[];
  monthlyChanges: MonthlyChanges;
  contractRemind: ContractRemind;
  /** 性别分布（在职口径；档案模板未配置性别字段时为 null，前端隐藏卡片） */
  genderDist: DistItem[] | null;
  /** 学历分布（在职口径；档案模板未配置学历字段时为 null，前端隐藏卡片） */
  educationDist: DistItem[] | null;
}

/* ---------------- 员工自助 ---------------- */

export interface MeProfile {
  loginname: string;
  name: string;
  photoid: string | null;
  /** 0 未入职 / 1 试用 / 2 正式 / 3 离职 / 4 退休 */
  statusCode: string | null;
  statusName: string | null;
  /** 是否"无事件有主岗"的正式推定 */
  statusInferred: boolean;
  positionName: string | null;
  seriesName: string | null;
  levelName: string | null;
  dutyName: string | null;
  orgId: string | null;
  orgName: string | null;
  /** yyyyMMdd，无入职事件为 null（前端显"—"） */
  entryDate: string | null;
  /** 如"3 年 3 个月"，无入职事件为 null */
  tenureText: string | null;
  managerKey: string | null;
  managerName: string | null;
}

export interface MeCounts {
  /** P6-9 起 myTodo 下线：待办合计走 usePortalTodoBadge 单例（流程+绩效四类+申诉两类），与角标/待办卡同源 */
  myApply: number;
  myApplying: number;
}

export interface ProfileCompletion {
  /** 完成度百分比；档案模板未发布时整个对象为 null */
  percent: number;
  percentAll: number;
}

export interface CurrentContract {
  cttypeName: string | null;
  ctno: string | null;
  ctstart: string | null;
  ctend: string | null;
  /** 无固定期限时 ctend='NONE'；未解除为 'NONE' */
  ctterminate: string | null;
  /** 第几次有效合同 */
  times: number;
}

/* ---------------- 门户列表弹窗（F2 将提供 /portal/hr/roster|todos|instances） ---------------- */

export interface RosterQuery {
  title?: string;
  /** 员工状态码 0/1/2/3/4 */
  hrStatus?: string[];
  /** 预置：entryMonth 本月入职 / leaveMonth 本月离职 */
  preset?: 'entryMonth' | 'leaveMonth';
  keyword?: string;
  page?: number;
  pageSize?: number;
}
export interface RosterRow {
  loginname: string;
  name: string;
  orgName: string;
  positionName: string;
  seriesName: string;
  statusCode: string;
  statusName: string;
  entryDate: string | null;
}

export interface HrTodoQuery {
  title?: string;
  /** 流程业务分组标识（flow_biztype 动态 key）；合同组 kind=CONTRACT */
  portalType?: PortalFlowType;
  /** 其他流程：仅查未打启用分组标签的在途流程（与 portalType 互斥；皆空=真全量） */
  otherOnly?: boolean;
  kind?: TodoKind;
  keyword?: string;
  page?: number;
  pageSize?: number;
}
export interface HrTodoRow {
  /** 当前登录用户在该实例的可办任务 id（canHandle=true 时非空）；或签/会签聚合行只带本人那一条 */
  myTaskId: string | null;
  instanceId: string;
  title: string;
  flowName: string;
  groupName: string;
  starterName: string;
  arriveTime: string;
  /** 当前待办办理人姓名聚合（或签/会签多人，去重保序） */
  assigneeNames: string[];
  priority: TodoPriority;
  /** 当前登录用户是否该实例待办办理人之一，否则不显示“办理” */
  canHandle: boolean;
}

export interface FlowInstanceQuery {
  title?: string;
  portalType?: PortalFlowType;
  keyword?: string;
  page?: number;
  pageSize?: number;
}
export interface FlowInstanceRow {
  instanceId: string;
  title: string;
  flowName: string;
  starterName: string;
  stateName: string;
  currentNode: string;
  startTime: string;
  currentTaskId?: string;
  /** 当前登录人是否为该实例在途待办办理人：true 才显示"办理" */
  canHandle?: boolean;
  /** 本人在该实例的可办任务 id（canHandle=true 时非空），办理只用它 */
  myTaskId?: string;
}

export interface ContractQuery {
  title?: string;
  /** 到期档 2=30 天内 / 3=60 天内；空=后端兜底 ['2','3'] */
  expireStatuses?: string[];
  /** 员工状态码；门户固定 ['1','2'] 在职（与合同徽章 activeSet 同源） */
  hrStatus?: string[];
  keyword?: string;
  page?: number;
  pageSize?: number;
}
export interface ContractFile {
  id: string;
  title?: string;
  filename?: string;
  exname?: string;
}
export interface ContractRow {
  /** 员工登录名（行内“用户详情”据此取人） */
  userkey: string;
  empName: string;
  orgName: string | null;
  positionName: string | null;
  ctTypeName: string | null;
  ctNo: string | null;
  /** yyyyMMdd */
  ctStart: string | null;
  /** yyyyMMdd；无固定期限为 null（到期查询不出现） */
  ctEnd: string | null;
  daysLeft: number | null;
  /** 2=30 天内 / 3=60 天内 */
  expireStatus: string;
  /** 合同扫描件附件（无附件为空数组） */
  files: ContractFile[];
}

export interface PageResult<T> {
  data: T[];
  totalSize: number;
  page: number;
  pageSize: number;
}

/* ---------------- P6-4 门户绩效化（第二刀·HR 视图 E3/E4） ---------------- */

/** E3 绩效阶段分布一档（恒六档 2~7，缺档 count=0；按周期数非人数） */
export interface PerfStage {
  /** 周期态 CSTATE 码：2~7 */
  stage: string;
  /** 阶段中文名（后端单点下发） */
  stageName: string;
  count: number;
}

/** HR 门户组织目标分解树节点（/api/portal/hr/target-tree，森林=多根数组；矩形树图/旭日图通用） */
export interface TargetTreeNode {
  /** 目标 ID */
  id: string;
  /** 目标名称 */
  name: string;
  /** 层级码：1企业/2部门/3岗位/4个人（可跳层挂载） */
  tgtlevel: string;
  /** 状态：1启用/0禁用（删除态 9 不下发） */
  state: string;
  /** 扇区面积值：叶子=1，父=叶子后代累计数 */
  value: number;
  /** 子树节点总数（含自身） */
  totalCount: number;
  /** 直接子节点（叶子为空数组） */
  children: TargetTreeNode[];
}

/** E4 进行中周期列表入参（cstate 空=六档全量；title 仅弹窗回显） */
export interface PerfCycleQuery {
  title?: string;
  /** 环图图例单档下钻码 2~7；空=全量 */
  cstate?: string;
  keyword?: string;
  page?: number;
  pageSize?: number;
}

/** E4 进行中周期行（轻量列，无 CONFJSON） */
export interface PerfCycleRow {
  cycleId: string;
  cycleName: string;
  projectName: string | null;
  cstate: string;
  /** yyyyMMdd */
  beginDate: string | null;
  endDate: string | null;
  /** 参与人数=周期有效考核表数 */
  memberCount: number;
  /** P6-9 该周期未完成点评面谈数（含点评人空缺缺口；非已发布周期恒 0） */
  pendingInterviewCount: number;
}

export interface MePortalSummary {
  profile: MeProfile;
  counts: MeCounts;
  /** 模板未发布为 null */
  profileCompletion: ProfileCompletion | null;
  /** 无有效合同为 null */
  currentContract: CurrentContract | null;
}

/* ---------------- P6-4 门户绩效化（第一刀·员工视图 E1/E2） ---------------- */

/** E1 待确认条目（同表自管特例按 self/mgr 拆两条） */
export interface PortalPerfConfirmItem {
  sheetId: string;
  cycleId: string;
  cycleName?: string | null;
  /** 考核项目（方案）名，待办首标题；项目软删为 null，回退周期名 */
  projectName?: string | null;
  objKey: string;
  objName?: string | null;
  mgrKey?: string | null;
  sstate: string;
  selfConfirm: string;
  mgrConfirm: string;
  cstate?: string | null;
  beginDate?: string | null;
  endDate?: string | null;
  confirmDeadline?: string | null;
  /** self=待我本人确认，mgr=待我上级复核 */
  todoType: 'self' | 'mgr';
}

/** E1 待评价条目（按 fillMode 分流环评/共评办结窗） */
export interface PortalPerfEtaskItem {
  etaskId: string;
  cycleId: string;
  sheetId: string;
  groupId?: string | null;
  unitId: string;
  raterKey: string;
  tstate: string;
  cycleName?: string | null;
  /** 考核项目（方案）名，待办首标题；项目软删为 null，回退周期名 */
  projectName?: string | null;
  objName?: string | null;
  groupName?: string | null;
  unitName?: string | null;
  groupType?: string | null;
  fillMode: 'ticket' | 'shared';
}

/** E1 待点评面谈条目（P6-9：我作为点评人且未提交完成，点击按 interviewId 直开办结窗） */
export interface PortalPerfInterviewItem {
  interviewId: string;
  cycleId: string;
  sheetId: string;
  cycleName?: string | null;
  /** 考核项目（方案）名，待办首标题；项目软删为 null，回退周期名 */
  projectName?: string | null;
  /** 被点评人登录名 */
  objKey: string;
  /** 被点评人姓名 */
  objName?: string | null;
}

/** E1 员工绩效待办聚合（零入参强制本人；P6-9 增点评面谈第四类） */
export interface PortalPerfTodo {
  selfConfirmCount: number;
  mgrConfirmCount: number;
  etaskCount: number;
  /** P6-9 待我点评面谈数 */
  interviewCount: number;
  confirmItems: PortalPerfConfirmItem[];
  etaskItems: PortalPerfEtaskItem[];
  interviewItems: PortalPerfInterviewItem[];
}

/* ---------------- P6-4 门户绩效化（第三刀·绩效视图 E5） ---------------- */

/** E5 绩效驾驶舱管理视角聚合（在途周期全局口径，非本人待办；2026-12 重设计） */
export interface PerfSummary {
  /** 进行中周期数（六档求和；排除待启动/已停止/已归档） */
  activeCycleCount: number;
  /** 考核覆盖工作量=在途有效考核表数（人次语义） */
  coveredSheetCount: number;
  /** 在职员工总数（与 HR 驾驶舱同源） */
  activeEmployeeCount: number;
  /** 在途考核覆盖的不重复员工数 */
  coveredUserCount: number;
  /** 员工覆盖率（0~100）=覆盖不重复员工/在职总数 */
  coverageRate: number;
  /** 目标确认率（0~100） */
  confirmRate: number;
  /** 评价完成率（0~100） */
  etaskCompletionRate: number;
  /** 公示中周期数（CSTATE=6） */
  publicityCycleCount: number;
  /** 在途周期内未办结申诉工单数 */
  pendingAppealCount: number;
  /** 待受理申诉数（ASTATE=1） */
  pendingReceiveCount: number;
  /** 待处理申诉数（已分派/处理中 ASTATE=2,3） */
  pendingHandleCount: number;
  /** 待办点评面谈数（跨周期求和，含点评人空缺；仅已发布非归档周期可能有数），单位条 */
  pendingInterviewCount: number;
  /** 六档阶段分布（玫瑰图/漏斗图共用） */
  stages: PerfStage[];
  /** 周期趋势点（时间正序；双轴图：参与人次＋均分，均分未定格为 null） */
  cycleTrend: CycleTrendPoint[];
  /** 考核表按 SSTATE 表态的分布（只含有行的状态） */
  sheetStates: SheetStateCount[];
  /** 最近出结果的已发布未归档周期（按发布时刻倒序，限 6 个） */
  publishedCycles: PublishedCycle[];
}

/** 周期趋势一个点（summary.cycleTrend 元素，只表达参与人次规模） */
export interface CycleTrendPoint {
  cycleId: string;
  cycleName: string;
  cstate: string;
  beginDate: string | null;
  endDate: string | null;
  memberCount: number;
  /** 该周期员工覆盖率（0~100，按当前在职总数算） */
  coverageRate: number;
}

/** 考核表状态分布一行（summary.sheetStates 元素） */
export interface SheetStateCount {
  /** 考核表态码 1~9 */
  sstate: string;
  count: number;
}

/** 最近出结果的已发布周期（summary.publishedCycles 元素） */
export interface PublishedCycle {
  cycleId: string;
  cycleName: string;
  projectName: string | null;
  beginDate: string | null;
  endDate: string | null;
  /** 正式发布时刻 yyyyMMddHHmmss */
  publishTime: string | null;
  memberCount: number;
}

/** E2 我的绩效卡单行（五入口＋公示布尔由后端单点下发） */
export interface MyPerfCycle {
  sheetId: string;
  cycleId: string;
  cycleName: string;
  /** 考核项目（方案）名，卡片首标题；项目软删为 null，回退周期名 */
  projectName?: string | null;
  cstate: string;
  sstate: string;
  selfConfirm: string;
  mgrConfirm: string;
  objKey: string;
  objName?: string | null;
  mgrKey?: string | null;
  confirmDeadline?: string | null;
  beginDate?: string | null;
  endDate?: string | null;
  openAppealCount: number;
  schemeEntry: boolean;
  resultEntry: boolean;
  appealEntry: boolean;
  checkinEntry: boolean;
  /** P6-8 收口：仅我作为点评人的办理记录才为 true，被点评人不显示入口 */
  interviewEntry: boolean;
  /** 行内"公示（N）"按钮显隐：持点码且周期公示中（CSTATE=6） */
  publicityVisible: boolean;
  /** 该周期公示名单人数 */
  publicityCount: number;
  interviewId?: string | null;
}
