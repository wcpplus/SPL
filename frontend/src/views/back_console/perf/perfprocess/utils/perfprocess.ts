/**
 * F4 过程数据（check-in/keyevent）前端共享件：端点常量、类型、枚举兜底字典与展示工具。
 * 后端契约：docs/2-开发指南/api-contract/farm2-perf/perfcheckin.openapi.yaml、perfkeyevent.openapi.yaml
 */
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';

/*--------------------------------- 端点（10 个，与 Controller 一一对应） ---------------------------------*/

export const CHECKIN_API = {
  /** 员工本人时间线（099，属主硬条） */
  mine: (sheetId: string) => `api/perfcheckin/mine?sheetId=${encodeURIComponent(sheetId)}`,
  /** 评分窗只读通道（103，评价人+实名双硬条） */
  view: (etaskId: string) => `api/perfcheckin/view?etaskId=${encodeURIComponent(etaskId)}`,
  /** 管理员查询（105，无属主条） */
  list: (sheetId: string) => `api/perfcheckin/list?sheetId=${encodeURIComponent(sheetId)}`,
  add: 'api/perfcheckin',
  edit: (id: string) => `api/perfcheckin/${encodeURIComponent(id)}`,
  del: (id: string) => `api/perfcheckin/${encodeURIComponent(id)}`,
} as const;

export const KEYEVENT_API = {
  /** 评分窗只读通道（104，评价人+实名双硬条） */
  view: (etaskId: string) => `api/perfkeyevent/view?etaskId=${encodeURIComponent(etaskId)}`,
  /** 管理员查询（106，无属主条） */
  list: (sheetId: string) => `api/perfkeyevent/list?sheetId=${encodeURIComponent(sheetId)}`,
  add: 'api/perfkeyevent',
  edit: (id: string) => `api/perfkeyevent/${encodeURIComponent(id)}`,
  del: (id: string) => `api/perfkeyevent/${encodeURIComponent(id)}`,
} as const;

/*--------------------------------- 视图类型（实体 JSON 小驼峰） ---------------------------------*/

export interface CheckinView {
  id: string;
  ctime?: string | null;
  etime?: string | null;
  cuserkey?: string | null;
  euserkey?: string | null;
  state?: string;
  cycleid: string;
  sheetid: string;
  targetid: string;
  /** 沟通业务日期 yyyyMMdd（默认登记当天） */
  checkdate?: string | null;
  progress?: number | null;
  riskflag: string;
  content: string;
}

export interface CheckinSaveBody {
  sheetId: string;
  /** 沟通业务日期 yyyyMMdd；空=服务端取当天，传值限周期区间 */
  checkdate?: string | null;
  /** 0~100；PUT 时 null=显式清空 */
  progress?: number | null;
  /** 1 有风险、0 无风险；空白服务端归一 0 */
  riskflag?: string | null;
  content: string;
}

export interface KeyeventView {
  id: string;
  ctime?: string | null;
  etime?: string | null;
  cuserkey?: string | null;
  euserkey?: string | null;
  state?: string;
  cycleid: string;
  sheetid: string;
  eventdate: string;
  polarity: string;
  eventtype: string;
  eventkey: string;
  eventlevel: number;
  content: string;
}

export interface KeyeventSaveBody {
  sheetId: string;
  eventdate: string;
  polarity: string;
  eventtype?: string | null;
  eventlevel?: number | null;
  content: string;
}

export interface IdResult {
  id: string;
}

/** 花名册行（DataResult 大写列；过程数据抽屉只消费这三字段） */
export interface ProcessSheetRow {
  ID: string;
  OBJKEY?: string | null;
  OBJNAME?: string | null;
}

/*--------------------------------- 事件类型枚举（与后端 PerfKeyeventType 同码兜底） ---------------------------------*/

export interface KeyeventTypeOption {
  code: string;
  name: string;
  /** 默认极性：1 正向、2 负向、null=手选（NONE） */
  polarity: string | null;
}

/** 字典实体标识（farm2_auth_dicentity.KEYID，Runner 启动供给） */
export const KEYEVENT_DICT_KEY = 'PERF_KEYEVENT_TYPE';

/** 后端枚举五值的前端兜底：字典接口失败/未供给时下拉仍可用（码必须与后端一致） */
export const FALLBACK_KEYEVENT_TYPES: KeyeventTypeOption[] = [
  { code: 'NONE', name: '普通功过（不参与事件条件）', polarity: null },
  { code: 'PRAISE', name: '客户表扬', polarity: '1' },
  { code: 'RESCUE', name: '救火立功', polarity: '1' },
  { code: 'COMPLAINT', name: '客户投诉', polarity: '2' },
  { code: 'PUNISH', name: '重大失误处罚', polarity: '2' },
];

let typePromise: Promise<KeyeventTypeOption[]> | null = null;

/**
 * 加载事件类型下拉：字典 PERF_KEYEVENT_TYPE 优先（按 sortcode 升序），
 * 字典缺失/接口失败/项数不全时回退内置枚举，保证下拉永远可用且码与后端一致。
 */
export function loadKeyeventTypes(): Promise<KeyeventTypeOption[]> {
  if (typePromise) {
    return typePromise;
  }
  typePromise = farm2Request
    .submit('api/dictype/dicTypes', RequestTypeEnum.post, undefined, { id: KEYEVENT_DICT_KEY })
    .then((resp: unknown) => {
      const rows = ((resp as { data?: Array<{ keyid?: string; name?: string; sortcode?: number }> }).data) ?? [];
      const fallbackByCode = new Map(FALLBACK_KEYEVENT_TYPES.map((o) => [o.code, o]));
      const options: KeyeventTypeOption[] = [];
      for (const r of [...rows].sort((a, b) => (a.sortcode ?? 0) - (b.sortcode ?? 0))) {
        const fb = r.keyid ? fallbackByCode.get(r.keyid) : undefined;
        if (fb && r.name) {
          //NONE 文案补"不参与事件条件"提示，防管理员误选（A6 审查关注点 5）
          options.push({ code: fb.code, name: fb.code === 'NONE' ? fb.name : r.name, polarity: fb.polarity });
        }
      }
      return options.length === FALLBACK_KEYEVENT_TYPES.length ? options : FALLBACK_KEYEVENT_TYPES.map((o) => ({ ...o }));
    })
    .catch(() => FALLBACK_KEYEVENT_TYPES.map((o) => ({ ...o })));
  return typePromise;
}

/*--------------------------------- 展示工具 ---------------------------------*/

/** 14 位时间 → yyyy-MM-dd HH:mm（空值安全） */
export function formatD14(time14?: string | null): string {
  if (!time14 || time14.length !== 14) {
    return '—';
  }
  return `${time14.slice(0, 4)}-${time14.slice(4, 6)}-${time14.slice(6, 8)} `
    + `${time14.slice(8, 10)}:${time14.slice(10, 12)}`;
}

/** 8 位日期 → yyyy-MM-dd */
export function formatD8(date8?: string | null): string {
  if (!date8 || date8.length !== 8) {
    return '—';
  }
  return `${date8.slice(0, 4)}-${date8.slice(4, 6)}-${date8.slice(6, 8)}`;
}

/** 极性标签配色：正=蓝绿系、负=橙红系（门户配色纪律，红橙仅警戒） */
export function polarityTag(type: string): 'success' | 'danger' | 'info' {
  return type === '1' ? 'success' : type === '2' ? 'danger' : 'info';
}

export const POLARITY_LABEL: Record<string, string> = {
  '1': '正向（功）',
  '2': '负向（过）',
};

/** 事件类型码 → 中文名（兜底枚举内查，未知码原样显示） */
export function eventtypeName(code?: string | null): string {
  if (!code) {
    return '—';
  }
  return FALLBACK_KEYEVENT_TYPES.find((t) => t.code === code)?.name ?? code;
}
