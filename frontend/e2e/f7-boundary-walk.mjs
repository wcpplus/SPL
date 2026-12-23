import { chromium } from '@playwright/test';

/**
 * F7 边界态二（白名单空集/缺键）界面走查（headed，只读不写）。
 * 前置：执行人已用 /tmp/f7boundary/patch_conf.js 给周期 CONFJSON 打过对应试态补丁，
 *   试态只改领导点评单元（01a1f1f729d1732c8e68221d6c6f6aa4）的 ratablejson：
 *   s1 i018 空集（只读）、i017 保留 v001
 *   s2 两挂接都空集（整窗无槽可填）
 *   s3 缺 i018 键（i018 全值可填：value+v001）、i017 保留 v001
 *   s4 ratablejson 整段置空（宇宙 null，四槽全可填）
 * 目标任务：张三丰（user001）评郭靖，态度评估/领导点评（TSTATE=1，窗口开放中）。
 * 本脚本只做界面/DOM 断言与截图，不录入、不保存；后端硬闸由 curl 负例另验。
 * 运行：F7_STATE=s1 node e2e/f7-boundary-walk.mjs（在 frontend 目录）
 * 环境变量：E2E_CHROMIUM 覆盖本机 Chromium 可执行路径，E2E_BASE 覆盖站点地址（默认 http://127.0.0.1:5173）。
 */
const STATE = process.env.F7_STATE || 's1';
const BASE = process.env.E2E_BASE || 'http://127.0.0.1:5173';

//每态期望：i018/i017 卡片内可录入控件数、是否只看不填（空集）
const EXPECT = {
  s1: { i018: { enabled: 0, viewOnly: true }, i017: { enabled: 1, viewOnly: false } },
  s2: { i018: { enabled: 0, viewOnly: true }, i017: { enabled: 0, viewOnly: true } },
  s3: { i018: { enabled: 2, viewOnly: false }, i017: { enabled: 1, viewOnly: false } },
  s4: { i018: { enabled: 2, viewOnly: false }, i017: { enabled: 2, viewOnly: false } },
};
const expectMap = EXPECT[STATE];
if (!expectMap) throw new Error(`未知 F7_STATE=${STATE}，可选 s1/s2/s3/s4`);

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
await page.locator('input[placeholder="登录名"]').fill('user001');
await page.locator('input[placeholder="登录密码"]').fill('111111');
await page.getByRole('button', { name: '登录' }).first().click();
await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 20000 });

//029 我的绩效：态度评估组、评郭靖的共评任务
await page.goto(BASE + '/system/perfetask');
await sleep(1500);
const row = page.locator('.el-table__row')
  .filter({ hasText: '态度评估' })
  .filter({ hasText: '郭靖' })
  .first();
await row.waitFor({ state: 'visible', timeout: 15000 });
await row.getByRole('button', { name: /共填|评分|查看/ }).first().click();
const dlg = page.locator('.el-dialog:visible').last();
await dlg.waitFor({ state: 'visible', timeout: 10000 });
await sleep(1000);

//信息区 sanity：通道=领导点评、被评人=郭靖
const infoTxt = await dlg.innerText('');
check('信息区显领导点评通道与郭靖', infoTxt.includes('领导点评') && infoTxt.includes('郭靖'));

const cardOf = (indkey) => dlg.locator('.gp-card').filter({ hasText: indkey }).first();
for (const [indkey, exp] of Object.entries(expectMap)) {
  const card = cardOf(indkey);
  await card.waitFor({ state: 'visible', timeout: 10000 });
  const enabledInputs = await card.locator('input:not([disabled])').count();
  check(`${STATE} ${indkey} 可录入控件数=${exp.enabled}`, enabledInputs === exp.enabled);
  const cardTxt = await card.innerText('');
  //展示槽（SHOWVALUEJSON）存在时卡片走"只读展示"回显行，不出"无槽位权限"空文案；
  //空集的可靠锚点=只看不填标签 + 零可录入控件（本测试床两指标 value 槽恒在展示清单内）
  const isViewOnly = cardTxt.includes('只看不填');
  check(`${STATE} ${indkey} 只看不填态=${exp.viewOnly}`, isViewOnly === exp.viewOnly);
}

await page.screenshot({ path: `e2e/f7-walk-b-${STATE}.png`, fullPage: false });

console.log(`\n===== F7 边界态二走查（${STATE}）=====`);
for (const [name, r] of results) console.log(`${r === 'OK' ? '✓' : '✗'} ${name}: ${r}`);
const failed = results.filter(([, r]) => r !== 'OK').length;
await sleep(800);
await browser.close();
process.exit(failed ? 1 : 0);
