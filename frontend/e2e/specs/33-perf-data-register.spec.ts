import { test, expect, type Page } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { uiLogin } from '../helpers/auth';
import { apiFetch, seedIndicator } from '../helpers/api';
import { clearUserMenuCache, deleteTestUser, expectApiError, type TestAccount } from '../helpers/etask';
import { API_BASE, ACCOUNT } from '../helpers/env';
import {
  createBedAccount, createConfirmProject, startConfirmCycle, uniqueProkey,
  type ConfirmCycleBed, type ConfirmProjectBed,
} from '../helpers/confirmbed';
import { detailOf, sheetsOf, type Row } from '../helpers/perfcycle';

/**
 * F6-1 数据注册治理面真机端到端（spec33，菜单 027，路由 /system/perfdataregister）。
 *
 * 覆盖链路：
 *  A 造床+自愈：seed 数字/选项两值指标，清理历史失败运行的 E2E注册 残留（可重复执行）
 *  B 新建双主体注册→列表/详情回读（DATACOUNT=0、ZOMBIE=0、快照继承）+ default 关键字搜索
 *  C uk 活跃冲突友好报错 + 非法主体类型硬校
 *  D 编辑治理字段可改、坐标段（主体/指标/值）锁定
 *  E 软删→可用/回收站两档分流→幂等再删→软删行占 uk 的回收站指引（用户实踩 bug 回归）
 *  F 物理删除门槛（活跃行拒绝）+ 物理删闭环 + 已删行 PUT 拒绝
 *  G 物理删后 uk 释放可重建→自清
 *  H UI 冒烟：页面渲染/两档滑块/按钮组切换/新建抽屉/两个无头抽屉/纯文本空态
 *  I 指标清床（注册行已全物理删）
 *
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/33-perf-data-register.spec.ts
 */

const PATH = '/perfdataregister';

/** 列表行（DataResult 大写列，仅声明断言用到的字段） */
interface RegRow {
  ID: string;
  REGNAME?: string;
  STATE?: string;
  SUBJECTTYPE?: string;
  INDKEY?: string;
  VALUEKEY?: string;
  ZOMBIE?: string;
  DATACOUNT?: number;
}

/** 详情实体（小驼峰） */
interface RegDetail {
  id: string;
  regname: string;
  subjecttype: string;
  indid: string;
  valuekey: string;
  valuetype: string;
  scale?: number | null;
  retaindays: number;
  note?: string | null;
  state: string;
}

interface IndicatorRow {
  ID: string;
  INDKEY?: string;
}

async function queryRegs(page: Page, rules: unknown[] = []): Promise<RegRow[]> {
  const r = await apiFetch<{ data: RegRow[] }>(page, 'POST', `${PATH}/query`, {
    page: 1,
    pageSize: 200,
    rules,
  });
  return r.data ?? [];
}

test.describe.serial('F6-1 数据注册治理面真机链路', () => {
  const ts = Date.now();
  /** 本床标识：REGNAME 统一前缀，便于自愈与库内核查 */
  const NAME_PREFIX = 'E2E注册';
  const nameA = `${NAME_PREFIX}A_${ts}`;
  const nameB = `${NAME_PREFIX}B_${ts}`;

  let indIdNum: string;
  let indIdOpt: string;
  let regIdA: string;
  let regIdB: string;

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
  });

  test('A 造床+自愈：seed 两值指标，清理历史残留', async ({ page }) => {
    //历史失败运行自愈：活跃残留先软删，回收站残留直接物理删（按 REGNAME 前缀，仅碰 E2E 数据）
    const staleActive = await queryRegs(page, [
      { key: 'REGNAME', value: NAME_PREFIX, compara: 'LIKE' },
    ]);
    if (staleActive.length > 0) {
      await apiFetch(page, 'DELETE', `${PATH}/batch`, staleActive.map((r) => r.ID));
    }
    const staleRecycle = await queryRegs(page, [
      { key: 'STATE', value: '9', compara: '=' },
      { key: 'REGNAME', value: NAME_PREFIX, compara: 'LIKE' },
    ]);
    if (staleRecycle.length > 0) {
      await apiFetch(page, 'POST', `${PATH}/purge`, staleRecycle.map((r) => r.ID));
    }
    //历史残留指标（同命名域 f6reg）连带清理
    const oldInds = await apiFetch<{ data: IndicatorRow[] }>(page, 'POST', '/perfindicator/query', {
      page: 1,
      pageSize: 200,
      rules: [{ key: 'INDKEY', value: 'e2e_f6reg_', compara: 'LIKE' }],
    });
    for (const ind of oldInds.data ?? []) {
      await apiFetch(page, 'DELETE', `/perfindicator/${ind.ID}`).catch(() => undefined);
    }

    //拆两个单值指标：多计分值须配得分公式，与本验收无关；单值指标零公式负担
    indIdNum = await seedIndicator(page, {
      indkey: `f6reg_num_${ts}`,
      name: `F6注册验收数字_${ts}`,
      values: [{ valuekey: 'vnum', name: '数值', valuetype: '3', scale: 2 }],
    });
    indIdOpt = await seedIndicator(page, {
      indkey: `f6reg_opt_${ts}`,
      name: `F6注册验收选项_${ts}`,
      values: [{
        valuekey: 'vopt',
        name: '选项',
        valuetype: '11',
        options: [
          { label: '是', value: 'opt_aaaaaaaa', score: 1 },
          { label: '否', value: 'opt_bbbbbbbb', score: 0 },
        ],
      }],
    });
    expect(indIdNum, '数字指标造床应返回 ID').toBeTruthy();
    expect(indIdOpt, '选项指标造床应返回 ID').toBeTruthy();
  });

  test('B 新建双主体注册→列表/详情回读+default 关键字搜索', async ({ page }) => {
    const createdA = await apiFetch<{ id: string }>(page, 'POST', PATH, {
      regname: nameA,
      indid: indIdNum,
      valuekey: 'vnum',
      subjecttype: '1',
      retaindays: 180,
      state: '1',
    });
    regIdA = createdA.id;
    expect(regIdA).toHaveLength(32);

    const createdB = await apiFetch<{ id: string }>(page, 'POST', PATH, {
      regname: nameB,
      indid: indIdOpt,
      valuekey: 'vopt',
      subjecttype: '2',
      retaindays: 90,
    });
    regIdB = createdB.id;
    expect(regIdB).toHaveLength(32);

    //列表回读：可用档默认排除 9，治理面拼接列就位
    const rows = await queryRegs(page, [{ key: 'INDID', value: indIdNum, compara: '=' }]);
    const rowA = rows.find((r) => r.ID === regIdA);
    expect(rowA, '可用档应能查到新注册行').toBeTruthy();
    expect(rowA?.STATE).toBe('1');
    expect(rowA?.SUBJECTTYPE).toBe('1');
    expect(rowA?.ZOMBIE).toBe('0');
    expect(Number(rowA?.DATACOUNT)).toBe(0);

    //详情回读：实体小驼峰，快照四列从指标值继承（scale=2）
    const detail = await apiFetch<RegDetail>(page, 'GET', `${PATH}/${regIdA}`);
    expect(detail.regname).toBe(nameA);
    expect(detail.valuetype).toBe('3');
    expect(detail.scale).toBe(2);
    expect(detail.retaindays).toBe(180);

    //default 关键字搜索（页面搜索框同形态规则；控制器须 setRuleAsSql 翻译，否则 DEFAULT 保留字炸 SQL）
    const hit = await apiFetch<{ data: RegRow[] }>(page, 'POST', `${PATH}/query`, {
      page: 1,
      pageSize: 50,
      rules: [{ key: 'default', value: nameA, compara: 'like' }],
    });
    expect((hit.data ?? []).some((r) => r.ID === regIdA), '关键字应收敛到本注册行').toBe(true);
    const miss = await apiFetch<{ data: RegRow[] }>(page, 'POST', `${PATH}/query`, {
      page: 1,
      pageSize: 50,
      rules: [{ key: 'default', value: `__e2e_none_${ts}`, compara: 'like' }],
    });
    expect(miss.data ?? []).toHaveLength(0);
  });

  test('C uk 活跃冲突友好报错+非法主体类型硬校', async ({ page }) => {
    const dupMsg = await expectApiError(page, 'POST', PATH, {
      regname: '重复坐标',
      indid: indIdNum,
      valuekey: 'vnum',
      subjecttype: '1',
    });
    expect(dupMsg).toContain('已存在注册');

    const badSubject = await expectApiError(page, 'POST', PATH, {
      regname: '非法主体',
      indid: indIdNum,
      valuekey: 'vnum',
      subjecttype: '9',
    });
    expect(badSubject).toContain('主体类型非法');
  });

  test('D 编辑：治理字段可改，坐标段锁定', async ({ page }) => {
    await apiFetch(page, 'PUT', `${PATH}/${regIdA}`, {
      regname: `${nameA}_改`,
      retaindays: 60,
      note: '验收备注',
      state: '0',
      //坐标段故意带异值，验证服务端锁定不被改写
      subjecttype: '2',
      indid: indIdNum,
      valuekey: 'vopt',
    });
    const after = await apiFetch<RegDetail>(page, 'GET', `${PATH}/${regIdA}`);
    expect(after.regname).toBe(`${nameA}_改`);
    expect(after.retaindays).toBe(60);
    expect(after.note).toBe('验收备注');
    expect(after.state).toBe('0');
    expect(after.subjecttype, '主体类型坐标锁定').toBe('1');
    expect(after.valuekey, '指标值坐标锁定').toBe('vnum');
  });

  test('E 软删→两档分流→幂等再删→软删占 uk 回收站指引', async ({ page }) => {
    await apiFetch(page, 'DELETE', `${PATH}/batch`, [regIdA]);
    //幂等：对 STATE=9 行再删一次不报错（防双击/批量重复 ID）
    await apiFetch(page, 'DELETE', `${PATH}/batch`, [regIdA]);

    const active = await queryRegs(page, [{ key: 'ID', value: regIdA, compara: '=' }]);
    expect(active.some((r) => r.ID === regIdA), '可用档不应再显示软删行').toBe(false);

    const recycle = await queryRegs(page, [
      { key: 'STATE', value: '9', compara: '=' },
      { key: 'ID', value: regIdA, compara: '=' },
    ]);
    const recycled = recycle.find((r) => r.ID === regIdA);
    expect(recycled, '回收站档应显示软删行').toBeTruthy();
    expect(recycled?.STATE).toBe('9');

    //用户实踩 bug 回归：uk 不含 STATE，软删行仍占物理唯一键，须给回收站中文指引而非数据库异常
    const msg = await expectApiError(page, 'POST', PATH, {
      regname: '撞软删坐标',
      indid: indIdNum,
      valuekey: 'vnum',
      subjecttype: '1',
    });
    expect(msg).toContain('回收站物理删除');
  });

  test('F 物理删除门槛+闭环+已删行 PUT 拒绝', async ({ page }) => {
    //活跃行 purge 必须被拒（防绕过软删审计直接物理删）
    const guard = await expectApiError(page, 'POST', `${PATH}/purge`, [regIdB]);
    expect(guard).toContain('仅回收站');

    //B 软删后物理删成功，回收站不可再见
    await apiFetch(page, 'DELETE', `${PATH}/batch`, [regIdB]);
    await apiFetch(page, 'POST', `${PATH}/purge`, [regIdB]);
    const recycleB = await queryRegs(page, [
      { key: 'STATE', value: '9', compara: '=' },
      { key: 'ID', value: regIdB, compara: '=' },
    ]);
    expect(recycleB.some((r) => r.ID === regIdB)).toBe(false);

    //A 同样物理删闭环
    await apiFetch(page, 'POST', `${PATH}/purge`, [regIdA]);
    const recycleA = await queryRegs(page, [
      { key: 'STATE', value: '9', compara: '=' },
      { key: 'ID', value: regIdA, compara: '=' },
    ]);
    expect(recycleA.some((r) => r.ID === regIdA)).toBe(false);

    //已物理删行禁止编辑（用户最初实踩的“注册行不存在或已删除”报错路径）
    const editGone = await expectApiError(page, 'PUT', `${PATH}/${regIdA}`, { regname: 'x' });
    expect(editGone).toContain('不存在或已删除');
  });

  test('G 物理删后 uk 释放→重建成功→自清', async ({ page }) => {
    const reborn = await apiFetch<{ id: string }>(page, 'POST', PATH, {
      regname: `${nameA}_重建`,
      indid: indIdNum,
      valuekey: 'vnum',
      subjecttype: '1',
    });
    expect(reborn.id).toBeTruthy();
    const rows = await queryRegs(page, [{ key: 'INDID', value: indIdNum, compara: '=' }]);
    expect(rows.some((r) => r.ID === reborn.id), '物理删后原坐标应可重新注册').toBe(true);

    //自清：软删+物理删，本床注册行归零
    await apiFetch(page, 'DELETE', `${PATH}/batch`, [reborn.id]);
    await apiFetch(page, 'POST', `${PATH}/purge`, [reborn.id]);
    const left = await queryRegs(page, [{ key: 'INDID', value: indIdNum, compara: '=' }]);
    expect(left).toHaveLength(0);
  });

  test('H UI 冒烟：两档滑块/按钮组/新建抽屉/查询抽屉/纯文本空态', async ({ page }) => {
    await page.goto('/system/perfdataregister');
    await page.locator('.farm2-data-table .el-table').waitFor({ state: 'visible' });

    //可用档按钮组
    await expect(page.locator('.state-switch')).toContainText('可用');
    await expect(page.getByRole('button', { name: '新增注册' })).toBeVisible();
    await expect(page.getByRole('button', { name: '批次日志' })).toBeVisible();
    //F6-2 Excel 入口：未勾选注册行时禁用（模板下载在导入弹窗内，无独立顶部按钮）
    const excelBtn = page.getByRole('button', { name: 'Excel 导入' });
    await expect(excelBtn).toBeDisabled();

    //新建抽屉：大弹窗规范件+坐标段表单项渲染
    await page.getByRole('button', { name: '新增注册' }).click();
    const dlg = page.locator('.el-dialog.farm-section-dialog:visible').last();
    await dlg.waitFor({ state: 'visible' });
    await expect(dlg).toContainText('主体类型');
    await expect(dlg).toContainText('注册名称');
    await dlg.getByRole('button', { name: '取消' }).click();
    await dlg.waitFor({ state: 'hidden' });

    //回收站档：操作按钮组切换为物理删除
    await page.locator('.state-switch .el-switch').click();
    await expect(page.getByRole('button', { name: /物理删除（\d+）/ })).toBeVisible();
    await expect(page.getByRole('button', { name: '新增注册' })).toHaveCount(0);
    await page.locator('.state-switch .el-switch').click();
    await expect(page.getByRole('button', { name: '新增注册' })).toBeVisible();

    //行内「数据」入口：自建专用指标+人型注册行（本段自包含，不依赖 A 段变量）
    const uiIndId = await seedIndicator(page, {
      indkey: `f6reg_ui_${ts}`,
      name: `F6注册UI_${ts}`,
      values: [{ valuekey: 'vnum', name: '数值', valuetype: '3', scale: 2 }],
    });
    const uiRegName = `E2E注册UI_${ts}`;
    const tmpReg = await apiFetch<{ id: string }>(page, 'POST', PATH, {
      regname: uiRegName, indid: uiIndId, valuekey: 'vnum', subjecttype: '1',
    });
    await page.reload();
    //库内可能有他人建的注册行，按注册名精确定位本行，不能假设首行
    const targetRow = page.locator('.farm2-data-table .el-table__row', { hasText: uiRegName }).first();
    await targetRow.waitFor({ state: 'visible' });
    await targetRow.getByRole('button', { name: '数据', exact: true }).click();
    const vwRow = page.locator('.el-drawer.farm2-data-form:visible').last();
    await vwRow.waitFor({ state: 'visible' });
    //带行开窗：主体键直接进「选人」形态，注册行下拉预选本行
    await expect(vwRow.getByRole('button', { name: '选人' })).toBeVisible();
    await expect(vwRow.getByRole('button', { name: '先选注册行' })).toHaveCount(0);
    //98baaf32 起筛选区注册行下拉撤除：行内「数据」入口开窗即锁定来源行，注册名改在标题区展示
    await expect(vwRow.locator('.vw-title-reg')).toContainText(uiRegName);
    await vwRow.locator('.vw-close').click();
    await vwRow.waitFor({ state: 'hidden' });

    //F6-2 Excel 入口：勾选后按钮启用，开窗含模板下载/上传区，关窗
    await targetRow.locator('.el-checkbox').click();
    await expect(excelBtn).toBeEnabled();
    await excelBtn.click();
    const excelDlg = page.locator('.el-dialog:visible', { hasText: 'Excel 批量导入数据' }).last();
    await excelDlg.waitFor({ state: 'visible' });
    await expect(excelDlg).toContainText('下载导入模板');
    await expect(excelDlg.locator('.el-upload')).toBeVisible();
    await excelDlg.getByRole('button', { name: '关闭', exact: true }).click();
    await excelDlg.waitFor({ state: 'hidden' });
    //本段自清：注册行软删+物理删、专用指标删除
    await apiFetch(page, 'DELETE', `${PATH}/batch`, [tmpReg.id]);
    await apiFetch(page, 'POST', `${PATH}/purge`, [tmpReg.id]);
    await apiFetch(page, 'DELETE', `/perfindicator/${uiIndId}`);
    await page.reload();

    await page.getByRole('button', { name: '批次日志' }).click();
    const blw = page.locator('.el-drawer.farm2-data-form:visible').last();
    await blw.waitFor({ state: 'visible' });
    await expect(blw).toContainText('推送批次日志');
    await blw.locator('.blw-close').click();
    await blw.waitFor({ state: 'hidden' });

    //空态：搜不存在的关键字→纯文本（无 el-empty 插画）。
    //注意抽屉关闭不销毁 DOM，页内有 3 个 el-table（主表+两抽屉）各带空态节点，必须 :visible 锁定主表
    const search = page.locator('input[placeholder="注册名称"]');
    await search.fill(`__e2e_none_${ts}`);
    await search.press('Enter');
    const emptyText = page.locator('.farm2-data-table .el-table__empty-text:visible');
    await expect(emptyText).toBeVisible();
    await expect(emptyText).toContainText('暂无数据');
    expect(await page.locator('.farm2-data-table .el-empty').count()).toBe(0);

    //F6-2 接口说明页：绩效分组两个文档可渲染，含 14 错误码内容
    await page.goto('/system/apihelp');
    //el-tree 折叠态不渲染子节点，先展开「8 绩效数据」父分组
    const perfGroup = page.locator('.el-tree-node', { hasText: '绩效数据' }).first();
    await perfGroup.waitFor({ state: 'visible' });
    await perfGroup.locator('.el-tree-node__content').first().click();
    const pushNode = page.locator('.el-tree-node', { hasText: '绩效数据推送' }).last();
    await pushNode.waitFor({ state: 'visible' });
    await pushNode.click();
    await expect(page.locator('.api-md-page h1').first()).toContainText('绩效数据推送');
    await expect(page.getByText('BATCH_CONFLICT').first()).toBeVisible();
    await expect(page.locator('.api-md-page')).toContainText('行级错误码（9 个');
    await expect(page.locator('.api-md-page')).not.toContainText('INDICATOR_NOT_FOUND');
    const queryNode = page.locator('.el-tree-node', { hasText: '绩效数据查询' }).last();
    await queryNode.click();
    await expect(page.locator('.api-md-page h1').first()).toContainText('绩效数据查询');
  });

  test('I 清床：删除两个 seed 指标，本床 API 视角零残留', async ({ page }) => {
    const leftNum = await queryRegs(page, [{ key: 'INDID', value: indIdNum, compara: '=' }]);
    const leftOpt = await queryRegs(page, [{ key: 'INDID', value: indIdOpt, compara: '=' }]);
    expect(leftNum, '数字指标注册行应已全部物理删除').toHaveLength(0);
    expect(leftOpt, '选项指标注册行应已全部物理删除').toHaveLength(0);
    await apiFetch(page, 'DELETE', `/perfindicator/${indIdNum}`);
    await apiFetch(page, 'DELETE', `/perfindicator/${indIdOpt}`);
    const inds = await apiFetch<{ data: IndicatorRow[] }>(page, 'POST', '/perfindicator/query', {
      page: 1,
      pageSize: 10,
      rules: [{ key: 'INDKEY', value: 'e2e_f6reg_', compara: 'LIKE' }],
    });
    expect(inds.data ?? []).toHaveLength(0);
  });
});

/*--------------------------------- F6-6 E：纯提取组状态推进 ---------------------------------*/

const F66_API_USER = 'apiUser';
const F66_API_PWD = '111111';
const F66_MYSQL = 'D:\\database\\mysql57\\bin\\mysql.exe';

function f66Date(offsetDays = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
}

/** 只读 SQL：本场景所有 ID 均由服务端生成，无外部输入拼接。 */
function f66Sql(query: string): string {
  return execFileSync(F66_MYSQL, [
    '-h127.0.0.1', '-P3306', '-uroot', '-proot', 'spl_trunk',
    '--batch', '--raw', '--skip-column-names', '-e', query,
  ], { encoding: 'utf8' }).trim();
}

async function f66OpenApiToken(page: Page): Promise<string> {
  const secret = await page.evaluate(async (base) => {
    const jwt = sessionStorage.getItem('jwt') || '';
    const resp = await fetch(base + '/parameter/query', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json;charset=UTF-8', token: jwt },
      body: JSON.stringify({
        page: 1, pageSize: 10,
        rules: [{ key: 'PKEY', value: 'farm2.config.safe.restful.api.secret', compara: '=' }],
      }),
    });
    const json = await resp.json();
    return json?.data?.data?.[0]?.PVALUE ?? '';
  }, API_BASE);
  const body = await page.evaluate(async ({ base, secret, user, pwd }) => {
    const resp = await fetch(`${base}/v1/auth/token`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ apiUserKey: user, apiUserPwd: pwd, secret }),
    });
    return resp.json();
  }, { base: API_BASE, secret, user: F66_API_USER, pwd: F66_API_PWD });
  expect(body?.data?.accessToken, '开放接口账号应可取令牌').toBeTruthy();
  return body.data.accessToken as string;
}

async function f66Push(page: Page, token: string, batchId: string, regKey: string,
                       subjectKey: string, occurDate: string, value: string) {
  const resp = await page.request.post(API_BASE + '/v1/perf/values/push', {
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    data: { batchId, items: [{ regKey, subjectKey, occurDate, value }] },
  });
  const body = await resp.json();
  expect(body.code, JSON.stringify(body)).toBe(1);
  expect(body.data.success).toBe(1);
}

async function f66Wait(check: () => Promise<void>, label: string, timeout = 30000) {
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

test('F6-6 E 纯提取组：系统票刷新→SSTATE 3→4→5→定格拒刷→自清', async ({ page }) => {
  test.setTimeout(180000);
  const ts = Date.now();
  const prokey = uniqueProkey('f66');
  const account: TestAccount = { loginname: `e2e_f66e_${ts}`, name: 'F66员工', password: '111111' };
  let project: ConfirmProjectBed | undefined;
  let cycle: ConfirmCycleBed | undefined;
  let registerId = '';
  let sheetId = '';

  try {
    await uiLogin(page);
    await createBedAccount(page, account.loginname, account.name);
    project = await createConfirmProject(page, {
      prokey, name: `F66纯提取_${ts}`, needMgrConfirm: '0', needConfirm: '0',
    });
    const design = await apiFetch<{ gitems: Row[] }>(page, 'GET', `/perfproject/${project.projectId}/design`);
    const gitem = design.gitems.find((g) => g.groupid === project!.groupId);
    expect(gitem, '纯提取组应有唯一挂接指标').toBeTruthy();

    const reg = await apiFetch<{ id: string }>(page, 'POST', '/perfdataregister', {
      regname: `F66纯提取注册_${ts}`, indid: project.indicatorId, valuekey: 'score',
      subjecttype: '1', retaindays: 365, state: '1',
    });
    registerId = reg.id;
    const regDetail = await apiFetch<{ regkey: string }>(page, 'GET', `/perfdataregister/${registerId}`);
    await apiFetch(page, 'PUT', `/perfeunit/${project.unitId}`, {
      name: '纯系统采集', weight: 100, unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0',
      evaltype: '7', failsafe: '1', sortcode: 1,
      evalref: JSON.stringify({
        name: '数据提取',
        items: { [gitem!.id]: { values: { score: { aggr: 'last', missing: 'block', defval: null } } } },
      }),
    });

    cycle = await startConfirmCycle(page, project, `F66纯提取周期_${ts}`, f66Date(-1), f66Date(10));
    const originalSheets = await sheetsOf(page, cycle.cycleId);
    if (originalSheets.length) {
      await apiFetch(page, 'POST', '/perfsheet/remove', {
        cycleid: cycle.cycleId, sheetids: originalSheets.map((s) => s.ID),
      });
    }
    await apiFetch(page, 'POST', '/perfsheet/create', {
      cycleid: cycle.cycleId, logins: [account.loginname], exempttype: '0',
    });
    const sheets = await sheetsOf(page, cycle.cycleId);
    expect(sheets).toHaveLength(1);
    sheetId = sheets[0].ID;
    expect(sheets[0].SSTATE).toBe('2');

    const token = await f66OpenApiToken(page);
    await f66Push(page, token, `f66e-${ts}-80`, regDetail.regkey, account.loginname, f66Date(), '80');
    await apiFetch(page, 'POST', '/perfcycle/window', {
      cycleid: cycle.cycleId, unitid: project.unitId, winbegin: f66Date(-1), winend: f66Date(5),
    });
    await apiFetch(page, 'POST', '/perfcycle/advance', { cycleid: cycle.cycleId, unitid: project.unitId });

    expect((await sheetsOf(page, cycle.cycleId))[0].SSTATE, '纯提取组开窗后应进待校准').toBe('4');
    const ticketSql = `SELECT CONCAT(VALUESJSON,'|',FROZEN) FROM perf_score WHERE SHEETID='${sheetId}' AND UNITID='${project.unitId}' AND RATERKEY='NONE' AND DYNID='NONE' AND STATE='1'`;
    expect(f66Sql(ticketSql)).toContain('80');
    const progress = (await detailOf(page, cycle.cycleId)).progress ?? [];
    expect(progress.find((r: Row) => r.unitId === project!.unitId)?.extractedTickets).toBe(1);

    //补推业务日更晚的 90：异步刷新未定格系统票；冻结后再推 100 不得改值。
    await f66Push(page, token, `f66e-${ts}-90`, regDetail.regkey, account.loginname, f66Date(1), '90');
    await f66Wait(async () => expect(f66Sql(ticketSql)).toContain('90'), '未定格系统票刷新为 90');
    await apiFetch(page, 'POST', '/perfcycle/window/close', { cycleid: cycle.cycleId, unitid: project.unitId });
    expect((await sheetsOf(page, cycle.cycleId))[0].SSTATE, '纯提取组关窗后应进完成态').toBe('5');
    expect(f66Sql(ticketSql)).toContain('|1');

    await f66Push(page, token, `f66e-${ts}-100`, regDetail.regkey, account.loginname, f66Date(2), '100');
    await page.waitForTimeout(3000);
    expect(f66Sql(ticketSql)).toContain('90');
    expect(f66Sql(ticketSql)).not.toContain('100');
    expect(f66Sql(ticketSql)).toContain('|1');
    console.log(`F66_PURE_EXTRACT_OK cycle=${cycle.cycleId} sheet=${sheetId}`);
  } finally {
    await uiLogin(page, ACCOUNT).catch(() => undefined);
    if (cycle) {
      await apiFetch(page, 'POST', '/perfcycle/stop', { cycleid: cycle.cycleId, reason: 'F6-6 E 自清' }).catch(() => undefined);
      await apiFetch(page, 'DELETE', `/perfcycle/${cycle.cycleId}`).catch(() => undefined);
    }
    if (project) {
      await apiFetch(page, 'DELETE', `/perfproject/${project.projectId}`).catch(() => undefined);
      await apiFetch(page, 'DELETE', `/perfindicator/${project.indicatorId}`).catch(() => undefined);
    }
    if (registerId) {
      await apiFetch(page, 'DELETE', '/perfdataregister/batch', [registerId]).catch(() => undefined);
      await apiFetch(page, 'POST', '/perfdataregister/purge', [registerId]).catch(() => undefined);
    }
    await apiFetch(page, 'POST', '/hremplifecycle/purge', { id: account.loginname }).catch(() => undefined);
    await deleteTestUser(page, account.loginname).catch(() => undefined);
    await clearUserMenuCache(page).catch(() => undefined);

    //业务表按真实接口删除；只读核对专用床不残留（批次日志属于只追加对接台账，不在本断言范围）。
    if (cycle) expect(Number(f66Sql(`SELECT COUNT(*) FROM perf_cycle WHERE ID='${cycle.cycleId}'`))).toBe(0);
    if (project) expect(Number(f66Sql(`SELECT COUNT(*) FROM perf_project WHERE ID='${project.projectId}'`))).toBe(0);
    if (registerId) {
      expect(Number(f66Sql(`SELECT COUNT(*) FROM perf_data_register WHERE ID='${registerId}'`))).toBe(0);
      expect(Number(f66Sql(`SELECT COUNT(*) FROM perf_data_value WHERE REGISTERID='${registerId}'`))).toBe(0);
    }
    expect(Number(f66Sql(`SELECT COUNT(*) FROM farm2_local_user WHERE LOGINNAME='${account.loginname}' AND STATE='1'`))).toBe(0);
  }
});
