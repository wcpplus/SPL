import type { Page } from '@playwright/test';
import { apiFetch } from './api';

/**
 * 绩效周期/窗口真机测试通用设施（spec27/28/29/33/35/45 等自带床用例复用）。
 *
 * 2026-12 共享测试床「联创新港」退役后，写死项目 ID 的常量与周期自愈函数
 * （findCycle/requireCycle/restartCycle/ensurePublished 等）随 spec21~26 一并删除；
 * 各用例改用 confirmbed 自建 e2e_ 前缀项目+周期，这里只留与具体床无关的查询/开窗原语。
 */

export type Row = Record<string, any>;

/** 周期详情四区视图（窗口行在 detail.windows，每评价人单元一行） */
export async function detailOf(page: Page, cycleId: string): Promise<Row> {
  return apiFetch<Row>(page, 'GET', '/perfcycle/' + cycleId);
}

/** 周期花名册（考核表） */
export async function sheetsOf(page: Page, cycleId: string): Promise<Row[]> {
  const r = await apiFetch<Row>(page, 'POST', '/perfsheet/query', {
    cycleid: cycleId, page: 1, pagesize: 50,
  });
  return r.data ?? [];
}

/** 按评价人单元 ID 找窗口行 */
export function windowByUnit(detail: Row, unitId: string): Row | undefined {
  return ((detail.windows as Row[]) ?? []).find((w) => w.unitId === unitId);
}

/**
 * 确保单元存在窗口运行态行：无行（wstate=null，即无 WINDJSON 配置的「需手动」单元）→手动建
 * 待开行；已建行（wstate 1/2/3）原样返回。建窗业务错误按可重入吞掉，靠后置 detail 校验 fail fast。
 */
export async function ensureWindowRow(
  page: Page,
  cycleId: string,
  win: Row,
  begin = '20261101',
  end = '20261231',
): Promise<Row> {
  if (win.wstate) {
    return win;
  }
  try {
    await apiFetch(page, 'POST', '/perfcycle/window', {
      cycleid: cycleId, unitid: win.unitId, winbegin: begin, winend: end,
    });
  } catch (e) {
    console.log('建窗（可能已存在，忽略）：', (e as Error).message);
  }
  const fresh = windowByUnit(await detailOf(page, cycleId), win.unitId);
  if (!fresh || !fresh.wstate) {
    throw new Error('建窗后仍无窗口运行态行：' + win.groupName + '/' + win.unitName);
  }
  return fresh;
}
