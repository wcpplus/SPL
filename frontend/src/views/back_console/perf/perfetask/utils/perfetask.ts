/**
 * 我的评价（菜单 029）前端类型与字典（F3-2b M1）。
 * 契约：docs/2-开发指南/api-contract/farm2-perf/perfetask.openapi.yaml
 * 双类型分型（仿 perfcycle.ts 先例）：
 *  - /mine、/query 行=DataResult 动态大写列（本文件 EtaskRow）；
 *  - ticket/scheme=实体 JSON 小驼峰（M2 评分大窗接入时追加）。
 */

/** /mine 请求体（后端 MyTaskQuery；注意分页字段 pagesize 全小写，非通用 DataQuery 的 pageSize） */
export interface MyTaskQueryBody {
  /** 周期 ID，空=全部活动周期 */
  cycleid?: string;
  /** 空/todo=仅待评 TSTATE=1（默认）；all=待评+已交历史只读 */
  scope?: 'todo' | 'all';
  /** 周期名/被评人/评分单元任一包含即命中（服务端富化后内存过滤+手工分页） */
  keyword?: string;
  page?: number;
  pagesize?: number;
}

/** /mine 列表行（perf_etask 大写列 + F3-2a M3 富化三列；动态列机制，索引签名兜底） */
export interface EtaskRow {
  ID: string;
  CYCLEID: string;
  SHEETID: string;
  GROUPID?: string;
  UNITID: string;
  /** 评价人登录名（/mine 恒=当前登录人） */
  RATERKEY: string;
  RATERNAME?: string;
  /** 1待评/2已交（029 列表只出这两态；3跳过/4关闭不进列表） */
  TSTATE: string;
  /** 1匿名/0实名 */
  ANONYMOUS?: string;
  /** 物化时间，14 位时间串 */
  CTIME: string;
  SUBMITTIME?: string | null;
  /** 管理员退回原因（纯人类文本；提交成功后服务端清空） */
  NOTE?: string | null;
  /** 护栏强制放行标记（1=已旁路，提交成功清 0） */
  FORCEFLAG?: string;
  /**
   * 仅 /query 输出（D-44）：1=该待评真人票当前会被填写顺序护栏拦截，
   * 管理面"强制放行"按钮显隐的唯一依据；无回显源/前置已完成/已放行/非待评/NONE 票均为 '0'
   */
  PREREQBLOCKED?: string;
  /** 仅 /query 输出：TSTATE=3 跳过占位的原因（失败台账 FSTATE=3 同源；缺失为 null 前端兜底） */
  EXEMPTREASON?: string | null;
  /** 补评/返工特许（关窗后凭此获交票资格） */
  REOPENFLAG?: string;
  /** F3-4 关闭来源：1=关窗定格（默认）、2=管理员人工关闭；仅 /query 管理面消费 */
  CLOSESOURCE?: string;
  /** 富化列：周期名（perf_cycle.NAME） */
  CYCLENAME?: string | null;
  /** 富化列：被评人姓名（perf_sheet.OBJNAME） */
  OBJNAME?: string | null;
  /** 富化列：评价组名（perf_group.NAME，按 GROUPID 批量 join） */
  GROUPNAME?: string | null;
  /** 富化列：评分单元名（perf_eunit.NAME） */
  UNITNAME?: string | null;
  /** 刀6 富化：组型 1聚合/2环评/3引用/4共评（组注销兜底 null） */
  GROUPTYPE?: string | null;
  /** 刀6 富化：shared=共评共填、ticket=环评一人一票（组型现算，注销兜底 ticket） */
  FILLMODE?: string | null;
  [key: string]: unknown;
}

/**
 * 任务态字典。029 员工列表只遇 1/2（3 跳过/4 关闭不进 /mine）；
 * 028 管理面钻取 tab（F3-2b M4）可见全四态，3/4 仅管理面渲染。
 */
export const ETASK_STATE_DICT: Record<
  string,
  { label: string; type: 'warning' | 'success' | 'info' | 'primary' | 'danger' }
> = {
  '1': { label: '待评价', type: 'warning' },
  '2': { label: '已提交', type: 'success' },
  /** 跳过占位（RATERKEY=NONE，非真人任务，中性灰） */
  '3': { label: '跳过', type: 'info' },
  /** 关窗未交的异常终态（警戒红；后续走 F3-4 统一重开通道处置） */
  '4': { label: '已关闭', type: 'danger' },
};

/** 本模块端点路径集中收口 */
export const ETASK_API = {
  mine: 'api/perfetask/mine',
  query: 'api/perfetask/query',
  ticket: (id: string) => `api/perfetask/${id}/ticket`,
  scheme: (id: string) => `api/perfetask/${id}/scheme`,
  /** F3-4 管理员只读查看（093，跳过属主硬条，评分窗 admin 模式专用） */
  adminTicket: (id: string) => `api/perfetask/admin/${id}/ticket`,
  adminScheme: (id: string) => `api/perfetask/admin/${id}/scheme`,
  draft: 'api/perfetask/draft',
  submit: 'api/perfetask/submit',
  withdraw: 'api/perfetask/withdraw',
  return: 'api/perfetask/return',
  forcePrereq: 'api/perfetask/force-prereq',
  /** D-50 单元当前评价人回显（GET，086 点码；管理处置真名，严禁下发员工面） */
  unitRaters: (id: string) => `api/perfetask/unit-raters?id=${encodeURIComponent(id)}`,
  /** D-50 指定/改派评价人（集合编辑差量提交） */
  assign: 'api/perfetask/assign',
  /** F3-3 评分附件上传（multipart，点码 094 perfEtask.upload 授 ROLE-EMP；绩效专属通道） */
  attachmentUpload: 'api/perfetask/attachment/upload',
  /** F3-4 统一重开（090，已交/已关 → 待评+特许标记，原因可选） */
  reopen: 'api/perfetask/reopen',
  /** F3-4 任务改派（090，票/动态行整体过户并归一待评态，不录原因） */
  reassign: 'api/perfetask/reassign',
  /** F7-S3 刀5b 共评单人指派（复用 086，仅 4 型；入参与 reassign 同构，只过户责任人） */
  sharedAssign: 'api/perfetask/shared-assign',
  /** F3-4 人工关闭（090，待评 → 已关闭，CLOSESOURCE=2，原因可选） */
  close: 'api/perfetask/close',
} as const;

/** F3-3 附件视图（对齐后端 AttachmentView；取票 fileMetas 与上传响应同形状） */
export interface AttachmentView {
  id: string;
  title?: string | null;
  filename?: string | null;
  exname?: string | null;
  filesize?: number | null;
}

/**
 * /query 管理员查询入参（通用 DataQueryDto 形态；契约 EtaskQueryRequest）。
 * 注意分页字段是大写 pageSize——与 /mine 的 MyTaskQueryBody.pagesize（全小写）不同，混用会静默丢分页。
 */
export interface EtaskQueryBody {
  rules?: Array<{ key: string; value: string; compara: string }>;
  sorts?: Array<{ field: string; sort_type: 'ASC' | 'DESC' }>;
  page?: number;
  pageSize?: number;
  /** 被评人关键字（姓名/登录名模糊，D-45；服务端反查考核表 ID 转 IN） */
  objKeyword?: string;
  /** 评价人关键字（姓名/登录名模糊，D-45；匿名票不参与匹配） */
  raterKeyword?: string;
  /**
   * D-52 多任务态合集（看板「应评」钻取 ['1','2','4']，跳过 3 不入应评）。
   * 与 rules 中单值 TSTATE 互斥发送：状态下拉选了具体态时走 rules，清空且本字段存在时走合集。
   */
  tstates?: string[];
  /** F3-4 D-61 待再关闭钻取：'1'=仅重开特许任务（服务端 '0'/'1' 白名单参数化，防注入） */
  reopenFlag?: string;
}

/** D-52 进度看板数字下钻的锁定范围（组/单元不可改，状态按列语义带入） */
export interface EtaskDrillScope {
  groupId: string;
  unitId: string;
  /** 弹窗口径名：待评/已交/关闭/跳过/应评/待再关闭 */
  metric: string;
  /** 单列钻取的单任务态（1/2/3/4）；与 tstates 互斥 */
  tstate?: string;
  /** 应评合集（['1','2','4']）；与 tstate 互斥 */
  tstates?: string[];
  /** F3-4 待再关闭钻取：带 '1' 时核心件固定 REOPENFLAG=1 过滤 */
  reopenFlag?: string;
}

/** /return 管理员退回入参（原因必填，服务端 trim+≤512 字硬校） */
export interface TicketReturnBody {
  id: string;
  reason: string;
}

/** 仅含任务 ID 的写操作入参（/force-prereq；与后端 EtaskIdRequest 同形） */
export interface EtaskIdBody {
  id: string;
}

/** D-50 /assign 入参（raterkeys=调整后的完整评价人集合，非增量；空集合服务端报错） */
export interface AssignRatersBody {
  id: string;
  raterkeys: string[];
}

/** F3-4 /reopen 统一重开入参（原因可选，空白服务端显式清 NOTE） */
export interface ReopenBody {
  id: string;
  reason?: string | null;
  /**
   * F7-S3 刀7 共评组专用：窗口已关（WSTATE=3）时必填的新截止日（yyyyMMdd，严格晚于今天，
   * 服务端归一当日 23:59:59 后窗口 3→2）；窗口仍开时必须为空；非共评组传非空值被拒。
   */
  newWinEnd?: string | null;
}

/** F3-4 /reassign 任务改派入参（D-59：不录原因，只选人） */
export interface ReassignBody {
  id: string;
  targetRaterKey: string;
}

/** F3-4 /close 人工关闭入参（原因可选，空白服务端显式清 NOTE） */
export interface ManualCloseBody {
  id: string;
  reason?: string | null;
}

/** D-50 单元当前评价人回显行（仅待评 1/已交 2 真人票；NONE 占位与已关闭不回显） */
export interface UnitRaterView {
  etaskId: string;
  raterKey: string;
  raterName: string;
  /** 1待评（可移除）/2已交（小窗灰色不可移除，须先退回） */
  tstate: string;
}

/** D-50 指定/改派差量结果计数 */
export interface EtaskAssignResult {
  etaskAdded: number;
  etaskReopened: number;
  etaskRemoved: number;
  placeholderRemoved: number;
  failsSettled: number;
  sheetsAdvanced: number;
}

/** 票行写入入参（/draft 与 /submit 共用，全量覆盖语义） */
export interface DraftSaveBody {
  etaskId: string;
  etag?: string | null;
  items: ItemInputBody[];
  dynRows: DynRowInputBody[];
}

export interface ItemInputBody {
  gitemId: string;
  indkey: string;
  rows: RowInputBody[];
}

export interface RowInputBody {
  /** NONE=静态行；已存动态行=perf_dynitem.ID；新建动态行留空走 rowKey */
  dynId?: string | null;
  /** 新建动态行关联键（与 DynRowInputBody.rowKey 配对，同事务解析成真实 ID） */
  rowKey?: string | null;
  /** F3-3 附件型（7）值为文件 ID 字符串数组，其余为标量；空数组=未填 */
  values: Record<string, string | number | string[]>;
}

export interface DynRowInputBody {
  /** 空串/undefined=新增行 */
  id?: string | null;
  /** 客户端临时行键；新增行必填且本请求唯一 */
  rowKey?: string | null;
  indkey: string;
  valuesjson: string;
  sortcode: number;
}

/** yyyyMMddHHmmss → yyyy-MM-dd HH:mm:ss（非法输入原样返回） */
export function fmtDateTime14(d?: string | null): string {
  if (!d || d.length !== 14) {
    return d ?? '';
  }
  return `${d.slice(0, 4)}-${d.slice(4, 6)}-${d.slice(6, 8)} `
    + `${d.slice(8, 10)}:${d.slice(10, 12)}:${d.slice(12, 14)}`;
}

/** 列表时间列取值：已交显提交时间，待评显物化（下发）时间 */
export function rowTimeOf(row: EtaskRow): string {
  const raw = row.TSTATE === '2' ? row.SUBMITTIME : row.CTIME;
  return fmtDateTime14(raw) || fmtDateTime14(row.CTIME);
}

/**
 * 匿名评价人稳定展示名（P4-详设 §20.7 闭合项 3：编号按 etask.ID 稳定生成，防行序漂移）。
 * 同一票重开/翻页/过滤后编号不变；4 位编号降低同单元碰撞，NONE 系统票不进本函数（不脱敏）。
 * 后端 PerfAnonymizer 公共件同纪律（属主键置 null、统一"匿名评价人"口径），编号为管理面区分同行所补。
 */
export function anonymousRaterLabel(etaskId: string): string {
  let hash = 0;
  for (let i = 0; i < etaskId.length; i++) {
    hash = (hash * 31 + etaskId.charCodeAt(i)) >>> 0;
  }
  return `匿名评价人 #${String(hash % 10000).padStart(4, '0')}`;
}

/*============================ M2 评分大窗：实体 JSON 小驼峰面 ============================*/

import type { SlotVal } from '../../utils/perfslot';

/** 静态票行动态 ID 锚点（后端 PerfDraftWriter.STATIC_DYN 同值） */
export const STATIC_DYN = 'NONE';

/** GET /{id}/ticket 取票视图（对齐后端 TicketView，实体 JSON 小驼峰） */
export interface TicketView {
  etaskId: string;
  cycleId: string;
  cycleName?: string | null;
  sheetId: string;
  groupId: string;
  unitId: string;
  unitName?: string | null;
  /** 1待评/2已交/3跳过/4关闭 */
  tstate: string;
  /** 1匿名/0实名 */
  anonymous: string;
  submittime?: string | null;
  returnNote?: string | null;
  reopenflag: string;
  forceflag: string;
  /** 单元窗口态 1待开/2已开/3已关 */
  wstate?: string | null;
  etag?: string | null;
  objkey: string;
  objname: string;
  orgname?: string | null;
  postname?: string | null;
  validVotes: number;
  minRater?: number | null;
  /** 综合得分（后端仍吐；D-40 B 修订：评价期员工面不展示，留待 M4 管理面/F3-3 看板/校准期） */
  totalScore?: number | null;
  prereqReady: boolean;
  prereqNames?: string[];
  items?: TicketItem[];
  dynRows?: DynRowView[];
}

export interface TicketItem {
  gitemId: string;
  indkey: string;
  rows: TicketRow[];
}

export interface TicketRow {
  /** 静态=NONE，动态=perf_dynitem.ID */
  dynId: string;
  values: Record<string, unknown>;
  submitted?: string;
  etime?: string | null;
  /** F3-3 附件型值槽回显元数据：valuekey→文件清单（仅持久注册文件，顺序同 values 数组） */
  fileMetas?: Record<string, AttachmentView[]> | null;
}

export interface DynRowView {
  id: string;
  indkey: string;
  valuesjson?: string | null;
  sortcode?: number | null;
  /** 1草稿/2正式 */
  rowstate: string;
  /** 匿名单元恒 null；属主判定唯一可靠口径走 mine */
  raterkey?: string | null;
  mine: boolean;
  /** B 切片：附件型值槽回显元数据（经票行 DYNID 桥接反解；无附件/无附件槽不出键） */
  fileMetas?: Record<string, AttachmentView[]> | null;
}

/** GET /{id}/scheme 方案定义视图（对齐后端 SchemeView；无 isrequired，红星按宇宙+assist 宿主补） */
export interface SchemeView {
  etaskId: string;
  cycleId: string;
  /** 绩效方案名（PERF_PROJECT.NAME 富化；软删/缺失为 null，横幅兜底"—"） */
  projectName?: string | null;
  sheetId: string;
  groupId: string;
  unitId: string;
  unitName?: string | null;
  anonymous: string;
  unit: SchemeUnitConf;
  gitems: SchemeGitem[];
  echoUnits: SchemeEchoUnit[];
}

export interface SchemeUnitConf {
  evaltype?: string | null;
  minrater?: number | null;
  showRowLock: boolean;
  showUnits: string[];
  showValues: Record<string, string[]>;
  /** 三态：null/缺键=全可评；空数组=只看不填；非空=白名单 */
  universe?: Record<string, string[]> | null;
}

export interface SchemeGitem {
  gitemId: string;
  indid?: string | null;
  indkey?: string | null;
  indname?: string | null;
  tipHtml?: string | null;
  /** 1=动态加行 */
  dynamicadd: string;
  sortcode?: number | null;
  weight?: number | null;
  values: SchemeValue[];
}

export interface SchemeValue {
  valuekey: string;
  name: string;
  /** 3数字/11选项单选/1文本/2长文本/4日期/7附件 */
  valuetype: string;
  /** true=佐证值：宇宙内 false 才必填 */
  assist: boolean;
  minval?: number | null;
  maxval?: number | null;
  scale?: number | null;
  unit?: string | null;
  options?: SchemeOption[] | null;
  inputtip?: string | null;
  validlen?: number | null;
  /** F3-3 附件型（7）扩展名白名单（逗号分隔，空=跟随系统全局白名单） */
  exnames?: string | null;
}

export interface SchemeOption {
  label: string;
  value: string;
  score?: number | null;
}

export interface SchemeEchoUnit {
  unitId: string;
  unitName: string;
  /** F6-5 源单元评价人型：7=数据提取（回显来源标"系统采集"）；人工源 1~6，历史快照可能 null */
  evaltype?: string | null;
  /** 1待开/2已开/3已关；无窗口行/7 型提取单元为 null */
  wstate?: string | null;
  tickets: SchemeEchoTicket[];
}

export interface SchemeEchoTicket {
  items: SchemeEchoItem[];
}

export interface SchemeEchoItem {
  gitemId: string;
  indkey?: string | null;
  rows: SchemeEchoRow[];
}

export interface SchemeEchoRow {
  dynId: string;
  values: Record<string, unknown>;
  /** 附件型值槽回显元数据：valuekey→文件清单（仅持久注册文件；无附件/非展示白名单值槽不出键） */
  fileMetas?: Record<string, AttachmentView[]> | null;
}

/*------------------------------ 窗内草稿模型与适配纯函数 ------------------------------*/

/** 动态指标下他人正式只读行（dynRows mine=false；匿名/实名同形，不显评价人身份） */
export interface ForeignRow {
  id: string;
  values: Record<string, unknown>;
  sortcode?: number | null;
  /** B 切片：附件型值槽回显元数据，灰条附件链接渲染口径 */
  fileMetas?: Record<string, AttachmentView[]> | null;
}

/** 单挂接窗内草稿：我的行载体 + 平行 dynId/rowKey + 他人正式只读行 */
export interface GitemDraft {
  gitem: SchemeGitem;
  /** 每行 valuekey→三槽值（静态恒长 1；动态可多行） */
  rows: Array<Record<string, SlotVal>>;
  /** 与 rows 平行：静态 'NONE'；已存动态行=真实 dynitem ID；新增未保存行='' */
  dynIds: string[];
  /** 与 rows 平行：客户端临时行键，新行凭它在同请求内关联注册表与票值行 */
  rowKeys: string[];
  /** 动态指标：他人正式行（只读展示，不进保存载荷） */
  foreignRows: ForeignRow[];
}

/** 客户端临时行键（本请求内唯一；crypto.randomUUID 不可用时兜底） */
export function genRowKey(): string {
  const c = globalThis.crypto as Crypto | undefined;
  if (c && typeof c.randomUUID === 'function') {
    return c.randomUUID();
  }
  return `rk-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

/** 票值 raw → 三槽草稿（按值类型分流；空值返回 undefined 不占槽） */
export function toSlotVal(raw: unknown, valuetype: string): SlotVal | undefined {
  if (raw === null || raw === undefined || raw === '') {
    return undefined;
  }
  if (valuetype === '3') {
    const n = Number(raw);
    return { num: Number.isFinite(n) ? n : null, opt: '', txt: '' };
  }
  if (valuetype === '11') {
    return { num: null, opt: String(raw), txt: '' };
  }
  //F3-3 附件型：契约=文件 ID 数组；非数组脏数据按未填处理（保存口服务端 fail-closed 兜底）
  if (valuetype === '7') {
    const files = Array.isArray(raw) ? raw.map((v) => String(v)).filter(Boolean) : [];
    return { num: null, opt: '', txt: '', files };
  }
  return { num: null, opt: '', txt: String(raw) };
}

/** 三槽草稿 → 保存 raw（空槽 null；数字/选项/文本日期/附件四分流） */
export function slotValToRaw(
  cur: SlotVal | undefined,
  valuetype: string,
): string | number | string[] | null {
  if (!cur) {
    return null;
  }
  if (valuetype === '3') {
    return cur.num == null ? null : cur.num;
  }
  if (valuetype === '11') {
    return cur.opt || null;
  }
  if (valuetype === '7') {
    const ids = cur.files ?? [];
    return ids.length ? ids : null;
  }
  return cur.txt || null;
}

/** 回显/只读值人话化：选项显档名、数字带单位，其余直显（空值返 ''） */
export function echoTextOf(raw: unknown, def: SchemeValue): string {
  if (raw === null || raw === undefined || raw === '') {
    return '';
  }
  if (def.valuetype === '11') {
    return def.options?.find((o) => o.value === String(raw))?.label ?? String(raw);
  }
  if (def.valuetype === '3') {
    return def.unit ? `${raw} ${def.unit}` : String(raw);
  }
  //F3-3 审查 L1：回显面无 fileMetas 不显文件名，附件值人话化为数量，杜绝把 ID 数组直接 String 化
  if (def.valuetype === '7') {
    const n = Array.isArray(raw) ? raw.filter((v) => v !== null && v !== undefined && v !== '').length : 0;
    return n ? `${n} 个附件` : '';
  }
  return String(raw);
}

/** 解析 dynitem.valuesjson（容错：空/非法返空对象） */
export function parseValuesJson(raw?: string | null): Record<string, unknown> {
  if (!raw) {
    return {};
  }
  try {
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, unknown>) : {};
  } catch {
    return {};
  }
}
