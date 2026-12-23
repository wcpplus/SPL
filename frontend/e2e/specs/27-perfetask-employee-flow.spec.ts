import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { apiFetch } from '../helpers/api';
import { detailOf, ensureWindowRow, windowByUnit, type Row } from '../helpers/perfcycle';
import {
  myMine,
  adminReturnTicket,
  type TestAccount,
} from '../helpers/etask';
import {
  scoreDialog,
  footerButton,
  fillAllWritable,
  submitWithFallback,
  hasFilledValue,
  confirmBox,
  waitApiOk,
} from '../helpers/scoreDialog';
import {
  createConfirmProject, startConfirmCycle, createBedAccount, uniqueProkey,
  teardownConfirmBed, type ConfirmCycleBed,
} from '../helpers/confirmbed';

/**
 * F3-2b M5 spec27：员工评价主链端到端（029 我的评价）。
 *
 * 2026-12 改造为自带舞台型：不再依赖共享测试床与 D-50 集合指派（模型 B 场景随共享床退役，
 * 非花名册账号持票的查询语义由后端 PerfEtaskServiceImplTest 兜底）。员工本人在自带床花名册内、
 * 本人型单元开窗后物化为其本人待办票，UI 主链断言一条不少：
 * 员工登录验 029 菜单与待办 → 存草稿/回显 → 全量填写提交（D-40 不断言综合分）→
 * 开窗期撤回数据保留 → 管理员退回（089）→ 员工挂退回原因重填提交。
 *
 * 重跑安全：e2e_ 前缀自带床，afterAll 经 teardownConfirmBed 停删周期/级联删项目/删号，空库可重复。
 *
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/27-perfetask-employee-flow.spec.ts
 */

const RETURN_REASON = 'spec27 自动化：请补充关键事例后重新评分';

/** 相对今天的 yyyyMMdd 日期 */
function d8(offsetDays = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
}

test.describe.serial('F3-2b M5 员工评价主链（029 我的评价全链路，自带床）', () => {
  const prokey = uniqueProkey('emp');
  let account: TestAccount;
  let bed: ConfirmCycleBed | null = null;
  let myEtaskId = '';

  test('A 管理员准备：自带床+开窗物化本人待评票', async ({ page }) => {
    await uiLogin(page);

    //默认床：不定档免确认项目+环评组+本人单元（windjson 开窗节奏）+数字评分必填指标
    const projectBed = await createConfirmProject(page, {
      prokey,
      name: `员工主链_${prokey}`,
      needMgrConfirm: '0',
      needConfirm: '0',
      windjson: '{"start":"D-30","end":"D+10"}',
    });
    const cycleBed = await startConfirmCycle(page, projectBed, `员工主链周期_${prokey}`, d8(-30), d8(15));
    bed = cycleBed;

    account = await createBedAccount(page, prokey, '主链员工');
    await apiFetch(page, 'POST', '/perfsheet/create', {
      cycleid: cycleBed.cycleId, logins: [account.loginname], exempttype: '0',
    });

    //开窗：windjson 已随启动物化窗口行（无行时补建），advance 推进到开窗中
    await ensureWindowRow(page, cycleBed.cycleId, { unitId: cycleBed.unitId } as Row, d8(-30), d8(15));
    await apiFetch(page, 'POST', '/perfcycle/advance', {
      cycleid: cycleBed.cycleId, unitid: cycleBed.unitId,
    });
    const win = windowByUnit(await detailOf(page, cycleBed.cycleId), cycleBed.unitId);
    expect(win?.wstate, '单元窗应处于开窗中（WSTATE=2）').toBe('2');

    //本人型=自己评自己：恰好 1 张真人待评票
    const q = await apiFetch<Row>(page, 'POST', '/perfetask/query', {
      rules: [
        { key: 'CYCLEID', value: cycleBed.cycleId, compara: '=' },
        { key: 'RATERKEY', value: account.loginname, compara: '=' },
      ],
      page: 1,
      pageSize: 10,
    });
    const mine = (q.data ?? []).filter((r: Row) => r.TSTATE === '1' && r.RATERKEY !== 'NONE');
    expect(mine.length, '开窗后员工应有 1 张待评票').toBe(1);
    myEtaskId = String(mine[0].ID);
  });

  test('B 员工登录：029 菜单可见+待办 1 条', async ({ page }) => {
    await uiLogin(page, account);

    //菜单帧断言（ROLE-EMP 虚拟合并+清缓存后 029 可见）
    await page.goto('/system/perfetask');
    const menuItem = page.locator('.el-menu .el-menu-item').filter({ hasText: '我的评价' }).first();
    await expect(menuItem).toBeVisible();

    //接口佐证：待办恰好 1 条
    const todos = await myMine(page, 'todo');
    expect(todos.length).toBe(1);
    expect(todos[0].ID).toBe(myEtaskId);

    //UI 佐证：列表渲染出该行且操作钮为「评分」
    const row = page.locator('.farm2-data-table .el-table__row').first();
    await expect(row).toBeVisible();
    await expect(row.getByRole('button', { name: '评分' })).toBeVisible();
  });

  test('C 存草稿：填写→存草稿→重开原样回显', async ({ page }) => {
    await uiLogin(page, account);
    await page.goto('/system/perfetask');

    await page.locator('.farm2-data-table .el-table__row').first()
      .getByRole('button', { name: '评分' }).click();
    const dlg = scoreDialog(page);
    await dlg.waitFor({ state: 'visible' });

    await fillAllWritable(page, dlg, 80);
    //FarmNotice 是 3 秒即逝的 ElNotification，以 draft 响应 code=1 为成功证据
    await waitApiOk(page, '/perfetask/draft', () => footerButton(dlg, /存草稿/).click());

    //关窗重开，草稿值原样回显（数字非空/单选选中/槽已填任一成立）
    await footerButton(dlg, /关\s*闭/).click();
    await dlg.waitFor({ state: 'hidden' });
    await page.locator('.farm2-data-table .el-table__row').first()
      .getByRole('button', { name: '评分' }).click();
    const dlg2 = scoreDialog(page);
    await dlg2.waitFor({ state: 'visible' });
    expect(await hasFilledValue(dlg2), '重开评分窗后草稿值必须回显').toBe(true);
    await footerButton(dlg2, /关\s*闭/).click();
    await dlg2.waitFor({ state: 'hidden' });
  });

  test('D 正式提交：全量填写→确认→已交只读（D-40 不断言综合分）', async ({ page }) => {
    await uiLogin(page, account);
    await page.goto('/system/perfetask');

    await page.locator('.farm2-data-table .el-table__row').first()
      .getByRole('button', { name: '评分' }).click();
    const dlg = scoreDialog(page);
    await dlg.waitFor({ state: 'visible' });

    //越界降档重试封装在 helper：80→50→10，以 submit 响应 code=1 为准
    await submitWithFallback(page, dlg);

    //接口佐证：票转已交；D-40 B 修订——员工面不验综合分
    const all = await myMine(page, 'all');
    const ticket = all.find((t) => t.ID === myEtaskId);
    expect(ticket?.TSTATE).toBe('2');
  });

  test('E 开窗期撤回：含历史列表→查看→撤回→数据保留→重新提交', async ({ page }) => {
    await uiLogin(page, account);
    await page.goto('/system/perfetask');

    //切「含历史」开关，等 /mine 响应落地
    const respP = page.waitForResponse((r) => r.url().includes('/perfetask/mine'));
    await page.locator('.state-switch .el-switch').click();
    await respP;

    const row = page.locator('.farm2-data-table .el-table__row').first();
    await expect(row.getByRole('button', { name: '查看' })).toBeVisible();
    await row.getByRole('button', { name: '查看' }).click();
    const viewDlg = page.locator('.el-dialog:visible').filter({ hasText: '查看：' }).last();
    await viewDlg.waitFor({ state: 'visible' });

    await waitApiOk(page, '/perfetask/withdraw', async () => {
      await footerButton(viewDlg, /撤\s*回/).click();
      await confirmBox(page, '确认撤回');
    });
    //撤回设计为不关窗（"已撤回，可继续编辑"）：窗内重新取票后标题由「查看：」变「评分：」，
    //viewDlg 文本锚点已失效，用 .psw-footer 重新定位后主动关闭回列表（dirty 已清，不触发离开拦截）
    const editDlg = scoreDialog(page);
    await footerButton(editDlg, /关\s*闭/).click();
    await editDlg.waitFor({ state: 'hidden' });

    //接口佐证：回到待评
    const todos = await myMine(page, 'todo');
    expect(todos.some((t) => t.ID === myEtaskId)).toBe(true);

    //重开：撤回后已填内容保留
    await page.locator('.farm2-data-table .el-table__row').first()
      .getByRole('button', { name: '评分' }).click();
    const dlg2 = scoreDialog(page);
    await dlg2.waitFor({ state: 'visible' });
    expect(await hasFilledValue(dlg2), '撤回后重开，已填内容必须保留').toBe(true);

    //必须重新提交回 TSTATE=2：089 管理员退回只对已交态生效，否则 F 段无票可退
    await submitWithFallback(page, dlg2);
    const all = await myMine(page, 'all');
    expect(all.find((t) => t.ID === myEtaskId)?.TSTATE).toBe('2');
  });

  test('F 管理员退回：089 带原因退回员工票', async ({ page }) => {
    await uiLogin(page);
    await adminReturnTicket(page, myEtaskId, RETURN_REASON);

    //接口佐证：票态回待评、NOTE 落退回原因
    const q = await apiFetch<Row>(page, 'POST', '/perfetask/query', {
      rules: [{ key: 'CYCLEID', value: bed!.cycleId, compara: '=' }],
      page: 1,
      pageSize: 200,
    });
    const ticket = (q.data ?? []).find((t: Row) => t.ID === myEtaskId);
    expect(ticket?.TSTATE).toBe('1');
    expect(String(ticket?.NOTE ?? '')).toContain('spec27');
  });

  test('G 员工见退回原因→重填→再次提交', async ({ page }) => {
    await uiLogin(page, account);
    await page.goto('/system/perfetask');

    const row = page.locator('.farm2-data-table .el-table__row').first();
    await expect(row).toBeVisible();
    //退回原因列：危险标签+原因文本
    await expect(row.locator('.etask-note')).toContainText('spec27');

    await row.getByRole('button', { name: '评分' }).click();
    const dlg = scoreDialog(page);
    await dlg.waitFor({ state: 'visible' });

    await submitWithFallback(page, dlg);

    const all = await myMine(page, 'all');
    expect(all.find((t) => t.ID === myEtaskId)?.TSTATE).toBe('2');
  });

  //全量自清：停删周期→级联删项目（票/窗/考核表）→删指标→purge HR→删账号→清缓存
  test.afterAll(async ({ browser }) => {
    const page = await browser.newPage();
    try {
      await uiLogin(page);
      if (bed) {
        await teardownConfirmBed(page, bed, [account]);
      }
      console.log('spec27 自带床清理完成，账号=', account?.loginname);
    } finally {
      await page.close();
    }
  });
});
