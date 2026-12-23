import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import emojiRegex from 'emoji-regex';
import type { AttachmentView } from '../../perfetask/utils/perfetask';
import type {
  CalibrationPreview,
  CalibrationRequest,
  CalibrationSheetView,
} from '../../perfcycle/utils/perfcalibration';

/**
 * P5-R3a 员工申诉 API（点码 128 perfAppeal.mine；受理台/处理台 R3b/R3c 在本文件追加）。
 * 契约：docs/2-开发指南/api-contract/farm2-perf/perfappeal.openapi.yaml
 * 视图字段为后端白名单，禁止自行加列（后端单测按键集合钉死）。
 */

/** 本人提交申诉请求体 */
export interface AppealCreateBody {
  /** 本人考核表 ID（我的绩效行 ID） */
  sheetId: string;
  /** 申诉理由（≤4000 字，后端 removeEmoji 兜底） */
  reason: string;
  /** 证据附件文件 ID 清单（先传临时文件，提单事务内注册归属） */
  evidenceFileIds?: string[];
}

/** 代登记线下告知记录（NOTIFYJSON 数组元素，代登记时一次填完，无事后补录口） */
export interface NotifyRecord {
  /** 告知方式（电话/线下/邮件/其他等，≤32 字） */
  way: string;
  /** 告知时间 yyyyMMddHHmmss */
  notifyTime: string;
  /** 经办人姓名（≤64 字） */
  operator: string;
}

/** 受理台代登记请求体（点码 129，界面 R3b 交付） */
export interface AppealProxyBody {
  sheetId: string;
  reason: string;
  evidenceFileIds?: string[];
  /** PHONE/OFFLINE/EMAIL/OTHER，不允许 SELF */
  contactway: string;
  proxyreason: string;
  /** 线下告知情况（选填，最多 10 条） */
  notifyRecords?: NotifyRecord[];
}

/** 分派/改派请求体（点码 130） */
export interface AppealAssignBody {
  resolverKey: string;
}

/** 作废请求体（点码 132，原因必填 ≤512 字） */
export interface AppealVoidBody {
  reason: string;
}

/** 处理候选人（启用＋持 perfAppeal.handle） */
export interface HandlerCandidate {
  userKey: string;
  name: string;
}

/** 总台列表行（白名单，禁出 OBJKEY/RESOLVERKEY/WORKGUARD/DRAFT*） */
export interface ReceiptRow {
  appealId: string;
  cycleId: string;
  cycleName?: string | null;
  /** 考核项目（方案）名，门户待办首标题；项目软删为 null，回退周期名 */
  projectName?: string | null;
  sheetId: string;
  objname: string;
  astate: string;
  astateName: string;
  source: string;
  sourceName: string;
  contactway: string;
  proxyreason?: string | null;
  reason: string;
  resolverName?: string | null;
  createByName: string;
  deadline: string;
  ctime: string;
  finishtime?: string | null;
  canceltime?: string | null;
  cancelreason?: string | null;
  cancelsource?: 'SELF' | 'DESK' | 'STOP' | null;
  cancelsourceName?: string | null;
  result?: string | null;
  queuePosition?: number | null;
  stayText: string;
  evidenceCount: number;
  /** 代登记单是否已记录线下告知 */
  notifyRecorded: boolean;
}

/** 总台日志节点（内部动作不过滤） */
export interface ReceiptLogNode {
  action: string;
  actionName: string;
  ctime: string;
  operatorName: string;
  fromName?: string | null;
  toName?: string | null;
  reason?: string | null;
  content?: string | null;
}

/** 总台全过程详情（端点 7） */
export interface ReceiptDetail extends ReceiptRow {
  sheetVersionCount: number;
  evidence: AttachmentView[];
  logs: ReceiptLogNode[];
  notifyRecords: NotifyRecord[];
  draftPresent: boolean;
  draftTime?: string | null;
  draftRev?: number | null;
  draftEditRev?: number | null;
  draftSnapshots: Record<string, string>;
}

/** 总台分页包装（含实时处理人统计，空列表也返回） */
export interface ReceiptPage {
  rows: ReceiptRow[];
  totalSize: number;
  totalPage: number;
  page: number;
  pageSize: number;
  handlerCount: number;
  zeroHandler: boolean;
}

/** 总台列表查询参数（GET /receipts） */
export interface ReceiptQuery {
  scope: 'pending' | 'all';
  cycleId?: string;
  objname?: string;
  resolverName?: string;
  ctimeFrom?: string;
  ctimeTo?: string;
  page: number;
  pagesize: number;
}

/** 批量动作逐单结果（后端 PerfBatchResult） */
export interface BatchResult {
  total: number;
  succeeded: number;
  items: Array<{
    unitId: string;
    unitName: string;
    success: boolean;
    error?: string | null;
    data?: unknown;
  }>;
}

/** 代登记联系渠道选项（SELF 不允许用于代登记） */
export const PROXY_CONTACT_OPTIONS = [
  { value: 'PHONE', label: '电话' },
  { value: 'OFFLINE', label: '线下' },
  { value: 'EMAIL', label: '邮件' },
  { value: 'OTHER', label: '其他' },
];

/** 联系渠道码→中文（含本人 SELF，详情/总台共用，禁止各组件自造字典） */
const CONTACTWAY_LABEL: Record<string, string> = {
  SELF: '本人',
  PHONE: '电话',
  OFFLINE: '线下',
  EMAIL: '邮件',
  OTHER: '其他',
};

export function contactwayText(code?: string | null): string {
  if (!code) {
    return '—';
  }
  return CONTACTWAY_LABEL[code] ?? code;
}

/** 本人时间线节点（内部动作不下发） */
export interface AppealTimelineNode {
  action: string;
  actionName: string;
  ctime: string;
  operatorName: string;
  reason?: string | null;
}

/** 本人申诉白名单视图（列表/详情同构，列表不装配 timeline/evidence 明细） */
export interface MineAppealView {
  appealId: string;
  cycleId: string;
  cycleName?: string | null;
  /** 考核项目（方案）名，门户待办首标题；项目软删为 null，回退周期名 */
  projectName?: string | null;
  sheetId: string;
  objname: string;
  /** 1待受理/2待处理/3处理中/4已办结/5已终止 */
  astate: string;
  astateName: string;
  /** 1本人提交/2受理台代登记 */
  source: string;
  sourceName: string;
  contactway: string;
  proxyreason?: string | null;
  createByName: string;
  reason: string;
  /** 受理截止 yyyyMMddHHmmss */
  deadline: string;
  ctime: string;
  finishtime?: string | null;
  canceltime?: string | null;
  cancelreason?: string | null;
  cancelsource?: 'SELF' | 'DESK' | 'STOP' | null;
  cancelsourceName?: string | null;
  result?: string | null;
  /** 排队第 N 位，仅 astate=1 有值 */
  queuePosition?: number | null;
  evidenceCount: number;
  evidence: AttachmentView[];
  timeline: AppealTimelineNode[];
}

const API = 'api/perfappeal';

async function call<T>(url: string, type: RequestTypeEnum, body?: unknown): Promise<T> {
  const response = await farm2Request.submit(url, type, null, body, 0);
  return response.data as T;
}

export const appealApi = {
  /** 端点 1：本人提交申诉 */
  create: (body: AppealCreateBody) => call<{ id: string }>(API, RequestTypeEnum.post, body),
  /** 端点 3 列表：本人申诉（cycleId 空=跨周期） */
  mineList: (cycleId?: string) => {
    const qs = cycleId ? `?cycleId=${encodeURIComponent(cycleId)}` : '';
    return call<MineAppealView[]>(`${API}/mine${qs}`, RequestTypeEnum.get);
  },
  /** 端点 3 详情：本人单条（含时间线与证据明细） */
  mineDetail: (appealId: string) =>
    call<MineAppealView>(`${API}/mine?appealId=${encodeURIComponent(appealId)}`, RequestTypeEnum.get),
  /** 端点 4：本人撤回（仅 1 态本人单） */
  withdraw: (appealId: string) =>
    call<void>(`${API}/${encodeURIComponent(appealId)}/withdraw`, RequestTypeEnum.post),
  /** 端点 5：证据附件上传（multipart，临时文件；uploadFile 专用通道） */
  uploadUrl: `${API}/attachment/upload`,

  /*---------------- R3b 受理总台（点码 129/130/132） ----------------*/

  /** 端点 2：受理台代登记（含线下告知） */
  proxy: (body: AppealProxyBody) => call<{ id: string }>(`${API}/proxy`, RequestTypeEnum.post, body),
  /** 端点 6：总台分页（待受理/全部＋过滤条件，实时 handlerCount/zeroHandler） */
  receipts: (query: ReceiptQuery) => {
    const params = new URLSearchParams();
    Object.entries(query).forEach(([k, v]) => {
      if (v !== undefined && v !== null && v !== '') {
        params.set(k, String(v));
      }
    });
    return call<ReceiptPage>(`${API}/receipts?${params.toString()}`, RequestTypeEnum.get);
  },
  /** 端点 7：总台全过程详情 */
  receiptView: (appealId: string) =>
    call<ReceiptDetail>(`${API}/${encodeURIComponent(appealId)}/receipt-view`, RequestTypeEnum.get),
  /** 端点 8：处理候选人 */
  handlerCandidates: () =>
    call<HandlerCandidate[]>(`${API}/handler-candidates`, RequestTypeEnum.get),
  /** 端点 9：分派/改派 */
  assign: (appealId: string, body: AppealAssignBody) =>
    call<void>(`${API}/${encodeURIComponent(appealId)}/assign`, RequestTypeEnum.post, body),
  /** 端点 10：受理台作废 */
  voidAppeal: (appealId: string, body: AppealVoidBody) =>
    call<void>(`${API}/${encodeURIComponent(appealId)}/void`, RequestTypeEnum.post, body),
  /** 批量作废（统一原因，逐单独立事务，回传每单成败） */
  batchVoid: (ids: string[], reason: string) =>
    call<BatchResult>(`${API}/batch-void`, RequestTypeEnum.post, { ids, reason }),
  /** 批量物理删除（仅 1/5 态，不可恢复，逐单独立事务） */
  batchPurge: (ids: string[]) =>
    call<BatchResult>(`${API}/batch-purge`, RequestTypeEnum.post, { ids }),
};

/*================ R3c 处理台（点码 131，端点 11~18；白名单视图，禁自加列） ================*/

/** 任务列表 scope：todo=2/3 待处理、done=4 已办结＋5 已终止合并的已处理档 */
export type HandlerScope = 'todo' | 'done';

/** 处理人任务列表行（端点 11，白名单 25 字段） */
export interface HandlerTaskRow {
  appealId: string;
  cycleId: string;
  cycleName?: string | null;
  /** 考核项目（方案）名，门户待办首标题；项目软删为 null，回退周期名 */
  projectName?: string | null;
  sheetId: string;
  objname: string;
  astate: string;
  astateName: string;
  source: string;
  sourceName: string;
  contactway: string;
  proxyreason?: string | null;
  reason: string;
  deadline: string;
  ctime: string;
  finishtime?: string | null;
  canceltime?: string | null;
  cancelreason?: string | null;
  cancelsource?: 'SELF' | 'DESK' | 'STOP' | null;
  cancelsourceName?: string | null;
  result?: string | null;
  stayText: string;
  evidenceCount: number;
  draftPresent: boolean;
  writable: boolean;
  writableBlockReason?: string | null;
}

/** 可恢复版本行（端点 15；changed=false 即零修改"维持原值"版本） */
export interface AppealVersion {
  versionId: string;
  versionNo: number;
  source: string;
  sourceName: string;
  resultRev: number;
  reason?: string | null;
  ctime: string;
  relation: string;
  changed: boolean;
}

/** 办案视图（端点 12，白名单 34 字段；workbench 与校准 sheet 响应同型） */
export interface HandlerAppeal extends HandlerTaskRow {
  createByName: string;
  sheetVersionCount: number;
  evidence: AttachmentView[];
  logs: ReceiptLogNode[];
  notifyRecords: NotifyRecord[];
  draftTime?: string | null;
  draftRev?: number | null;
  draftEditRev?: number | null;
  draftSnapshots: Record<string, string>;
  workbench: CalibrationSheetView;
}

/** 草稿/办结共用的变更报文体（物理无 coef，系数只归校准环节） */
export interface AppealDraftBody {
  sheetId: string;
  expectedDraftEditRev: number;
  scoreChanges: CalibrationRequest['scoreChanges'];
  sharedChanges: CalibrationRequest['sharedChanges'];
  dynOps: CalibrationRequest['dynOps'];
  expectedInputTimes: Record<string, string>;
}

/** 办结请求体（端点 18）：草稿同构字段＋必填处理意见（4000 字） */
export interface AppealFinishBody extends AppealDraftBody {
  result: string;
}

/** 草稿保存响应（端点 13） */
export interface AppealDraftView {
  appealId: string;
  draftEditRev: number;
  draftRev: number;
  draftTime: string;
  handling: boolean;
}

/** 试算预览包装（端点 14；preview 与校准预览同型） */
export interface AppealPreviewWrapper {
  appealId: string;
  draftEditRev: number;
  resultRevStale: boolean;
  draftRev?: number | null;
  currentResultRev: number;
  preview: CalibrationPreview;
}

/** 恢复响应（端点 16） */
export interface AppealRestoreView {
  appealId: string;
  draftEditRev: number;
  draftRev: number;
  draftTime: string;
  handling: boolean;
  restoredVersionId: string;
  restoredVersionNo: number;
}

/** 退回请求体（端点 17） */
export interface AppealReturnBody {
  reason: string;
  opinion?: string | null;
  expectedDraftEditRev: number;
}

/** 办结收口视图（端点 18，白名单 10 字段） */
export interface AppealFinishView {
  appealId: string;
  astate: string;
  astateName: string;
  versionId: string;
  versionNo: number;
  resultRev: number;
  finishtime: string;
  result: string;
  changed: boolean;
  impactCount: number;
}

/** 处理台任务分页查询参数（端点 11，与受理台 receipts 同套分页） */
export interface HandlerTaskQuery {
  scope: HandlerScope;
  cycleId?: string;
  objname?: string;
  /** 提交时间区间 yyyyMMddHHmmss */
  ctimeFrom?: string;
  ctimeTo?: string;
  page: number;
  pageSize: number;
}

/** 处理台分页结果（分页四字段与 DataResult 同构） */
export interface HandlerTaskPage {
  rows: HandlerTaskRow[];
  totalSize: number;
  totalPage: number;
  page: number;
  pageSize: number;
}

/** 处理台 API：全部请求只打 /perfappeal/*，禁止直连 /perfcalibration（抓包钉死） */
export const handlerApi = {
  /** 端点 11：当前处理人任务分页（服务端硬过滤属主＋启用＋持权，状态/检索条件参数化下推） */
  tasks: (query: HandlerTaskQuery) => {
    const params = new URLSearchParams();
    Object.entries(query).forEach(([k, v]) => {
      if (v !== undefined && v !== null && v !== '') {
        params.set(k, String(v));
      }
    });
    return call<HandlerTaskPage>(`${API}/tasks?${params.toString()}`, RequestTypeEnum.get);
  },
  /** 端点 12：办案视图（含工作台同构数据与写口闸预演） */
  handleView: (appealId: string) =>
    call<HandlerAppeal>(`${API}/${encodeURIComponent(appealId)}/handle-view`, RequestTypeEnum.get),
  /** 端点 13：保存草稿（条件 UPDATE 四谓词，大草稿分块） */
  saveDraft: (appealId: string, body: AppealDraftBody) =>
    call<AppealDraftView>(`${API}/${encodeURIComponent(appealId)}/draft`, RequestTypeEnum.put, body),
  /** 端点 14：草稿试算预览（不落库，过期只警告） */
  preview: (appealId: string, body: AppealDraftBody) =>
    call<AppealPreviewWrapper>(`${API}/${encodeURIComponent(appealId)}/preview`, RequestTypeEnum.post, body),
  /** 端点 15：可恢复主版本白名单 */
  versions: (appealId: string) =>
    call<AppealVersion[]>(`${API}/${encodeURIComponent(appealId)}/versions`, RequestTypeEnum.get),
  /** 端点 16：历史版本恢复进当前草稿 */
  restore: (appealId: string, body: { versionId: string; expectedDraftEditRev: number }) =>
    call<AppealRestoreView>(`${API}/${encodeURIComponent(appealId)}/restore`, RequestTypeEnum.post, body),
  /** 端点 17：退回受理 */
  returnAppeal: (appealId: string, body: AppealReturnBody) =>
    call<void>(`${API}/${encodeURIComponent(appealId)}/return`, RequestTypeEnum.post, body),
  /** 端点 18：办结（重算＋全场完整性闸＋唯一版本＋工单收口） */
  finish: (appealId: string, body: AppealFinishBody) =>
    call<AppealFinishView>(`${API}/${encodeURIComponent(appealId)}/finish`, RequestTypeEnum.post, body),
  /** 附件型指标上传地址（与本人证据共用端点，服务内分流注册类型） */
  uploadUrl: `${API}/attachment/upload`,
};

/** 当前时刻 yyyyMMddHHmmss（申诉期过滤用，与后端 FarmTimeTool 同格式） */
export function now14(): string {
  const d = new Date();
  const p = (n: number): string => String(n).padStart(2, '0');
  return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}`
    + `${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}`;
}

/**
 * 周期是否处于申诉受理期：公示中（CSTATE=6）且受理截止未过（APPEALEND≥当前）。
 * 周期查询行为 DataResult 动态 Map，字段为大写列名。
 */
export function isAppealPeriodCycle(row: Record<string, unknown>): boolean {
  const cstate = String(row.CSTATE ?? '');
  const appealEnd = String(row.APPEALEND ?? '');
  return cstate === '6' && appealEnd.length === 14 && appealEnd >= now14();
}

/** 与后端 FarmEmojiUtils.removeEmoji 同语义：物理删除 emoji（非转义），utf8 库存不下 */
export function stripEmoji(input: string): string {
  return input.replace(emojiRegex(), '');
}

/** 14 位时刻 → yyyy-MM-dd HH:mm:ss（与 perfpublic.fmt14 同尺，本地独立避免跨目录耦合） */
export function fmtAppealTime(value?: string | null): string {
  if (!value || value.length !== 14) {
    return value || '—';
  }
  return `${value.slice(0, 4)}-${value.slice(4, 6)}-${value.slice(6, 8)} `
    + `${value.slice(8, 10)}:${value.slice(10, 12)}:${value.slice(12, 14)}`;
}

/** 进行中工单态（二态过滤开关的"进行中"档，与后端 OPEN_ASTATES 1/2/3 对齐） */
export const OPEN_ASTATES = ['1', '2', '3'];

/** 状态 tag 类型映射（5 态终止单以后端 astateName 为准，颜色按终止来源区分） */
export function astateTagType(row: MineAppealView): 'info' | 'warning' | 'primary' | 'success' | 'danger' {
  switch (row.astate) {
    case '1':
      return 'warning';
    case '2':
    case '3':
      return 'primary';
    case '4':
      return 'success';
    case '5':
      return row.cancelsource === 'STOP' ? 'danger' : 'info';
    default:
      return 'info';
  }
}
