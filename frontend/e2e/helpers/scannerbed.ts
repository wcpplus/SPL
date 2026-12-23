import type { Page } from '@playwright/test';
import { apiFetch } from './api';
import type { Row } from './confirmbed';
import {
  createConfirmProject,
  startConfirmCycle,
  teardownConfirmBed,
  uniqueProkey,
  type ConfirmCycleBed,
} from './confirmbed';
import { detailOf, windowByUnit } from './perfcycle';
import type { TestAccount } from './etask';

/**
 * F5 扫描器 spec31 专用测试床（D-75~D-85）。
 *
 * 纪律：全程 e2e_ 前缀专用项目+自建周期，afterAll 自清，不碰共享床；
 * 与 confirmbed 的区别=免确认（needConfirm:'0'），启动即 CSTATE=3 评价阶段，
 * 窗口待开行 WSTATE=1 可被扫描器 findDueOpen 捞到。
 *
 * 时间快进走 /perfcycle/window/reschedule（服务端不拦过去日），不连库；
 * 节奏自适应：默认按生产 60s 周期，快扫启动时设 E2E_SCAN_INTERVAL_MS=5000 即自动收紧超时/观察窗口。
 */

/**
 * 扫描周期（毫秒）：默认 60000=生产默认 perf.cycle.scanDelayMs；
 * 后端以 -Dperf.cycle.scanDelayMs=5000 快扫启动时，设环境变量 E2E_SCAN_INTERVAL_MS=5000 自适应加速。
 */
export const SCAN_CYCLE_MS = Number(process.env.E2E_SCAN_INTERVAL_MS) || 60000;
/**
 * 轮询上限=一个扫描周期+15s 余量（开窗含七型解析+任务物化，留调度/事务抖动空间）；
 * 时间到后再读一次最终态收口"最后一次轮询刚好翻转"的边界竞态。
 */
export const SCAN_POLL_TIMEOUT = SCAN_CYCLE_MS + 15000;
export const SCAN_POLL_INTERVAL = 1000;
/**
 * "期望不变化"场景（静默等待/幂等）的观察窗口=一个扫描周期+5s：
 * 必须跨至少一个完整周期，证明扫描器跑过一轮后仍未动作，而不是还没轮到。
 */
export const SCAN_OBSERVE_MS = SCAN_CYCLE_MS + 5000;

export interface ScanBed extends ConfirmCycleBed {
  /** 床内唯一单元 ID（最小方案只有一个本人单元） */
  unitId: string;
}

/** yyyyMMdd（默认今天，可加偏移） */
function d8(offsetDays = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
}

/**
 * 造免确认扫描床：最小可启动方案（不定档→1 组→1 本人单元→1 数字指标→挂接），
 * 启动后 CSTATE=3、窗口 WSTATE=1。accounts 留空（扫描器场景不需登录员工，全程 sysadmin）。
 */
export async function createScanBed(page: Page, tag: string): Promise<ScanBed> {
  const prokey = uniqueProkey(tag);
  const bed = await createConfirmProject(page, {
    prokey,
    name: `F5扫描床_${prokey}`,
    needMgrConfirm: '1',
    needConfirm: '0', //免确认：启动直接进评价阶段
    //周期截止日=d8(30)；窗起 D-20=10 天后（未来，保证 A 断言时稳定待开），窗止 D-1=29 天后
    windjson: '{"start":"D-20","end":"D-1"}',
  });
  const cycle = await startConfirmCycle(page, bed, `F5扫描周期_${prokey}`, d8(-5), d8(30));
  return { ...cycle, unitId: bed.unitId };
}

/** 床清理（无账号时 accounts 传空数组） */
export async function teardownScanBed(page: Page, bed: ScanBed, accounts: TestAccount[] = []): Promise<void> {
  await teardownConfirmBed(page, bed, accounts);
}

/** 取床内单元窗口当前行 */
export async function windowRow(page: Page, bed: ScanBed): Promise<Row> {
  const detail = await detailOf(page, bed.cycleId);
  const row = windowByUnit(detail, bed.unitId);
  if (!row) {
    throw new Error(`扫描床 ${bed.cycleId} 缺单元窗 ${bed.unitId}`);
  }
  return row;
}

/** 改期窗口起止（D8 入参，服务端归一 000000/235959） */
export async function rescheduleWindow(
  page: Page,
  bed: ScanBed,
  winbegin: string,
  winend: string,
): Promise<void> {
  await apiFetch(page, 'POST', '/perfcycle/window/reschedule', {
    cycleid: bed.cycleId,
    unitid: bed.unitId,
    winbegin,
    winend,
  });
}

/** 轮询直到窗口态等于期望值，超时抛错（带最后一次实际态） */
export async function waitForWindowState(
  page: Page,
  bed: ScanBed,
  expected: string,
): Promise<Row> {
  const deadline = Date.now() + SCAN_POLL_TIMEOUT;
  let last = await windowRow(page, bed);
  while (Date.now() < deadline) {
    if (String(last.wstate) === expected) {
      return last;
    }
    await new Promise((r) => setTimeout(r, SCAN_POLL_INTERVAL));
    last = await windowRow(page, bed);
  }
  //时间到后再读一次最终态，收口"最后一次轮询刚好翻转"的边界竞态
  last = await windowRow(page, bed);
  if (String(last.wstate) === expected) {
    return last;
  }
  throw new Error(`窗口态轮询超时：期望 ${expected}，实际 ${last.wstate}（cycle=${bed.cycleId}）`);
}

/** 查周期内全部评价任务（大写列 DataResult 行） */
export async function etasksOf(page: Page, cycleId: string): Promise<Row[]> {
  const r = await apiFetch<Row>(page, 'POST', '/perfetask/query', {
    rules: [{ key: 'CYCLEID', value: cycleId, compara: '=' }],
    page: 1,
    pageSize: 200,
  });
  return r.data ?? [];
}

/** 周期内真人待评票（排除 NONE 占位） */
export async function realOpenTasks(page: Page, cycleId: string): Promise<Row[]> {
  const rows = await etasksOf(page, cycleId);
  return rows.filter((t) => t.RATERKEY !== 'NONE' && String(t.TSTATE) === '1');
}

/**
 * 查周期相关事件日志（OBJID=周期 ID；WINDOW_OPEN/START/TERMINATE 的对象即周期）。
 * 按动作类型过滤，返回命中行。
 */
export async function cycleEvents(
  page: Page,
  cycleId: string,
  action?: string,
): Promise<Row[]> {
  const rules: Row[] = [{ key: 'OBJID', value: cycleId, compara: '=' }];
  if (action) {
    rules.push({ key: 'ACTIONTYPE', value: action, compara: '=' });
  }
  const r = await apiFetch<Row>(page, 'POST', '/eventlog/query', {
    rules,
    page: 1,
    pageSize: 200,
  });
  return r.data ?? [];
}

/**
 * 查任务相关事件（WARN/CLOSE 的对象是 etask ID），按动作过滤。
 * 逐 etaskId 精确查 OBJID（规避 IN 比较符方言差异，扫描床真人票数量少，成本可忽略）。
 */
export async function taskEvents(
  page: Page,
  etaskIds: string[],
  action: string,
): Promise<Row[]> {
  const out: Row[] = [];
  for (const id of etaskIds) {
    const r = await apiFetch<Row>(page, 'POST', '/eventlog/query', {
      rules: [
        { key: 'OBJID', value: id, compara: '=' },
        { key: 'ACTIONTYPE', value: action, compara: '=' },
      ],
      page: 1,
      pageSize: 50,
    });
    out.push(...(r.data ?? []));
  }
  return out;
}

/** 给床项目配置催办天数（走项目全量 PUT，保留其他字段） */
export async function configureRemindDays(page: Page, bed: ScanBed, days: number): Promise<void> {
  const project = await apiFetch<Row>(page, 'GET', '/perfproject/' + bed.projectId);
  await apiFetch(page, 'PUT', '/perfproject/' + bed.projectId, {
    name: project.name,
    prokey: project.prokey,
    categoryid: project.categoryid || 'NONE',
    postscope: project.postscope,
    cycletype: project.cycletype,
    cycleanchor: project.cycleanchor,
    nograde: project.nograde,
    needconfirm: project.needconfirm,
    needmgrconfirm: project.needmgrconfirm ?? '1',
    confirmdays: project.confirmdays ?? null,
    windowRemindDays: days,
    gradejson: project.gradejson,
    publishdays: project.publishdays,
    appealdays: project.appealdays,
    note: project.note ?? null,
  });
  //PUB-2：项目 PUT 成功会自动回草稿；床项目随后可能被自愈逻辑重启周期，立刻重新发布恢复可启动态
  await apiFetch(page, 'POST', '/perfproject/' + bed.projectId + '/publish', {});
}
