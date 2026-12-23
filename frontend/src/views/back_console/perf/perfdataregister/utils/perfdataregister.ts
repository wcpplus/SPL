/**
 * F6-1 数据注册治理面：端点常量、类型、枚举兜底与展示工具。
 * 后端契约：docs/2-开发指南/api-contract/farm2-perf/perfdataregister.openapi.yaml（同刀维护）
 */
import farm2Request from '@/service/remoteRequests/Farm2Request';
import apiClient from '@/service/remoteRequests/axiosClient';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { Ref } from 'vue';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResponse } from '@/types/commons/DataResponse';
import { SOURCE_MAP, LSTATE_MAP, SUBJECT_MAP } from './dictinarys';

/*--------------------------------- 端点（8 个，与 Controller 一一对应） ---------------------------------*/

export const REGISTER_API = {
  query: 'api/perfdataregister/query',
  info: (id: string) => `api/perfdataregister/${encodeURIComponent(id)}`,
  add: 'api/perfdataregister',
  edit: (id: string) => `api/perfdataregister/${encodeURIComponent(id)}`,
  batchDel: 'api/perfdataregister/batch',
  purge: 'api/perfdataregister/purge',
  valuesQuery: 'api/perfdataregister/values/query',
  valuesCancel: 'api/perfdataregister/values/cancel',
  valuesManual: 'api/perfdataregister/values/manual',
  batchlogQuery: 'api/perfdataregister/batchlog/query',
  excelTemplate: 'api/perfdataregister/excel/template',
  excelImport: 'api/perfdataregister/excel/import',
  excelReceipt: 'api/perfdataregister/excel/errorreceipt',
} as const;

/*--------------------------------- 视图类型 ---------------------------------*/

/**注册行列表（DataResult 大写列；ZOMBIE/ZOMBIEFLAGS 由后端 search 拼接） */
export interface RegisterRow {
  ID: string;
  REGNAME: string;
  /**对外统一注册 key（手工录入窗只读提示用） */
  REGKEY?: string;
  INDID: string;
  INDKEY: string;
  VALUEKEY: string;
  VALUETYPE: string;
  SUBJECTTYPE: string;
  /**数字型区间下限快照（手工录入提示用，NULL=不限） */
  MINVAL?: number | null;
  /**数字型区间上限快照（NULL=不限） */
  MAXVAL?: number | null;
  /**小数位快照 0~6（NULL=默认 2 位） */
  SCALE?: number | null;
  /**选项快照 JSON：[{label,value,score}]，选项型手工录入下拉用 */
  OPTIONSJSON?: string | null;
  RETAINDAYS: number;
  PUSHWINDOWDAYS?: number | null;
  ALLOWEDUSERS?: string | null;
  EVENTKEY?: string | null;
  VALUEPARAM?: string | null;
  SUBJECTPARAM?: string | null;
  DATEPARAM?: string | null;
  STATE: string;
  NOTE?: string | null;
  SORTCODE: number;
  CTIME: string;
  ETIME: string;
  /**僵尸标记：1 僵尸/0 健康 */
  ZOMBIE?: string;
  /**僵尸原因码逗号串（IVALUE_LOST…） */
  ZOMBIEFLAGS?: string;
  /**池中有效（STATE=1）数据行数，search 回填列（非表列，不支持排序）；无数据为 0 */
  DATACOUNT?: number;
}

/**注册行保存体（小驼峰 DTO；坐标段编辑时被后端忽略，快照四列后端继承） */
export interface RegisterSaveBody {
  regname: string;
  indid?: string;
  valuekey?: string;
  subjecttype?: string;
  retaindays?: number | null;
  pushwindowdays?: number | null;
  allowedusers?: string | null;
  eventkey?: string | null;
  valueparam?: string | null;
  subjectparam?: string | null;
  dateparam?: string | null;
  note?: string | null;
  state?: string;
  sortcode?: number | null;
}

/**池行（大写列） */
export interface PoolValueRow {
  ID: string;
  REGISTERID: string;
  SUBJECTTYPE: string;
  SUBJECTKEY: string;
  INDKEY: string;
  VALUEKEY: string;
  OCCURDATE: string;
  RECEIVETIME: string;
  NUMVAL?: number | null;
  OPTVAL?: string | null;
  SOURCE: string;
  BATCHID: string;
  LINENO: number;
  STATE: string;
}

/**推送批次日志（大写列） */
export interface BatchLogRow {
  ID: string;
  BATCHID: string;
  SOURCE: string;
  APICUSER?: string | null;
  TOTAL: number;
  SUCCESS: number;
  FAIL: number;
  BODYHASH: string;
  DETAILJSON?: string | null;
  LSTATE: string;
  CTIME: string;
}

/**池行作废入参（原因必填） */
export interface ValueCancelBody {
  ids: string[];
  reason: string;
}

/**池数据手工录入入参（测试造数；公司型 subjectKey 可空，后端补 NONE） */
export interface ManualValueBody {
  registerId: string;
  subjectKey?: string;
  occurDate: string;
  value: string;
}

/*--------------------------------- 枚举兜底 ---------------------------------*/

export const SUBJECT_OPTIONS = Object.entries(SUBJECT_MAP).map(([value, label]) => ({ value, label }));

/*--------------------------------- F6-3 事件映射（哨兵值与后端 PerfDataConstants 同值） ---------------------------------*/

/**主体来源：事件触发者（操作人登录名） */
export const SUBJECT_SRC_ACTION_USER = '__ACTION_USER__';
/**主体来源：事件对象作者（对象所属人登录名） */
export const SUBJECT_SRC_OBJECT_USER = '__OBJECT_USER__';
/**主体来源：事件对象 ID（与 SUBJECTPARAM 留空等效的显式选项） */
export const SUBJECT_SRC_OBJECT_ID = '__OBJECT_ID__';

/**主体映射置顶分组：事件内置身份（不占事件参数格子，任何事件都有） */
export const SUBJECT_BUILTIN_OPTIONS = [
  { value: SUBJECT_SRC_ACTION_USER, label: '事件触发者（操作人）' },
  { value: SUBJECT_SRC_OBJECT_USER, label: '事件对象作者（对象所属人）' },
  { value: SUBJECT_SRC_OBJECT_ID, label: '事件对象 ID（留空等效）' },
];

/**事件参数类型白名单（取值为 F2EParamT 枚举名：INT/LONG/DECIMAL/TEXT/BOOL/DATETIME） */
const VALUE_PARAM_TYPES = ['INT', 'LONG', 'DECIMAL', 'TEXT'];
const SUBJECT_PARAM_TYPES = ['TEXT'];
const DATE_PARAM_TYPES = ['DATETIME', 'TEXT'];

const filterParams = (params: EventChooseParamLite[] | undefined, types: string[]) =>
  (params ?? []).filter((p) => types.includes(p.type));

/**主体映射可选参数：仅文本型（主体键是登录名/机构 ID 字符串） */
export const subjectParamOptions = (params?: EventChooseParamLite[]) => filterParams(params, SUBJECT_PARAM_TYPES);
/**值映射可选参数：数值四型+文本（布尔/日期时间不可能做指标值） */
export const valueParamOptions = (params?: EventChooseParamLite[]) => filterParams(params, VALUE_PARAM_TYPES);
/**日期映射可选参数：日期时间型+文本（业务日期常以 yyyyMMdd 文本传输） */
export const dateParamOptions = (params?: EventChooseParamLite[]) => filterParams(params, DATE_PARAM_TYPES);

interface EventChooseParamLite { key: string; title: string; type: string }

/**允许注册的值类型（后端白名单同码：3 数字/11 选项单选） */
export const REGISTERABLE_TYPES = ['3', '11'];
export const VALUETYPE_LABEL: Record<string, string> = {
  '3': '数字',
  '11': '选项单选',
};

/*--------------------------------- API 封装 ---------------------------------*/

export function searchRegisters(query: DataQuery, loading?: Ref<boolean>) {
  return farm2Request.search(REGISTER_API.query, query, loading);
}

export function fetchRegisterInfo(id: string) {
  return farm2Request.submit(REGISTER_API.info(id), RequestTypeEnum.get, undefined);
}

export function saveRegister(body: RegisterSaveBody, id?: string) {
  if (id) {
    return farm2Request.submit(REGISTER_API.edit(id), RequestTypeEnum.put, undefined, body);
  }
  return farm2Request.submit(REGISTER_API.add, RequestTypeEnum.post, undefined, body);
}

export function deleteRegisters(ids: string[], loading?: Ref<boolean>) {
  return farm2Request.submit(REGISTER_API.batchDel, RequestTypeEnum.delete, loading, ids);
}

/**回收站物理删除（仅 STATE=9 行，后端级联物理删池行，不可逆；复用 perfDataRegister.del 点码）*/
export function purgeRegisters(ids: string[], loading?: Ref<boolean>) {
  return farm2Request.submit(REGISTER_API.purge, RequestTypeEnum.post, loading, ids);
}

export function searchPoolValues(query: DataQuery, loading?: Ref<boolean>) {
  return farm2Request.search(REGISTER_API.valuesQuery, query, loading);
}

export function cancelPoolValues(body: ValueCancelBody) {
  return farm2Request.submit(REGISTER_API.valuesCancel, RequestTypeEnum.post, undefined, body);
}

/**手工录入一条池数据（测试造数；校验全在后端接收中枢，失败带中文文案 reject） */
export function manualInsertPoolValue(body: ManualValueBody) {
  return farm2Request.submit(REGISTER_API.valuesManual, RequestTypeEnum.post, undefined, body);
}

export function searchBatchLog(query: DataQuery, loading?: Ref<boolean>) {
  return farm2Request.search(REGISTER_API.batchlogQuery, query, loading);
}

export const SOURCE_LABEL = (code: string) => SOURCE_MAP[code] ?? code;
export const LSTATE_LABEL = (code: string) => LSTATE_MAP[code] ?? code;

/*--------------------------------- F6-2 Excel 入口 ---------------------------------*/

/**错误回执行（与后端 farm2-report ExcelErrorRow 同构） */
export interface ExcelErrorRow {
  rowNo: number;
  errorMessage: string;
  values: string[];
}

/**导入结果（后端 ExcelImportOutcome） */
export interface ExcelImportOutcome {
  result: ReceiveResultView;
  errorRows: ExcelErrorRow[];
  dataTitles: string[];
}

interface ReceiveResultView {
  batchId: string;
  total: number;
  success: number;
  fail: number;
  replayed: boolean;
  lstate: string;
  errors: { lineNo: number; errorCode: string; errorMessage: string }[];
}

/**下载动态模板（按勾选注册行挂下拉） */
export function downloadExcelTemplate(registerIds: string[]) {
  return farm2Request.downloadReport(
    REGISTER_API.excelTemplate,
    { registerIds },
    '绩效数据导入模板.xlsx',
  );
}

/**单阶段导入：multipart 同时带文件与模板范围 ID */
export async function importExcel(file: File, registerIds: string[]): Promise<ExcelImportOutcome> {
  const formData = new FormData();
  formData.append('file', file);
  registerIds.forEach((id) => formData.append('registerIds', id));
  const resp = await apiClient.post(REGISTER_API.excelImport, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 0,
  });
  const body = resp.data as DataResponse;
  if (!body || (body.code !== 1 && body.code !== 2)) {
    throw new Error(body?.msg ?? '导入失败');
  }
  return body.data as ExcelImportOutcome;
}

/**错误回执换发（导入返回素材原样回传） */
export function downloadErrorReceipt(dataTitles: string[], errorRows: ExcelErrorRow[]) {
  return farm2Request.downloadReport(
    REGISTER_API.excelReceipt,
    { dataTitles, errorRows },
    '绩效数据导入错误回执.xlsx',
  );
}
