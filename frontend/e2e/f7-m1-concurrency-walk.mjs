import { chromium } from '@playwright/test';
import { execFileSync } from 'node:child_process';

/**
 * F7 独立审查 M1 真机并发复演（审查余账①）：mock InOrder 只证调用顺序、不证真实 InnoDB 锁，
 * 本脚本在真机上把"共评开窗态重开带日期（reopen，锁序 C→W→E）"与"关窗（closeWindow，锁序 W→E）"
 * 同秒对撞多轮，断言零 1213 死锁、零 500、两请求均拿到确定性响应，且终态为合法终态之一。
 *
 * 对撞目标（2026-11-20 测试床实查选定，副作用最小）：
 *   周期 2026年下半年考核 / 协同工作组(GROUPTYPE=4) / 自评单元。
 *   - 同组"领导点评"窗常开 → 关自评窗非末窗，不触发共评末窗冻结；
 *   - PERF_SHARED_SCORE 全表空 → 冻结/解冻零行；
 *   - 黄蓉/系统管理员考核表在他单元仍有待评任务 → 关窗不推进考核表；
 *   - 前置把系统管理员待评任务临时置已关闭 → 关窗零未交票，零事件消息。
 * 每轮前置归位（窗口=开/黄蓉任务=已关闭），对撞后读终态；全部轮次结束复原基线指纹，
 * perf_audit 只追加保留（符合设计），sheet REVISION 归位。
 *
 * 运行：node e2e/f7-m1-concurrency-walk.mjs（在 frontend 目录；8180 后端须加载 M1 修复后代码）
 * 环境变量：E2E_BASE 站点地址（默认 http://127.0.0.1:5173）、E2E_API 后端（默认 http://127.0.0.1:8180/farm2/api）、
 *   E2E_CHROMIUM 本机 Chromium 路径、E2E_MYSQL mysql.exe 路径、E2E_ROUNDS 对撞轮数（默认 6）。
 * 前置：开发库 spl_trunk root/root；本脚本仅对指定 unit/etask/sheet 行读写，不碰其它数据。
 */
const BASE = process.env.E2E_BASE || 'http://127.0.0.1:5173';
const API = process.env.E2E_API || 'http://127.0.0.1:8180/farm2/api';
const MYSQL = process.env.E2E_MYSQL || 'D:\\database\\mysql57\\bin\\mysql.exe';
const ROUNDS = Number(process.env.E2E_ROUNDS || 6);

const CYCLE = '01a1f79339b57fc5b524edc1bf59f76c';
const UNIT = '01a1f477b65073f083def77cce98f5a4';   //协同工作/自评
const TARGET = '01a1f7939e7e71308fb376b83f5c0d45'; //黄蓉 协同自评任务（重开目标）
const ADMIN_TASK = '01a1f7939e7f714490bf33f5138f6017'; //系统管理员 协同自评任务（前置临时置关闭）
const TARGET_SHEET = '01a1f79339cb7aaaa3e68dc9e763ce7f'; //黄蓉考核表
const BASE_WINEND = '20261128235959';
const NEW_WINEND_D8 = '20261205';

function sql(statement) {
  return execFileSync(MYSQL, ['-h127.0.0.1', '-P3306', '-uroot', '-proot', '--raw', 'spl_trunk', '-N', '-B', '-e', statement],
    { encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim();
}

//登录拿 token（复用 UI 登录，密码加盐由前端完成）；token 可能为 jwt_auth||jwt_refresh，取前半
const browser = await chromium.launch({
  headless: true,
  executablePath: process.env.E2E_CHROMIUM
    || 'C:\\Users\\macpl\\AppData\\Local\\ms-playwright\\chromium-1248\\chrome-win64\\chrome.exe',
});
const page = await browser.newPage();
await page.goto(BASE + '/login');
await page.locator('input[placeholder="登录名"]').fill('sysadmin');
await page.locator('input[placeholder="登录密码"]').fill('111111');
await page.getByRole('button', { name: '登录' }).first().click();
await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 20000 });
const rawJwt = await page.evaluate(() => sessionStorage.getItem('jwt') || '');
const token = rawJwt.split('||')[0].replace(/[\r\n]/g, '');
await browser.close();
if (!token) { console.error('未取到 JWT'); process.exit(1); }

async function call(path, body) {
  const resp = await fetch(API + path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
    body: JSON.stringify(body),
  });
  const text = await resp.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /*保留原文*/ }
  return { status: resp.status, json, text };
}

//基线指纹快照
const baseline = {
  targetRevision: sql(`SELECT REVISION FROM PERF_SHEET WHERE ID='${TARGET_SHEET}'`),
};
console.log('基线：黄蓉考核表 REVISION =', baseline.targetRevision);

const results = [];
const check = (name, cond, extra) => { results.push([name, !!cond, extra]); };

//前置归位：窗口=开(基线截止日/清关窗时间)、黄蓉任务=已关闭、系统管理员任务=已关闭(避免关窗关它发事件)
function resetPre() {
  sql(`UPDATE PERF_CYCLE_WINDOW SET WSTATE='2', WINEND='${BASE_WINEND}', CLOSETIME=NULL WHERE CYCLEID='${CYCLE}' AND UNITID='${UNIT}'`);
  sql(`UPDATE PERF_ETASK SET TSTATE='4', REOPENFLAG='0', WARNED='0', NOTE=NULL WHERE ID='${TARGET}'`);
  sql(`UPDATE PERF_ETASK SET TSTATE='4', WARNED='0' WHERE ID='${ADMIN_TASK}'`);
}

let deadlockFree = true;
for (let round = 1; round <= ROUNDS; round++) {
  resetPre();
  //同秒对撞：reopen(带未来截止日) ∥ closeWindow
  const [reopen, close] = await Promise.all([
    call('/perfetask/reopen', { id: TARGET, reason: `f7 m1 并发复演 第${round}轮`, newWinEnd: NEW_WINEND_D8 }),
    call('/perfcycle/window/close', { cycleid: CYCLE, unitid: UNIT }),
  ]);
  const reopenBody = JSON.stringify(reopen.json ?? reopen.text);
  const closeBody = JSON.stringify(close.json ?? close.text);
  const deadlock = /1213|Deadlock|死锁/i.test(reopenBody + closeBody);
  const serverErr = reopen.status >= 500 || close.status >= 500;
  //FarmResponseResult 成功体 code=1（HTTP 状态码 200），非 200
  const reopenOk = reopen.status === 200 && reopen.json && String(reopen.json.code) === '1';
  const closeOk = close.status === 200 && close.json && String(close.json.code) === '1';
  if (deadlock || serverErr) deadlockFree = false;
  //终态读取
  const winState = sql(`SELECT CONCAT(WSTATE,'|',WINEND,'|',IFNULL(CLOSETIME,'NULL')) FROM PERF_CYCLE_WINDOW WHERE CYCLEID='${CYCLE}' AND UNITID='${UNIT}'`);
  const targetState = sql(`SELECT CONCAT(TSTATE,'|',REOPENFLAG) FROM PERF_ETASK WHERE ID='${TARGET}'`);
  console.log(`第${round}轮: reopen[${reopen.status}] ${reopenBody.slice(0, 60)} | close[${close.status}] ${closeBody.slice(0, 90)}`);
  console.log(`   终态 窗口=${winState} 目标任务=${targetState}`);
  check(`第${round}轮 零死锁`, !deadlock);
  check(`第${round}轮 零5xx`, !serverErr);
  check(`第${round}轮 reopen 成功`, reopenOk, reopenBody);
  check(`第${round}轮 close 确定性响应`, closeOk, closeBody);
  //合法终态二选一（两操作谁先谁后由并发时序决定，均自洽；两终态 WINEND 都已改为新截止日）：
  //终态Y=关窗先：重开把窗口救开→窗口开(2)+任务待评(1)；
  //终态X=重开先：任务重开为待评后关窗把它连同窗口一起关→窗口关(3)+任务已关(4)+REOPENFLAG=1
  const [ws, wend] = winState.split('|');
  const [ts, trflag] = targetState.split('|');
  const terminalY = ws === '2' && wend === NEW_WINEND_D8 + '235959' && ts === '1';
  const terminalX = ws === '3' && wend === NEW_WINEND_D8 + '235959' && ts === '4' && trflag === '1';
  check(`第${round}轮 终态合法(两终态之一)`, terminalX || terminalY, `窗口=${winState} 任务=${targetState}`);
}

//复原基线指纹
resetPre();
sql(`UPDATE PERF_ETASK SET TSTATE='1', REOPENFLAG='1', WARNED='0', NOTE=NULL WHERE ID='${ADMIN_TASK}'`);
if (baseline.targetRevision) {
  sql(`UPDATE PERF_SHEET SET REVISION=${baseline.targetRevision} WHERE ID='${TARGET_SHEET}'`);
}
const finalWin = sql(`SELECT CONCAT(WSTATE,'|',WINEND,'|',IFNULL(CLOSETIME,'NULL')) FROM PERF_CYCLE_WINDOW WHERE CYCLEID='${CYCLE}' AND UNITID='${UNIT}'`);
const finalTarget = sql(`SELECT CONCAT(TSTATE,'|',REOPENFLAG,'|',IFNULL(NOTE,'NULL')) FROM PERF_ETASK WHERE ID='${TARGET}'`);
const finalAdmin = sql(`SELECT CONCAT(TSTATE,'|',REOPENFLAG) FROM PERF_ETASK WHERE ID='${ADMIN_TASK}'`);
console.log('\n复原校验: 窗口=', finalWin, '(期望 2|' + BASE_WINEND + '|NULL)');
console.log('         黄蓉任务=', finalTarget, '(期望 4|0|NULL)');
console.log('         管理员任务=', finalAdmin, '(期望 1|1)');
check('复原 窗口归位', finalWin === `2|${BASE_WINEND}|NULL`);
check('复原 黄蓉任务归位', finalTarget === '4|0|NULL');
check('复原 管理员任务归位', finalAdmin === '1|1');

console.log('\n===== F7 M1 真机并发复演结果 =====');
let failed = 0;
for (const [name, ok, extra] of results) {
  if (!ok) failed++;
  console.log(`${ok ? '✓' : '✗'} ${name}${ok ? '' : '  << ' + (extra || '')}`);
}
console.log(failed === 0 ? `\n全部 ${results.length} 项通过，零 1213 死锁。` : `\n${failed} 项失败！`);
process.exit(failed ? 1 : 0);
