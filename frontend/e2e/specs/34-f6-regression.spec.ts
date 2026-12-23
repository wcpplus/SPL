import { test, expect, type Page, type APIResponse } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { apiFetch, seedIndicator } from '../helpers/api';
import { API_BASE } from '../helpers/env';

/**
 * F6 真机综合回归（F6-1~F6-3），单 test 顺序执行保证 page 会话与跨步骤状态共享：
 * - HTTP 开放接口三态/幂等/查询（接口账号 apiUser，认证失败则 HTTP 断言跳过）
 * - 内部注册行→数据窗渲染（formatter/延迟挂载修复回归）
 * - 全部测试数据带 f64 标识，结尾自清（软删+物理删+指标删除）
 * 前置：8180 已加载 F6-3 代码、5173 运行中
 */

const API_USER = 'apiUser';
const API_PWD = '111111';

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
    const rows = json?.data?.data ?? [];
    return rows[0]?.PVALUE ?? '';
  }, API_BASE);
}

async function getToken(page: Page, secret: string): Promise<string> {
  const resp = await page.evaluate(async ({ base, secret, user, pwd }) => {
    const r = await fetch(`${base}/v1/auth/token`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ apiUserKey: user, apiUserPwd: pwd, secret }),
    });
    return { status: r.status, body: await r.json() };
  }, { base: API_BASE, secret, user: API_USER, pwd: API_PWD });
  if (resp.status !== 200 || !resp.body?.data?.accessToken) {
    throw new Error(`接口账号认证未通过: ${resp.status} ${resp.body?.msg ?? ''}`);
  }
  return resp.body.data.accessToken as string;
}

async function openApi(page: Page, token: string, method: string, path: string, body?: unknown): Promise<APIResponse> {
  return page.request.fetch(API_BASE + path, {
    method,
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    data: body as Record<string, unknown>,
  });
}

test('F6 真机综合回归：注册行→HTTP 三态→幂等→数据窗→批次日志→自清', async ({ page }) => {
  await uiLogin(page);

  //预清理上次失败残留（固定 key，保证可重入）；全部容错不阻塞主流程
  const staleRegs = await apiFetch<{ data?: Array<{ ID: string }> }>(page, 'POST', '/perfdataregister/query', {
    page: 1, pageSize: 50,
    rules: [{ key: 'REGKEY', value: '%f64%', compara: 'LIKE' }],
  }).catch(() => null);
  const staleIds = (staleRegs?.data ?? []).map((r) => r.ID);
  if (staleIds.length) {
    await apiFetch(page, 'DELETE', '/perfdataregister/batch', staleIds).catch(() => undefined);
    await apiFetch(page, 'POST', '/perfdataregister/purge', staleIds).catch(() => undefined);
  }
  const staleInds = await apiFetch<{ data?: Array<{ ID: string }> }>(page, 'POST', '/perfindicator/query', {
    page: 1, pageSize: 50,
    rules: [{ key: 'INDKEY', value: 'e2e_ind_f64%', compara: 'LIKE' }],
  }).catch(() => null);
  for (const ind of staleInds?.data ?? []) {
    await apiFetch(page, 'DELETE', `/perfindicator/${ind.ID}`).catch(() => undefined);
  }

  /*---------- 1. 准备：指标 + 注册行，验证 REGKEY 自动生成 ----------*/
  const indId = await seedIndicator(page, {
    indkey: 'ind_f64',
    name: 'F64回归指标',
    values: [{ valuekey: 'vnum', name: '数值', valuetype: '3', scale: 0 }],
  });
  const created = await apiFetch<{ id: string }>(page, 'POST', '/perfdataregister', {
    regname: 'F64回归注册行',
    indid: indId,
    valuekey: 'vnum',
    subjecttype: '1',
    retaindays: 365,
    state: '1',
  });
  const regId = created.id;
  expect(regId).toHaveLength(32);
  const detail = await apiFetch<{ regkey: string }>(page, 'GET', `/perfdataregister/${regId}`);
  const regKey = detail.regkey;
  expect(regKey).toMatch(/^P-e2e_ind_f64-vnum$/);

  //开放接口凭证放在业务链路就绪后获取：认证 401 响应可能关闭 keep-alive 连接，
  //若先取凭证会导致后续同源 fetch 间歇 Failed to fetch；失败则 HTTP 场景跳过
  let token = '';
  try {
    const secret = await fetchSecret(page);
    if (secret) {
      token = await getToken(page, secret);
    }
  } catch (e) {
    console.log('开放接口凭证不可用，HTTP 场景跳过:', (e as Error).message);
  }

  /*---------- 2~4. HTTP 开放接口（凭证可用才断言） ----------*/
  if (token) {
    //2 全成 code=1 + 部分失败 code=2
    const ok = await openApi(page, token, 'POST', '/v1/perf/values/push', {
      batchId: `f64-ok-${Date.now()}`,
      items: [
        { lineNo: 1, regKey, subjectKey: 'u_f64_a', occurDate: '20261116', value: '50' },
        { lineNo: 2, regKey, subjectKey: 'u_f64_b', occurDate: '20261116', value: '60' },
      ],
    });
    const okBody = await ok.json();
    expect(okBody.code).toBe(1);
    expect(okBody.data.success).toBe(2);

    //部分失败：第二行用不存在的 regKey 触发 REGISTER_NOT_FOUND（不依赖指标区间快照）
    const partial = await openApi(page, token, 'POST', '/v1/perf/values/push', {
      batchId: `f64-partial-${Date.now()}`,
      items: [
        { regKey, subjectKey: 'u_f64_c', occurDate: '20261116', value: '70' },
        { regKey: 'P-not-exist-regkey-9999', subjectKey: 'u_f64_c', occurDate: '20261116', value: '1' },
      ],
    });
    const pBody = await partial.json();
    expect(pBody.code).toBe(2);
    expect(pBody.data.success).toBe(1);
    expect(pBody.data.fail).toBe(1);
    expect(pBody.data.errors[0].errorCode).toBe('REGISTER_NOT_FOUND');

    //3 幂等：同批次同体重放
    const batchId = `f64-idem-${Date.now()}`;
    const payload = { batchId, items: [{ regKey, subjectKey: 'u_f64_d', occurDate: '20261116', value: '40' }] };
    const r1 = await openApi(page, token, 'POST', '/v1/perf/values/push', payload);
    const r2 = await openApi(page, token, 'POST', '/v1/perf/values/push', payload);
    const b2 = await r2.json();
    expect((await r1.json()).code).toBe(1);
    expect(b2.code).toBe(1);
    expect(b2.data.replayed).toBe(true);

    const q = await openApi(page, token, 'POST', '/v1/perf/values/query', {
      regKey, subjectKey: 'u_f64_d', page: 1, pageSize: 50,
    });
    const qBody = await q.json();
    expect(qBody.code).toBe(1);
    expect(qBody.data.data.filter((r: { SUBJECTKEY: string }) => r.SUBJECTKEY === 'u_f64_d')).toHaveLength(1);

    //4 501 行超限 code=0，且不泄密
    const items = Array.from({ length: 501 }, (_, i) => ({
      lineNo: i + 1, regKey, subjectKey: `u_f64_x${i}`, occurDate: '20261116', value: '10',
    }));
    const limit = await openApi(page, token, 'POST', '/v1/perf/values/push', {
      batchId: `f64-limit-${Date.now()}`, items,
    });
    const limitBody = await limit.json();
    expect(limitBody.code).toBe(0);
    expect(limitBody.data.errorCode).toBe('BATCH_LIMIT');
    expect(limitBody.msg).not.toMatch(/token|IP|Bearer/i);
  }

  /*---------- 5. 数据窗渲染回归（formatter/延迟挂载，核心前端修复） ----------*/
  await page.goto('/system/perfdataregister');
  const targetRow = page.locator('.farm2-data-table .el-table__row', { hasText: 'F64回归注册行' }).first();
  await targetRow.waitFor({ state: 'visible' });
  await targetRow.getByRole('button', { name: '数据', exact: true }).click();
  const drawer = page.locator('.el-drawer.farm2-data-form:visible').last();
  await drawer.waitFor({ state: 'visible' });
  if (token) {
    //tableReady 经 @opened 异步挂载，必须先等数据行渲染再读文本
    const rows = drawer.locator('.el-table__body .el-table__row');
    await expect(rows.first()).toBeVisible({ timeout: 10000 });
    await expect(rows).toHaveCount(4);
    const drawerText = await drawer.innerText();
    expect(drawerText).not.toContain('[object Object]');
    expect(drawerText).toContain('2026-11-16');
    expect(drawerText).toContain('HTTP');
  } else {
    const drawerText = await drawer.innerText();
    expect(drawerText).not.toContain('[object Object]');
  }
  await drawer.locator('.vw-close').click();

  /*---------- 6. 批次日志窗（仅 HTTP 推送后有 f64 批次） ----------*/
  if (token) {
    await page.getByRole('button', { name: '批次日志' }).click();
    const logDrawer = page.locator('.el-drawer.farm2-data-form:visible').last();
    await logDrawer.waitFor({ state: 'visible' });
    await expect(logDrawer.locator('.el-table__body .el-table__row').first()).toBeVisible();
    expect(await logDrawer.innerText()).toMatch(/f64-ok|f64-idem/);
    await logDrawer.locator('.blw-close').click();
  }

  /*---------- 7. 自清 ----------*/
  await apiFetch(page, 'DELETE', '/perfdataregister/batch', [regId]).catch(() => undefined);
  await apiFetch(page, 'POST', '/perfdataregister/purge', [regId]).catch(() => undefined);
  await apiFetch(page, 'DELETE', `/perfindicator/${indId}`).catch(() => undefined);
});
