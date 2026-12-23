import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { CalcTrace, GradeTimelineStep } from '../../perfproject/utils/perfproject';

export type RawValue = string | number | string[] | null;
export type RawValues = Record<string, RawValue>;

export interface CalibrationGuard {
  cycleId: string;
  cstate: string;
  allowed: boolean;
  /** 票已交齐但窗口未全关：收口时自动补关，按钮可点 */
  autoClosable: boolean;
  openWindowCount: number;
  pendingTaskCount: number;
  activeFailCount: number;
  unfinishedRecalcCount: number;
  invalidSheetCount: number;
  blockedExtractCount: number;
  blockedExternalCount: number;
  blockedExtractDetails: string[];
  blockedExternalDetails: string[];
  blockers: string[];
}

export interface CalibrationCycleRow {
  sheetId: string;
  objkey: string;
  objname: string;
  orgname?: string | null;
  sstate: string;
  exempttype?: string | null;
  coef?: number | null;
  totalscore?: number | null;
  origrade?: string | null;
  grade?: string | null;
  /** 等次展示名；不定档项目恒为“不定档”，无档 null */
  gradeName?: string | null;
  /** 是否已在对外公示名单（独立于筛选，全量保存不丢勾选） */
  selected: boolean;
  /** R4F 后端派生：NONE/MISSING/ASSIGNED/FINISHED */
  interviewId?: string | null;
  interviewStatus?: 'NONE' | 'MISSING' | 'ASSIGNED' | 'FINISHED';
  interviewerName?: string | null;
  rankno?: number | null;
  rosterSize?: number | null;
  computable: boolean;
  notEntered: boolean;
  pendingReason?: string | null;
  versionId?: string | null;
  versionNo?: number | null;
  linkedVersion?: boolean;
  /** 锚点版本来源申诉办结时为 true（管理端"已调整"标识；公开公示六字段不含此列） */
  appealAdjusted?: boolean;
  sourceObjname?: string | null;
  lastReason?: string | null;
  lastTime?: string | null;
  lastUser?: string | null;
}

/** 考核结果工作台筛选（R2c 合并原公示管理筛选） */
export interface CalibrationFilter {
  orgId?: string | null;
  grade?: string | null;
  keyword?: string | null;
}

export interface CalibrationCycleView {
  cycleId: string;
  cstate: string;
  resultRev: number;
  calibtime?: string | null;
  completed: boolean;
  /*-------------------------------- 公示合并区（R2c） --------------------------------*/
  editable: boolean;
  publishBegin?: string | null;
  publishEnd?: string | null;
  appealEnd?: string | null;
  projectedPublishEnd?: string | null;
  projectedAppealEnd?: string | null;
  noGrade: boolean;
  gradeOptions: { key: string; name: string; color?: string | null; sort?: number | null }[];
  publicityTotal: number;
  rows: CalibrationCycleRow[];
}

export interface CalibrationValueDef {
  valuekey: string;
  name: string;
  valuetype: string;
  assist?: boolean;
  minval?: number | null;
  maxval?: number | null;
  scale?: number | null;
  unit?: string | null;
  exnames?: string | null;
  isrequired?: string | null;
  inputtip?: string | null;
  validlen?: number | null;
  metaFrozen?: boolean;
  options?: { label: string; value: string; score?: number | null }[] | null;
}

export interface CalibrationGitem {
  id: string;
  groupId: string;
  indkey: string;
  indname: string;
  dynamicadd?: string | null;
  /** 组内权重（%），得分树指标行权重签使用 */
  weight?: number | null;
  values: CalibrationValueDef[];
}

export interface CalibrationUnit {
  id: string;
  groupId: string;
  unitkey?: string | null;
  name: string;
  sortcode?: number | null;
  evaltype?: string | null;
  anonymous?: string | null;
  /** 单元内聚合 avg/trimmean/median/count_ratio（得分树聚合注使用） */
  unitaggr?: string | null;
  /** 票内汇总 weighted_sum/avg/sum/formula */
  itemagg?: string | null;
  /** 单元权重（%），父组按权重合计时在树上显影 */
  weight?: number | null;
  ratablejson?: string | null;
  /** 冻结的前排回显源单元 key、回显字段和锁行配置，与原评价任务同一来源。 */
  showUnits?: string[] | null;
  showValues?: Record<string, string[]> | null;
  showRowLock?: boolean | null;
}

export interface CalibrationGroup {
  id: string;
  /** 引擎组键，groupTotals/unitScores 的坐标前缀 */
  grpkey?: string | null;
  /** 父组 id，根组为 NONE；得分树按它嵌套 */
  parentId?: string | null;
  /** 层级编码，兄弟组排序用 */
  treecode?: string | null;
  name: string;
  grouptype: string;
  /** 下级汇总 weighted_sum/avg/sum/formula */
  childaggr?: string | null;
  /** 在父聚合组眼中的权重（%） */
  weight?: number | null;
  /** 设计器里评价组的设计排序号；后端 Scheme 快照带过来，缺省沉底 */
  sortcode?: number | null;
}

export interface CalibrationScheme {
  groups: CalibrationGroup[];
  units: CalibrationUnit[];
  gitems: CalibrationGitem[];
}

export interface CalibrationScoreRow {
  id: string;
  groupId: string;
  unitId: string;
  unitName?: string | null;
  channelKey: string;
  raterKey?: string | null;
  indkey: string;
  dynId: string;
  etime?: string | null;
  readOnly: boolean;
  values: RawValues;
}

export interface CalibrationSharedRow {
  id: string;
  groupId: string;
  indkey: string;
  dynId: string;
  etime?: string | null;
  modjson?: string | null;
  readOnly: boolean;
  values: RawValues;
}

/**
 * 共评组填写通道（=一个评价人单元），与评价期 SharedViewDto 宇宙同尺。
 * universe 三态：null/缺键=全可评，空集=该挂接只读，有集=白名单内可写。
 */
export interface CalibrationSharedChannel {
  groupId: string;
  groupName: string;
  unitId: string;
  unitName: string;
  /** 组内第一通道：动态行增删权属其所有（对齐评价期 canManageDyn） */
  firstChannel: boolean;
  universe?: Record<string, string[]> | null;
  showValues?: Record<string, string[]> | null;
}

export interface CalibrationDynRow {
  id: string;
  groupId: string;
  indkey: string;
  etime?: string | null;
  sortcode?: number | null;
  rowstate: string;
  rowKind: string;
  values: RawValues;
}

export interface GradeResult {
  finalGrade?: string | null;
  gradeByScoreOnly?: string | null;
  rankNo?: number | null;
  rosterSize?: number | null;
  notEntered: boolean;
  notEnteredPath?: string[] | null;
  timeline?: GradeTimelineStep[] | null;
}

/** 组分：raw=否决/钳制前，score=最终；得分树组行 + 定稿账本取数 */
export interface EngineGroupScore {
  raw?: number | null;
  score?: number | null;
  maxscore?: number | null;
  initscore?: number | null;
  plusDelta?: number | null;
  minusDelta?: number | null;
  settoMarked?: boolean;
  vetoMark?: boolean;
}

export interface EngineUnitScore {
  score?: number | null;
  voterCount?: number;
  trimmedFallback?: boolean;
  pendingReason?: string | null;
}

export interface EngineItemScore {
  groupId?: string | null;
  unitId?: string | null;
  /** 票在单元内序号（0 起），指标项按它挂回样本行 */
  seq?: number;
  gitemId?: string | null;
  indkey?: string | null;
  dynId?: string | null;
  score?: number | null;
}

export interface EngineTicketScore {
  unitId?: string | null;
  seq?: number;
  raterKey?: string | null;
  score?: number | null;
}

export interface EngineVetoFlag {
  gitemId?: string | null;
  scopeGrpkey?: string | null;
  triggerDesc?: string | null;
  reviewOnly?: boolean;
  vetoMark?: boolean;
  /** setto 置分 / add 加减分；reviewOnly 规则为 null */
  op?: 'setto' | 'add' | string | null;
  actionValue?: number | null;
  actionValueRaw?: number | null;
}

export interface EngineResult {
  computable: boolean;
  pendingReason?: string | null;
  totalScore?: number | null;
  segmentKey?: string | null;
  /** 根组非公式聚合自动乘入总分的系数（null=未自动乘） */
  coefApplied?: number | null;
  /** grpkey → 组分 */
  groupTotals?: Record<string, EngineGroupScore> | null;
  /** "grpkey.unitkey" → 单元分 */
  unitScores?: Record<string, EngineUnitScore> | null;
  itemScores?: EngineItemScore[] | null;
  ticketScores?: EngineTicketScore[] | null;
  vetoFlags?: EngineVetoFlag[] | null;
  /** 逐节点算分留痕；预览/结果依据由后端按目标人开启，正式落库快照为空 */
  traces?: CalcTrace[] | null;
  grade?: GradeResult | null;
  warnings?: { code: string; message: string }[];
}

export interface CalibrationResultSnapshot {
  resigned: boolean;
  expectedResult: boolean;
  expectedReason?: string | null;
  gradeRequired: boolean;
  pureRecordProject: boolean;
  resultVersionId?: string | null;
  output?: EngineResult | null;
}

export interface CalibrationVersion {
  id: string;
  cycleid: string;
  sheetid: string;
  source: '0' | '1' | '2';
  appealid: string;
  versionno: number;
  resultrev: number;
  reason?: string | null;
  confhash: string;
  exthash: string;
  snapjson: string;
  warnjson?: string | null;
  ctime: string;
  cuserkey: string;
}

export interface CalibrationImpact {
  id?: string;
  versionid?: string | null;
  cycleid: string;
  sheetid: string;
  objname: string;
  impacttype: '1' | '2';
  beforescore?: number | null;
  afterscore?: number | null;
  beforegrade?: string | null;
  aftergrade?: string | null;
  beforeorigrade?: string | null;
  afterorigrade?: string | null;
  beforerank?: number | null;
  afterrank?: number | null;
  beforepending?: string | null;
  afterpending?: string | null;
  beforeevidence?: string | null;
  afterevidence?: string | null;
}

export interface AttachmentMeta {
  id: string;
  title?: string | null;
  filename?: string | null;
  exname?: string | null;
  filesize?: number | null;
}

export interface CalibrationVersionEntry {
  version: CalibrationVersion;
  relation: 'MAIN' | 'LINK';
  sourceSheetId: string;
  sourceObjname?: string | null;
}

export interface CalibrationSheetView {
  cycleId: string;
  cstate: string;
  resultRev: number;
  calibtime?: string | null;
  completed: boolean;
  sheet: {
    id: string;
    objkey: string;
    objname: string;
    orgname?: string | null;
    postname?: string | null;
    coef?: number | null;
    totalscore?: number | null;
    grade?: string | null;
    origrade?: string | null;
    rankno?: number | null;
    exempttype?: string | null;
    sstate: string;
  };
  scheme: CalibrationScheme;
  input: Record<string, unknown>;
  result: CalibrationResultSnapshot;
  scoreRows: CalibrationScoreRow[];
  sharedRows: CalibrationSharedRow[];
  dynRows: CalibrationDynRow[];
  /** 共评组填写通道（4 型组每评价人单元一条），工作台据此分卡对齐评价期共填窗 */
  sharedChannels: CalibrationSharedChannel[];
  versions: CalibrationVersionEntry[];
  fileMetas: {
    score?: Record<string, Record<string, AttachmentMeta[]>>;
    shared?: Record<string, Record<string, AttachmentMeta[]>>;
  };
}

export interface CalibrationValueChange {
  id: string;
  values: RawValues;
}

export interface CalibrationDynAdd {
  rowKey: string;
  groupId: string;
  indkey: string;
  values: RawValues;
  sortcode?: number | null;
  channelValues: { templateId: string; values: RawValues }[];
  sharedValue: RawValues;
}

export interface CalibrationRequest {
  sheetId: string;
  resultRev: number;
  reason?: string;
  coef?: number | null;
  scoreChanges: CalibrationValueChange[];
  sharedChanges: CalibrationValueChange[];
  dynOps: {
    added: CalibrationDynAdd[];
    updated: { dynId: string; values: RawValues; sortcode?: number | null }[];
    deletedIds: string[];
  };
  expectedInputTimes: Record<string, string>;
}

export interface CalibrationPreview {
  cycleId: string;
  sheetId: string;
  resultRev: number;
  versionId?: string | null;
  confHash: string;
  extHash: string;
  input: Record<string, unknown>;
  targetResult: CalibrationResultSnapshot;
  impacts: CalibrationImpact[];
  deletionWarnings: string[];
  validationErrors: string[];
  warnings: string[];
  rowKeyMap: Record<string, string>;
}

export interface CalibrationVersionDetail {
  version: CalibrationVersion;
  items: CalibrationImpact[];
  snapshots: Record<string, unknown>;
}

const API = 'api/perfcalibration';
async function call<T>(url: string, type: RequestTypeEnum, body?: unknown): Promise<T> {
  const response = await farm2Request.submit(url, type, null, body, 0);
  return response.data as T;
}

export const calibrationApi = {
  guard: (cycleId: string) => call<CalibrationGuard>(`${API}/cycle/${cycleId}/guard`, RequestTypeEnum.get),
  enter: (cycleId: string) => call<{ resultRev: number }>(`${API}/cycle/${cycleId}/enter`, RequestTypeEnum.post),
  sheets: (cycleId: string, filter: CalibrationFilter = {}) => {
    const params = new URLSearchParams();
    if (filter.orgId) params.set('orgId', filter.orgId);
    if (filter.grade) params.set('grade', filter.grade);
    if (filter.keyword) params.set('keyword', filter.keyword);
    const query = params.toString();
    return call<CalibrationCycleView>(`${API}/cycle/${cycleId}/sheets${query ? `?${query}` : ''}`, RequestTypeEnum.get);
  },
  sheet: (sheetId: string) => call<CalibrationSheetView>(`${API}/sheet/${sheetId}`, RequestTypeEnum.get),
  preview: (body: CalibrationRequest) => call<CalibrationPreview>(`${API}/preview`, RequestTypeEnum.post, body),
  submit: (body: CalibrationRequest) => call<CalibrationPreview>(`${API}/submit`, RequestTypeEnum.post, body),
  complete: (cycleId: string) => call<void>(`${API}/cycle/${cycleId}/complete`, RequestTypeEnum.post),
  versions: (sheetId: string) => call<CalibrationVersionEntry[]>(`${API}/sheet/${sheetId}/versions`, RequestTypeEnum.get),
  version: (versionId: string) => call<CalibrationVersionDetail>(`${API}/version/${versionId}`, RequestTypeEnum.get),
  uploadUrl: `${API}/attachment/upload`,
};

export function fmtCalibTime(value?: string | null): string {
  if (!value || value.length !== 14) { return value || '—'; }
  return `${value.slice(0, 4)}-${value.slice(4, 6)}-${value.slice(6, 8)} `
    + `${value.slice(8, 10)}:${value.slice(10, 12)}:${value.slice(12, 14)}`;
}
