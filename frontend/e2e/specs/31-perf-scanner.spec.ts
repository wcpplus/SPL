import { test, expect, type Page } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import {
  createScanBed, teardownScanBed, windowRow, rescheduleWindow,
  waitForWindowState, realOpenTasks, etasksOf, cycleEvents, taskEvents,
  configureRemindDays, SCAN_POLL_TIMEOUT, SCAN_POLL_INTERVAL, SCAN_OBSERVE_MS,
  type ScanBed,
} from '../helpers/scannerbed';
import { apiFetch } from '../helpers/api';
import type { Row } from '../helpers/confirmbed';

/**
 * F5 扫描器与催办真机端到端（spec31，D-75~D-85）。
 *
 * 节奏自适应（helper SCAN_CYCLE_MS）：
 *  - 默认按生产 60s 扫描周期，全量约 4~5 分钟（开窗/催办/关窗各等一个周期，D/G 观察完整周期）；
 *  - 后端以 -Dperf.cycle.scanDelayMs=5000 快扫启动时，配环境变量 E2E_SCAN_INTERVAL_MS=5000
 *    运行，全量约 1 分钟，超时/观察窗口自动收紧。
 * 前置：
 *  1. 前端 dev server 5173、后端 8180 在线，sysadmin 免验证码；
 *  2. Playwright 不连库，全程 API 断言（窗口态/任务态/事件日志），时间快进走 reschedule。
 *
 * 七场景（serial 状态接力），全程 e2e_ 前缀专用床，afterAll 自清：
 *  A 造床：免确认项目启动即 CSTATE=3，窗口待开 WSTATE=1，START 事件 1 条
 *  B 自动开窗：WINBEGIN 改到过去，扫描器 ≤30s 内 WSTATE 1→2（OPENBY=SYSTEM），真人票物化+WINDOW_OPEN 事件
 *  E 催办：配提前 2 天+WINEND 改到明天（进入催办带），真人票 WARNED 0→1，PERF_TASK.WARN 事件
 *  C 自动关窗：WINEND 改到过去，WSTATE 2→3，未交真人票 TSTATE 1→4，PERF_TASK.CLOSE 事件
 *  G 幂等：关窗后再跨一个扫描周期，WSTATE 稳定 3 不回退、无重复事件
 *  D 静默等待：确认中（CSTATE=2）独立床，窗口改到过去也不被开窗，跨两周期 WSTATE 仍=1
 *  F 强停收口：主床强停成功（重算队列清理细粒度由后端单测覆盖）
 *
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/31-perf-scanner.spec.ts
 */

function d8(offsetDays: number): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
}

/** 固定等待跨扫描周期（用于"期望不变化"的静默场景，快扫 5s 下 12s 至少跨 2 轮） */
const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

test.describe.serial('F5 扫描器（自动开窗/催办/自动关窗/静默/幂等/强停 真机链路）', () => {
  let page: Page;
  let bed: ScanBed;
  let silentBed: ScanBed;

  test.beforeAll(async ({ browser }) => {
    page = await browser.newPage();
    await uiLogin(page);
  });

  test.afterAll(async () => {
    //两床独立清理，任一失败不阻断另一个；silentBed 未建时容错
    if (bed) {
      await teardownScanBed(page, bed).catch((e) => console.log('主床清理失败：', (e as Error).message));
    }
    if (silentBed) {
      await teardownScanBed(page, silentBed).catch((e) => console.log('静默床清理失败：', (e as Error).message));
    }
    await page.close();
  });

  test('A 造床：免确认启动即评价阶段，窗口待开+START 事件', async () => {
    bed = await createScanBed(page, 'f5');
    const detail = await apiFetch<Row>(page, 'GET', '/perfcycle/' + bed.cycleId);
    expect(String(detail.cycle.cstate), '免确认项目启动后应直接进评价阶段 CSTATE=3').toBe('3');

    const win = await windowRow(page, bed);
    expect(String(win.wstate), '新启动周期窗口应为待开 1').toBe('1');

    const startEvents = await cycleEvents(page, bed.cycleId, 'START');
    expect(startEvents.length, 'PERF_CYCLE.START 应恰好 1 条').toBe(1);
  });

  test('B 自动开窗：到点窗口被扫描器 WSTATE 1→2，真人票物化+WINDOW_OPEN 事件', async () => {
    //WINBEGIN 昨天（已到点）、WINEND 明天（未截止），只触发光开窗
    await rescheduleWindow(page, bed, d8(-1), d8(1));
    const win = await waitForWindowState(page, bed, '2');
    expect(String(win.wstate)).toBe('2');

    //真人票物化（本人单元至少 1 张待评票，NONE 占位已被过滤）
    const openTasks = await realOpenTasks(page, bed.cycleId);
    expect(openTasks.length, '开窗后应有真人待评票').toBeGreaterThan(0);

    //逐 rater 的 WINDOW_OPEN 事件数=真人 rater 去重数
    const openEvents = await cycleEvents(page, bed.cycleId, 'WINDOW_OPEN');
    const raterCount = new Set(openTasks.map((t) => t.RATERKEY)).size;
    expect(openEvents.length, 'WINDOW_OPEN 应按真人 rater 逐人发').toBe(raterCount);
  });

  test('E 催办：进入催办带后真人票 WARNED 0→1，PERF_TASK.WARN 事件', async () => {
    //项目配提前 2 天；WINEND=明天 → 催办带起点=昨天 00:00:00，此刻已在带内
    await configureRemindDays(page, bed, 2);
    await rescheduleWindow(page, bed, d8(-1), d8(1));

    //轮询真人票 WARNED 全部翻 1（快扫下催办车道下一轮认领）
    const deadline = Date.now() + SCAN_POLL_TIMEOUT;
    let warned = false;
    while (Date.now() < deadline) {
      const tasks = await realOpenTasks(page, bed.cycleId);
      warned = tasks.length > 0 && tasks.every((t) => String(t.WARNED) === '1');
      if (warned) {
        break;
      }
      await sleep(SCAN_POLL_INTERVAL);
    }
    expect(warned, '催办带内真人票 WARNED 应全部置 1').toBe(true);

    const tasks = await realOpenTasks(page, bed.cycleId);
    const etaskIds = tasks.map((t) => t.ID);
    const warnEvents = await taskEvents(page, etaskIds, 'WARN');
    expect(warnEvents.length, '每张真人票应恰好 1 条 PERF_TASK.WARN').toBe(etaskIds.length);
  });

  test('C 自动关窗：过 WINEND 后 WSTATE 2→3，未交票 TSTATE 1→4，PERF_TASK.CLOSE 事件', async () => {
    //记录关窗前的真人票（都未提交，关窗定格应全部 1→4）
    const beforeTasks = await realOpenTasks(page, bed.cycleId);
    const etaskIds = beforeTasks.map((t) => t.ID);
    expect(etaskIds.length).toBeGreaterThan(0);

    //起止都改到过去，触发到点关窗
    await rescheduleWindow(page, bed, d8(-3), d8(-1));
    await waitForWindowState(page, bed, '3');

    //关窗后这些票不再是待评（TSTATE=4 关闭）
    const stillOpen = await realOpenTasks(page, bed.cycleId);
    expect(stillOpen.length, '未交真人票应被关窗定格关闭').toBe(0);

    const closeEvents = await taskEvents(page, etaskIds, 'CLOSE');
    expect(closeEvents.length, '每张被关真人票应 1 条 PERF_TASK.CLOSE').toBe(etaskIds.length);
  });

  test('G 幂等：关窗后跨扫描周期状态稳定，无重复关窗事件', async () => {
    const etaskIds = (await etasksOf(page, bed.cycleId))
      .filter((t) => t.RATERKEY !== 'NONE')
      .map((t) => t.ID);
    const closeEventsBefore = await taskEvents(page, etaskIds, 'CLOSE');

    //跨至少一个完整扫描周期+余量，claim 0 行应早返回不重复动作
    await sleep(SCAN_OBSERVE_MS);

    const win = await windowRow(page, bed);
    expect(String(win.wstate), '已关窗口不得被重复处理而回退').toBe('3');
    const closeEventsAfter = await taskEvents(page, etaskIds, 'CLOSE');
    expect(closeEventsAfter.length, '幂等重扫不应产生重复 CLOSE 事件').toBe(closeEventsBefore.length);
  });

  test('D 静默等待：确认中周期的到点窗口不被开窗，跨两周期仍 WSTATE=1', async () => {
    //独立确认态床（needConfirm 默认 '1'），不做任何确认，周期停留 CSTATE=2
    const { createConfirmProject, startConfirmCycle } = await import('../helpers/confirmbed');
    const prokey = 'e2e_s' + Date.now().toString(36);
    const projectBed = await createConfirmProject(page, {
      prokey,
      name: `F5静默床_${prokey}`,
      needMgrConfirm: '1',
      windjson: '{"start":"D-20","end":"D-1"}',
    });
    const cycle = await startConfirmCycle(page, projectBed, `F5静默周期_${prokey}`, d8(-5), d8(30));
    silentBed = { ...cycle, unitId: projectBed.unitId };

    const silentDetail = await apiFetch<Row>(page, 'GET', '/perfcycle/' + silentBed.cycleId);
    expect(String(silentDetail.cycle.cstate), '未确认周期应停留 CSTATE=2').toBe('2');

    //窗口改到过去：findDueOpen SQL 内联 CSTATE IN(3,4)，CSTATE=2 必须静默不捞
    await rescheduleWindow(page, silentBed, d8(-2), d8(-1));
    await sleep(SCAN_OBSERVE_MS); //观察完整一个扫描周期，确认扫描器跑过一轮仍未开窗

    const silentWin = await windowRow(page, silentBed);
    expect(String(silentWin.wstate), '确认中周期的到点窗口不得被自动开窗').toBe('1');
  });

  test('F 强停收口：主床强停成功（TERMINATE 事件留痕）', async () => {
    await apiFetch(page, 'POST', '/perfcycle/stop', {
      cycleid: bed.cycleId,
      reason: 'spec31 自清强停',
    });
    const terminateEvents = await cycleEvents(page, bed.cycleId, 'TERMINATE');
    expect(terminateEvents.length, '强停应发 1 条 PERF_CYCLE.TERMINATE').toBe(1);
  });
});
