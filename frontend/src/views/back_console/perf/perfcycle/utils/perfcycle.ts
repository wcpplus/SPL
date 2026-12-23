/**
 * 考核周期前端类型与字典（P4-F1-4）。
 * 契约：docs/2-开发指南/api-contract/farm2-perf/perfcycle.openapi.yaml
 */
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';

/** 项目下拉选项（api/perfproject/query 行，DataResult 动态 Map 取 ID/NAME/PROKEY） */
export interface ProjectOptionRow {
  ID: string;
  NAME: string;
  PROKEY: string;
}

/** 周期列表行（DataResult 大写列；不含 CONFJSON） */
export interface CycleRow {
  ID: string;
  PROJECTID: string;
  NAME: string;
  BEGINDATE: string;
  ENDDATE: string;
  /** 1待启动/2确认中/3执行中/4评价中/5校准中/6公示中/7已发布/8已停止 */
  CSTATE: string;
  /** 0非归档/1已归档；主状态 CSTATE 仍保持原业务阶段 */
  ARCHSTATE: string;
  ISLATEST: string;
  CTIME: string;
}

export interface ValidateFinding {
  code: string;
  message: string;
  loc?: {
    type: string;
    id: string;
    name: string;
    key?: string;
    groupId?: string;
    groupName?: string;
  };
}

export interface ValidateReport {
  errorCount: number;
  warningCount: number;
  errors: ValidateFinding[];
  warnings: ValidateFinding[];
}

export interface ProjectBrief {
  id: string;
  name: string;
  cycletype: string;
  cycleanchor?: string;
  needconfirm: string;
  confirmdays?: number;
}

export interface Defaults {
  name: string;
  begindate: string;
  enddate: string;
}

export interface RosterRow {
  loginname: string;
  name: string;
  orgid: string;
  orgname?: string;
  postid: string;
  postname?: string;
  mgrkey: string;
  mgrname?: string;
  coef: number;
  flags: string[];
  /** 前端本地态：向导临时加人标记（预览与启动的人员画像均由服务端装载） */
  _added?: boolean;
}

export interface GroupStat {
  id: string;
  name: string;
  pickmode: string;
  ratercount?: number;
  minvotes?: number;
  refUnitCount: number;
  candidateCount: number;
  freezeRows: number;
  etaskEstimate: number;
  shortageSheets: number;
  needPick: boolean;
}

export interface WindowRow {
  /** F2c-2 主维度：评价人单元 */
  unitId: string;
  unitName: string;
  /** 冗余组字段 */
  groupId: string;
  groupName: string;
  winBegin: string;
  winEnd: string;
}

export interface Stats {
  sheetCount: number;
  raterListRows: number;
  etaskEstimate: number;
  noManagerCount: number;
  noMainPostCount: number;
  multiMainPostCount: number;
  resolveFailEstimate: number;
}

export interface PrepareView {
  project: ProjectBrief;
  defaults?: Defaults;
  suggestName?: string;
  validate: ValidateReport;
  roster: RosterRow[];
  groups: GroupStat[];
  windows: WindowRow[];
  stats: Stats;
  /** none/warn/block */
  gate: string;
}

export interface StartDto {
  projectid: string;
  name: string;
  begindate: string;
  enddate: string;
  addedLogins: string[];
  removedLogins: string[];
  coefMap: Record<string, number>;
  noteMap?: Record<string, string>;
}

export interface StartResult {
  cycleId: string;
  cycleName: string;
  cstate: string;
  sheetCount: number;
  raterListRows: number;
  resolveFailCount: number;
  windowCount: number;
}

/* ---------------- F1-5 周期详情四区 ---------------- */

/** 详情视图（GET api/perfcycle/{id}） */
export interface CycleDetailView {
  cycle: {
    id: string;
    name: string;
    projectid: string;
    projectName: string;
    begindate: string;
    enddate: string;
    cstate: string;
    islatest: string;
    ctime: string;
    /** F1b 确认截止日 yyyyMMdd；null=不限期 */
    confirmdeadline?: string | null;
    /** F1b 快照开关：本周期是否走目标确认（控制确认卡片显隐） */
    needConfirm?: boolean;
    /** F1b 快照开关：true=双签，false=仅本人确认 */
    needMgrConfirm?: boolean;
    /** R2c 公示双期限（仅 6/7 有值，yyyyMMddHHmmss；阶段状态卡消费） */
    publishBegin?: string | null;
    publishEnd?: string | null;
    appealEnd?: string | null;
    /** R2c 完成校准时刻（非空=校准完成） */
    calibtime?: string | null;
    /** R2c 全场结果版本号 */
    resultRev?: number | null;
    /** R2c 预演公示/申诉截止（仅校准中 5 有值，yyyyMMddHHmmss） */
    projectedPublishEnd?: string | null;
    projectedAppealEnd?: string | null;
  };
  /** F1b 确认窗口卡片统计（仅 needConfirm 周期有值，否则 null/缺省） */
  confirmStats?: ConfirmStats | null;
  sheetStats: {
    total: number;
    exempt: number;
    /** 已保存进公示名单的真实人数，与考核表 SSTATE=6 数量无关 */
    publicityTotal: number;
    bySstate: { state: string; count: number }[];
  };
  windows: DetailWindowRow[];
  raterStats: RaterStatRow[];
  failStats: {
    total: number;
    pending: number;
    /** 已结案（FSTATE=4 已废弃 + FSTATE=3 系统自动跳过），默认台账视图隐藏 */
    closed: number;
    byFstate: { state: string; count: number }[];
  };
  /** F2a-3 进度看板（评价组×评价人单元；F6-5 起含 7 型数据提取行） */
  progress: ProgressRow[];
  /** 冻结组名/单元名映射（台账展示回填；键缺失时前端退化为显示 ID） */
  groupNames: Record<string, string>;
  unitNames: Record<string, string>;
}

/** F6-5 看板缺采明细：哪个人的哪个指标没采到 */
export interface BlockedDetail {
  sheetId: string;
  /** 考核对象姓名 */
  sheetName: string;
  /** 指标键 */
  indkey: string;
  /** 指标名（缺失时退化显 indkey） */
  indname: string | null;
}

/** F2a-3 进度看板行（GET /perfcycle/{id} 的 progress 节点；F6-5 起 7 型同行带采集态） */
export interface ProgressRow {
  groupId: string;
  groupName: string;
  unitId: string;
  unitName: string;
  evaltype: string;
  anonymous: string;
  /** 应评=待评+已交+关闭真人任务数（7 型恒 0） */
  expected: number;
  pending: number;
  submitted: number;
  closed: number;
  /** 跳过占位（NONE，TSTATE=3；7 型恒 0，提取跳过看 skippedLedgers） */
  exempt: number;
  /** 待处理台账（FSTATE=1） */
  pendingFails: number;
  /** F3-4 待再关闭（REOPENFLAG=1 且仍待评的任务数，D-61；0 不显色，可点钻取） */
  reopenCnt: number;

  /*---------------- F6-5 数据提取（7 型）四态+定格来源失效；1~6 型恒默认值 ----------------*/

  /** 已采系统票数（SRCIDS 非空，有真实池行支撑） */
  extractedTickets: number;
  /** 默认值系统票数（SRCIDS 空串：零行时按空值策略写的默认值票） */
  defvalTickets: number;
  /** 缺采票位数（已开窗考核表的预期指标−实际系统票差异；未开窗不计） */
  blockedTickets: number;
  /** 跳过台账数（FAILTYPE=7、FSTATE=3） */
  skippedLedgers: number;
  /** 定格来源失效票数（FROZEN=1 且来源池行已作废/已清理；知情不改分，重采可纠错） */
  staleFrozenTickets: number;
  /** 缺采明细（悬浮下钻） */
  blockedDetails: BlockedDetail[];

  /*---------------- F7-S4 共评组 7 型（perf_shared_score 口径） ----------------*/

  /** 人工覆盖槽数（接管槽当前来源为人工；自动取数保护不覆盖，仅手动重采可反向覆盖），环评组恒 0 */
  manualOverrideTickets: number;
  /** 最近取数时间 yyyyMMddHHmmss（系统痕迹最大时间；从未取到数为 null） */
  lastExtractTime: string | null;
}

/** F2a-3 台账人工处置结果（fails/assign|skip|revive） */
export interface FailHandleResult {
  failId: string;
  fstate: string;
  etaskAdded: number;
  etaskReopened: number;
  placeholderAdded: number;
  etaskRemoved: number;
  sheetsAdvanced: number;
}

export interface DetailWindowRow {
  /** F2c-2 主维度：评价人单元 ID */
  unitId: string;
  unitName: string;
  /** 冗余：所属评价组（按组折叠展示） */
  groupId: string;
  groupName: string;
  /** 单元 WINDJSON 配置（启动即建待开行）；false=无配置，靠手动建行 */
  configured: boolean;
  winbegin?: string;
  winend?: string;
  /** 1待开/2已开/3已关；null=未建行 */
  wstate?: string;
  opentime?: string;
  closetime?: string;
  /** F2b-2 开窗合规闸（F2c-2 单元维度）：6 型单元引用的 360 组合规=true（非 6 型恒 true） */
  pickReady?: boolean;
  /** 未达标被评人姓名（开窗前强确认列名；全合规为空数组） */
  unreadyNames?: string[];
  /** F2c-2 前置软提醒：全部前置单元窗已关=true；无前置恒 true */
  prereqReady?: boolean;
  /** 未就绪前置单元全限定名全集（「组名/单元名」，E1+E2 合并去重，跨组同名不合并；悬停明细用） */
  prereqNames?: string[];
  /** E1 回显边（SHOWUNITS）未关窗的回显源单元名，打「回显：xx」灰标签 */
  prereqEchoNames?: string[];
  /** E2 引用边（REFGROUPS）尚有单元窗未关的引用组名（按组去重），打「引用：xx」灰标签 */
  prereqRefGroupNames?: string[];
}

/** 批量动作逐单元结果（/window/batch、/advance/batch；独立事务部分失败不连坐） */
export interface BatchResultItem<T = unknown> {
  unitId: string;
  unitName: string;
  success: boolean;
  /** 失败原因（成功为 null） */
  error?: string | null;
  /** 成功载荷：批量开窗为 WindowOpenResult，批量建窗为 null */
  data?: T | null;
}

export interface BatchResult<T = unknown> {
  total: number;
  succeeded: number;
  items: BatchResultItem<T>[];
}

/** F2b-2 评价任务对账摘要（无动作时全 0） */
export interface ReconcileSummary {
  added: number;
  removed: number;
  placeholderAdded: number;
  placeholderRemoved: number;
  reopened: number;
  failDiscarded: number;
  failAdded: number;
}

/** 圈定/回避写操作结果（F2b-2 起替代纯整数） */
export interface RaterPickResult {
  changed: number;
  reconcile: ReconcileSummary;
}

/** 开窗执行结果（POST /perfcycle/advance，F2c-2 单元维度） */
export interface WindowOpenResult {
  cycleId: string;
  unitId: string;
  unitName: string;
  /** 冗余组字段 */
  groupId: string;
  groupName: string;
  /** false=窗口已开过，幂等返回未重复物化 */
  opened: boolean;
  sheetCount: number;
  /** 物化任务数（含 FAILSAFE=1 跳过占位行） */
  etaskCount: number;
  skipCount: number;
  manualCount: number;
  extractCount: number;
  advancedSheets: number;
  warnings: string[];
}

/** 关窗定格结果（POST /perfcycle/window/close，F2c-2 单元维度） */
export interface WindowCloseResult {
  cycleId: string;
  unitId: string;
  unitName: string;
  /** 冗余组字段 */
  groupId: string;
  groupName: string;
  /** false=窗口已关，幂等返回未重复扫尾 */
  closed: boolean;
  /** 未交任务关闭数（TSTATE 1→4） */
  closedTasks: number;
  /** 活跃台账收口数（FSTATE 1/2→3 系统跳过） */
  failsClosed: number;
  /** 为收口台账补建的 NONE 占位数 */
  placeholdersAdded: number;
  /** 系统评分票定格数（F3/F6 上线前恒 0） */
  frozenScores: number;
  /** 考核表 SSTATE 4→5 推进数（F3 上线前恒 0） */
  advancedSheets: number;
}

export interface RaterStatRow {
  groupId: string;
  groupName: string;
  pickmode: string;
  ratercount?: number;
  minvotes?: number;
  total: number;
  l1: number;
  l2: number;
  l3: number;
  /** 被评人数（组内 distinct 考核表数） */
  sheetCount?: number;
  /** 合规被评人数（过三级合规线） */
  readyCount?: number;
  /** 未达标被评人姓名（页签悬停用） */
  unreadyNames?: string[];
  /** F2b-2 有效名单中当前停用/离职/非启用账号的评价人姓名 */
  disabledNames?: string[];
  /** F2c-2 冻结闸（D-47）：引用本组的 6 型单元任一关窗定格=true，圈定工作台只读 */
  frozen?: boolean;
  /** 导致冻结的关窗单元名（警示条点名；未冻结为空数组） */
  frozenUnitNames?: string[];
}

/** 花名册行（DataResult 大写列；api/perfsheet/query） */
export interface SheetRow {
  ID: string;
  OBJKEY: string;
  OBJNAME: string;
  ORGNAME?: string;
  POSTNAME?: string;
  MGRKEY: string;
  SSTATE: string;
  COEF: number;
  EXEMPTTYPE: string;
  NOTE?: string;
  CTIME: string;
  /** F1b 本人确认位/时间（确认下钻窗列；动态列机制，免确认项目为初始 0/null） */
  SELFCONFIRM?: string;
  SELFCONFIRMTIME?: string | null;
  /** F1b 上级复核位/时间（仅本人模式启动即占位 1、时间恒 null=无需复核） */
  MGRCONFIRM?: string;
  MGRCONFIRMTIME?: string | null;
}

/** F1b 确认窗口卡片统计（GET /perfcycle/{id} 的 confirmStats，对齐后端 ConfirmStatsView） */
export interface ConfirmStats {
  /** 应确认=正常表总数（不含特殊处理） */
  dueTotal: number;
  /** 已完成=双签齐正常表（含已推进到执行中的） */
  doneCount: number;
  /** 待确认=仍在待确认态（SSTATE=1）的正常表 */
  pendingCount: number;
  /** 特殊处理人数（另计不进胶囊分母） */
  exemptCount: number;
}

/** F1b 下钻预设（/perfsheet/query 的 confirmFilter 白名单四值，与 ConfirmStats 同口径） */
export type ConfirmFilter = 'due' | 'done' | 'pending' | 'exempt';

/** 圈定工作台名单行（api/perfsheet/raterlist；F2b 起可写并带富化列） */
export interface RaterListRow {
  ID: string;
  SHEETID: string;
  RATERGROUPID: string;
  CANDIDATEKEY: string;
  CANDNAME: string;
  LSTATE: string;
  REASON?: string;
  AUDITKEY: string;
  AUDITTIME?: string;
  OBJNAME?: string;
  /** F2b 服务端富化：当前账号状态 0未入职/1试用/2正式/3离职/4退休/X停用异常 */
  HRSTATUS?: string;
  HRSTATUSNAME?: string;
  /** F2b 服务端富化：当前主岗机构/岗位名 */
  ORGNAME?: string;
  POSTNAME?: string;
  /** 同考核表×同 360 组的已圈（LSTATE=2）总数，圈定档合规判定用 */
  PICKCNT?: number;
  /** 同考核表×同 360 组的有效评价人数（LSTATE 1/2，回避出局），直发档合规判定用 */
  READYCNT?: number;
  /** 同考核表×同 360 组的候选总数（三态全计），M/N 皆空时全员档满员合规线 */
  TOTALCNT?: number;
}

/** 圈定工作台筛选快照（查询分页与全选匹配批量共用，对齐后端 RaterMatch） */
export interface RaterMatch {
  cycleid: string;
  groupid: string;
  sheetid?: string;
  lstate?: string;
  keyword?: string;
  hrstatuses?: string[];
  orgid?: string;
  auditsource?: '' | 'system' | 'manual';
  auditkey?: string;
  underMin?: boolean;
  page?: number;
  pagesize?: number;
}

/** 圈入/取消/撤销请求（mode=ids 行 ID 集合；mode=match 筛选全量命中） */
export interface RaterStatePayload {
  cycleid: string;
  ratergroupid: string;
  /** 2=圈入，1=回待圈 */
  target: '1' | '2';
  mode: 'ids' | 'match';
  ids?: string[];
  match?: RaterMatch;
}

/** 回避请求（原因必填 ≤512，批量共用） */
export interface RaterAvoidPayload {
  cycleid: string;
  ratergroupid: string;
  reason: string;
  mode: 'ids' | 'match';
  ids?: string[];
  match?: RaterMatch;
}

/** 圈定模板预览/执行请求 */
export interface RaterTemplatePayload {
  cycleid: string;
  ratergroupid: string;
  sourcesheetid: string;
  targetsheetids: string[];
}

/** 模板对齐结果（预览/执行同构；预览时 reconcile 为空摘要） */
export interface RaterTemplateResult {
  sourceSheetId: string;
  sourcePickCount: number;
  targetCount: number;
  pickRows: number;
  unpickRows: number;
  skippedAvoidRows: number;
  reconcile?: ReconcileSummary;
  details: { sheetid: string; objname: string; pick: number; unpick: number; skipped: number }[];
}

/** 失败台账行（api/perfcycle/fails，只读；组名/单元名走冻结映射） */
export interface FailRow {
  ID: string;
  SHEETID: string;
  GROUPID: string;
  UNITID: string;
  EVALTYPE: string;
  FAILTYPE: string;
  REASON?: string;
  FAILSAFE?: string;
  FSTATE: string;
  /** 首个指派人登录名（FSTATE=2；追加指派不覆盖） */
  ASSIGNKEY?: string;
  ASSIGNNAME?: string;
  /** F2a-3 已指派行的当前在评评价人完整名单（同键 TSTATE 1/2 真人任务；仅 FSTATE=2 行有此字段） */
  ASSIGNEES?: { login: string; name: string }[];
  HANDLERKEY?: string;
  HANDLETIME?: string;
  OBJNAME?: string;
}

export interface SheetCreateResult {
  sheetCount: number;
  raterListRows: number;
  resolveFailRows: number;
  /** F2b-2 开窗中评价组内补物化的评价任务数（真人+占位） */
  etaskAdded?: number;
  skippedGroups: string[];
}

/** 周期态字典（CSTATE） */
export const CSTATE_DICT: Record<string, { label: string; type: 'info' | 'warning' | 'primary' | 'success' | 'danger' }> = {
  '1': { label: '待启动', type: 'info' },
  '2': { label: '确认中', type: 'warning' },
  '3': { label: '执行中', type: 'primary' },
  '4': { label: '评价中', type: 'primary' },
  '5': { label: '校准中', type: 'warning' },
  '6': { label: '公示中', type: 'warning' },
  '7': { label: '已发布', type: 'success' },
  '8': { label: '已停止', type: 'danger' },
};

/** 考核表态字典（SSTATE） */
export const SSTATE_DICT: Record<string, { label: string; type: 'info' | 'warning' | 'primary' | 'success' | 'danger' }> = {
  '1': { label: '待目标确认', type: 'warning' },
  '2': { label: '执行中', type: 'primary' },
  '3': { label: '待评价', type: 'primary' },
  '4': { label: '评价中', type: 'primary' },
  '5': { label: '待校准', type: 'warning' },
  '6': { label: '公示中', type: 'warning' },
  '7': { label: '已发布', type: 'success' },
  '8': { label: '跟踪完成', type: 'success' },
  '9': { label: '特殊处理', type: 'danger' },
};

/** F2b-2 对账摘要人话文案；无联动动作返回空串 */
export function reconcileText(summary?: ReconcileSummary): string {
  if (!summary) {
    return '';
  }
  const parts: string[] = [];
  if (summary.added) {
    parts.push(`补建任务 ${summary.added}`);
  }
  if (summary.removed) {
    parts.push(`撤除未交 ${summary.removed}`);
  }
  if (summary.placeholderAdded) {
    parts.push(`跳过占位 ${summary.placeholderAdded}`);
  }
  if (summary.placeholderRemoved) {
    parts.push(`撤销占位 ${summary.placeholderRemoved}`);
  }
  if (summary.failDiscarded) {
    parts.push(`台账废弃 ${summary.failDiscarded}`);
  }
  if (summary.failAdded) {
    parts.push(`新增台账 ${summary.failAdded}`);
  }
  return parts.length ? `；任务联动：${parts.join('、')}` : '';
}

/** 窗口态字典（WSTATE） */
export const WSTATE_DICT: Record<string, { label: string; type: 'info' | 'warning' | 'primary' | 'success' }> = {
  '1': { label: '待开', type: 'info' },
  '2': { label: '已开', type: 'primary' },
  '3': { label: '已关', type: 'success' },
};

/** 360 名单态字典（LSTATE） */
export const LSTATE_DICT: Record<string, { label: string; type: 'info' | 'warning' | 'primary' | 'success' }> = {
  '1': { label: '候选有效', type: 'info' },
  '2': { label: '中签/圈定', type: 'primary' },
  '3': { label: '回避/未中签', type: 'warning' },
};

/** 账号状态字典（HR 分类器：0未入职/1试用/2正式/3离职/4退休；X=不在启用全集=停用/删除） */
export const HRSTATUS_DICT: Record<string, { label: string; type: 'info' | 'warning' | 'primary' | 'success' | 'danger' }> = {
  '0': { label: '未入职', type: 'info' },
  '1': { label: '试用', type: 'warning' },
  '2': { label: '正式', type: 'primary' },
  '3': { label: '离职', type: 'danger' },
  '4': { label: '退休', type: 'warning' },
  X: { label: '停用/异常', type: 'danger' },
};

/** 圈定操作来源选项（AUDITKEY=NONE 即系统行） */
export const AUDIT_SOURCE_OPTIONS = [
  { value: 'manual', label: '人工处置' },
  { value: 'system', label: '系统生成' },
] as const;

/*---------------- 特殊处理原因（EXEMPTTYPE，2026-11-05 字典化） ----------------*/

/** 特殊处理原因字典标识（farm2_auth_dicentity.KEYID） */
export const PERF_EXEMPT_DICT_KEY = 'PERF_EXEMPT_TYPE';
/** 系统内置键：0 正常=引擎/SQL 语义锚点；4 其他=字典缺失时的兜底原因 */
export const EXEMPT_KEY_NORMAL = '0';
export const EXEMPT_KEY_OTHER = '4';

/** 特殊处理下拉选项 */
export interface ExemptOption {
  keyid: string;
  name: string;
  /** 系统内置项（0 正常/4 其他），不来自字典 */
  builtin?: boolean;
}

/** 字典接口返回行（实体 JSON 小写字段；sortcode 控序） */
interface ExemptDictItem {
  keyid: string;
  name: string;
  sortcode?: number;
}

/** 字典未配置/接口失败时的最小内置选项（正常 + 其他） */
export const FALLBACK_EXEMPT_OPTIONS: ExemptOption[] = [
  { keyid: EXEMPT_KEY_NORMAL, name: '正常', builtin: true },
  { keyid: EXEMPT_KEY_OTHER, name: '其他', builtin: true },
];

/** 字典 map 未命中时的中文兜底：内置键给内置名，未知键统一「特殊处理」，空值给空串，
 *  任何情况下都不把 keyid 数字码直接抛给用户。 */
export function exemptFallbackName(key?: string | null): string {
  if (!key) return '';
  const hit = FALLBACK_EXEMPT_OPTIONS.find((o) => o.keyid === key);
  return hit ? hit.name : '特殊处理';
}

let exemptOptionsPromise: Promise<ExemptOption[]> | null = null;

/**
 * 加载特殊处理原因选项：0 正常固定首位 → 字典项按 sortcode 升序 → 4 其他固定末位
 * （字典自配键 4 时不重复追加）。模块级 Promise 缓存；字典缺失/接口失败回退内置两项。
 */
export function loadExemptOptions(): Promise<ExemptOption[]> {
  if (exemptOptionsPromise) {
    return exemptOptionsPromise;
  }
  exemptOptionsPromise = farm2Request
    .submit('api/dictype/dicTypes', RequestTypeEnum.post, undefined, { id: PERF_EXEMPT_DICT_KEY })
    .then((resp: unknown) => {
      const rows = ((resp as { data?: ExemptDictItem[] }).data) ?? [];
      const dictRows = rows
        .filter((r) => r.keyid && r.keyid !== EXEMPT_KEY_NORMAL)
        .sort((a, b) => (a.sortcode ?? 0) - (b.sortcode ?? 0));
      const options: ExemptOption[] = [
        { keyid: EXEMPT_KEY_NORMAL, name: '正常', builtin: true },
      ];
      for (const r of dictRows) {
        options.push({ keyid: r.keyid, name: r.name });
      }
      if (!dictRows.some((r) => r.keyid === EXEMPT_KEY_OTHER)) {
        options.push({ keyid: EXEMPT_KEY_OTHER, name: '其他', builtin: true });
      }
      return options;
    })
    .catch(() => FALLBACK_EXEMPT_OPTIONS.map((o) => ({ ...o })));
  return exemptOptionsPromise;
}

/** 失败类型字典（FAILTYPE） */
export const FAILTYPE_DICT: Record<string, string> = {
  '1': '无直属上级',
  '2': '汇报链断裂或环',
  '3': '岗位/职务空缺',
  '4': '候选不足下限',
  '5': '停用或离职',
  '6': '抽样不足',
  '7': '数据缺失跳过',
  '9': '其他',
};

/** 处置态字典（FSTATE） */
export const FSTATE_DICT: Record<string, { label: string; type: 'info' | 'warning' | 'primary' | 'success' }> = {
  '1': { label: '待处理', type: 'warning' },
  '2': { label: '已指派', type: 'primary' },
  '3': { label: '已跳过', type: 'info' },
  '4': { label: '已废弃', type: 'info' },
};

/** 评价人解析型字典（EVALTYPE） */
export const EVALTYPE_DICT: Record<string, string> = {
  '1': '本人',
  '2': '直属上级',
  '3': '上级某岗位',
  '4': '上级某职务',
  '5': '指定人',
  '6': '360 组',
  '7': '数据提取',
};

/** 花名册黄标字典 */
export const FLAG_DICT: Record<string, { label: string; type: 'warning' | 'info' | 'danger' }> = {
  NO_MANAGER: { label:      '无直属上级由管理员强制确认', type: 'danger' },
  NO_MAIN_POST: { label:    '无主岗（机构/岗位启动时记为无）', type: 'warning' },
  MULTI_MAIN_POST: { label: '主岗数据异常按最新任职快照', type: 'info' },
};

/* ---------------- R48 周期页项目导航树（纯前端组装） ---------------- */

/** 导航树节点：root 虚拟根 / category 分类文件夹（点击过滤子树并展开）/ project 项目叶子（点击过滤右表） */
export interface CycleNavNode {
  id: string;
  label: string;
  kind: 'root' | 'category' | 'project';
  /** 项目叶子的项目 ID（PROJECTID 过滤用） */
  projectId?: string;
  children?: CycleNavNode[];
  /** R48：周期数（项目=自身；分类/根=子树汇总；无周期为 0） */
  count?: number;
}

/** 分类扁平行（api/perfptype/query，DataResult 大写列） */
export interface PtypeRow {
  ID: string;
  PARENTID?: string | null;
  NAME: string;
  SORTCODE?: number | null;
  /** 1 启用 / 9 停用（通用 query 不带状态过滤，前端按树接口口径只留启用） */
  STATE?: string;
}

/** 导航用项目行（api/perfproject/query；只需 ID/NAME/CATEGORYID） */
export interface NavProjectRow {
  ID: string;
  NAME: string;
  CATEGORYID?: string | null;
}

/** 虚拟根 ID（与 Data_tree 约定一致）；未分类虚拟节点固定后缀 */
export const NAV_ROOT_ID = 'NONE';
const NAV_UNCAT_ID = '__uncategorized__';

/** 导航过滤态：root=全部 / category=分类子树 / project=单项目 */
export interface CycleNavFilter {
  kind: 'root' | 'category' | 'project';
  id: string;
}

/**
 * 分类扁平行 + 项目行 → 分类→项目两级（支持多级分类）导航树。
 * 分类全集保留（无项目的空分类也显）；项目 CATEGORYID 空或指向已删分类→「未分类」虚拟节点；
 * 分类按 SORTCODE 升序，项目保持接口返回序。
 */
export function buildCycleNavTree(categories: PtypeRow[], projects: NavProjectRow[]): CycleNavNode[] {
  const root: CycleNavNode = { id: NAV_ROOT_ID, label: '全部周期', kind: 'root', children: [] };
  const sorted = [...categories].sort((a, b) => (a.SORTCODE ?? 0) - (b.SORTCODE ?? 0));
  const catNodes = new Map<string, CycleNavNode>();
  for (const c of sorted) {
    catNodes.set(c.ID, { id: `ctg:${c.ID}`, label: c.NAME, kind: 'category', children: [] });
  }
  //挂分类树：父为空/NONE/找不到父行→挂虚拟根（容错断链）
  for (const c of sorted) {
    const node = catNodes.get(c.ID)!;
    const pid = c.PARENTID;
    const parent = pid && pid !== NAV_ROOT_ID ? catNodes.get(pid) : undefined;
    (parent?.children ?? root.children!).push(node);
  }
  let uncat: CycleNavNode | undefined;
  const ensureUncat = (): CycleNavNode => {
    if (!uncat) {
      uncat = { id: `ctg:${NAV_UNCAT_ID}`, label: '未分类', kind: 'category', children: [] };
      root.children!.push(uncat);
    }
    return uncat;
  };
  for (const p of projects) {
    const leaf: CycleNavNode = { id: `prj:${p.ID}`, label: p.NAME, kind: 'project', projectId: p.ID };
    const parent = p.CATEGORYID ? catNodes.get(p.CATEGORYID) : undefined;
    (parent?.children ?? ensureUncat().children!).push(leaf);
  }
  return [root];
}

/**
 * 给导航树挂周期数：项目叶子取 stats 原值（缺省 0），分类/根=后代递归求和。
 * stats 来源 GET /api/perfcycle/navstats（项目 ID→有效周期数，全局口径）。
 */
export function withCycleCounts(nodes: CycleNavNode[], stats: Record<string, number>): CycleNavNode[] {
  return nodes.map((n) => {
    const children = n.children ? withCycleCounts(n.children, stats) : undefined;
    const count = n.kind === 'project'
      ? (stats[n.projectId ?? ''] ?? 0)
      : (children ?? []).reduce((sum, c) => sum + (c.count ?? 0), 0);
    return { ...n, count, children };
  });
}

/** yyyyMMdd → yyyy-MM-dd */
export function fmtDate8(d?: string): string {
  if (!d || d.length !== 8) return d ?? '';
  return `${d.slice(0, 4)}-${d.slice(4, 6)}-${d.slice(6, 8)}`;
}

/** yyyyMMddHHmmss → yyyy-MM-dd HH:mm:ss */
export function fmtDateTime14(d?: string): string {
  if (!d || d.length !== 14) return d ?? '';
  return `${fmtDate8(d.slice(0, 8))} ${d.slice(8, 10)}:${d.slice(10, 12)}:${d.slice(12, 14)}`;
}

/**
 * yyyyMMdd 或 yyyyMMddHHmmss → yyyy-MM-dd。
 * 窗口起止只表达自然日（存储恒为当天 000000/235959 边界，时分秒无业务信息量），展示截到日。
 */
export function fmtDay(d?: string): string {
  if (!d || d.length < 8) return d ?? '';
  return fmtDate8(d.slice(0, 8));
}
