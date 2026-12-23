import { test, expect, type Page, type Locator, type APIResponse } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { uiLogin } from '../helpers/auth';
import { apiFetch, seedIndicator } from '../helpers/api';
import { API_BASE, PREFIX, ACCOUNT } from '../helpers/env';
import {
  createConfirmProject, startConfirmCycle, createBedAccount, uniqueProkey,
  type ConfirmProjectBed, type ConfirmCycleBed,
} from '../helpers/confirmbed';
import { detailOf, sheetsOf, type Row } from '../helpers/perfcycle';
import { myMine, expectApiError, clearUserMenuCache, deleteTestUser, type TestAccount } from '../helpers/etask';
import { scoreDialog, submitWithFallback } from '../helpers/scoreDialog';

/**
 * F6-5 A~H 真机验收专用床（2026-11-18 用户明确授权浏览器真机验收）。
 * 四组独立指标：成功/缺采阻断/默认值/跳过；首组另有两个人工单元验证 D-12 共评与回显徽章。
 * 周期只保留一个补建考核对象，避免其他员工干扰四态计数。
 * SQL 仅 SELECT，交叉核对系统票/FROZEN/FAILTYPE=7/SCORE_REFETCH；业务写全部走真实 API/UI。
 * I 保留期清理为可选项，默认 1h 扫描，本 spec 不等待。
 */

const API_USER = 'apiUser';
const API_PWD = '111111';
const MYSQL = 'D:\\database\\mysql57\\bin\\mysql.exe';

function d8(offsetDays = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
}

/** 建表 POST 的 ID 三级回退（与 confirmbed 同口径）。 */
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
  if (wrapped.code !== 1) { throw new Error(`API ${method} ${path} 失败: ${wrapped.msg ?? ''}`); }
  if (typeof wrapped.data === 'string' && wrapped.data) { return wrapped.data; }
  const id = (wrapped.data as { id?: string } | null)?.id ?? wrapped.msg;
  if (!id) { throw new Error(`API ${method} ${path} 未返回新建 ID`); }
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

async function openApiToken(page: Page): Promise<string> {
  const secret = await fetchSecret(page);
  const resp = await page.evaluate(async ({ base, secret, user, pwd }) => {
    const r = await fetch(`${base}/v1/auth/token`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ apiUserKey: user, apiUserPwd: pwd, secret }),
    });
    return { status: r.status, body: await r.json() };
  }, { base: API_BASE, secret, user: API_USER, pwd: API_PWD });
  expect(resp.body?.data?.accessToken, `开放接口认证失败 ${resp.status}`).toBeTruthy();
  return resp.body.data.accessToken as string;
}

async function openApi(page: Page, token: string, path: string, body: unknown): Promise<APIResponse> {
  return page.request.fetch(API_BASE + path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    data: body as Record<string, unknown>,
  });
}

async function pushOne(page: Page, token: string, regKey: string, subjectKey: string, value: string, tag: string) {
  const resp = await openApi(page, token, '/v1/perf/values/push', {
    batchId: `f65-${tag}-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
    items: [{ regKey, subjectKey, occurDate: d8(), value }],
  });
  const body = await resp.json();
  expect(body.code, JSON.stringify(body)).toBe(1);
  expect(body.data.success).toBe(1);
}

/** 只读 SQL；ID 均为服务端新生成，无外部拼接输入。 */
function sql(query: string): string {
  return execFileSync(MYSQL, [
    '-h127.0.0.1', '-P3306', '-uroot', '-proot', 'spl_trunk',
    '--batch', '--raw', '--skip-column-names', '-e', query,
  ], { encoding: 'utf8' }).trim();
}

async function waitUntil(check: () => Promise<void>, label: string, timeout = 30000) {
  const deadline = Date.now() + timeout;
  let last: unknown;
  while (Date.now() < deadline) {
    try {
      await check();
      return;
    } catch (e) {
      last = e;
      await new Promise((r) => setTimeout(r, 1000));
    }
  }
  throw new Error(`等待超时：${label}；最后错误=${String(last)}`);
}

function systemTicketCount(sheetId: string, unitId: string): number {
  return Number(sql(`SELECT COUNT(*) FROM perf_score WHERE SHEETID='${sheetId}' AND UNITID='${unitId}' AND RATERKEY='NONE' AND DYNID='NONE' AND STATE='1'`));
}

function systemTicketValues(sheetId: string, unitId: string): string {
  return sql(`SELECT VALUESJSON FROM perf_score WHERE SHEETID='${sheetId}' AND UNITID='${unitId}' AND RATERKEY='NONE' AND DYNID='NONE' AND STATE='1'`);
}

function progressRow(detail: Row, unitId: string): Row {
  const row = (detail.progress ?? []).find((r: Row) => r.unitId === unitId);
  expect(row, `看板缺单元 ${unitId}`).toBeTruthy();
  return row;
}

async function openCycleDetail(page: Page, cycleName: string) {
  await page.goto('/system/perfcycle');
  const row = page.locator('.el-table__row', { hasText: cycleName }).first();
  await row.getByRole('button', { name: '详情' }).click();
  const dlg = page.locator('.el-dialog:visible', { hasText: '周期详情' }).first();
  await expect(dlg).toBeVisible();
  await dlg.getByRole('tab', { name: '评价进度' }).click();
  await dlg.locator('.el-tab-pane:visible .pd-table .el-table__row:visible').first().waitFor({ state: 'visible' });
  return dlg;
}

async function openRefetch(page: Page, dlg: Locator, unitName: string) {
  const row = dlg.locator('.el-tab-pane:visible .pd-table .el-table__row:visible', { hasText: unitName }).first();
  await row.getByRole('button', { name: '重新采集' }).click();
  const rf = page.locator('.el-dialog:visible', { hasText: '重新采集 · 选择考核对象' }).last();
  await rf.locator('.rf-table .el-table__row').first().waitFor({ state: 'visible' });
  return rf;
}

async function chooseIndicator(page: Page, indName: string) {
  const form = page.locator('.el-dialog:visible').last();
  const item = form.locator('.el-form-item').filter({ hasText: '指标' }).first();
  await item.getByRole('button', { name: '选择' }).click();
  const drawer = page.locator('.el-drawer:visible', { hasText: '选择指标' }).last();
  const search = drawer.locator('input[placeholder="名称|标识"]');
  await search.fill(indName);
  await search.press('Enter');
  const row = drawer.locator('.el-table__row', { hasText: indName }).first();
  await row.getByRole('button', { name: '选择' }).click();
  await drawer.waitFor({ state: 'hidden' });
}

test('F6-5 A~H 真机全链验收', async ({ page }) => {
  test.setTimeout(600000);
  const ts = Date.now();
  const prokey = uniqueProkey('f65');
  const cycleName = `F65验收周期_${ts}`;
  const account: TestAccount = { loginname: `e2e_f65_${ts}`, name: 'F65员工', password: '111111' };
  const limitedAdmin: TestAccount = { loginname: `e2e_f65_ro_${ts}`, name: 'F65半权', password: '111111' };
  let limitedRoleId = '';
  const regs: string[] = [];
  const extraIndicators: string[] = [];
  let projectBed: ConfirmProjectBed | undefined;
  let cycleBed: ConfirmCycleBed | undefined;
  let successUnitId = '';
  let blockUnitId = '';
  let defvalUnitId = '';
  let skipUnitId = '';
  let skipFallbackUnitId = '';
  let prevManualUnitId = '';
  let successGroupId = '';
  let sheetId = '';

  const cleanup = async () => {
    await uiLogin(page, ACCOUNT).catch(() => undefined);
    if (cycleBed) {
      await apiFetch(page, 'POST', '/perfcycle/stop', { cycleid: cycleBed.cycleId, reason: 'F65验收自清' }).catch(() => undefined);
      await apiFetch(page, 'DELETE', `/perfcycle/${cycleBed.cycleId}`).catch(() => undefined);
    }
    if (projectBed) {
      await apiFetch(page, 'DELETE', `/perfproject/${projectBed.projectId}`).catch(() => undefined);
    }
    if (regs.length) {
      await apiFetch(page, 'DELETE', '/perfdataregister/batch', regs).catch(() => undefined);
      await apiFetch(page, 'POST', '/perfdataregister/purge', regs).catch(() => undefined);
    }
    const indicatorIds = [...extraIndicators, projectBed?.indicatorId].filter(Boolean) as string[];
    for (const id of indicatorIds) {
      await apiFetch(page, 'DELETE', `/perfindicator/${id}`).catch(() => undefined);
    }
    await apiFetch(page, 'POST', '/hremplifecycle/purge', { id: account.loginname }).catch(() => undefined);
    await apiFetch(page, 'POST', '/hremplifecycle/purge', { id: limitedAdmin.loginname }).catch(() => undefined);
    await deleteTestUser(page, account.loginname).catch(() => undefined);
    await deleteTestUser(page, limitedAdmin.loginname).catch(() => undefined);
    if (limitedRoleId) {
      await apiFetch(page, 'DELETE', `/role/${limitedRoleId}`).catch(() => undefined);
    }
    await clearUserMenuCache(page).catch(() => undefined);
  };

  try {
    await uiLogin(page);
    await createBedAccount(page, account.loginname, account.name);
    await createBedAccount(page, limitedAdmin.loginname, limitedAdmin.name);
    //F① 半权限管理员：只给周期查询/考核表查询，不给 028 通配菜单和 116。
    limitedRoleId = await apiId(page, 'POST', '/role', {
      name: 'F65半权', keyid: `ROLE-F65-${ts}`, state: '1', note: 'F6-5验收临时角色',
    });
    await apiFetch(page, 'POST', '/role/setactions', {
      id: limitedRoleId,
      ids: ['pf000000000000000000000000000078', 'pf000000000000000000000000000081'],
    });
    await apiFetch(page, 'POST', '/userrole', { id: limitedRoleId, ids: [limitedAdmin.loginname] });
    await clearUserMenuCache(page);

    /*---------- 定义层：首组人工+提取共评，另外三组各一种空值策略 ----------*/
    projectBed = await createConfirmProject(page, {
      prokey, name: `F65验收_${ts}`, needMgrConfirm: '0', needConfirm: '0',
    });
    successGroupId = projectBed.groupId;
    const design = await apiFetch<{ groups: Row[]; gitems: Row[]; units: Row[] }>(page, 'GET', `/perfproject/${projectBed.projectId}/design`);
    const root = design.groups.find((g) => g.parentid === 'NONE');
    const firstGitem = design.gitems.find((g) => g.groupid === projectBed!.groupId);
    const currentManual = design.units.find((u) => u.id === projectBed!.unitId);
    expect(root && firstGitem && currentManual).toBeTruthy();

    const addRegister = async (indid: string, subjecttype = '1') => {
      const created = await apiFetch<{ id: string }>(page, 'POST', '/perfdataregister', {
        regname: `F65注册_${regs.length}_${ts}`, indid, valuekey: 'score', subjecttype, retaindays: 365, state: '1',
      });
      regs.push(created.id);
      const detail = await apiFetch<{ regkey: string }>(page, 'GET', `/perfdataregister/${created.id}`);
      return { id: created.id, regkey: detail.regkey };
    };
    const successReg = await addRegister(projectBed.indicatorId);

    const successKey = `${prokey}_a`;
    const prevKey = `${prokey}_p`;
    const showForCurrent = JSON.stringify({ [firstGitem!.id]: { values: ['score'] } });
    const extractRef = (gid: string, missing: string, defval: unknown = null, aggr = 'sum') => JSON.stringify({
      name: '数据提取', items: { [gid]: { values: { score: { aggr, missing, defval } } } },
    });
    //回显引用只能指向已存在且位次在前的单元：先建提取，再建前排人工，最后改当前人工。
    successUnitId = await apiId(page, 'POST', '/perfeunit', {
      groupid: projectBed.groupId, name: '采集成功', unitkey: successKey,
      evaltype: '7', evalref: extractRef(firstGitem!.id, 'block', null, 'last'), failsafe: '1',
      unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0', weight: 34,
    });
    //新建单元忽略 sortcode、固定落末位；位次必须通过 PUT 调整。
    await apiFetch(page, 'PUT', `/perfeunit/${successUnitId}`, {
      name: '采集成功', weight: 34, unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0',
      evaltype: '7', evalref: extractRef(firstGitem!.id, 'block', null, 'last'), failsafe: '1', sortcode: 1,
    });
    prevManualUnitId = await apiId(page, 'POST', '/perfeunit', {
      groupid: projectBed.groupId, name: '前排人工', unitkey: prevKey,
      evaltype: '1', evalref: 'NONE', failsafe: '1', unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0',
      weight: 33, showunits: JSON.stringify([successKey]), showvaluejson: showForCurrent, showrowlock: '0',
    });
    await apiFetch(page, 'PUT', `/perfeunit/${prevManualUnitId}`, {
      name: '前排人工', weight: 33, unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0',
      evaltype: '1', evalref: 'NONE', failsafe: '1', sortcode: 2,
      showunits: JSON.stringify([successKey]), showvaluejson: showForCurrent, showrowlock: '0',
    });
    await apiFetch(page, 'PUT', `/perfeunit/${projectBed.unitId}`, {
      name: '当前人工', weight: 33, unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0',
      evaltype: '1', evalref: 'NONE', failsafe: '1', sortcode: 3,
      showunits: JSON.stringify([successKey, prevKey]), showvaluejson: showForCurrent, showrowlock: '0',
    });
    await apiFetch(page, 'PUT', `/perfgroup/${projectBed.groupId}`, {
      name: '共评成功组', weight: 25, childaggr: 'weighted_sum',
    });

    const makePolicyGroup = async (label: string, suffix: string, missing: string, defval: unknown = null) => {
      const indicatorId = await seedIndicator(page, {
        indkey: `f65_${suffix}_${ts}`, name: `F65${label}_${ts}`,
        values: [{ valuekey: 'score', name: '评分', valuetype: '3', scale: 0, minval: 0, maxval: 100 }],
      });
      extraIndicators.push(indicatorId);
      const reg = await addRegister(indicatorId);
      const groupId = await apiId(page, 'POST', '/perfgroup', {
        projectid: projectBed!.projectId, parentid: root!.id, name: `${label}组`,
        grpkey: `${prokey}_g${suffix}`, grouptype: '2',
      });
      await apiFetch(page, 'PUT', `/perfgroup/${groupId}`, {
        name: `${label}组`, weight: 25, childaggr: 'weighted_sum',
      });
      const gitemId = await apiId(page, 'POST', '/perfgitem', {
        groupid: groupId, indid: indicatorId, dynamicadd: '0', weight: 100,
      });
      const unitId = await apiId(page, 'POST', '/perfeunit', {
        groupid: groupId, name: label, unitkey: `${prokey}_u${suffix}`,
        evaltype: '7', evalref: extractRef(gitemId, missing, defval), failsafe: '1',
        unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0', weight: 100, sortcode: 1,
      });
      return { groupId, unitId, reg, indicatorId, gitemId };
    };
    const block = await makePolicyGroup('缺采阻断', 'b', 'block');
    blockUnitId = block.unitId;
    const defval = await makePolicyGroup('默认值', 'd', 'defval', 60);
    defvalUnitId = defval.unitId;
    const skip = await makePolicyGroup('跳过策略', 's', 'skip');
    skipUnitId = skip.unitId;
    //跳过组补一个默认值单元：跳过单元退出权重分摊后，同组仍可出分，避免纯跳过组合理 pending。
    await apiFetch(page, 'PUT', `/perfeunit/${skipUnitId}`, {
      name: '跳过策略', weight: 50, unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0',
      evaltype: '7', evalref: extractRef(skip.gitemId, 'skip'), failsafe: '1', sortcode: 1,
    });
    skipFallbackUnitId = await apiId(page, 'POST', '/perfeunit', {
      groupid: skip.groupId, name: '跳过兜底', unitkey: `${prokey}_f`,
      evaltype: '7', evalref: extractRef(skip.gitemId, 'defval', 60), failsafe: '1',
      unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0', weight: 50,
    });

    /*---------- A 配置面：提取卡五列/状态 hover/无规则名/共评可保存 ----------*/
    await page.goto('/system/perfproject');
    await page.locator('.el-table__row', { hasText: `F65验收_${ts}` }).first().getByRole('button', { name: '设计' }).click();
    await page.locator('.perf-design-drawer').waitFor({ state: 'visible' });
    await page.locator('.group-tree .group-node-card', { hasText: '共评成功组' }).first().click();
    await page.locator('.unit-card', { hasText: '采集成功' }).first().locator('.unit-card__main').click();
    const unitDlg = page.locator('.el-dialog:visible').last();
    await unitDlg.locator('.etx-matrix__row--head').waitFor({ state: 'visible' });
    const head = await unitDlg.locator('.etx-matrix__row--head').innerText();
    for (const text of ['计分值', '状态', '聚合方式', '空值处理', '默认值']) { expect(head).toContain(text); }
    await expect(unitDlg.locator('.etx-status-tag')).toContainText('已接入 1');
    await unitDlg.locator('.etx-status-tag').hover();
    await expect(page.locator('.etx-source-tip:visible').last()).toContainText(`F65注册_0_${ts}`);
    expect(await unitDlg.locator('.el-form-item', { hasText: '规则名称' }).count()).toBe(0);
    await unitDlg.getByRole('button', { name: '保存' }).click();
    await unitDlg.waitFor({ state: 'hidden' });
    console.log('A 配置面通过');

    /*---------- B 数据面：单值自动选中，多值不自动选；推送后日志可查 ----------*/
    const multiInd = await seedIndicator(page, {
      indkey: `f65_multi_${ts}`, name: `F65多值_${ts}`,
      values: [
        { valuekey: 'score', name: '评分', valuetype: '3', scale: 0 },
        { valuekey: 'other', name: '佐证数', valuetype: '3', scale: 0 },
      ],
      scoreformula: `{grp.unit.item.${PREFIX}f65_multi_${ts}.score}`,
    });
    extraIndicators.push(multiInd);
    await page.goto('/system/perfdataregister');
    await page.getByRole('button', { name: '新增注册' }).click();
    let regDlg = page.locator('.el-dialog:visible').last();
    await chooseIndicator(page, `F65多值_${ts}`);
    const valueItem = regDlg.locator('.el-form-item').filter({ hasText: '指标值' }).first();
    expect(await valueItem.locator('.el-radio.is-checked').count()).toBe(0);
    await regDlg.getByRole('button', { name: '取消' }).click();
    await regDlg.waitFor({ state: 'hidden' });

    await page.getByRole('button', { name: '新增注册' }).click();
    regDlg = page.locator('.el-dialog:visible').last();
    await chooseIndicator(page, `F65缺采阻断_${ts}`);
    const singleValueItem = regDlg.locator('.el-form-item').filter({ hasText: '指标值' }).first();
    await expect(singleValueItem.locator('.el-radio.is-checked')).toContainText('评分');
    await regDlg.locator('.el-radio').filter({ hasText: '公司' }).click();
    await regDlg.getByRole('button', { name: '保存' }).click();
    await regDlg.waitFor({ state: 'hidden' });
    const tempReg = await apiFetch<{ data: Row[] }>(page, 'POST', '/perfdataregister/query', {
      page: 1, pageSize: 10,
      rules: [
        { key: 'INDID', value: block.indicatorId, compara: '=' },
        { key: 'SUBJECTTYPE', value: '3', compara: '=' },
      ],
    });
    expect(tempReg.data).toHaveLength(1);
    regs.push(tempReg.data[0].ID);
    console.log('B 单值/多值选择行为通过');

    /*---------- 启动周期，只留专用对象；先推成功值 ----------*/
    const validation = await apiFetch<Row>(page, 'POST', `/perfproject/${projectBed.projectId}/validate`, {});
    console.log('启动前校验=', JSON.stringify(validation));
    cycleBed = await startConfirmCycle(page, projectBed, cycleName, d8(-1), d8(10));
    const originalSheets = await sheetsOf(page, cycleBed.cycleId);
    if (originalSheets.length) {
      await apiFetch(page, 'POST', '/perfsheet/remove', {
        cycleid: cycleBed.cycleId, sheetids: originalSheets.map((s) => s.ID),
      });
    }
    await apiFetch(page, 'POST', '/perfsheet/create', {
      cycleid: cycleBed.cycleId, logins: [account.loginname], exempttype: '0',
    });
    const sheets = await sheetsOf(page, cycleBed.cycleId);
    expect(sheets).toHaveLength(1);
    sheetId = sheets[0].ID;
    expect(sheets[0].OBJKEY).toBe(account.loginname);

    const token = await openApiToken(page);
    await pushOne(page, token, successReg.regkey, account.loginname, '80', 'initial');
    await page.goto('/system/perfdataregister');
    await page.getByRole('button', { name: '批次日志' }).click();
    const logDrawer = page.locator('.el-drawer:visible', { hasText: '推送批次日志' }).last();
    await expect(logDrawer).toContainText('f65-initial');
    await logDrawer.locator('.blw-close').click();
    console.log('B 推送与批次日志通过');

    /*---------- F③/H 前置：未开窗重采成功+skip；随后开窗幂等 ----------*/
    await apiFetch(page, 'POST', '/perfsheet/refetch', { sheetId, groupId: successGroupId });
    await apiFetch(page, 'POST', '/perfsheet/refetch', { sheetId, groupId: skip.groupId });
    expect(systemTicketCount(sheetId, successUnitId)).toBe(1);
    expect(Number(sql(`SELECT COUNT(*) FROM perf_resolve_fail WHERE SHEETID='${sheetId}' AND UNITID='${skipUnitId}' AND FAILTYPE='7' AND FSTATE='3'`))).toBe(1);

    //F② 未开窗人也允许在弹窗勾选（此时唯一考核表仍为 SSTATE=2）。
    const preOpenBoard = await openCycleDetail(page, cycleName);
    const preOpenRf = await openRefetch(page, preOpenBoard, '采集成功');
    const preOpenRow = preOpenRf.locator('.rf-table .el-table__row', { hasText: account.loginname }).first();
    await expect(preOpenRow.locator('.el-checkbox')).toBeEnabled();
    await preOpenRf.getByRole('button', { name: '关闭', exact: true }).click();
    await page.keyboard.press('Escape');

    const allUnits = [projectBed.unitId, prevManualUnitId, successUnitId, blockUnitId, defvalUnitId, skipUnitId, skipFallbackUnitId];
    for (const unitId of allUnits) {
      await apiFetch(page, 'POST', '/perfcycle/window', {
        cycleid: cycleBed.cycleId, unitid: unitId, winbegin: d8(-1), winend: d8(5),
      });
      await apiFetch(page, 'POST', '/perfcycle/advance', { cycleid: cycleBed.cycleId, unitid: unitId });
    }
    expect(systemTicketCount(sheetId, successUnitId)).toBe(1);
    expect(Number(sql(`SELECT COUNT(*) FROM perf_resolve_fail WHERE SHEETID='${sheetId}' AND UNITID='${skipUnitId}' AND FAILTYPE='7' AND FSTATE='3'`))).toBe(1);
    console.log('F③ 未开窗重采幂等、H 跳过台账防重通过');

    /*---------- C 四态看板与界面 ----------*/
    const cDetail = await detailOf(page, cycleBed.cycleId);
    expect(progressRow(cDetail, successUnitId).extractedTickets).toBe(1);
    expect(progressRow(cDetail, blockUnitId).blockedTickets).toBe(1);
    expect(progressRow(cDetail, blockUnitId).blockedDetails[0].sheetId).toBe(sheetId);
    expect(progressRow(cDetail, defvalUnitId).defvalTickets).toBe(1);
    expect(progressRow(cDetail, skipUnitId).skippedLedgers).toBe(1);
    const board = await openCycleDetail(page, cycleName);
    await expect(board.locator('.el-tab-pane:visible .pd-table .el-table__row:visible', { hasText: '采集成功' })).toContainText('已采 1');
    await expect(board.locator('.el-tab-pane:visible .pd-table .el-table__row:visible', { hasText: '缺采阻断' })).toContainText('缺采 1');
    await expect(board.locator('.el-tab-pane:visible .pd-table .el-table__row:visible', { hasText: '默认值组' })).toContainText('默认值 1');
    await expect(board.locator('.el-tab-pane:visible .pd-table .el-table__row:visible', { hasText: '跳过策略', hasNotText: '跳过兜底' })).toContainText('跳过 1');
    //F② 缺采行打开后，默认勾选集=blockedDetails 涉及的唯一考核对象。
    const missingRf = await openRefetch(page, board, '缺采阻断');
    const missingRow = missingRf.locator('.rf-table .el-table__row', { hasText: account.loginname }).first();
    await expect(missingRow.locator('.el-checkbox')).toHaveClass(/is-checked/);
    await expect(missingRf.locator('.rf-sel-tip')).toContainText('已选 1 人');
    await missingRf.getByRole('button', { name: '关闭', exact: true }).click();
    await page.keyboard.press('Escape');
    console.log('C 四态看板通过');

    /*---------- G 评分窗：真人+系统两个回显源，仅系统带徽章；两个人工票提交 ----------*/
    await uiLogin(page, account);
    await page.goto('/system/perfetask');
    const mine = await myMine(page, 'todo');
    expect(mine).toHaveLength(2);
    const openTask = async (unitId: string) => {
      const row = page.locator('.farm2-data-table .el-table__row').filter({ hasText: unitId === prevManualUnitId ? '前排人工' : '当前人工' }).first();
      await row.getByRole('button', { name: '评分' }).click();
      const dlg = scoreDialog(page);
      await dlg.locator('.gp-card').first().waitFor({ state: 'visible' });
      return dlg;
    };
    const prevDlg = await openTask(prevManualUnitId);
    await submitWithFallback(page, prevDlg);
    const currentDlg = await openTask(projectBed.unitId);
    const sysEcho = currentDlg.locator('.gp-card__echo', { hasText: '采集成功' }).first();
    const humanEcho = currentDlg.locator('.gp-card__echo', { hasText: '前排人工' }).first();
    await expect(sysEcho.locator('.gp-card__sys-badge')).toHaveText('系统采集');
    await expect(humanEcho.locator('.gp-card__sys-badge')).toHaveCount(0);
    await submitWithFallback(page, currentDlg);
    //ROLE-EMP 无 116：不仅按钮入口不开放，直接调接口也必须拒绝。
    const denied = await expectApiError(page, 'POST', '/perfsheet/refetch', { sheetId, groupId: successGroupId });
    expect(denied).toBeTruthy();
    await uiLogin(page);
    console.log('G 系统/真人回显徽章与 116 越权拒绝通过');

    /*---------- D 补推刷新、缺采补齐、未定格作废撤票 ----------*/
    await pushOne(page, token, block.reg.regkey, account.loginname, '80', 'block80');
    await waitUntil(async () => {
      expect(systemTicketCount(sheetId, blockUnitId)).toBe(1);
      expect(systemTicketValues(sheetId, blockUnitId)).toContain('80');
    }, 'block 补推生成系统票');
    expect(progressRow(await detailOf(page, cycleBed.cycleId), blockUnitId).blockedTickets).toBe(0);

    await pushOne(page, token, successReg.regkey, account.loginname, '90', 'success90');
    await waitUntil(async () => expect(systemTicketValues(sheetId, successUnitId)).toContain('90'), 'success 异步刷新 90');

    const blockValues = await apiFetch<{ data: Row[] }>(page, 'POST', '/perfdataregister/values/query', {
      page: 1, pageSize: 20, rules: [{ key: 'REGISTERID', value: block.reg.id, compara: '=' }],
    });
    expect(blockValues.data).toHaveLength(1);
    await apiFetch(page, 'POST', '/perfdataregister/values/cancel', { ids: [blockValues.data[0].ID], reason: 'F65未定格撤票验收' });
    await waitUntil(async () => expect(systemTicketCount(sheetId, blockUnitId)).toBe(0), '未定格作废撤票');
    expect(progressRow(await detailOf(page, cycleBed.cycleId), blockUnitId).blockedTickets).toBe(1);

    await pushOne(page, token, block.reg.regkey, account.loginname, '90', 'block90');
    await waitUntil(async () => {
      expect(systemTicketCount(sheetId, blockUnitId)).toBe(1);
      expect(systemTicketValues(sheetId, blockUnitId)).toContain('90');
    }, 'block 再次补齐');
    console.log('D 异步刷新/缺采补齐/未定格撤票通过');

    /*---------- E 全部关窗定格；补推与作废不改分，来源失效橙警 ----------*/
    for (const unitId of allUnits) {
      await apiFetch(page, 'POST', '/perfcycle/window/close', { cycleid: cycleBed.cycleId, unitid: unitId });
    }
    const frozenRows = sql(`SELECT GROUP_CONCAT(CONCAT(UNITID,':',FROZEN) SEPARATOR ',') FROM perf_score WHERE SHEETID='${sheetId}' AND RATERKEY='NONE' AND STATE='1' GROUP BY SHEETID`);
    expect(frozenRows).not.toContain(':0');
    await apiFetch(page, 'POST', `/perfsheet/${sheetId}/recalc`, {});
    await waitUntil(async () => {
      expect(String((await sheetsOf(page, cycleBed!.cycleId))[0].TOTALSCORE ?? '')).not.toBe('');
    }, '关窗后重算总分');
    const frozenSheet = (await sheetsOf(page, cycleBed.cycleId))[0];
    const frozenScore = String(frozenSheet.TOTALSCORE ?? '');
    expect(frozenScore).not.toBe('');

    await pushOne(page, token, successReg.regkey, account.loginname, '100', 'frozen100');
    const activeBlock = await apiFetch<{ data: Row[] }>(page, 'POST', '/perfdataregister/values/query', {
      page: 1, pageSize: 20, rules: [{ key: 'REGISTERID', value: block.reg.id, compara: '=' }],
    });
    expect(activeBlock.data).toHaveLength(1);
    await apiFetch(page, 'POST', '/perfdataregister/values/cancel', { ids: [activeBlock.data[0].ID], reason: 'F65定格隔离验收' });
    await page.waitForTimeout(5000);
    expect(systemTicketValues(sheetId, successUnitId)).toContain('90');
    expect(String((await sheetsOf(page, cycleBed.cycleId))[0].TOTALSCORE ?? '')).toBe(frozenScore);
    expect(progressRow(await detailOf(page, cycleBed.cycleId), blockUnitId).staleFrozenTickets).toBe(1);
    const frozenBoard = await openCycleDetail(page, cycleName);
    const staleIcon = frozenBoard.locator('.el-tab-pane:visible .pd-table .el-table__row:visible', { hasText: '缺采阻断' }).locator('.pd-stale-icon');
    await expect(staleIcon).toBeVisible();
    await staleIcon.hover();
    await expect(page.locator('.el-popper:visible').last()).toContainText('分数未动');
    console.log('E 定格隔离与来源失效警示通过');

    //F① 有 078/081 查询权、无 116 的半权限管理员：能进周期看板，但重新采集按钮整条不渲染。
    await page.keyboard.press('Escape');
    await uiLogin(page, limitedAdmin);
    const limitedBoard = await openCycleDetail(page, cycleName);
    expect(await limitedBoard.getByRole('button', { name: '重新采集' }).count()).toBe(0);
    const limitedDenied = await expectApiError(page, 'POST', '/perfsheet/refetch', { sheetId, groupId: successGroupId });
    expect(limitedDenied).toBeTruthy();
    await page.keyboard.press('Escape');
    await uiLogin(page);
    await openCycleDetail(page, cycleName);

    /*---------- F② 弹窗默认缺采勾选/全员可选；④ 定格重采更新并留审计 ----------*/
    //当前 block 为定格来源失效，成功组用于实际重采；弹窗仍应允许唯一对象选择且无“可选性”列。
    const rf = await openRefetch(page, frozenBoard, '采集成功');
    await expect(rf.locator('.rf-table')).not.toContainText('可选性');
    await expect(rf.locator('.rf-alert')).toContainText('SCORE_REFETCH');
    const onlyRow = rf.locator('.rf-table .el-table__row', { hasText: account.loginname }).first();
    await onlyRow.locator('.el-checkbox').click();
    await expect(rf.locator('.rf-sel-tip')).toContainText('已选 1 人');
    await rf.getByRole('button', { name: /开始重采/ }).click();
    await page.getByRole('button', { name: '确认重采' }).click();
    await expect(rf.locator('.el-alert--success')).toContainText('重采完成：成功 1 人');
    await waitUntil(async () => expect(systemTicketValues(sheetId, successUnitId)).toContain('100'), '定格重采更新 100');
    expect(Number(sql(`SELECT COUNT(*) FROM perf_audit WHERE OBJTYPE='SCORE' AND OBJID='${sheetId}' AND ACTION='SCORE_REFETCH'`))).toBeGreaterThan(0);
    expect(String((await sheetsOf(page, cycleBed.cycleId))[0].TOTALSCORE ?? '')).not.toBe(frozenScore);
    await rf.getByRole('button', { name: '关闭', exact: true }).click();
    await page.keyboard.press('Escape');
    console.log('F 重新采集弹窗/破定格/审计通过');

    console.log(`F65_ACCEPTANCE_OK cycle=${cycleBed.cycleId} sheet=${sheetId}`);
  } catch (e) {
    if (sheetId) {
      console.log('F65_DEBUG_SHEET=', sql(`SELECT SSTATE,TOTALSCORE,REVISION FROM perf_sheet WHERE ID='${sheetId}'`));
      console.log('F65_DEBUG_SCORES=', sql(`SELECT UNITID,RATERKEY,SUBMITTED,FROZEN,VALUESJSON FROM perf_score WHERE SHEETID='${sheetId}' ORDER BY UNITID,RATERKEY`));
      console.log('F65_DEBUG_RETRY=', sql(`SELECT * FROM perf_recalc_retry WHERE SHEETID='${sheetId}'`));
      console.log('F65_DEBUG_AUDIT=', sql(`SELECT ACTION,BEFOREVAL,AFTERVAL FROM perf_audit WHERE OBJID='${sheetId}' ORDER BY CTIME DESC LIMIT 5`));
    }
    throw e;
  } finally {
    await cleanup();
  }
});
