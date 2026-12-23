import { test, expect, type Page, type APIResponse } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { uiLogin } from '../helpers/auth';
import { apiFetch, seedIndicator } from '../helpers/api';
import { API_BASE, ACCOUNT } from '../helpers/env';
import {
  clearUserMenuCache, createTestUser, deleteTestUser, expectApiError, type TestAccount,
} from '../helpers/etask';

/**
 * F6-6 开放接口与治理面真机冒烟。
 * 默认验证关闭态放行；设置 E2E_RATE_LIMIT=1 时执行 RATE_LIMITED 超限断言，
 * 该专项需运维临时打开总开关并重启，验后恢复 false 再重启。
 * SQL 仅 SELECT/EXPLAIN；业务写全部走真实 API/UI，注册行物理删会级联清池行。
 * 批次与事件日志是只追加对接台账，本用例不物理擦除审计证据。
 */

const MYSQL = 'D:\\database\\mysql57\\bin\\mysql.exe';
const SHARED_API_USER = 'apiUser';
const API_PWD = '111111';

interface Row { [key: string]: any }
interface OpenBody { code?: number; msg?: string; data?: any }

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

async function apiId(page: Page, method: string, path: string, body?: unknown): Promise<string> {
  const result = await page.evaluate(async ({ base, method, path, body }) => {
    const token = sessionStorage.getItem('jwt') || '';
    const resp = await fetch(base + path, {
      method,
      headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    return resp.json().catch(() => ({}));
  }, { base: API_BASE, method, path, body });
  const wrapped = result as { code: number; msg?: string; data: unknown };
  if (wrapped.code !== 1) throw new Error(`API ${method} ${path} 失败: ${wrapped.msg ?? ''}`);
  if (typeof wrapped.data === 'string' && wrapped.data) return wrapped.data;
  const id = (wrapped.data as { id?: string } | null)?.id ?? wrapped.msg;
  if (!id) throw new Error(`API ${method} ${path} 未返回新建 ID`);
  return id;
}

async function fetchSecret(page: Page): Promise<string> {
  return page.evaluate(async (base) => {
    const token = sessionStorage.getItem('jwt') || '';
    const resp = await fetch(base + '/parameter/query', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
      body: JSON.stringify({
        page: 1, pageSize: 10,
        rules: [{ key: 'PKEY', value: 'farm2.config.safe.restful.api.secret', compara: '=' }],
      }),
    });
    const json = await resp.json();
    return json?.data?.data?.[0]?.PVALUE ?? '';
  }, API_BASE);
}

async function openApiToken(page: Page, user: string): Promise<string> {
  const secret = await fetchSecret(page);
  const body = await page.evaluate(async ({ base, secret, user, pwd }) => {
    const resp = await fetch(`${base}/v1/auth/token`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ apiUserKey: user, apiUserPwd: pwd, secret }),
    });
    return resp.json();
  }, { base: API_BASE, secret, user, pwd: API_PWD });
  expect(body?.data?.accessToken, `接口账号 ${user} 应可取令牌：${JSON.stringify(body)}`).toBeTruthy();
  return body.data.accessToken as string;
}

async function pushRaw(page: Page, token: string, batchId: string,
                       items: Row[], forwardedFor?: string): Promise<{ response: APIResponse; body: OpenBody; text: string }> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json', Authorization: `Bearer ${token}`,
  };
  if (forwardedFor) headers['X-Forwarded-For'] = forwardedFor;
  const response = await page.request.post(API_BASE + '/v1/perf/values/push', {
    headers, data: { batchId, items },
  });
  const text = await response.text();
  return { response, body: JSON.parse(text) as OpenBody, text };
}

async function waitUntil(check: () => Promise<void>, label: string, timeout = 15000) {
  const deadline = Date.now() + timeout;
  let last: unknown;
  while (Date.now() < deadline) {
    try {
      await check();
      return;
    } catch (e) {
      last = e;
      await new Promise((resolve) => setTimeout(resolve, 500));
    }
  }
  throw new Error(`等待超时：${label}；最后错误=${String(last)}`);
}

test('F6-6 真机冒烟：14 码+幂等+泄密+横向越权+半权限+索引+事件+自清', async ({ page }) => {
  test.setTimeout(300000);
  const ts = Date.now();
  const apiLogin = `e2e_f66_api_${ts}`;
  const limitedLogin = `e2e_f66_ro_${ts}`;
  const limitedAccount: TestAccount = { loginname: limitedLogin, name: 'F66半权', password: API_PWD };
  const registerIds: string[] = [];
  const indicatorIds: string[] = [];
  const responseTexts: string[] = [];
  const forbiddenToken = `f66-invalid-${ts}-DO-NOT-LEAK`;
  const forbiddenIp = '10.66.77.88';
  let limitedRoleId = '';
  let sharedToken = '';
  let apiToken = '';

  const cleanup = async () => {
    await uiLogin(page, ACCOUNT).catch(() => undefined);
    if (registerIds.length) {
      await apiFetch(page, 'DELETE', '/perfdataregister/batch', registerIds).catch(() => undefined);
      await apiFetch(page, 'POST', '/perfdataregister/purge', registerIds).catch(() => undefined);
    }
    for (const id of indicatorIds) {
      await apiFetch(page, 'DELETE', `/perfindicator/${id}`).catch(() => undefined);
    }
    for (const login of [apiLogin, limitedLogin]) {
      await apiFetch(page, 'POST', '/hremplifecycle/purge', { id: login }).catch(() => undefined);
      await deleteTestUser(page, login).catch(() => undefined);
    }
    if (limitedRoleId) await apiFetch(page, 'DELETE', `/role/${limitedRoleId}`).catch(() => undefined);
    await clearUserMenuCache(page).catch(() => undefined);
  };

  try {
    await uiLogin(page);
    //专用接口账号：只许开发机回环/局域网 IP；冒烟时通过受信任的转发头模拟外部拒绝 IP。
    await createTestUser(page, { loginname: apiLogin, name: 'F66接口', password: API_PWD });
    const apiUserRow = await apiFetch<{ data: Row[] }>(page, 'POST', '/localuser/query', {
      page: 1, pageSize: 5, rules: [{ key: 'LOGINNAME', value: apiLogin, compara: '=' }],
    });
    const apiUserId = apiUserRow.data[0]?.ID;
    expect(apiUserId).toBeTruthy();
    await apiFetch(page, 'PUT', `/localuser/${apiUserId}`, {
      loginname: apiLogin, name: 'F66接口', state: '1', type: '9', ips: '127.0.0.1,192.168.31.43', role: [],
    });
    await createTestUser(page, limitedAccount);
    limitedRoleId = await apiId(page, 'POST', '/role', {
      name: 'F66半权', keyid: `ROLE-F66-${ts}`, state: '1', note: 'F6-6 冒烟临时角色',
    });
    await apiFetch(page, 'POST', '/role/setactions', {
      id: limitedRoleId, ids: ['pf000000000000000000000000000110'],
    });
    await apiFetch(page, 'POST', '/userrole', { id: limitedRoleId, ids: [limitedLogin] });
    await clearUserMenuCache(page);

    const addIndicator = async (suffix: string, option = false) => {
      const id = await seedIndicator(page, {
        indkey: `f66_smoke_${suffix}_${ts}`, name: `F66冒烟${suffix}_${ts}`,
        values: [{
          valuekey: 'score', name: '评分', valuetype: option ? '11' : '3', scale: 2,
          minval: option ? null : 0, maxval: option ? null : 100,
          ...(option ? {
            options: [
              { label: '是', value: 'opt_aaaaaaaa', score: 100 },
              { label: '否', value: 'opt_bbbbbbbb', score: 0 },
            ],
          } : {}),
        }],
      });
      indicatorIds.push(id);
      return id;
    };
    const addRegister = async (label: string, indid: string, state = '1') => {
      const created = await apiFetch<{ id: string }>(page, 'POST', '/perfdataregister', {
        regname: `F66冒烟${label}_${ts}`, indid, valuekey: 'score', subjecttype: '1',
        retaindays: 365, pushwindowdays: 1, allowedusers: JSON.stringify([apiLogin]), state,
      });
      registerIds.push(created.id);
      const detail = await apiFetch<{ regkey: string }>(page, 'GET', `/perfdataregister/${created.id}`);
      return { id: created.id, regkey: detail.regkey, regname: `F66冒烟${label}_${ts}` };
    };
    const numInd = await addIndicator('num');
    const disabledInd = await addIndicator('off');
    const optionInd = await addIndicator('opt', true);
    const numReg = await addRegister('数字', numInd);
    const disabledReg = await addRegister('停用', disabledInd, '0');
    const optionReg = await addRegister('选项', optionInd);

    sharedToken = await openApiToken(page, SHARED_API_USER);
    apiToken = await openApiToken(page, apiLogin);
    const item = (regKey: string, value = '10', extra: Row = {}) => ({
      regKey, subjectKey: 'f66_subject', occurDate: d8(), value, ...extra,
    });
    const call = async (token: string, tag: string, items: Row[], ip?: string) => {
      const result = await pushRaw(page, token, `f66s-${tag}-${ts}`, items, ip);
      responseTexts.push(result.text);
      return result;
    };
    const requestCode = async (expected: string, result: { body: OpenBody }) => {
      expect(result.body.code, JSON.stringify(result.body)).toBe(0);
      expect(result.body.data?.errorCode).toBe(expected);
      expect(result.body.data?.errors).toBeUndefined();
    };
    const lineCode = async (expected: string, result: { body: OpenBody }) => {
      expect(result.body.code, JSON.stringify(result.body)).toBe(2);
      expect(result.body.data?.errors?.some((e: Row) => e.errorCode === expected),
        `${expected}: ${JSON.stringify(result.body)}`).toBe(true);
    };

    /*---------- 请求级 4/5：鉴权、IP、批次冲突、批次上限 ----------*/
    await requestCode('AUTH_FAILED', await call(forbiddenToken, 'auth', [item(numReg.regkey)]));
    await requestCode('IP_DENIED', await call(apiToken, 'ip', [item(numReg.regkey)], forbiddenIp));
    const idemPayload = [item(numReg.regkey, '20', { lineNo: 1 })];
    const first = await call(apiToken, 'idem', idemPayload);
    expect(first.body.code).toBe(1);
    const replay = await call(apiToken, 'idem', idemPayload);
    expect(replay.body.code).toBe(1);
    expect(replay.body.data?.replayed).toBe(true);
    await requestCode('BATCH_CONFLICT', await call(apiToken, 'idem', [item(numReg.regkey, '21', { lineNo: 1 })]));
    await requestCode('BATCH_LIMIT', await call(apiToken, 'limit',
      Array.from({ length: 501 }, (_, i) => item(numReg.regkey, '10', { lineNo: i + 1 }))));
    //新批次同坐标仍合法：数据池保存事实流水，不做坐标覆盖。
    const anotherBatch = await call(apiToken, 'another', [item(numReg.regkey, '22')]);
    expect(anotherBatch.body.code).toBe(1);

    /*---------- 行级 9/9：每码真实触发，全部只落 errors[] ----------*/
    await lineCode('REGISTER_NOT_FOUND', await call(apiToken, 'reg404', [item('P-f66-not-exist-score')]));
    await lineCode('REGISTER_DISABLED', await call(apiToken, 'regoff', [item(disabledReg.regkey)]));
    await lineCode('ACCOUNT_NOT_ALLOWED', await call(sharedToken, 'cross', [item(numReg.regkey)]));
    await lineCode('OCCURDATE_OUT_OF_WINDOW', await call(apiToken, 'date', [
      item(numReg.regkey, '10', { occurDate: d8(-10) }),
    ]));
    await lineCode('VALUE_TYPE_UNSUPPORTED', await call(apiToken, 'type', [item(numReg.regkey, 'abc')]));
    await lineCode('VALUE_OUT_OF_RANGE', await call(apiToken, 'range', [item(numReg.regkey, '999')]));
    await lineCode('VALUE_SCALE', await call(apiToken, 'scale', [item(numReg.regkey, '1.234')]));
    await lineCode('OPTION_NOT_FOUND', await call(apiToken, 'option', [item(optionReg.regkey, 'opt_zzzzzzzz')]));
    await lineCode('DUPLICATE_LINE', await call(apiToken, 'dup', [
      item(numReg.regkey, '30', { lineNo: 1, subjectKey: 'f66_dup_a' }),
      item(numReg.regkey, '31', { lineNo: 1, subjectKey: 'f66_dup_b' }),
    ]));

    /*---------- RATE_LIMITED：默认关闭只验放行；显式开关时才打超限路径 ----------*/
    if (process.env.E2E_RATE_LIMIT === '1') {
      let limited: OpenBody | undefined;
      const repeated = [item('P-f66-rate-no-write', '1')];
      for (let i = 0; i < 70; i++) {
        const result = await call(apiToken, 'rate', repeated);
        if (result.body.data?.errorCode === 'RATE_LIMITED') {
          limited = result.body;
          break;
        }
      }
      expect(limited?.data?.errorCode, '打开频控后应在 60 批/分阈值处拒绝').toBe('RATE_LIMITED');
      expect(limited?.data?.errors).toBeUndefined();
    } else {
      const open = await call(apiToken, 'rateoff', [item('P-f66-rate-no-write', '1')]);
      expect(open.body.data?.errorCode, '总开关关闭时不应误报频控').not.toBe('RATE_LIMITED');
      console.log('RATE_LIMITED：总开关 false，关闭态放行已验；E2E_RATE_LIMIT=1 可执行开启态专项');
    }

    /*---------- 所有外部响应统一泄密断言 ----------*/
    for (const text of responseTexts) {
      expect(text).not.toContain(forbiddenToken);
      expect(text).not.toContain(sharedToken);
      expect(text).not.toContain(apiToken);
      expect(text).not.toContain(forbiddenIp);
      expect(text).not.toContain('Authorization');
      expect(text).not.toContain('Bearer ');
      expect(text).not.toMatch(/at org\.farm2\.|Exception|stackTrace/i);
    }

    /*---------- 事件身份真实落日志 + 两条关键索引执行计划 ----------*/
    await waitUntil(async () => {
      const count = Number(sql("SELECT COUNT(*) FROM farm2_auth_eventlog WHERE OBJTYPE='PERF_VALUE' AND ACTIONTYPE='INJECT' AND OBJID='f66_subject'"));
      expect(count).toBeGreaterThan(0);
    }, 'PERF_VALUE.INJECT 事件日志');
    const lookupPlan = sql(`EXPLAIN SELECT * FROM PERF_DATA_VALUE WHERE REGISTERID='${numReg.id}' AND SUBJECTKEY='f66_subject' AND STATE='1' AND OCCURDATE>='20260101' AND OCCURDATE<='20261231'`);
    expect(lookupPlan).toContain('idx_perf_pdv_lookup');
    const idemPlan = sql(`EXPLAIN SELECT * FROM PERF_DATA_VALUE WHERE SOURCE='1' AND BATCHID='f66s-idem-${ts}' AND LINENO=1`);
    expect(idemPlan).toContain('uk_perf_pdv_idem');

    /*---------- 半权限：只有 110 查询，无 114 作废按钮，直调也拒绝 ----------*/
    await uiLogin(page, limitedAccount);
    await page.goto('/system/perfdataregister');
    const row = page.locator('.farm2-data-table .el-table__row', { hasText: numReg.regname }).first();
    await row.waitFor({ state: 'visible' });
    await row.getByRole('button', { name: '数据', exact: true }).click();
    const drawer = page.locator('.el-drawer.farm2-data-form:visible').last();
    await drawer.waitFor({ state: 'visible' });
    expect(await drawer.getByRole('button', { name: /作废/ }).count()).toBe(0);
    const denied = await expectApiError(page, 'POST', '/perfdataregister/values/cancel', {
      ids: ['f66_permission_denied'], reason: 'F66 越权验证',
    });
    expect(denied).toBeTruthy();
    await uiLogin(page);
    console.log('F66_SMOKE_OK request=4/5 line=9/9 security=pass indexes=pass halfPermission=pass');
  } finally {
    await cleanup();
    for (const id of registerIds) {
      expect(Number(sql(`SELECT COUNT(*) FROM perf_data_register WHERE ID='${id}'`))).toBe(0);
      expect(Number(sql(`SELECT COUNT(*) FROM perf_data_value WHERE REGISTERID='${id}'`))).toBe(0);
    }
    expect(Number(sql(`SELECT COUNT(*) FROM farm2_local_user WHERE LOGINNAME IN ('${apiLogin}','${limitedLogin}') AND STATE='1'`))).toBe(0);
    if (limitedRoleId) expect(Number(sql(`SELECT COUNT(*) FROM farm2_auth_role WHERE ID='${limitedRoleId}'`))).toBe(0);
  }
});
