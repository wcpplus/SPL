import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResult } from '@/types/commons/DataResult';

/** 公示管理点码 124；独立「绩效公示」菜单点码 127（R2c 随 SQL 种子授 ROLE-EMP）。
 *  管理端候选筛选/勾选工作台已并入校准 sheets 接口（考核结果页签）。 */

export interface PublicitySaveResult {
  added: number;
  removed: number;
  total: number;
}

/** 绩效公示跨周期查询条件；公示日期为 yyyyMMdd 闭区间 */
export interface PublicitySearchQuery {
  cycleName?: string;
  objname?: string;
  grade?: string;
  orgId?: string;
  publishDateFrom?: string;
  publishDateTo?: string;
  page: number;
  pagesize: number;
}

/** 对外白名单行（键集合与后端单测钉死，禁止自行加列） */
export interface PublicityRow {
  cycleName: string;
  objname: string;
  orgname?: string | null;
  grade?: string | null;
  /** 综合得分（4 位小数）；仅不定档项目有值，定档项目与无总分人员为 null */
  totalScore?: number | null;
  publishBegin: string;
  publishEnd: string;
}

const API = 'api/perfpublic';
async function call<T>(url: string, type: RequestTypeEnum, body?: unknown): Promise<T> {
  const response = await farm2Request.submit(url, type, null, body, 0);
  return response.data as T;
}

export const publicityApi = {
  save: (cycleId: string, sheetIds: string[]) =>
    call<PublicitySaveResult>(`${API}/admin/${cycleId}`, RequestTypeEnum.put, { sheetIds }),
  search: (query: PublicitySearchQuery) =>
    call<DataResult<PublicityRow>>(`${API}/list`, RequestTypeEnum.post, query),
};

/** 14 位时刻 → yyyy-MM-dd HH:mm:ss */
export function fmt14(value?: string | null): string {
  if (!value || value.length !== 14) { return value || '—'; }
  return `${value.slice(0, 4)}-${value.slice(4, 6)}-${value.slice(6, 8)} `
    + `${value.slice(8, 10)}:${value.slice(10, 12)}:${value.slice(12, 14)}`;
}
