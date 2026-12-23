import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResult } from '@/types/commons/DataResult';

export interface RuleRunView {
  id: string;
  cycleId: string;
  cycleName: string | null;
  sheetId: string;
  objName: string | null;
  orgName: string | null;
  ruleId: string;
  execKey: string;
  actionType: string;
  rState: '0' | '1' | '2' | '3';
  attempts: number;
  matchJson: string | null;
  parasJson: string | null;
  claimTime: string | null;
  emitTime: string | null;
  lastError: string | null;
  ctime: string;
}

export interface RuleRunPage extends DataResult<RuleRunView> {
  rows: RuleRunView[];
}

export interface RuleRunQuery {
  cycleId?: string;
  rstate?: string;
  actionType?: string;
  page: number;
  pagesize: number;
}

export const RSTATE_DICT: Record<string, {
  label: string;
  type: 'info' | 'primary' | 'success' | 'danger';
}> = {
  '0': { label: '待发射', type: 'info' },
  '1': { label: '发射中', type: 'primary' },
  '2': { label: '已发射', type: 'success' },
  '3': { label: '待人工', type: 'danger' },
};

async function call<T>(url: string, type: RequestTypeEnum): Promise<T> {
  const response = await farm2Request.submit(url, type, null, undefined, 0);
  return response.data as T;
}

export const rrunApi = {
  runs: (query: RuleRunQuery) => {
    const params = new URLSearchParams();
    Object.entries(query).forEach(([key, value]) => {
      if (value !== undefined && value !== null && value !== '') {
        params.set(key, String(value));
      }
    });
    return call<RuleRunPage>(`api/perfrrule/runs?${params.toString()}`, RequestTypeEnum.get);
  },
  retry: (id: string) => call<boolean>(
    `api/perfrrule/runs/${encodeURIComponent(id)}/retry`, RequestTypeEnum.post),
};

/** 证据与参数是服务端快照；合法 JSON 缩进展示，坏数据原样显示，不静默吞掉。 */
export function prettyJson(raw?: string | null): string {
  if (!raw) return '—';
  try {
    return JSON.stringify(JSON.parse(raw), null, 2);
  } catch {
    return raw;
  }
}
