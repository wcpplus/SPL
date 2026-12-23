import { test, expect, type Page } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { uiLogin } from '../helpers/auth';
import { apiFetch } from '../helpers/api';
import {
  createConfirmProject, startConfirmCycle, uniqueProkey,
  type ConfirmCycleBed,
} from '../helpers/confirmbed';

/**
 * P8-5 申诉事件名单化浏览器端到端（spec40）。
 *
 * 备床：API 建纯记录项目+启动+开窗，随后 SQL 置周期公示态与考核表可申诉态
 *   （同 f7 系列先例：跳过冗长录票/校准链，只备容器；被测申诉事件全部走真实 HTTP API）。
 *   可申诉口径（PerfAppealServiceImpl.assertAppealable）：非纯记录 + output.totalScore 非空。
 * 被测点：
 *  1. SUBMIT  提单 → receiverKeys=[被考核人]，无 obj_name 人名参数；
 *  2. TERMINATE 撤回 → receiverKeys=[被考核人]，无 obj_name；
 *  3. ASSIGN  分派 → receiverKeys=[处理人]，无 resolver_name；
 *  4. 事件对象作者列不再回填（P8-5 去除 objectOwner 路由）。
 * FINISH 办结依赖完整结果重算链（R3c 域，非本批事件域），后端单测 PerfAppealEventEmitterTest
 * 已覆盖其聚合/去重/空名单，本 spec 不重复造重型前置。
 *
 * 前置：后端须已加载 P8-5 代码（申诉五身份 receiverKeys 路由）。
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/40-p8-appeal-events.spec.ts
 * 环境：E2E_MYSQL 覆盖本机 mysql.exe；库连接同 f7 系列（127.0.0.1 spl_trunk）。
 */
const MYSQL = process.env.E2E_MYSQL || 'D:\\database\\mysql57\\bin\\mysql.exe';
function sql(statement: string): string {
  return execFileSync(MYSQL,
    ['-h127.0.0.1', '-P3306', '-uroot', '-proot', '--raw', 'spl_trunk', '-N', '-B', '-e', statement],
    { encoding: 'utf8' }).trim();
}

type EventRow = Record<string, any>;

/** 轮询查某对象的事件（NORMAL 级 afterCommit 异步入库，最多等 15 秒） */
async function eventsOf(page: Page, objId: string, minCount = 1): Promise<EventRow[]> {
  const deadline = Date.now() + 15000;
  let rows: EventRow[] = [];
  for (;;) {
    const r = await apiFetch<{ data: EventRow[] }>(page, 'POST', '/wevent/query', {
      page: 1, pageSize: 50, rules: [{ key: 'OBJID', value: objId, compara: '=' }],
    });
    rows = r.data ?? [];
    if (rows.length >= minCount || Date.now() > deadline) return rows;
    await page.waitForTimeout(700);
  }
}

const findAction = (rows: EventRow[], action: string): EventRow => {
  const row = rows.find((x) => x.ACTIONTYPE === action);
  expect(row, `事件 PERF_APPEAL.${action} 应存在（实际：${rows.map((r) => r.ACTIONTYPE).join(',')}）`).toBeTruthy();
  return row!;
};

test.describe.serial('P8-5 申诉事件名单化 E2E', () => {
  let page: Page;
  let bed: ConfirmCycleBed;
  let sheetId = '';
  let firstAppealId = '';
  let secondAppealId = '';

  test.beforeAll(async ({ browser }) => {
    page = await browser.newPage({ viewport: { width: 1560, height: 920 } });
    await uiLogin(page);
  });

  test.afterAll(async () => {
    if (bed) {
      await apiFetch(page, 'POST', '/perfcycle/stop', { cycleid: bed.cycleId, reason: 'spec40 自清' }).catch(() => undefined);
      await apiFetch(page, 'DELETE', '/perfcycle/' + bed.cycleId).catch(() => undefined);
      await apiFetch(page, 'DELETE', '/perfproject/' + bed.projectId).catch(() => undefined);
      await apiFetch(page, 'DELETE', '/perfindicator/' + bed.indicatorId).catch(() => undefined);
    }
    await page.close().catch(() => undefined);
  });

  test('0. 备床：纯记录项目启动开窗后，SQL 置公示态与可申诉考核表', async () => {
    const tag = uniqueProkey('p8ap');
    const project = await createConfirmProject(page, {
      prokey: tag, name: 'P8申诉' + tag, needMgrConfirm: '0', needConfirm: '0',
      windjson: '{"start":"D-20","end":"D+20"}',
    });
    bed = await startConfirmCycle(page, project, 'P8申诉周期' + Date.now());
    await apiFetch(page, 'POST', '/perfcycle/advance', { cycleid: bed.cycleId, unitid: bed.unitId });

    //SQL 备容器：周期公示态（申诉期未截止）+ 考核表可申诉（非纯记录、有总分）
    const resultJson = JSON.stringify({
      expectedResult: true, expectedReason: 'NORMAL_REQUIRED', pureRecordProject: false,
      gradeRequired: false, output: { totalScore: 85 },
    });
    sql(`UPDATE PERF_CYCLE SET CSTATE='6', PUBLISHBEGIN='20260701000000', PUBLISHEND='20991231235959', APPEALEND='20991231235959' WHERE ID='${bed.cycleId}'`);
    sql(`UPDATE PERF_SHEET SET SSTATE='7', RESULTJSON='${resultJson}' WHERE CYCLEID='${bed.cycleId}'`);

    //定位 user001 的考核表（建申诉须考核表本人身份）
    const r = await apiFetch<{ data: EventRow[] }>(page, 'POST', '/perfsheet/query', {
      cycleid: bed.cycleId, keyword: 'user001', page: 1, pagesize: 5,
    });
    const sheet = (r.data ?? [])[0];
    expect(sheet, 'user001 考核表应存在').toBeTruthy();
    sheetId = sheet.ID;
  });

  test('1. 本人提单：SUBMIT 事件 receiverKeys=[被考核人]，无 obj_name 人名参数', async () => {
    await uiLogin(page, { loginname: 'user001', password: '111111' });
    const created = await apiFetch<{ id: string }>(page, 'POST', '/perfappeal', {
      sheetId, reason: 'P8-5 浏览器验收：对结果有异议', contactWay: '系统内消息',
    });
    firstAppealId = (created as any).id ?? (created as unknown as string);
    expect(firstAppealId).toBeTruthy();

    //事件日志查询需 eventLog.query 权限，员工无此点码，切回管理员查事件
    await uiLogin(page);
    const rows = await eventsOf(page, firstAppealId);
    const submit = findAction(rows, 'SUBMIT');
    expect(submit.RECEIVERCOUNT, 'SUBMIT 名单人数=1（被考核人）').toBe(1);
    //P8-5：不再使用 objectOwner 路由
    expect(submit.OUSERKEY ?? null, 'SUBMIT 不应再回填对象作者').toBeNull();

    const detail = await apiFetch<{ params?: string | { name: string }[] }>(page, 'GET', '/eventlog/' + submit.ID);
    const params = typeof detail.params === 'string' ? JSON.parse(detail.params) : (detail.params ?? []);
    const names = params.map((p) => p.name);
    expect(names).not.toContain('obj_name');
    expect(names).toContain('cycle_name');
    expect(names).toContain('appeal_id');
  });

  test('2. 本人撤回：TERMINATE 事件同样走名单路由且去人名', async () => {
    //撤回须本人身份
    await uiLogin(page, { loginname: 'user001', password: '111111' });
    await apiFetch(page, 'POST', `/perfappeal/${firstAppealId}/withdraw`);
    await uiLogin(page);
    const rows = await eventsOf(page, firstAppealId, 2);
    const terminate = findAction(rows, 'TERMINATE');
    expect(terminate.RECEIVERCOUNT).toBe(1);
    expect(terminate.OUSERKEY ?? null).toBeNull();
  });

  test('3. 再提单→管理员分派：ASSIGN 事件 receiverKeys=[处理人]，无 resolver_name', async () => {
    //再提一单（撤回后可重新提），须本人身份
    await uiLogin(page, { loginname: 'user001', password: '111111' });
    await apiFetch(page, 'POST', '/perfappeal', {
      sheetId, reason: 'P8-5 浏览器验收：再次申诉', contactWay: '系统内消息',
    });
    const mine = await apiFetch<{ appealId: string; astate: string }[]>(
      page, 'GET', `/perfappeal/mine?cycleId=${bed.cycleId}`);
    const active = (mine ?? []).find((a) => ['1', '2', '3'].includes(a.astate));
    expect(active, '应存在活跃申诉单').toBeTruthy();
    secondAppealId = active!.appealId;

    //管理员分派给 sysadmin（持 perfAppeal.handle）并查事件
    await uiLogin(page); //切回 sysadmin
    await apiFetch(page, 'POST', `/perfappeal/${secondAppealId}/assign`, {
      resolverKey: 'sysadmin', note: 'P8-5 分派',
    });

    const rows = await eventsOf(page, secondAppealId, 2);
    const assign = findAction(rows, 'ASSIGN');
    expect(assign.RECEIVERCOUNT, 'ASSIGN 名单人数=1（处理人）').toBe(1);
    expect(assign.OUSERKEY ?? null).toBeNull();
    const detail = await apiFetch<{ params?: string | { name: string }[] }>(page, 'GET', '/eventlog/' + assign.ID);
    const params = typeof detail.params === 'string' ? JSON.parse(detail.params) : (detail.params ?? []);
    expect(params.map((p) => p.name)).not.toContain('resolver_name');
    expect(params.map((p) => p.name)).not.toContain('obj_name');
  });
});
