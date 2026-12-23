/**
 * P6-1 人才盘点（第一刀：骨架与自动落格）：端点常量、类型与请求封装。
 * 后端契约：docs/2-开发指南/api-contract/farm2-perf/perftreview.openapi.yaml（同刀维护）
 */
import farm2Request from '@/service/remoteRequests/Farm2Request';
import apiClient from '@/service/remoteRequests/axiosClient';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { Ref } from 'vue';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import type { CalibrationScheme, CalibrationResultSnapshot } from '../../perfcycle/utils/perfcalibration';

/** 解包 submit 的响应包体（code=1 时 data 为业务数据；失败已由请求层抛 Error） */
async function unwrap<T>(p: Promise<DataResponse>): Promise<T> {
  const res = await p;
  return res.data as T;
}

/*--------------------------------- 端点（第一刀 14 个） ---------------------------------*/

export const TREVIEW_API = {
  query: 'api/perftreview/query',
  info: (id: string) => `api/perftreview/${encodeURIComponent(id)}`,
  add: 'api/perftreview/add',
  edit: 'api/perftreview/edit',
  void: 'api/perftreview/void',
  cycleOptions: 'api/perftreview/cycle/options',
  cycleGrades: 'api/perftreview/cycle/grades',
  memberResolve: 'api/perftreview/member/resolve',
  memberSave: 'api/perftreview/member/save',
  memberQuery: 'api/perftreview/member/query',
  import: 'api/perftreview/participants/import',
  generate: 'api/perftreview/generate',
  matrix: (id: string) => `api/perftreview/matrix/${encodeURIComponent(id)}`,
  copy: 'api/perftreview/copy',
  tagSave: 'api/perftreview/tag/save',
  tagList: 'api/perftreview/tag/list',
  tagOptions: 'api/perftreview/tag/options',
  gaps: 'api/perftreview/matrix/gaps',
  drillSheet: 'api/perftreview/drill/sheet',
} as const;

/*--------------------------------- 类型 ---------------------------------*/

/** 项目列表行（DataResult 大写列） */
export interface TreviewRow {
  ID: string;
  NAME: string;
  TSTATE: string;
  CYCLEXID: string;
  CYCLEYID: string;
  REVISION: number;
  CUSERKEY: string;
  CTIME: string;
  ETIME: string;
  NOTE?: string | null;
}

/** 项目详情（实体小写字段） */
export interface TreviewDetail {
  id: string;
  name: string;
  note?: string | null;
  tstate: string;
  cyclexid: string;
  cycleyid: string;
  axisxjson: string;
  axisyjson: string;
  scopesnapjson?: string | null;
  quotajson?: string | null;
  revision: number;
}

/** 轴档 */
export interface AxisBin {
  binId: string;
  binName: string;
  sortCode: number;
  bindGrades: string[];
  quotaType: string;
  quotaValue?: number | null;
}

/** 等次选项（周期字典） */
export interface GradeOption {
  gradeKey: string;
  gradeName: string;
}

/** 轴配置（AXISXJSON/AXISYJSON 反序列化形态） */
export interface AxisConfig {
  bindCycle: boolean;
  cycleId: string;
  gradePool: GradeOption[];
  bins: AxisBin[];
}

/** 圈人条件 */
export interface TreviewScope {
  orgs?: { id: string; name: string }[];
  posts?: { id: string; name: string }[];
  managers?: { managerKey: string; managerName?: string; directOnly: boolean }[];
  users?: string[];
}

/** 周期下拉项 */
export interface CycleOption {
  id: string;
  name: string;
  projectid: string;
  projectname: string;
  publishtime?: string | null;
}

/** 矩阵成员行 */
export interface MatrixMemberRow {
  memberkey: string;
  name: string;
  orgname?: string | null;
  postname?: string | null;
  empstatus?: string | null;
  accountCanceled: boolean;
  gradex: string;
  gradey: string;
  missx: string;
  missy: string;
  origx: string;
  origy: string;
  curx: string;
  cury: string;
  sourcetype: string;
  revision: number;
  /** 当前项目内有效人才标签（由 tag/list 合入） */
  tags?: TreviewTag[];
}

/** 人才标签关联（实体小写字段） */
export interface TreviewTag {
  id: string;
  treviewid: string;
  memberkey: string;
  tagkey: string;
  tagnamesnap: string;
  state: string;
}

/** 人才标签字典项 */
export interface TalentTagOption {
  keyid: string;
  name: string;
  state: string;
  sortcode?: number;
}

/** 矩阵全量视图 */
export interface MatrixView {
  treview: TreviewDetail;
  axisX: AxisConfig;
  axisY: AxisConfig;
  members: MatrixMemberRow[];
  total: number;
  placed: number;
}

/** 缺口清单人员行 */
export interface TreviewGapRow {
  memberkey: string;
  name: string;
  orgname?: string | null;
  postname?: string | null;
  curx: string;
  cury: string;
  issues: string[];
}

/** 缺口/缺数清单 */
export interface TreviewGapView {
  total: number;
  gapCount: number;
  unplacedCount: number;
  noDataCount: number;
  exemptCount: number;
  unboundCount: number;
  configWarnings: string[];
  rows: TreviewGapRow[];
}

/** 结果依据窄视图（只含得分树所需数据） */
export interface TreviewDrillSheetView {
  cycleId: string;
  cycleName: string;
  projectName: string;
  cstate: string;
  scheme: CalibrationScheme;
  result: CalibrationResultSnapshot;
}

/** 圈人解析人员画像 */
export interface PersonProfile {
  userkey: string;
  name: string;
  orgid?: string | null;
  orgname?: string | null;
  postid?: string | null;
  postname?: string | null;
}

/** 保存入参 */
export interface TreviewSavePayload {
  id?: string | null;
  name: string;
  note?: string | null;
  cyclexid: string;
  cycleyid: string;
  axisxjson: string;
  axisyjson: string;
  scopesnapjson?: string | null;
  quotajson?: string | null;
  revision?: number | null;
}

/** 单格配额 */
export interface QuotaCell {
  quotaType: string; // 0不限/1人数/2比例(%)
  quotaValue: number | null;
}
/** 格子配额表，key=横档位次,纵档位次（如 "1,2"） */
export type QuotaMap = Record<string, QuotaCell>;

/** 解析配额 JSON */
export function parseQuota(json: string | null | undefined): QuotaMap {
  if (!json) { return {}; }
  try { return JSON.parse(json) as QuotaMap; } catch { return {}; }
}

/*--------------------------------- 请求封装 ---------------------------------*/

export function queryTreviews(query: DataQuery, loadingFlag?: Ref<boolean>): Promise<DataResult<unknown>> {
  return farm2Request.search(TREVIEW_API.query, query, loadingFlag);
}

export function getTreview(id: string, loadingFlag?: Ref<boolean>): Promise<TreviewDetail> {
  return unwrap<TreviewDetail>(farm2Request.submit(TREVIEW_API.info(id), RequestTypeEnum.get, loadingFlag, null));
}

export function saveTreview(payload: TreviewSavePayload, isEdit: boolean, loadingFlag?: Ref<boolean>): Promise<unknown> {
  return unwrap(farm2Request.submit(isEdit ? TREVIEW_API.edit : TREVIEW_API.add,
    isEdit ? RequestTypeEnum.put : RequestTypeEnum.post, loadingFlag, payload));
}

export function voidTreview(treviewId: string, loadingFlag?: Ref<boolean>): Promise<unknown> {
  return unwrap(farm2Request.submit(TREVIEW_API.void, RequestTypeEnum.post, loadingFlag, { treviewId }));
}

/** 批量物理删除作废项目（仅 TSTATE=9，级联清名单/格位/标签/留痕） */
export function batchPurgeTreviews(ids: string[], loadingFlag?: Ref<boolean>): Promise<unknown> {
  return unwrap(farm2Request.submit('api/perftreview/batch-purge', RequestTypeEnum.post, loadingFlag, ids));
}

export function listCycleOptions(loadingFlag?: Ref<boolean>): Promise<CycleOption[]> {
  return unwrap<CycleOption[]>(farm2Request.submit(TREVIEW_API.cycleOptions, RequestTypeEnum.post, loadingFlag, null));
}

/** 周期选择弹窗后台分页结果 */
export interface CyclePageResult {
  data: CycleOption[];
  totalSize: number;
  totalPage: number;
  page: number;
  pageSize: number;
}

export function queryCyclePage(dto: { page: number; pageSize: number; keyword?: string; projectId?: string; categoryId?: string },
  loadingFlag?: Ref<boolean>): Promise<CyclePageResult> {
  return unwrap<CyclePageResult>(farm2Request.submit('api/perftreview/cycle/page', RequestTypeEnum.post, loadingFlag, dto));
}

export function listCycleGrades(cycleId: string, loadingFlag?: Ref<boolean>): Promise<GradeOption[]> {
  // 复用 TreviewIdDto 的 treviewId 字段承载周期 ID（后端同口径）
  return unwrap<GradeOption[]>(farm2Request.submit(TREVIEW_API.cycleGrades, RequestTypeEnum.post, loadingFlag, { treviewId: cycleId }));
}

export function resolveScope(scopeJson: string, loadingFlag?: Ref<boolean>): Promise<PersonProfile[]> {
  return unwrap<PersonProfile[]>(farm2Request.submit(TREVIEW_API.memberResolve, RequestTypeEnum.post, loadingFlag, { scopeJson }));
}

export function saveMembers(treviewId: string, memberKeys: string[], joinSource: string, loadingFlag?: Ref<boolean>): Promise<number> {
  return unwrap<number>(farm2Request.submit(TREVIEW_API.memberSave, RequestTypeEnum.post, loadingFlag, { treviewId, memberKeys, joinSource }));
}

export function listMembers(treviewId: string, loadingFlag?: Ref<boolean>): Promise<unknown[]> {
  return unwrap<unknown[]>(farm2Request.submit(TREVIEW_API.memberQuery, RequestTypeEnum.post, loadingFlag, { treviewId }));
}

export function importParticipants(treviewId: string, mode: 'union' | 'intersect', loadingFlag?: Ref<boolean>): Promise<number> {
  return unwrap<number>(farm2Request.submit(TREVIEW_API.import, RequestTypeEnum.post, loadingFlag, { treviewId, mode }));
}

/** 移除成员（草稿态软删，可重新加入复活） */
export function removeMember(treviewId: string, memberKey: string, loadingFlag?: Ref<boolean>): Promise<unknown> {
  return unwrap(farm2Request.submit('api/perftreview/member/remove', RequestTypeEnum.post, loadingFlag, { treviewId, memberKey }));
}

/** 批量移除成员（多选删除），返回移除人数 */
export function batchRemoveMembers(treviewId: string, memberKeys: string[], loadingFlag?: Ref<boolean>): Promise<number> {
  return unwrap<number>(farm2Request.submit('api/perftreview/member/batch-remove', RequestTypeEnum.post, loadingFlag, { treviewId, memberKeys }));
}

export function generateMatrix(treviewId: string, loadingFlag?: Ref<boolean>): Promise<unknown> {
  return unwrap(farm2Request.submit(TREVIEW_API.generate, RequestTypeEnum.post, loadingFlag, { treviewId }));
}

export function copyTreview(sourceId: string, newName?: string, loadingFlag?: Ref<boolean>): Promise<unknown> {
  return unwrap(farm2Request.submit(TREVIEW_API.copy, RequestTypeEnum.post, loadingFlag, { sourceId, newName }));
}

/** 矩阵全量视图（单次拉取，前端分组/筛选） */
export async function getMatrix(id: string, loadingFlag?: Ref<boolean>): Promise<MatrixView> {
  const res = await apiClient.get(TREVIEW_API.matrix(id));
  if (loadingFlag) { loadingFlag.value = false; }
  const body = res?.data;
  if (body?.code !== 1) { throw new Error(body?.msg || '加载矩阵失败'); }
  return body.data as MatrixView;
}

/** GET 响应统一解包（实体/自定义 DTO 均为小写字段） */
async function getData<T>(url: string, params: Record<string, string>, errorText: string): Promise<T> {
  const res = await apiClient.get(url, { params });
  const body = res?.data;
  if (body?.code !== 1) { throw new Error(body?.msg || errorText); }
  return body.data as T;
}

/** 项目有效贴标结果 */
export function listTags(treviewId: string): Promise<TreviewTag[]> {
  return getData<TreviewTag[]>(TREVIEW_API.tagList, { treviewId }, '加载人才标签失败');
}

/** 保存某成员标签（目标集合，空数组=全部撤销） */
export function saveTags(treviewId: string, memberKey: string, tagKeys: string[],
  loadingFlag?: Ref<boolean>): Promise<TreviewTag[]> {
  return unwrap<TreviewTag[]>(farm2Request.submit(TREVIEW_API.tagSave, RequestTypeEnum.post,
    loadingFlag, { treviewId, memberKey, tagKeys }));
}

/** 加载启用的人才标签全集；父字典停用时由后端明确报错 */
export async function loadTalentTagOptions(): Promise<TalentTagOption[]> {
  const rows = await getData<TalentTagOption[]>(TREVIEW_API.tagOptions, {}, '加载人才标签字典失败');
  return (rows || []).filter((row) => row.state === '1')
    .sort((a, b) => (a.sortcode ?? 0) - (b.sortcode ?? 0));
}

/** 缺口/缺数清单 */
export function getGaps(treviewId: string): Promise<TreviewGapView> {
  return getData<TreviewGapView>(TREVIEW_API.gaps, { treviewId }, '加载缺口清单失败');
}

/** 绑定轴的已发布结果依据；服务端推导周期与考核表，前端不传 sheetId */
export function getDrillSheet(treviewId: string, memberKey: string, axis: 'X' | 'Y'): Promise<TreviewDrillSheetView> {
  return getData<TreviewDrillSheetView>(TREVIEW_API.drillSheet, { treviewId, memberKey, axis }, '加载结果依据失败');
}

/*--------------------------------- 展示映射 ---------------------------------*/

export const TSTATE_MAP: Record<string, { text: string; type: 'info' | 'primary' | 'success' | 'warning' | 'danger' }> = {
  '0': { text: '草稿', type: 'info' },
  '1': { text: '盘点中', type: 'primary' },
  '2': { text: '已定稿', type: 'success' },
  '9': { text: '作废', type: 'danger' },
};

export const MISS_MAP: Record<string, string> = {
  '0': '有等次',
  '1': '依法不定档',
  '2': '无考核数据',
};

export const SOURCE_MAP: Record<string, string> = {
  '1': '自动落格',
  '2': '被拖动过',
  '3': '纯人工安置',
};

export const EMP_STATUS_MAP: Record<string, string> = {
  '0': '未入职',
  '1': '试用',
  '2': '正式',
  '3': '离职',
  '4': '退休',
};

export const NONE = 'NONE';

/*--------------------------------- 人才标签配色（矩阵色点与详情标签共用） ---------------------------------*/

const TALENT_TAG_COLORS = ['#4d70ce', '#7a5af8', '#169b9b', '#d48806', '#c4518c', '#5b8c00'];

/** 同一标签编码永远得到同一颜色；管理员新增标签无需另配颜色 */
export function talentTagColor(key: string): string {
  let hash = 0;
  for (const ch of key) { hash = (hash * 31 + ch.charCodeAt(0)) >>> 0; }
  return TALENT_TAG_COLORS[hash % TALENT_TAG_COLORS.length];
}

/** 详情标签样式：同色文字/浅底/边框，颜色与矩阵色点一致 */
export function talentTagStyle(key: string): { color: string; backgroundColor: string; borderColor: string } {
  const color = talentTagColor(key);
  return { color, backgroundColor: `${color}12`, borderColor: `${color}66` };
}

/** 格位操作结果（cell 小写字段） */
export interface CellResult {
  memberkey: string;
  curx: string;
  cury: string;
  origx: string;
  origy: string;
  gradex: string;
  gradey: string;
  missx: string;
  missy: string;
  sourcetype: string;
  revision: number;
}

/** 留痕行 */
export interface AuditRow {
  id: string;
  ctime: string;
  memberkey: string;
  operkey: string;
  opername: string;
  action: string;
  beforeval?: string | null;
  afterval?: string | null;
  reason?: string | null;
}

/** 挪格/安置（行级 CAS），返回更新后格位 */
export function moveCell(dto: { treviewId: string; memberKey: string; targetX: string; targetY: string; expectedRevision: number; reason?: string },
  loadingFlag?: Ref<boolean>): Promise<CellResult> {
  return unwrap<CellResult>(farm2Request.submit('api/perftreview/cell/move', RequestTypeEnum.post, loadingFlag, dto));
}

/** 一键恢复自动定位 */
export function restoreCell(dto: { treviewId: string; memberKey: string; expectedRevision: number; reason?: string },
  loadingFlag?: Ref<boolean>): Promise<CellResult> {
  return unwrap<CellResult>(farm2Request.submit('api/perftreview/cell/restore', RequestTypeEnum.post, loadingFlag, dto));
}

/** 重新落格（force=false 保留人工 / true 全部重算） */
export function recalcMatrix(treviewId: string, force: boolean, loadingFlag?: Ref<boolean>): Promise<unknown> {
  return unwrap(farm2Request.submit('api/perftreview/recalc', RequestTypeEnum.post, loadingFlag, { treviewId, force }));
}

export function finalizeTreview(treviewId: string, loadingFlag?: Ref<boolean>): Promise<unknown> {
  return unwrap(farm2Request.submit('api/perftreview/finalize', RequestTypeEnum.post, loadingFlag, { treviewId }));
}

export function reopenTreview(treviewId: string, loadingFlag?: Ref<boolean>): Promise<unknown> {
  return unwrap(farm2Request.submit('api/perftreview/reopen', RequestTypeEnum.post, loadingFlag, { treviewId }));
}

export function listAudit(treviewId: string, loadingFlag?: Ref<boolean>): Promise<AuditRow[]> {
  return unwrap<AuditRow[]>(farm2Request.submit('api/perftreview/audit/query', RequestTypeEnum.post, loadingFlag, { treviewId }));
}

export function personAudit(treviewId: string, memberKey: string, loadingFlag?: Ref<boolean>): Promise<AuditRow[]> {
  return unwrap<AuditRow[]>(farm2Request.submit('api/perftreview/audit/person', RequestTypeEnum.post, loadingFlag, { treviewId, memberKey }));
}

/** 留痕动作文案 */
export const AUDIT_ACTION_MAP: Record<string, string> = {
  MOVE: '拖动挪格', PLACE: '手动安置', RESTORE: '一键恢复', RECALC: '重新落格',
  TAG: '贴撤标签', REMOVE: '移出名单', FINALIZE: '定稿', REOPEN: '退回修订',
  VOID: '作废', MEMBER_REVISE: '名单修订',
};

/** 解析轴 JSON 字符串（异常返回空轴） */
export function parseAxis(json: string | null | undefined): AxisConfig {
  if (!json) { return { bindCycle: false, cycleId: NONE, gradePool: [], bins: [] }; }
  try {
    const obj = JSON.parse(json) as AxisConfig;
    return {
      bindCycle: !!obj.bindCycle,
      cycleId: obj.cycleId || NONE,
      gradePool: obj.gradePool || [],
      bins: obj.bins || [],
    };
  } catch {
    return { bindCycle: false, cycleId: NONE, gradePool: [], bins: [] };
  }
}

/** 解析圈人条件 */
export function parseScope(json: string | null | undefined): TreviewScope {
  if (!json) { return {}; }
  try { return JSON.parse(json) as TreviewScope; } catch { return {}; }
}

/** 坐标（binX,binY）翻译成可读档位名：双值=横档×纵档，单值=待选行/列，双 NONE=待选区 */
export function binLabel(coord: string | null | undefined, binNames: Record<string, string>): string {
  if (!coord) { return '—'; }
  const parts = coord.split(',');
  const x = parts[0] || NONE;
  const y = parts[1] || NONE;
  const xName = x !== NONE ? (binNames[x] || x) : null;
  const yName = y !== NONE ? (binNames[y] || y) : null;
  if (xName && yName) { return `${xName} × ${yName}`; }
  if (xName) { return `待选行（${xName}）`; }
  if (yName) { return `待选列（${yName}）`; }
  return '待选区';
}

/** 归置区判定（CURX/CURY 的 NONE 组合表达待归置三件套） */
export type Placement = 'cell' | 'edgeRow' | 'edgeCol' | 'pool';
export function placementOf(row: MatrixMemberRow): Placement {
  const hasX = row.curx !== NONE;
  const hasY = row.cury !== NONE;
  if (hasX && hasY) { return 'cell'; }
  if (hasX && !hasY) { return 'edgeRow'; }
  if (!hasX && hasY) { return 'edgeCol'; }
  return 'pool';
}
