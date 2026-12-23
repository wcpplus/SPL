import { test, expect, type Page } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { uiLogin } from '../helpers/auth';
import { apiFetch } from '../helpers/api';
import {
  createConfirmProject, startConfirmCycle, uniqueProkey,
  type ConfirmCycleBed,
} from '../helpers/confirmbed';

/**
 * 门户申诉待办浏览器端到端（spec41）。
 *
 * 备床沿用 spec40：API 建最小可启动项目+周期，再 SQL 置公示态与可申诉考核表，
 * 真实 HTTP API 由 user001 提单、sysadmin 分派。重点验证门户共享待办口径：
 * 1. 待受理申诉进入员工视图“我的待办”，可直达分派窗；
 * 2. 分派后从受理队列消失，进入当前处理人的“申诉处理”待办；
 * 3. 处理待办可直达办案窗。
 *
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/41-portal-appeal-todo.spec.ts
 */
const MYSQL = process.env.E2E_MYSQL || 'D:\\database\\mysql57\\bin\\mysql.exe';
function sql(statement: string): string {
  return execFileSync(MYSQL,
    ['-h127.0.0.1', '-P3306', '-uroot', '-proot', '--raw', 'spl_trunk', '-N', '-B', '-e', statement],
    { encoding: 'utf8' }).trim();
}

async function visibleDialog(page: Page, title: string) {
  const dialog = page.locator('.el-dialog:visible').filter({ hasText: title }).last();
  await dialog.waitFor({ state: 'visible' });
  return dialog;
}

test.describe.serial('门户申诉待办 E2E', () => {
  let page: Page;
  let bed: ConfirmCycleBed;

  test.beforeAll(async ({ browser }) => {
    page = await browser.newPage({ viewport: { width: 390, height: 844 } });
    await uiLogin(page);
  });

  test.afterAll(async () => {
    if (bed) {
      await apiFetch(page, 'POST', '/perfcycle/stop', { cycleid: bed.cycleId, reason: 'spec41 自清' })
        .catch(() => undefined);
      await apiFetch(page, 'DELETE', '/perfcycle/' + bed.cycleId).catch(() => undefined);
      await apiFetch(page, 'DELETE', '/perfproject/' + bed.projectId).catch(() => undefined);
      await apiFetch(page, 'DELETE', '/perfindicator/' + bed.indicatorId).catch(() => undefined);
    }
    await page.close().catch(() => undefined);
  });

  test('0. 备床：公示期可申诉考核表 + user001 提单', async () => {
    const tag = uniqueProkey('p41ap');
    const project = await createConfirmProject(page, {
      prokey: tag, name: 'P41申诉' + tag, needMgrConfirm: '0', needConfirm: '0',
      windjson: '{"start":"D-20","end":"D+20"}',
    });
    bed = await startConfirmCycle(page, project, 'P41申诉周期' + Date.now());
    await apiFetch(page, 'POST', '/perfcycle/advance', { cycleid: bed.cycleId, unitid: bed.unitId });

    const resultJson = JSON.stringify({
      expectedResult: true, expectedReason: 'NORMAL_REQUIRED', pureRecordProject: false,
      gradeRequired: false, output: { totalScore: 85 },
    });
    sql(`UPDATE PERF_CYCLE SET CSTATE='6', PUBLISHBEGIN='20260701000000', PUBLISHEND='20991231235959', APPEALEND='20991231235959' WHERE ID='${bed.cycleId}'`);
    sql(`UPDATE PERF_SHEET SET SSTATE='7', RESULTJSON='${resultJson}' WHERE CYCLEID='${bed.cycleId}'`);

    const sheetResp = await apiFetch<{ data: Array<{ ID: string }> }>(page, 'POST', '/perfsheet/query', {
      cycleid: bed.cycleId, keyword: 'user001', page: 1, pagesize: 5,
    });
    const sheetId = (sheetResp.data ?? [])[0]?.ID;
    expect(sheetId, 'user001 考核表应存在').toBeTruthy();

    await uiLogin(page, { loginname: 'user001', password: '111111' });
    const created = await apiFetch<{ id?: string } | string>(page, 'POST', '/perfappeal', {
      sheetId, reason: 'P41 门户待办验收：对结果有异议', contactWay: '系统内消息',
    });
    const appealId = typeof created === 'string' ? created : (created?.id ?? '');
    expect(appealId).toBeTruthy();

    await uiLogin(page);
  });

  test('1. 员工视图待办显示待受理，并可直达分派窗', async () => {
    await page.goto('/home');
    await page.getByRole('button', { name: '员工视图' }).click();
    await expect(page.getByRole('heading', { name: '我的待办' })).toBeVisible();

    const receiptRow = page.locator('.m-todo-row')
      .filter({ hasText: bed.cycleName })
      .filter({ hasText: '待受理' });
    await receiptRow.waitFor({ state: 'visible' });
    await receiptRow.click();

    const assignDialog = await visibleDialog(page, '分派申诉处理人');
    await expect(assignDialog).toContainText(bed.cycleName);
  });

  test('2. 分派后转入我的申诉处理待办，并可直达办案窗', async () => {
    const assignDialog = await visibleDialog(page, '分派申诉处理人');
    await assignDialog.locator('.el-select').click();
    await page.locator('.el-select-dropdown:visible .el-select-dropdown__item')
      .filter({ hasText: 'sysadmin' }).first().click();
    await assignDialog.getByRole('button', { name: '确认分派' }).click();
    await assignDialog.waitFor({ state: 'hidden' });

    const taskRow = page.locator('.m-todo-row')
      .filter({ hasText: bed.cycleName })
      .filter({ hasText: '待处理' });
    await taskRow.waitFor({ state: 'visible' });
    await expect(page.locator('.m-todo-row')
      .filter({ hasText: bed.cycleName })
      .filter({ hasText: '待受理' })).toHaveCount(0);

    await taskRow.click();
    const handleDialog = await visibleDialog(page, '申诉处理');
    await expect(handleDialog).toContainText(bed.cycleName);
    //窄屏大弹窗页脚可能在视口外，ESC 与右上角关闭走同一个 beforeClose 钩子
    await page.keyboard.press('Escape');
    await handleDialog.waitFor({ state: 'hidden' });
  });
});
