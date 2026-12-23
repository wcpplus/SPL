import { chromium } from '@playwright/test';

/**
 * F6a 真机走查（headed，用户可见）：设计器三类组绿卡全链路。
 * 与 e2e 断言版分离，重在"肉眼可看的演示"——慢速步骤+关键节点停留截图。
 */
const ACCOUNT = { loginname: 'sysadmin', password: '111111' };
const base = process.env.E2E_BASE || 'http://127.0.0.1:5173';
const API_BASE = process.env.E2E_API || 'http://192.168.31.43:8180/farm2/api';
const P = 'wt_f6a_';

const browser = await chromium.launch({ headless: false,
  executablePath: 'C:\\Users\\macpl\\AppData\\Local\\ms-playwright\\chromium-1248\\chrome-win64\\chrome.exe' });
const page = await browser.newPage({ viewport: { width: 1560, height: 920 } });
const sleep = (ms) => page.waitForTimeout(ms);
const shot = (name) => page.screenshot({ path: `e2e/walk-${name}.png`, fullPage: false });

page.on('response', async (r) => {
  if (r.url().includes('/trycalc')) {
    const body = await r.text().catch(() => '');
    console.log('[trycalc]', r.status(), body.slice(0, 1200));
  }
});
const api = (method, url, body) => page.evaluate(async ({ m, u, b }) => {
  const token = sessionStorage.getItem('jwt') || '';
  const r = await fetch(u, {
    method: m, headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
    body: b ? JSON.stringify(b) : undefined,
  });
  return { status: r.status, text: await r.text() };
}, { m: method, u: API_BASE + url, b: body });
const j = (r) => JSON.parse(r.text);
const idOf = (o) => (typeof o.data === 'string' ? o.data : (o.data?.id ?? o.msg));

//登录
await page.goto(base + '/login');
await page.locator('input[placeholder="登录名"]').fill(ACCOUNT.loginname);
await page.locator('input[placeholder="登录密码"]').fill(ACCOUNT.password);
await page.getByRole('button', { name: '登录' }).first().click();
await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 20000 });
//R52 自动补齐默认开；本走查沿用手工建卡流程，显式关偏好
await page.evaluate(() => localStorage.setItem('perf.tdata.autoFillUnits', '0'));

//清旧数据（项目+指标）
const old = await api('POST', '/perfproject/query', { page: 1, pageSize: 100, rules: [{ key: 'PROKEY', value: P + '%', compara: 'LIKE' }] });
for (const p of (j(old).data?.data || [])) { await api('DELETE', '/perfproject/' + p.ID); }
const oldInd = await api('POST', '/perfindicator/query', { page: 1, pageSize: 100, rules: [{ key: 'INDKEY', value: P + '%', compara: 'LIKE' }] });
for (const i of (j(oldInd).data?.data || [])) { await api('DELETE', '/perfindicator/' + i.ID); }

//建项目（走 API 提速；演示重心在绿卡）
const proj = j(await api('POST', '/perfproject', { name: '走查_绿卡演示', prokey: P + 'demo', cycletype: '2', nograde: '1' }));
const projId = idOf(proj);
const design = j(await api('GET', `/perfproject/${projId}/design`)).data;
const root = design.groups.find((g) => g.parentid === 'NONE');
//结构：评价组（单指标 单元自评）+引用组（引走查源项目）
const src = j(await api('POST', '/perfproject', { name: '走查_引用源', prokey: P + 'src', cycletype: '2', nograde: '1' }));
const srcId = idOf(src);
await api('POST', '/perfgroupref', { groupid: '', refprojectid: srcId }).catch(() => undefined);
const evGroup = j(await api('POST', '/perfgroup', { projectid: projId, parentid: root.id, name: '服务对象评价', grpkey: 'wtserve', grouptype: '2', weight: 60 }));
const evId = idOf(evGroup);
const refGroup = j(await api('POST', '/perfgroup', { projectid: projId, parentid: root.id, name: '民主测评', grpkey: 'wtref', grouptype: '3', weight: 40 }));
const refId = idOf(refGroup);
//指标+挂接（数字值 score）
const ind = j(await api('POST', '/perfindicator', {
  indkey: P + 'work', name: '工作数量_走查',
  values: [{ valuekey: 'score', name: '分值', valuetype: '3', scale: 2, isrequired: '1' }],
}));
if (ind.code !== 1) { console.log('IND FAIL', ind.msg); process.exit(1); }
const indId = idOf(ind);
const gitem = j(await api('POST', '/perfgitem', { groupid: evId, indid: indId, dynamicadd: '0', weight: 100 }));
if (gitem.code !== 1) { console.log('GITEM FAIL', gitem.msg); process.exit(1); }
const gitemId = idOf(gitem);
const unit = j(await api('POST', '/perfeunit', { groupid: evId, name: '自评', unitkey: 'wtself', evaltype: '1', evalref: 'NONE', failsafe: '1', unitaggr: 'avg', anonymous: '0', weight: 100, sortcode: 1 }));
if (unit.code !== 1) { console.log('UNIT FAIL', unit.msg); process.exit(1); }
const refLine = await api('POST', '/perfgroupref', { groupid: refId, refprojectid: srcId, instaggr: 'last', missingpolicy: 'skip', weight: 100 });
//组权重（POST 不收 weight，走 PUT 补；name/childaggr 必填过校验）
const w1 = await api('PUT', '/perfgroup/' + evId, { name: '服务对象评价', weight: 60, childaggr: 'weighted_sum' });
console.log('PUT weight ev:', w1.status, w1.text.slice(0, 200));
const w2 = await api('PUT', '/perfgroup/' + refId, { name: '民主测评', weight: 40, childaggr: 'weighted_sum' });
console.log('PUT weight ref:', w2.status, w2.text.slice(0, 200));
console.log('fixture ready', { projId, evId, refId, gitemId });

/*---------- UI 走查 ----------*/
await page.goto(base + '/system/perfproject');
await sleep(1200);
const row = page.locator('.el-table__row').filter({ hasText: '走查_绿卡演示' }).first();
await row.waitFor({ state: 'visible' });
await row.getByRole('button', { name: '设计' }).click();
await page.locator('.perf-design-drawer').waitFor({ state: 'visible' });
await sleep(800);

//①展开测试抽屉（贴右把手，无遮罩）+添加被评人（项目共享）
await page.locator('.ptd-handle').click();
await page.locator('.tdc').waitFor({ state: 'visible' });
for (const person of ['张三', '李四']) {
  await page.locator('.tdc').getByRole('button', { name: /添加被评人/ }).click();
  const pDlg = page.locator('.el-dialog:visible').filter({ hasText: '添加被评人' });
  await pDlg.waitFor({ state: 'visible' });
  await pDlg.locator('.pp-form input').first().fill(person);
  await pDlg.getByRole('button', { name: '添加' }).click();
  await pDlg.waitFor({ state: 'hidden' });
  await sleep(400);
}
await shot('1-persons-created');

//②人卡「数据录入」=录本组测试样本（张三 80 / 李四 60）
await page.locator('.group-tree .group-node-card').filter({ hasText: '服务对象评价' }).first().click();
await sleep(300);
await page.locator('.ptd-handle').click();
await sleep(300);
for (const [person, score] of [['张三', 80], ['李四', 60]]) {
  await page.locator('.tdc-card').filter({ hasText: person }).getByRole('button', { name: '数据录入' }).click();
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '测试数据-' });
  await dlg.waitFor({ state: 'visible' });
  //2026-11-04 起：先在身份小窗建样本，数字值行内直录
  await dlg.locator('.gt-card-add').click();
  const add = page.locator('.el-dialog:visible').filter({ hasText: '新增样本' }).last();
  await add.waitFor({ state: 'visible' });
  await add.locator('.el-select').first().click();
  await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').first().click();
  await add.getByRole('button', { name: '创建并录入' }).click();
  await add.waitFor({ state: 'hidden' });
  const numInput = dlg.locator('.gp-card__line').filter({ hasText: '分值' })
    .locator('.gp-inline--num input');
  await numInput.fill(String(score));
  await numInput.blur();
  await dlg.getByRole('button', { name: '存入测试数据' }).click();
  //单组窗附「事件记录」页后存完留窗，显式 ×关窗
  await dlg.locator('.el-dialog__headerbtn').click();
  await dlg.waitFor({ state: 'hidden' });
  await sleep(500);
}
await shot('2-eval-two-tickets');

//③评价组运算+下钻
await page.locator('.tdc').getByRole('button', { name: /运 算|运算/ }).click();
await page.locator(".tdc-card").filter({ hasText: '张三' }).locator('.tdc-score-num').waitFor({ state: 'visible' });
await page.locator('.tdc-card').filter({ hasText: '张三' }).locator('.tdc-drill-toggle').click();
await sleep(300);
//R47：树默认全收缩，展开后截图才能看到单元/样本明细
await page.locator('.tdc-card').filter({ hasText: '张三' }).getByRole('button', { name: '全展开' }).click();
await sleep(400);
await shot('3-eval-result');

//④引用组绿卡：录引用分（张三 88/90 两实例；李四 缺失模拟）
await page.locator('.group-tree .group-node-card').filter({ hasText: '民主测评' }).first().click();
await sleep(700);
await page.locator('.ptd-handle').click();
await sleep(300);
await page.locator('.tdc-card').filter({ hasText: '张三' }).getByRole('button', { name: '数据录入' }).click();
const rdlg = page.locator('.el-dialog:visible').filter({ hasText: '引用分-' });
await rdlg.waitFor({ state: 'visible' });
await rdlg.locator('.tr-score-input input').first().fill('88');
await rdlg.getByRole('button', { name: '＋ 加实例' }).click();
await rdlg.locator('.tr-score-input input').nth(1).fill('90');
await rdlg.getByRole('button', { name: '存入测试数据' }).click();
//附事件记录页后存完留窗：显式 ×关窗（确认弹窗若出现点不到会被 catch 兜住）
await rdlg.locator('.el-dialog__headerbtn').click().catch(() => {});
await rdlg.waitFor({ state: 'hidden' }).catch(() => {});
await sleep(500);
await shot('4-ref-entered');

//⑤引用组运算（last=90）
await page.locator('.tdc').getByRole('button', { name: /运 算|运算/ }).click();
await sleep(1500);
await shot('5-ref-result');

//⑥根组：先看完整性预检（李四缺引用分）→强制运算→看 pending；再补数→满分
await page.locator('.group-tree .group-node-card').filter({ hasText: '总分' }).first().click();
await sleep(700);
await page.locator('.ptd-handle').click();
await sleep(300);
await page.locator('.tdc').getByRole('button', { name: /运 算|运算/ }).click();
await page.locator('.el-message-box').filter({ hasText: '测试数据不完整' }).waitFor({ state: 'visible' });
await shot('6-root-precheck');
await page.locator('.el-message-box').getByRole('button', { name: /强制运算/ }).click();
await sleep(1500);
await shot('7-root-forced-pending');
//补李四引用分（空数组=实例缺失，走 skip 策略→民主测评组分null→总分pending；填值演示完整）
await page.locator('.group-tree .group-node-card').filter({ hasText: '民主测评' }).first().click();
await sleep(600);
await page.locator('.ptd-handle').click();
await sleep(300);
await page.locator('.tdc-card').filter({ hasText: '李四' }).getByRole('button', { name: '数据录入' }).click();
const rdlg2 = page.locator('.el-dialog:visible').filter({ hasText: '引用分-' });
await rdlg2.waitFor({ state: 'visible' });
await rdlg2.locator('.tr-score-input input').first().fill('70');
await rdlg2.getByRole('button', { name: '存入测试数据' }).click();
//附事件记录页后存完留窗：显式 ×关窗
await rdlg2.locator('.el-dialog__headerbtn').click().catch(() => {});
await rdlg2.waitFor({ state: 'hidden' }).catch(() => {});
await sleep(500);
await page.locator('.group-tree .group-node-card').filter({ hasText: '总分' }).first().click();
await sleep(600);
await page.locator('.ptd-handle').click();
await sleep(300);
await page.locator('.tdc').getByRole('button', { name: /运 算|运算/ }).click();
await page.locator(".tdc-card").filter({ hasText: '张三' }).locator('.tdc-score-num').waitFor({ state: 'visible' });
await sleep(400);
await shot('8-root-final');

//⑦人档案窗+参数值窗露脸
await page.locator('.tdc-card').filter({ hasText: '张三' }).getByRole('button', { name: '编辑' }).click();
await sleep(700);
await shot('9-person-form');
await page.locator('.el-dialog:visible').filter({ hasText: '修改被评人' }).getByRole('button', { name: '取消' }).click();
await sleep(400);

console.log('WALKTHROUGH DONE');
await browser.close();
