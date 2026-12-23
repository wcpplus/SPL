import { chromium } from '@playwright/test';

/**
 * F7 刀7c 第⑦项尾巴：共评任务"人工关闭"界面走查（headed，可逆）。
 * 剧本：管理面 028 评价任务 tab → 态度评估组待评共评行 → 更多→关闭
 *   → 确认框（共评文案"共填当前值与动态行原样保留"）→ 原因框 → 断言行转已关闭+关闭原因
 *   → 更多→重开（开窗中日期项可选非必填）→ 断言行回待评价（测试床复原）。
 * 目标行：态度评估/领导点评，评价人=张三丰，被评人=黄蓉（TSTATE=1，窗口开放中）。
 * 运行：node e2e/f7-manual-close-walk.mjs（在 frontend 目录）
 * 环境变量：E2E_CHROMIUM 覆盖本机 Chromium 可执行路径，E2E_BASE 覆盖站点地址（默认 http://127.0.0.1:5173）。
 */
const BASE = process.env.E2E_BASE || 'http://127.0.0.1:5173';
const browser = await chromium.launch({
  headless: false,
  executablePath:
    process.env.E2E_CHROMIUM
    || 'C:\\Users\\macpl\\AppData\\Local\\ms-playwright\\chromium-1248\\chrome-win64\\chrome.exe',
});
const page = await browser.newPage({ viewport: { width: 1560, height: 920 } });
const sleep = (ms) => page.waitForTimeout(ms);
const shot = (name) => page.screenshot({ path: `e2e/f7-walk-${name}.png`, fullPage: false });
const results = [];
const check = (name, cond) => results.push([name, cond ? 'OK' : 'FAIL']);

//登录
await page.goto(BASE + '/login');
await page.locator('input[placeholder="登录名"]').fill('sysadmin');
await page.locator('input[placeholder="登录密码"]').fill('111111');
await page.getByRole('button', { name: '登录' }).first().click();
await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 20000 });

//进周期详情→评价任务 tab→筛选态度评估
await page.goto(BASE + '/system/perfcycle');
await sleep(1500);
await page.locator('.el-table__row').filter({ hasText: '2026年下半年考核' }).first()
  .getByRole('button', { name: '详情' }).first().click();
const detail = page.locator('.el-dialog:visible').last();
await detail.waitFor({ state: 'visible' });
await detail.locator('#tab-etask').click();
const etaskPane = page.locator('#pane-etask');
await etaskPane.waitFor({ state: 'visible' });
await sleep(1500);
await etaskPane.locator('.et-filter').first().click();
await page.locator('.el-select-dropdown:visible .el-select-dropdown__item')
  .filter({ hasText: '态度评估' }).first().click();
await sleep(1500);

//定位目标行：张三丰 评 黄蓉
const targetRow = etaskPane.locator('.el-table__row')
  .filter({ hasText: '张三丰' }).filter({ hasText: '黄蓉' }).first();
await targetRow.waitFor({ state: 'visible', timeout: 15000 });
check('关闭前目标行为待评价', (await targetRow.innerText()).includes('待评价'));

/*---------- 人工关闭 ----------*/
await targetRow.getByRole('button', { name: '更多' }).click();
const menu = page.locator('.et-more-menu:visible').last();
await menu.waitFor({ state: 'visible' });
await menu.getByText('关闭', { exact: true }).click();

//确认框：校验共评专属文案后点"继续关闭"
const confirmBox = page.locator('.el-message-box:visible').last();
await confirmBox.waitFor({ state: 'visible' });
const confirmTxt = await confirmBox.innerText();
check('确认框含共评值保留文案', confirmTxt.includes('共填当前值与动态行原样保留'));
await confirmBox.getByRole('button', { name: '继续关闭' }).click();

//原因 prompt
const promptBox = page.locator('.el-message-box:visible').last();
await promptBox.waitFor({ state: 'visible' });
await promptBox.locator('textarea').fill('f7 walk manual close 20261120');
await promptBox.getByRole('button', { name: '确定' }).click();
await sleep(2000);

//断言：行转已关闭+备注列出现关闭原因
const closedRow = etaskPane.locator('.el-table__row')
  .filter({ hasText: '张三丰' }).filter({ hasText: '黄蓉' }).first();
const closedTxt = await closedRow.innerText();
check('关闭后状态显已关闭', closedTxt.includes('已关闭'));
check('备注列出现关闭原因', closedTxt.includes('f7 walk manual close 20261120'));
await shot('5-manual-closed');

/*---------- 重开救回（开窗中：日期项可选非必填，留空不改期限，挂账1） ----------*/
await closedRow.getByRole('button', { name: '更多' }).click();
const menu2 = page.locator('.et-more-menu:visible').last();
await menu2.waitFor({ state: 'visible' });
await menu2.getByText('重开', { exact: true }).click();

const reopenDlg = page.locator('.el-dialog:visible').filter({ hasText: '共评任务重开' }).last();
await reopenDlg.waitFor({ state: 'visible' });
//挂账1 后开窗态也渲染日期项，但无必填红星（关窗态才必填）
check('开窗中重开日期项存在且非必填',
  (await reopenDlg.locator('.srw-date').count()) === 1
  && (await reopenDlg.locator('.el-form-item.is-required .srw-date').count()) === 0);
await reopenDlg.locator('textarea').fill('f7 walk reopen restore');
await shot('6-reopen-dialog');
await reopenDlg.getByRole('button', { name: '确认重开' }).click();
await sleep(2000);

//断言：行回待评价
const reopenedRow = etaskPane.locator('.el-table__row')
  .filter({ hasText: '张三丰' }).filter({ hasText: '黄蓉' }).first();
const reopenTxt = await reopenedRow.innerText();
check('重开后状态回待评价', reopenTxt.includes('待评价'));
await shot('7-reopened');

console.log('\n===== F7 人工关闭界面走查结果 =====');
for (const [name, r] of results) console.log(`${r === 'OK' ? '✓' : '✗'} ${name}: ${r}`);
const failed = results.filter(([, r]) => r !== 'OK').length;
await sleep(1200);
await browser.close();
process.exit(failed ? 1 : 0);
