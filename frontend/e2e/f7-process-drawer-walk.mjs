import { chromium } from '@playwright/test';

/**
 * F7 刀7c 第⑩项真机走查（headed，用户可见）：过程数据抽屉。
 * 验证三件事：
 *  1. 共评评分窗（perfetask_shared_score_win）有"过程数据"入口，抽屉两分区+空态正常
 *  2. 环评评分窗（perfetask_score_win）同款入口、同款抽屉（两窗一致性）
 *  3. 管理员查看（admin 模式）共评窗无入口（v-if="!adminView"）
 * 匿名任务无入口与后端 requireViewEtask 硬拦由单测覆盖，本床无匿名通道。
 * 数据：只读走查，不写任何业务数据；截图落 e2e/f7-walk-*.png。
 * 运行：node e2e/f7-process-drawer-walk.mjs（在 frontend 目录）
 * 环境变量：E2E_CHROMIUM 覆盖本机 Chromium 可执行路径，E2E_BASE 覆盖站点地址（默认 http://127.0.0.1:5173）。
 */
const BASE = process.env.E2E_BASE || 'http://127.0.0.1:5173';
const EMP = { loginname: 'user001', password: '111111' };
const ADMIN = { loginname: 'sysadmin', password: '111111' };

const browser = await chromium.launch({
  headless: false,
  executablePath:
    process.env.E2E_CHROMIUM
    || 'C:\\Users\\macpl\\AppData\\Local\\ms-playwright\\chromium-1248\\chrome-win64\\chrome.exe',
});
const page = await browser.newPage({ viewport: { width: 1560, height: 920 } });
const sleep = (ms) => page.waitForTimeout(ms);
const shot = (name) => page.screenshot({ path: `e2e/f7-walk-${name}.png`, fullPage: false });

async function login(account) {
  await page.evaluate(() => sessionStorage.clear()).catch(() => undefined);
  await page.goto(BASE + '/login');
  await page.locator('input[placeholder="登录名"]').fill(account.loginname);
  await page.locator('input[placeholder="登录密码"]').fill(account.password);
  await page.getByRole('button', { name: '登录' }).first().click();
  await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 20000 });
}

/** 在 029 列表按"评价组+被评人"定位行并点评分/查看，等大窗出现 */
async function openTaskFromMine(groupName, objName) {
  const row = page.locator('.el-table__row')
    .filter({ hasText: groupName })
    .filter({ hasText: objName })
    .first();
  await row.waitFor({ state: 'visible', timeout: 15000 });
  await row.getByRole('button', { name: /评分|查看/ }).first().click();
  await page.locator('.el-dialog:visible, .el-drawer:visible').first().waitFor({ state: 'visible' });
  await sleep(800);
}

async function closeTopDialog() {
  const dlg = page.locator('.el-dialog:visible').last();
  if (await dlg.count()) {
    await dlg.locator('.el-dialog__headerbtn').last().click();
    await sleep(500);
  }
}

/** 断言过程数据入口→抽屉两分区→空态，返回断言结果行 */
async function expectProcessDrawer(shotName) {
  const entry = page.locator('.el-dialog:visible').last().getByRole('button', { name: '过程数据' });
  await entry.waitFor({ state: 'visible', timeout: 10000 });
  await entry.click();
  const drawer = page.locator('.el-drawer:visible').last();
  await drawer.waitFor({ state: 'visible', timeout: 10000 });
  await drawer.getByText('过程沟通（员工本人登记，评价人只读）').waitFor({ state: 'visible' });
  await drawer.getByText('关键事件（管理员登记的功过账，评价人只读）').waitFor({ state: 'visible' });
  //两表现空，应显空态文案
  await drawer.getByText('暂无过程沟通记录').first().waitFor({ state: 'visible' });
  await drawer.getByText('暂无关键事件').first().waitFor({ state: 'visible' });
  await sleep(700); //等抽屉滑入动画完成再截图
  await shot(shotName);
  await drawer.locator('.el-drawer__close-btn').last().click();
  await sleep(400);
  return 'OK';
}

const results = [];

/*========== 第一段：员工 user001，共评窗 + 环评窗入口一致性 ==========*/
await login(EMP);

//1. 共评窗：态度评估组、评郭靖（领导点评，待评态，待办档可见）
await page.goto(BASE + '/system/perfetask');
await sleep(1500);
await openTaskFromMine('态度评估', '郭靖');
results.push(['共评窗-过程数据入口与抽屉空态', await expectProcessDrawer('1-shared-drawer')]);
await closeTopDialog();

//2. 环评窗：本职工作组、主管评价评郭靖（待评态）
await sleep(600);
await openTaskFromMine('本职工作', '郭靖');
results.push(['环评窗-过程数据入口与抽屉空态', await expectProcessDrawer('2-eval-drawer')]);
await closeTopDialog();

/*========== 第二段：管理员 admin 查看共评窗，应无入口 ==========*/
await login(ADMIN);
await page.goto(BASE + '/system/perfcycle');
await sleep(1500);
//周期列表进当前周期详情
const cycleRow = page.locator('.el-table__row').filter({ hasText: '2026年下半年考核' }).first();
await cycleRow.waitFor({ state: 'visible', timeout: 15000 });
await cycleRow.getByRole('button', { name: '详情' }).first().click();
const detail = page.locator('.el-dialog:visible').last();
await detail.waitFor({ state: 'visible' });
await sleep(800);
//切到评价任务 tab（用 EP 固定 id，避开嵌套子 tab 的 pane 干扰；懒加载首次激活才拉数据）
await detail.locator('#tab-etask').click();
const etaskPane = page.locator('#pane-etask');
await etaskPane.waitFor({ state: 'visible', timeout: 15000 });
await sleep(1500);
//默认排序共评组在后面页，用"评价组"筛选下拉收敛到态度评估
await etaskPane.locator('.et-filter').first().click();
await page.locator('.el-select-dropdown:visible .el-select-dropdown__item')
  .filter({ hasText: '态度评估' }).first().click();
await sleep(1500);
const sharedAdminRow = etaskPane.locator('.el-table__row')
  .filter({ hasText: '态度评估' })
  .first();
await sharedAdminRow.waitFor({ state: 'visible', timeout: 15000 });
await sharedAdminRow.getByRole('button', { name: '查看' }).first().click();
await sleep(1000);
const adminDlg = page.locator('.el-dialog:visible').last();
await adminDlg.waitFor({ state: 'visible' });
const noEntry = await adminDlg.getByRole('button', { name: '过程数据' }).count();
results.push(['管理员查看共评窗无过程数据入口', noEntry === 0 ? 'OK' : `FAIL(出现${noEntry}个入口)`]);
//裸 ID 回归：信息区必须显中文名，不得出现 32 位 ID
const sharedTxt = await adminDlg.innerText('');
const sharedOk = sharedTxt.includes('2026年下半年考核') && sharedTxt.includes('态度评估')
  && !/[0-9a-f]{32}/.test(sharedTxt);
results.push(['共评管理员窗周期/组显中文名无裸ID', sharedOk ? 'OK' : 'FAIL']);
await shot('3-admin-no-entry');
//关共评窗，换环评组（本职工作）对照
await adminDlg.locator('.el-dialog__headerbtn').last().click();
await sleep(600);
await etaskPane.locator('.et-filter').first().click();
await page.locator('.el-select-dropdown:visible .el-select-dropdown__item')
  .filter({ hasText: '本职工作' }).first().click();
await sleep(1500);
const evalAdminRow = etaskPane.locator('.el-table__row').filter({ hasText: '本职工作' }).first();
await evalAdminRow.waitFor({ state: 'visible', timeout: 15000 });
await evalAdminRow.getByRole('button', { name: '查看' }).first().click();
await sleep(1000);
const evalDlg = page.locator('.el-dialog:visible').last();
const evalTxt = await evalDlg.innerText('');
const evalOk = evalTxt.includes('本职工作') && !/[0-9a-f]{32}/.test(evalTxt);
results.push(['环评管理员窗组名显中文无裸ID', evalOk ? 'OK' : 'FAIL']);
await shot('4-admin-eval-names');
await evalDlg.locator('.el-dialog__headerbtn').last().click();

console.log('\n===== F7 第⑩项走查结果 =====');
for (const [name, r] of results) console.log(`${r === 'OK' ? '✓' : '✗'} ${name}: ${r}`);
await sleep(1500);
await browser.close();
