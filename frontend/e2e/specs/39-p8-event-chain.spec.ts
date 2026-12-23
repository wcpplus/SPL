import { test, expect, type Page } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { apiFetch } from '../helpers/api';
import type { Row } from '../helpers/perfcycle';
import {
  createConfirmProject, startConfirmCycle, createBedAccount, linkManager,
  teardownConfirmBed, uniqueProkey, type ConfirmCycleBed, type TestAccount,
} from '../helpers/confirmbed';

/**
 * P8-2/P8-3/P8-4 消息重构浏览器端到端（spec39）。
 *
 * 全程 e2e_ 前缀专用项目+自建周期，afterAll 自清，不碰共享测试床。
 * 验收点：
 *  1. 事件日志中文转义（OBJTYPE_ALT/ACTIONTYPE_ALT）与 RECEIVERCOUNT 人数字段；
 *  2. 级联目录可选 PERF_INTERVIEW 对象与新阶段/确认任务动作（归组生效）；
 *  3. 需确认双签项目启动：START(AUDIT)+CONFIRM_ENTER+CONFIRM_TASK，人数=员工 union 经理；
 *  4. 仅本人项目：CONFIRM_TASK 名单不含经理；
 *  5. 开窗：EVAL_ENTER 首窗一条 + WINDOW_OPEN 带 source=WINDOW_OPEN 与人数。
 * 催办/关闭/面谈完整链路由各自专项 spec 与后端单测覆盖，本 spec 不重复造重型前置。
 */
type EventRow = Row & {
  OBJTYPE: string;
  ACTIONTYPE: string;
  OBJTYPE_ALT?: string;
  ACTIONTYPE_ALT?: string;
  RECEIVERCOUNT?: number | null;
  PARAMS?: string;
};

/** 按周期 ID 查全部事件（OBJID=cycleId，倒序取 200 条足够） */
async function eventsOfCycle(page: Page, cycleId: string): Promise<EventRow[]> {
  const r = await apiFetch<{ data: EventRow[] }>(page, 'POST', '/wevent/query', {
    page: 1,
    pageSize: 200,
    rules: [{ key: 'OBJID', value: cycleId, compara: '=' }],
  });
  return r.data ?? [];
}

/** 周期考核表（花名册），用于动态推算事件人数期望，避免写死受库内账号数影响 */
async function sheetsOfCycle(page: Page, cycleId: string): Promise<Row[]> {
  const r = await apiFetch<{ data: Row[] }>(page, 'POST', '/perfsheet/query', {
    cycleid: cycleId, page: 1, pagesize: 200,
  });
  return r.data ?? [];
}

/** 双签确认任务期望人数=员工 login 并集 有效经理键（剔 NONE/空白、去重、去员工重叠） */
function expectedConfirmRosterSize(sheets: Row[]): number {
  const employees = new Set<string>();
  const managers = new Set<string>();
  for (const s of sheets) {
    if (s.OBJKEY) employees.add(String(s.OBJKEY));
    const mgr = String(s.MGRKEY ?? '').trim();
    if (mgr && mgr !== 'NONE') managers.add(mgr);
  }
  let extra = 0;
  for (const m of managers) if (!employees.has(m)) extra++;
  return employees.size + extra;
}

const findEvent = (rows: EventRow[], obj: string, action: string): EventRow => {
  const row = rows.find((x) => x.OBJTYPE === obj && x.ACTIONTYPE === action);
  expect(row, `事件 ${obj}.${action} 应存在（实际：${rows.map((r) => `${r.OBJTYPE}.${r.ACTIONTYPE}`).join(', ')}）`).toBeTruthy();
  return row!;
};

test.describe.serial('P8 事件链浏览器 E2E', () => {
  let page: Page;
  const beds: ConfirmCycleBed[] = [];
  const accounts: TestAccount[] = [];

  test.beforeAll(async ({ browser }) => {
    page = await browser.newPage({ viewport: { width: 1560, height: 920 } });
    await uiLogin(page);
  });

  test.afterAll(async () => {
    for (const bed of beds) {
      await teardownConfirmBed(page, bed, accounts).catch((e) =>
        console.log('自清失败（不阻断）：', (e as Error).message));
    }
    await page.close().catch(() => undefined);
  });

  test('1. 事件日志带中文转义列，级联目录含 PERF_INTERVIEW 与新动作', async () => {
    const r = await apiFetch<{ data: EventRow[] }>(page, 'POST', '/wevent/query', {
      page: 1, pageSize: 10, rules: [],
    });
    const rows = r.data ?? [];
    expect(rows.length, '事件日志应有数据').toBeGreaterThan(0);
    //P8-2 中文转义：两个 ALT 字段由后端枚举翻译输出
    for (const row of rows) {
      expect(row.OBJTYPE_ALT, 'OBJTYPE_ALT 不应为空').toBeTruthy();
      expect(row.ACTIONTYPE_ALT, 'ACTIONTYPE_ALT 不应为空').toBeTruthy();
    }

    //P8-4 归组生效：cascade 能选到 PERF_INTERVIEW 对象
    const cascade = await apiFetch<{ group: string; objects: { key: string; actions: { key: string }[] }[] }[]>(
      page, 'POST', '/eventlog/cascade', {});
    const all = cascade.flatMap((g) => g.objects ?? []);
    const interview = all.find((o) => o.key === 'PERF_INTERVIEW');
    expect(interview, '级联目录应含 PERF_INTERVIEW 对象（归组 PAY_PERF）').toBeTruthy();
    const interviewActions = (interview?.actions ?? []).map((a) => a.key);
    expect(interviewActions).toEqual(expect.arrayContaining(['ASSIGN', 'FINISH']));
    const cycleObj = all.find((o) => o.key === 'PERF_CYCLE');
    const cycleActions = (cycleObj?.actions ?? []).map((a) => a.key);
    expect(cycleActions).toEqual(expect.arrayContaining(
      ['CONFIRM_ENTER', 'EXECUTION_ENTER', 'EVAL_ENTER', 'CALIBRATION_ENTER', 'PUBLICITY_ENTER', 'CYCLE_PUBLISH', 'CONFIRM_TASK']));
  });

  test('2. 双签确认项目启动：START/CONFIRM_ENTER/CONFIRM_TASK 齐发，人数=员工 union 经理', async () => {
    const tag = uniqueProkey('p8dual');
    const employee = await createBedAccount(page, tag + 'e', 'P8员工甲');
    const manager = await createBedAccount(page, tag + 'm', 'P8经理乙');
    accounts.push(employee, manager);
    await linkManager(page, employee.loginname, manager.loginname);

    const bed = await createConfirmProject(page, {
      prokey: tag, name: 'P8双签确认' + tag, needMgrConfirm: '1', needConfirm: '1', confirmDays: 7,
    });
    const cycle = await startConfirmCycle(page, bed, 'P8双签周期' + Date.now());
    beds.push(cycle);

    const events = await eventsOfCycle(page, cycle.cycleId);
    const sheets = await sheetsOfCycle(page, cycle.cycleId);
    expect(sheets.length).toBeGreaterThan(0);
    //START 审计事件带人数（全员花名册）
    const start = findEvent(events, 'PERF_CYCLE', 'START');
    expect(start.RECEIVERCOUNT, 'START 应记录计划通知人数').toBe(sheets.length);
    //阶段广播
    findEvent(events, 'PERF_CYCLE', 'CONFIRM_ENTER');
    //确认任务派活：员工 union 双签经理（动态口径，不写死人数）
    const expected = expectedConfirmRosterSize(sheets);
    const confirmTask = findEvent(events, 'PERF_CYCLE', 'CONFIRM_TASK');
    expect(confirmTask.RECEIVERCOUNT).toBe(expected);
    //中文转义在新事件上同样生效
    expect(confirmTask.ACTIONTYPE_ALT).toBe('确认任务');
  });

  test('3. 仅本人确认项目：CONFIRM_TASK 名单只有员工，不含经理键', async () => {
    const tag = uniqueProkey('p8self');
    const employee = await createBedAccount(page, tag + 'e', 'P8自签员工');
    accounts.push(employee);

    const bed = await createConfirmProject(page, {
      prokey: tag, name: 'P8仅本人' + tag, needMgrConfirm: '0', needConfirm: '1',
    });
    const cycle = await startConfirmCycle(page, bed, 'P8仅本人周期' + Date.now());
    beds.push(cycle);

    const events = await eventsOfCycle(page, cycle.cycleId);
    const sheets = await sheetsOfCycle(page, cycle.cycleId);
    const confirmTask = findEvent(events, 'PERF_CYCLE', 'CONFIRM_TASK');
    //仅本人模式：无经理签位，名单=员工数（动态口径）
    expect(confirmTask.RECEIVERCOUNT).toBe(sheets.length);
  });

  test('4. 开窗：首窗发 EVAL_ENTER，WINDOW_OPEN 聚合一条且带 source 与人数', async () => {
    const tag = uniqueProkey('p8win');
    const employee = await createBedAccount(page, tag + 'e', 'P8开窗员工');
    accounts.push(employee);

    //配窗后启动才会物化窗口运行态行（D-5~D+10 保证当前在窗期内）
    const bed = await createConfirmProject(page, {
      prokey: tag, name: 'P8开窗' + tag, needMgrConfirm: '0', needConfirm: '0',
      windjson: '{"start":"D-5","end":"D+10"}',
    });
    const cycle = await startConfirmCycle(page, bed, 'P8开窗周期' + Date.now());
    beds.push(cycle);

    const detail = await apiFetch<{ windows: { unitId: string; wstate?: string }[] }>(
      page, 'GET', '/perfcycle/' + cycle.cycleId);
    const win = (detail.windows ?? []).find((w) => w.unitId === cycle.unitId);
    expect(win, '配窗单元启动后应有窗口运行态行').toBeTruthy();

    //开窗（首次物化评价票）
    await apiFetch(page, 'POST', '/perfcycle/advance', { cycleid: cycle.cycleId, unitid: cycle.unitId });

    const events = await eventsOfCycle(page, cycle.cycleId);
    const sheets = await sheetsOfCycle(page, cycle.cycleId);
    //P8-2 首窗进入评价阶段（全员广播，人数=花名册人数）
    const evalEnter = findEvent(events, 'PERF_CYCLE', 'EVAL_ENTER');
    expect(evalEnter.RECEIVERCOUNT).toBe(sheets.length);
    //P8-3 开窗聚合一条：本人单元评价人=各员工本人，人数=员工数；source 经详情接口校验
    const windowOpen = findEvent(events, 'PERF_CYCLE', 'WINDOW_OPEN');
    expect(windowOpen.RECEIVERCOUNT).toBe(sheets.length);
    //列表行不含参数明细，走详情端点取 params 校验 source
    const eventDetail = await apiFetch<{ params?: string | { name?: string; value?: string }[] }>(
      page, 'GET', '/eventlog/' + windowOpen.ID);
    const params = typeof eventDetail.params === 'string' ? JSON.parse(eventDetail.params) : eventDetail.params;
    const sourceParam = (params ?? []).find((p) => p.name === 'source');
    expect(sourceParam?.value).toBe('WINDOW_OPEN');
    //幂等重入：再次开窗不应产生第二条 WINDOW_OPEN（claim 0 路径）
    await apiFetch(page, 'POST', '/perfcycle/advance', { cycleid: cycle.cycleId, unitid: cycle.unitId })
      .catch(() => undefined);
    const eventsAgain = await eventsOfCycle(page, cycle.cycleId);
    const openCount = eventsAgain.filter((x) => x.OBJTYPE === 'PERF_CYCLE' && x.ACTIONTYPE === 'WINDOW_OPEN').length;
    expect(openCount).toBe(1);
  });
});
