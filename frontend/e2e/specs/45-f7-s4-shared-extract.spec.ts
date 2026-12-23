import { test, expect, type Page, type APIResponse } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { uiLogin } from '../helpers/auth';
import { apiFetch } from '../helpers/api';
import { API_BASE, ACCOUNT } from '../helpers/env';
import {
  createConfirmProject, startConfirmCycle, createBedAccount, uniqueProkey,
  type ConfirmCycleBed,
} from '../helpers/confirmbed';
import { sheetsOf, detailOf, type Row } from '../helpers/perfcycle';
import { deleteTestUser, type TestAccount } from '../helpers/etask';

/**
 * F7-S4 共评组 7 型数据提取全链路真机验收。
 *
 * 与 spec35（环评组 perf_score 系统票）对应，本 spec 验证共评组落点 perf_shared_score：
 * 推池行→开窗取数→共评行系统槽（SRCTYPE=2、MODJSON source=system）→看板四态/人工覆盖计数→
 * 手动重采→试算模拟取数端点。业务写全部走真实 API，SQL 仅 SELECT 交叉核对。
 */

const API_USER = 'apiUser';
const API_PWD = '111111';
const MYSQL = 'D:\\database\\mysql57\\bin\\mysql.exe';

function d8(offsetDays = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
}

function sql(query: string): string {
  return execFileSync(MYSQL, [
    '-h127.0.0.1', '-P3306', '-uroot', '-proot', 'spl_trunk',
    '--batch', '--raw', '--skip-column-names', '-e', query,
  ], { encoding: 'utf8' }).trim();
}

/** 建表 POST 的 ID 三级回退（与 spec35/confirmbed 同口径）。 */
async function apiId(page: Page, method: string, path: string, body?: unknown): Promise<string> {
  const result = await page.evaluate(async ({ base, method, path, body }) => {
    const token = sessionStorage.getItem('jwt') || '';
    const resp = await fetch(base + path, {
      method,
      headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
      body: body ? JSON.stringify(body) : undefined,
    });
    return resp.json().catch(() => ({}));
  }, { base: API_BASE, method, path, body });
  const wrapped = result as { code: number; msg?: string; data: unknown };
  if (wrapped.code !== 1) {
    throw new Error(`API ${method} ${path} 失败: ${wrapped.msg ?? ''}`);
  }
  if (typeof wrapped.data === 'string' && wrapped.data) {
    return wrapped.data;
  }
  const id = (wrapped.data as { id?: string } | null)?.id ?? wrapped.msg;
  if (!id) {
    throw new Error(`API ${method} ${path} 未返回新建 ID`);
  }
  return id;
}

async function openApiToken(page: Page): Promise<string> {
  const secret = await page.evaluate(async (base) => {
    const token = sessionStorage.getItem('jwt') || '';
    const resp = await fetch(base + '/parameter/query', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
      body: JSON.stringify({ page: 1, pageSize: 10,
        rules: [{ key: 'PKEY', value: 'farm2.config.safe.restful.api.secret', compara: '=' }] }),
    });
    const json = await resp.json();
    return json?.data?.data?.[0]?.PVALUE ?? '';
  }, API_BASE);
  const resp = await page.request.fetch(`${API_BASE}/v1/auth/token`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    data: { apiUserKey: API_USER, apiUserPwd: API_PWD, secret },
  });
  const body = await resp.json();
  expect(body?.data?.accessToken, '开放接口认证失败').toBeTruthy();
  return body.data.accessToken as string;
}

async function pushOne(page: Page, token: string, regKey: string, subjectKey: string,
                        value: string, tag: string): Promise<void> {
  const resp: APIResponse = await page.request.fetch(`${API_BASE}/v1/perf/values/push`, {
    method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    data: { batchId: `f7s4-${tag}-${Date.now()}`, items: [{ regKey, subjectKey, occurDate: d8(), value }] },
  });
  const body = await resp.json();
  expect(body.code, JSON.stringify(body)).toBe(1);
  expect(body.data.success).toBe(1);
}

test.describe('F7-S4 共评组数据提取', () => {
  let page: Page;
  let account: TestAccount;
  let cycleBed: ConfirmCycleBed;
  let regId = '';
  let extractUnitId = '';
  let sheetId = '';
  const prokey = uniqueProkey('f7s4');

  test.beforeEach(async ({ browser }) => {
    page = await browser.newPage();
    await uiLogin(page, ACCOUNT.admin);
  });

  test.afterEach(async () => {
    //业务自清：停周期→删周期（级联清共评行/考核表），注册行/账号尽力清理
    if (cycleBed?.cycleId) {
      await apiFetch(page, 'POST', '/perfcycle/stop', { cycleid: cycleBed.cycleId, reason: 'F7S4 自清' }).catch(() => undefined);
      await apiFetch(page, 'DELETE', `/perfcycle/${cycleBed.cycleId}`).catch(() => undefined);
    }
    if (regId) {
      await apiFetch(page, 'DELETE', '/perfdataregister/batch', [regId]).catch(() => undefined);
      await apiFetch(page, 'POST', '/perfdataregister/purge', [regId]).catch(() => undefined);
    }
    if (account) {
      await deleteTestUser(page, account.loginname);
    }
    await page.close();
  });

  test('推数→开窗→共评行系统槽→看板→重采→试算取数', async () => {
    /*---------- 定义层：共评组 + 个人主体注册行 + 7 型提取单元 ----------*/
    const bed = await createConfirmProject(page, {
      prokey, name: `F7S4验收_${prokey}`, needMgrConfirm: '0', needConfirm: '0', groupType: '4',
    });
    const design = await apiFetch<{ gitems: Row[] }>(page, 'GET', `/perfproject/${bed.projectId}/design`);
    const gitem = design.gitems.find((g) => g.groupid === bed.groupId);
    expect(gitem).toBeTruthy();

    const created = await apiFetch<{ id: string }>(page, 'POST', '/perfdataregister', {
      regname: `F7S4注册_${prokey}`, indid: bed.indicatorId, valuekey: 'score',
      subjecttype: '1', retaindays: 365, state: '1',
    });
    regId = created.id;
    const regDetail = await apiFetch<{ regkey: string }>(page, 'GET', `/perfdataregister/${regId}`);

    const evalref = JSON.stringify({
      name: '数据提取',
      items: { [gitem!.id]: { values: { score: { aggr: 'sum', missing: 'block', defval: null } } } },
    });
    extractUnitId = await apiId(page, 'POST', '/perfeunit', {
      groupid: bed.groupId, name: '系统取数', unitkey: `${prokey}_ext`,
      evaltype: '7', evalref, failsafe: '1', unitaggr: 'avg', itemagg: 'weighted_sum',
      anonymous: '0', weight: 50, sortcode: 1,
    });

    /*---------- 发布 + 启动免确认周期 + 建考核表 ----------*/
    cycleBed = await startConfirmCycle(page, bed, `F7S4周期_${prokey}`, d8(-30), d8(30));
    account = await createBedAccount(page, `e2e_${prokey}`, `F7S4员工_${prokey}`);
    await apiFetch(page, 'POST', '/perfsheet/create', {
      cycleid: cycleBed.cycleId, logins: [account.loginname], exempttype: '0',
    });
    const sheets = await sheetsOf(page, cycleBed.cycleId);
    expect(sheets).toHaveLength(1);
    sheetId = sheets[0].ID;

    /*---------- 推两条池行（sum 应折叠为 30） ----------*/
    const token = await openApiToken(page);
    await pushOne(page, token, regDetail.regkey, account.loginname, '10', 'a');
    await pushOne(page, token, regDetail.regkey, account.loginname, '20', 'b');

    /*---------- 开窗触发共评取数（无 etask，走 EXTRACT 共评分支） ----------*/
    await apiFetch(page, 'POST', '/perfcycle/window', {
      cycleid: cycleBed.cycleId, unitid: extractUnitId, winbegin: d8(-1), winend: d8(5),
    });
    await apiFetch(page, 'POST', '/perfcycle/advance', { cycleid: cycleBed.cycleId, unitid: extractUnitId });

    /*---------- SQL 断言：共评行系统槽落库 ----------*/
    const rowCount = Number(sql(
      `SELECT COUNT(*) FROM perf_shared_score WHERE SHEETID='${sheetId}' AND GROUPID='${bed.groupId}'
       AND DYNID='NONE' AND STATE='1' AND SRCTYPE='2'`));
    expect(rowCount, '共评系统行应落库且 SRCTYPE=2').toBe(1);
    const valuesJson = sql(
      `SELECT VALUESJSON FROM perf_shared_score WHERE SHEETID='${sheetId}' AND GROUPID='${bed.groupId}' AND DYNID='NONE'`);
    expect(JSON.parse(valuesJson).score).toBe(30);
    const modJson = sql(
      `SELECT MODJSON FROM perf_shared_score WHERE SHEETID='${sheetId}' AND GROUPID='${bed.groupId}' AND DYNID='NONE'`);
    const mod = JSON.parse(modJson);
    expect(mod.score.source).toBe('system');
    expect(mod.score.srcIds.length).toBe(2);
    console.log('A 共评行系统槽（SRCTYPE=2/source=system/sum=30）通过');

    /*---------- 看板四态：已采 1、人工覆盖 0、最近取数时间非空 ----------*/
    const detail = await detailOf(page, cycleBed.cycleId);
    const progressRow = (detail.progress ?? []).find((r: Row) => r.unitId === extractUnitId);
    expect(progressRow, '看板应含共评 7 型行').toBeTruthy();
    expect(progressRow.extractedTickets).toBe(1);
    expect(progressRow.manualOverrideTickets).toBe(0);
    expect(progressRow.lastExtractTime).toBeTruthy();
    console.log('B 看板共评四态通过');

    /*---------- 手动重采（系统反向覆盖通道，共评分支不报错且幂等） ----------*/
    const refetch = await apiFetch<{ unitsProcessed: number }>(page, 'POST', '/perfsheet/refetch',
      { sheetId, groupId: bed.groupId, unitId: extractUnitId });
    expect(refetch.unitsProcessed).toBe(1);
    expect(JSON.parse(sql(
      `SELECT VALUESJSON FROM perf_shared_score WHERE SHEETID='${sheetId}' AND GROUPID='${bed.groupId}' AND DYNID='NONE'`)).score)
      .toBe(30);
    console.log('C 共评手动重采通过');

    /*---------- 试算模拟取数端点（不落库，实时折叠） ----------*/
    const trial = await apiFetch<{
      unitId: string; items: Array<{ gitemId: string; state: string; slots: Record<string, { value: number; srcCount: number }> }>;
    }>(page, 'POST', '/perftdata/extract', {
      unitId: extractUnitId, objkey: account.loginname, beginDate: d8(-30), endDate: d8(30),
    });
    expect(trial.unitId).toBe(extractUnitId);
    expect(trial.items[0].state).toBe('collected');
    expect(trial.items[0].slots.score.value).toBe(30);
    expect(trial.items[0].slots.score.srcCount).toBe(2);
    //试算不落库：共评行仍只有开窗那一条
    expect(Number(sql(
      `SELECT COUNT(*) FROM perf_shared_score WHERE SHEETID='${sheetId}' AND GROUPID='${bed.groupId}' AND STATE='1'`))).toBe(1);
    console.log('D 试算模拟取数（不落库）通过');
  });
});
