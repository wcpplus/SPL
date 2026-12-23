import { chromium } from '@playwright/test';

/**
 * F3 加减分引擎·真机验收演示数据预置（一次性脚本，可重复跑=先清后建）。
 * 方案：走查_F3加减分演示（不定档）——评价组「目标考评」单单元自评，四挂接：
 *   业务得分(100%) + 师德底线(option 否→根组 setto 0=04 师德否决样)
 *   + 正向激励(number ≥1→根组 add +10) + 察访核验(option 发现问题→根组 add −3)；
 *   根组 CAPPLUS/CAPMINUS=5 由脚本末尾 SQL 提示（走 mysql 设，旧后端 PUT 不收 cap）。
 * 两人：张三(师德=否→总分 0+红签否决) / 李四(业务80+激励2+发现问题→80+5−3=82+对照注)。
 * 期望值在【新后端】生效——重启 8180 后用户点「运算」即见。
 */
const ACCOUNT = { loginname: 'sysadmin', password: '111111' };
const base = process.env.E2E_BASE || 'http://127.0.0.1:5173';
const API_BASE = process.env.E2E_API || 'http://192.168.31.43:8180/farm2/api';
const P = 'wt_f3_';

const browser = await chromium.launch({ headless: true,
  executablePath: 'C:\\Users\\macpl\\AppData\\Local\\ms-playwright\\chromium-1248\\chrome-win64\\chrome.exe' });
const page = await browser.newPage({ viewport: { width: 1560, height: 920 } });
const sleep = (ms) => page.waitForTimeout(ms);
const ok = (tag, r) => {
  const o = JSON.parse(r.text);
  if (o.code !== 1) { console.log('FAIL', tag, r.status, r.text.slice(0, 300)); process.exit(1); }
  return o;
};
const api = (method, url, body) => page.evaluate(async ({ m, u, b }) => {
  const token = sessionStorage.getItem('jwt') || '';
  const r = await fetch(u, {
    method: m, headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
    body: b ? JSON.stringify(b) : undefined,
  });
  return { status: r.status, text: await r.text() };
}, { m: method, u: API_BASE + url, b: body });
const idOf = (o) => (typeof o.data === 'string' ? o.data : (o.data?.id ?? o.msg));

/*---------- 登录 ----------*/
await page.goto(base + '/login');
await page.locator('input[placeholder="登录名"]').fill(ACCOUNT.loginname);
await page.locator('input[placeholder="登录密码"]').fill(ACCOUNT.password);
await page.getByRole('button', { name: '登录' }).first().click();
await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 20000 });
//R52 自动补齐默认开；本种子脚本沿用手工建卡流程，显式关偏好
await page.evaluate(() => localStorage.setItem('perf.tdata.autoFillUnits', '0'));

/*---------- 清旧（wt_f3_ 前缀，幂等重跑） ----------*/
const old = await api('POST', '/perfproject/query', { page: 1, pageSize: 100, rules: [{ key: 'PROKEY', value: P + '%', compara: 'LIKE' }] });
for (const p of (JSON.parse(old.text).data?.data || [])) { await api('DELETE', '/perfproject/' + p.ID); }
const oldInd = await api('POST', '/perfindicator/query', { page: 1, pageSize: 100, rules: [{ key: 'INDKEY', value: P + '%', compara: 'LIKE' }] });
for (const i of (JSON.parse(oldInd.text).data?.data || [])) { await api('DELETE', '/perfindicator/' + i.ID); }

/*---------- 方案骨架（API） ----------*/
const proj = ok('proj', await api('POST', '/perfproject', { name: '走查_F3加减分演示', prokey: P + 'demo', cycletype: '2', nograde: '1' }));
const projId = idOf(proj);
const design = JSON.parse((await api('GET', `/perfproject/${projId}/design`)).text).data;
const root = design.groups.find((g) => g.parentid === 'NONE');
const ev = ok('group', await api('POST', '/perfgroup', { projectid: projId, parentid: root.id, name: '目标考评', grpkey: 'wtf3eval', grouptype: '2' }));
const evId = idOf(ev);
await api('PUT', '/perfgroup/' + evId, { name: '目标考评', weight: 100, childaggr: 'weighted_sum' });
//P4-F0：票内汇总 ITEMAGG 在单元上（默认 weighted_sum 可省，显式带出版本意图）
ok('unit', await api('POST', '/perfeunit', { groupid: evId, name: '自评', unitkey: 'wtf3self', evaltype: '1', evalref: 'NONE', failsafe: '1', unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0', weight: 100, sortcode: 1 }));

/*---------- 四指标（业务承载+三规则载体） ----------*/
const numVal = (valuekey, name, scale = 2) => ({ valuekey, name, valuetype: '3', scale, minval: null, maxval: null, unit: null, options: [], exnames: null, isrequired: '0', inputtip: null, validlen: null });
const optVal = (valuekey, name, opts) => ({ valuekey, name, valuetype: '11', scale: 2, minval: null, maxval: null, unit: null, exnames: null, isrequired: '0', inputtip: null, validlen: null, options: opts.map(([label, value]) => ({ label, value, score: 0 })) });
const mkInd = async (indkey, name, values) => ok('ind:' + indkey, await api('POST', '/perfindicator', {
  indkey: P + indkey, name, targetid: 'NONE', typeIds: [], values, scoreformula: null,
}));
const indBiz = idOf(await mkInd('biz', '业务得分_F3走查', [numVal('score', '分值')]));
const indShide = idOf(await mkInd('shide', '师德底线_F3走查', [optVal('vc', '师德达标', [['否', 'opt_aaaaaaaa'], ['是', 'opt_bbbbbbbb']])]));
const indJili = idOf(await mkInd('jili', '正向激励_F3走查', [numVal('vn', '加分数', 1)]));
const indChafang = idOf(await mkInd('chafang', '察访核验_F3走查', [optVal('vc', '核验结果', [['发现问题', 'opt_aaaaaaaa'], ['未发现', 'opt_bbbbbbbb']])]));

/*---------- 挂接+权重+VETO 规则（POST 建、PUT 配规则） ----------*/
const attach = async (indId) => idOf(ok('gitem', await api('POST', '/perfgitem', { groupid: evId, indid: indId, dynamicadd: '0', weight: 0 })));
const giBiz = await attach(indBiz);
const giShide = await attach(indShide);
const giJili = await attach(indJili);
const giChafang = await attach(indChafang);
//业务 100 分承载
ok('w:biz', await api('PUT', '/perfgitem/' + giBiz, { weight: 100, dynamicadd: '0' }));
//师德否决：option 否 → 根组 setto 0（04 样）
ok('v:shide', await api('PUT', '/perfgitem/' + giShide, {
  weight: 0, dynamicadd: '0', veto: '1',
  vetojson: JSON.stringify({ trigger: { type: 'option', valueKey: 'vc', optValue: 'opt_aaaaaaaa' }, action: { scope: root.id, op: 'setto', value: 0 }, review: false }),
}));
//正向激励：number ≥1 → 根组 add +10
ok('v:jili', await api('PUT', '/perfgitem/' + giJili, {
  weight: 0, dynamicadd: '0', veto: '1',
  vetojson: JSON.stringify({ trigger: { type: 'number', valueKey: 'vn', min: 1 }, action: { scope: root.id, op: 'add', value: 10 }, review: false }),
}));
//察访核验：option 发现问题 → 根组 add −3
ok('v:chafang', await api('PUT', '/perfgitem/' + giChafang, {
  weight: 0, dynamicadd: '0', veto: '1',
  vetojson: JSON.stringify({ trigger: { type: 'option', valueKey: 'vc', optValue: 'opt_aaaaaaaa' }, action: { scope: root.id, op: 'add', value: -3 }, review: false }),
}));

/*---------- 测试数据（UI：人 + 样本） ----------*/
await page.goto(base + '/system/perfproject');
await sleep(1200);
const row = page.locator('.el-table__row').filter({ hasText: '走查_F3加减分演示' }).first();
await row.waitFor({ state: 'visible' });
await row.getByRole('button', { name: '设计' }).click();
await page.locator('.perf-design-drawer').waitFor({ state: 'visible' });
await sleep(800);
//选中评价组卡（测试抽屉作用域=当前组）
await page.locator('.group-tree .group-node-card').filter({ hasText: '目标考评' }).first().click();
await sleep(300);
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
/** 2026-11-04 起：先在「新增样本」身份小窗选单元创建，再行内直录 */
const createSample = async (dlg) => {
  await dlg.locator('.gt-card-add').click();
  const add = page.locator('.el-dialog:visible').filter({ hasText: '新增样本' }).last();
  await add.waitFor({ state: 'visible' });
  await add.locator('.el-select').first().click();
  await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').first().click();
  await add.getByRole('button', { name: '创建并录入' }).click();
  await add.waitFor({ state: 'hidden' });
};
/** 数值：行内数字框直录（gp-inline--num） */
const fillNum = async (dlg, fieldText, val) => {
  const input = dlg.locator('.gp-card__line').filter({ hasText: fieldText })
    .locator('.gp-inline--num input');
  await input.fill(String(val));
  await input.blur();
};
/** 选项：少选项（≤6）行内单选胶囊（gp-inline--opts） */
const fillOpt = async (dlg, fieldText, optLabel) => {
  await dlg.locator('.gp-card__line').filter({ hasText: fieldText })
    .locator('.gp-inline--opts .el-radio').filter({ hasText: optLabel }).first().click();
};
//张三：业务80 + 师德=否（触发否决）；激励0/察访未发现（不触发）
//李四：业务80 + 师德=是 + 激励2（+10 触发）+ 察访发现问题（−3 触发）→ 80+5−3=82
const tickets = [
  ['张三', async (dlg) => {
    await fillNum(dlg, '分值', 80);
    await fillOpt(dlg, '师德达标', '否');
    await fillNum(dlg, '加分数', 0);
    await fillOpt(dlg, '核验结果', '未发现');
  }],
  ['李四', async (dlg) => {
    await fillNum(dlg, '分值', 80);
    await fillOpt(dlg, '师德达标', '是');
    await fillNum(dlg, '加分数', 2);
    await fillOpt(dlg, '核验结果', '发现问题');
  }],
];
for (const [person, fill] of tickets) {
  await page.locator('.tdc-card').filter({ hasText: person }).getByRole('button', { name: '数据录入' }).click();
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '测试数据-' });
  await dlg.waitFor({ state: 'visible' });
  await createSample(dlg);
  await fill(dlg);
  await dlg.getByRole('button', { name: '存入测试数据' }).click();
  //单组窗附「事件记录」页后存完留窗，显式 ×关窗
  await dlg.locator('.el-dialog__headerbtn').click();
  await dlg.waitFor({ state: 'hidden' });
  await sleep(400);
}
console.log('SEED OK', { projId, evId, rootId: root.id, giShide, giJili, giChafang });
console.log('下一步（手工/AI 执行 SQL 设根组双线封顶 ±5）：');
console.log(`UPDATE perf_group SET CAPPLUS=5, CAPMINUS=5 WHERE ID='${root.id}';`);
await browser.close();
