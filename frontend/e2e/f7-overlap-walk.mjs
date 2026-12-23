import { chromium } from '@playwright/test';

/**
 * F7 边界态一（重叠槽覆盖）界面走查（headed，只读不写）。
 * 前置：执行人已给周期 CONFJSON 打重叠槽补丁（自评单元 i018 白名单加 v001），
 *   并已用 API 完成两轮填写：郭靖先填 v001=88.01、张三丰领导通道覆盖为 99.02。
 * 本脚本以郭靖（user002，自评通道）登录，验证：
 *  1. i018 点评槽 v001 对自评通道可编辑（重叠生效），且显示的是张三丰覆盖后的 99.02
 *  2. 槽下最后修改痕迹显示张三丰（后填覆盖先填，跨通道可见）
 *  3. 对照组 i017 自评通道仍只有 value 一个可填槽，v001 未泄漏
 * 运行：node e2e/f7-overlap-walk.mjs（在 frontend 目录）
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
const results = [];
const check = (name, cond) => results.push([name, cond ? 'OK' : 'FAIL']);

await page.goto(BASE + '/login');
await page.locator('input[placeholder="登录名"]').fill('user002');
await page.locator('input[placeholder="登录密码"]').fill('111111');
await page.getByRole('button', { name: '登录' }).first().click();
await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 20000 });

await page.goto(BASE + '/system/perfetask');
await sleep(1500);
//三交集收敛：同页还有郭靖评令狐冲的领导行，用"评分单元=自评"排除
const row = page.locator('.el-table__row')
  .filter({ hasText: '态度评估' })
  .filter({ hasText: '郭靖' })
  .filter({ hasText: '自评' })
  .first();
await row.waitFor({ state: 'visible', timeout: 15000 });
await row.getByRole('button', { name: /共填|评分|查看/ }).first().click();
const dlg = page.locator('.el-dialog:visible').last();
await dlg.waitFor({ state: 'visible', timeout: 10000 });
await sleep(1000);

const infoTxt = await dlg.innerText('');
check('信息区显自评通道', infoTxt.includes('评价人') && infoTxt.includes('自评'));

const cardOf = (indkey) => dlg.locator('.gp-card').filter({ hasText: indkey }).first();
const c18 = cardOf('i018');
await c18.waitFor({ state: 'visible' });
//i018 两槽（value+v001）都可编辑
check('i018 可录入控件数=2（重叠槽生效）', await c18.locator('input:not([disabled])').count() === 2);
//v001 录入框显张三丰覆盖后的值（值槽按 sortcode：value 在前 v001 在后）。
//注意 i018.v001 槽 SCALE=0（整数精度），库内 99.02 按精度格式化为 99 显示；原始值精度由 API/DB 断言。
const v001Input = c18.locator('input:not([disabled])').nth(1);
check('v001 显覆盖后的值（SCALE=0 格式化 99.02→99）', (await v001Input.inputValue()) === '99');
//槽下痕迹显张三丰（modMarkText=姓名·时间）
const c18Txt = await c18.innerText('');
check('痕迹显最后修改人张三丰', c18Txt.includes('张三丰'));

const c17 = cardOf('i017');
await c17.waitFor({ state: 'visible' });
check('对照组 i017 仍仅 1 个可填槽（value）', await c17.locator('input:not([disabled])').count() === 1);
const c17Txt = await c17.innerText('');
check('对照组 i017 无 v001 录入行', !c17Txt.includes('v001'));

await page.screenshot({ path: 'e2e/f7-walk-c-overlap.png', fullPage: false });
console.log('\n===== F7 重叠槽覆盖走查 =====');
for (const [name, r] of results) console.log(`${r === 'OK' ? '✓' : '✗'} ${name}: ${r}`);
const failed = results.filter(([, r]) => r !== 'OK').length;
await sleep(800);
await browser.close();
process.exit(failed ? 1 : 0);
