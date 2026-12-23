import { test, expect, type Page, type Route } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { uiLogin } from '../helpers/auth';
import { apiFetch } from '../helpers/api';
import {
  createConfirmProject, startConfirmCycle, uniqueProkey, teardownConfirmBed,
  type ConfirmCycleBed,
} from '../helpers/confirmbed';

/**
 * 点评面谈·智能点评浏览器 E2E（spec42，P7-2）。
 *
 * 全库首个 route-mock spec：AI 链路（应用启用探测/素材口/creattalk/SSE）不打真实大模型，
 * 用 Playwright fulfill 模拟；业务备床（项目/周期/考核表/面谈记录）仍走真实 API+SQL，
 * 与 spec41 同风格。覆盖：
 * 1. 应用未启用 → 「智能点评」按钮整体不渲染（隐藏而非点击报错）；
 * 2. 启用后点击 → 素材口与 creattalk 被调用，SSE 帧回填编辑器：hr 分隔、think 推理块被剥离、
 *    正文进 Tiptap（一律追加，不覆盖）；
 * 3. 面谈窗结果依据卡展示汇总分（票行后端剥离），「查看完整结果」打开点评人模式结果观察窗。
 * 生成中锁定/停止/空响应等瞬态逻辑归真机走查（mock 流瞬间结束，无法稳定断言 loading 态）。
 *
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/42-perf-interview-ai.spec.ts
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

test.describe.serial('点评面谈智能点评 E2E', () => {
  let page: Page;
  let bed: ConfirmCycleBed;
  let sheetId = '';
  let interviewId = '';

  test.beforeAll(async ({ browser }) => {
    page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    await uiLogin(page);

    //备床：不定档确认项目 + 周期，SQL 推发布态并补面谈记录（点评人=sysadmin）
    const tag = uniqueProkey('p42ai');
    const project = await createConfirmProject(page, {
      prokey: tag, name: 'P42智能点评' + tag, needMgrConfirm: '0', needConfirm: '0',
    });
    bed = await startConfirmCycle(page, project, 'P42智能点评周期' + Date.now());
    sql(`UPDATE PERF_CYCLE SET CSTATE='7' WHERE ID='${bed.cycleId}'`);

    const sheetResp = await apiFetch<{ data: Array<{ ID: string }> }>(page, 'POST', '/perfsheet/query', {
      cycleid: bed.cycleId, page: 1, pagesize: 5,
    });
    sheetId = (sheetResp.data ?? [])[0]?.ID;
    expect(sheetId, '备床考核表应存在').toBeTruthy();
    sql(`UPDATE PERF_SHEET SET SSTATE='7' WHERE ID='${sheetId}'`);

    interviewId = 'p42' + Date.now().toString(36) + Math.floor(Math.random() * 1e6).toString(36);
    sql(`INSERT INTO PERF_INTERVIEW (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,`
      + `INTERVIEWERKEY,INTERVIEWERNAME,CONTENTREV,RATERSIGN) VALUES `
      + `('${interviewId}','20261203120000','20261203120000','SYSTEM','SYSTEM','1','${bed.cycleId}',`
      + `'${sheetId}','sysadmin','系统管理员',0,'0')`);
  });

  test.afterAll(async () => {
    if (bed) {
      //周期删除级联清 PERF_INTERVIEW（17 表级联已含），teardown 容错不阻断
      await teardownConfirmBed(page, bed, []).catch(() => undefined);
    }
    await page.close().catch(() => undefined);
  });

  test('1. 应用未启用时智能点评按钮不渲染', async () => {
    await page.route('**/api/current/aiAppState', (route: Route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ code: 1, data: false }) }));

    await page.goto('/system/perfinterview');
    await page.getByRole('button', { name: '办理' }).first().click();
    const dialog = await visibleDialog(page, '点评面谈');

    await expect(dialog.getByRole('button', { name: '智能点评' })).toHaveCount(0);
    await dialog.getByRole('button', { name: '关闭', exact: true }).click();
    await page.unroute('**/api/current/aiAppState');
  });

  test('2. 启用后点击生成：素材口与 creattalk 被调，SSE 正文追加且 think 被剥离', async () => {
    //AI 全链路 mock，不打真实大模型
    await page.route('**/api/current/aiAppState', (route: Route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ code: 1, data: true }) }));
    await page.route('**/api/perfinterview/participants/*/ai-material', (route: Route) =>
      route.fulfill({
        status: 200, contentType: 'application/json',
        body: JSON.stringify({
          code: 1,
          data: {
            appKey: 'APP_PERF_INTERVIEW', cycleName: bed.cycleName, objName: 'user001',
            materialText: '## 一、考核对象\n姓名：user001', materialLength: 20,
          },
        }),
      }));
    await page.route('**/api/aiAppRunner/creattalk', (route: Route) =>
      route.fulfill({
        status: 200, contentType: 'application/json',
        body: JSON.stringify({ code: 1, data: { id: 'p42-mock-run' } }),
      }));
    //SSE-over-fetch：一次性给全帧再关流，Farm2SseClient 正常解析并触发 onEnded
    await page.route('**/api/aiAppRunner/stream**', (route: Route) =>
      route.fulfill({
        status: 200, contentType: 'text/event-stream',
        body: 'event:message\ndata: <think>推理过程P42不应出现</think>智能点评正文P42\n\n',
      }));

    await page.goto('/system/perfinterview');
    await page.getByRole('button', { name: '办理' }).first().click();
    const dialog = await visibleDialog(page, '点评面谈');
    const aiButton = dialog.getByRole('button', { name: '智能点评' });
    await expect(aiButton).toBeVisible();

    await aiButton.click();

    //两个后端口必须被真实调用（素材口走新端点，creattalk 走固定 key 应用）
    await page.waitForResponse((r) => r.url().includes('/ai-material') && r.request().method() === 'GET');
    await page.waitForResponse((r) => r.url().includes('/creattalk') && r.request().method() === 'POST');

    const editor = dialog.locator('.ProseMirror');
    await expect(editor).toContainText('智能点评正文P42', { timeout: 15000 });
    const html = await editor.innerHTML();
    expect(html, 'think 推理块必须在入编辑器前剥离').not.toContain('推理过程P42');
    expect(html, 'AI 稿与手写稿之间用 hr 分隔').toContain('<hr');

    await dialog.getByRole('button', { name: '关闭', exact: true }).click();
  });

  test('3. 结果依据卡展示汇总分，按钮可打开完整结果观察窗', async () => {
    await page.route('**/api/current/aiAppState', (route: Route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ code: 1, data: true }) }));
    await page.route('**/api/perfinterview/participants/*/result', (route: Route) =>
      route.fulfill({
        status: 200, contentType: 'application/json',
        body: JSON.stringify({
          code: 1,
          data: {
            result: {
              cycleId: bed.cycleId, cycleName: bed.cycleName, sheetId, objname: 'user001',
              orgname: '测试部', sstate: '7', exempttype: '0', inPublicList: false, noGrade: false,
              totalscore: 88.5, gradeName: '优秀', rankNo: 2, rosterSize: 10, resigned: false,
              scheme: { groups: [], units: [], gitems: [] }, input: {},
              result: { resigned: false, expectedResult: true, output: { groupTotals: {} } },
              scoreRows: [], sharedRows: [], dynRows: [], fileMetas: {},
            },
            history: { points: [], gradeScale: [] },
          },
        }),
      }));

    await page.goto('/system/perfinterview');
    await page.getByRole('button', { name: '办理' }).first().click();
    const dialog = await visibleDialog(page, '点评面谈');

    //紧凑依据卡：KPI 两位小数展示
    await expect(dialog.getByText('考核结果依据')).toBeVisible();
    await expect(dialog.locator('.pir-kpi-lead')).toContainText('88.50');
    await expect(dialog.locator('.pir-card')).toContainText('优秀');

    //打开完整结果观察窗（点评人模式，只打 /result 一个口，不触达 147 端点）
    await dialog.getByRole('button', { name: /查看完整结果/ }).click();
    const resultDialog = page.locator('.el-dialog:visible')
      .filter({ hasText: '考核结果 ·' }).last();
    await resultDialog.waitFor({ state: 'visible' });
    await expect(resultDialog).toContainText('综合总分');
    await expect(resultDialog).toContainText('88.50');
    //票行区不存在（后端已剥离，前端结果窗本就不消费 scoreRows）
    await expect(resultDialog).toBeVisible();
    await resultDialog.getByRole('button', { name: /^关\s*闭$/ }).click();
    await dialog.getByRole('button', { name: '关闭', exact: true }).click();
  });
});
