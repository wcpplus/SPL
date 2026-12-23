/**
 * F3-3 M5 百人性能压测床（D-58 阈值：取票 P95≤800ms、单人重算 P95≤500ms、SQL 不随人口线性增长）。
 *
 * 隔离原则：perf100_ 前缀专用项目/周期/账号，与共享 e2e 测试床（2026年下半年考核）完全隔离；
 * 一个项目不允许两个活动周期（assertNoActiveCycle），故独立建项目，测完 teardown 全量可逆清理。
 *
 * 四阶段（同床分两次测量，用同一张票在 1 人→100 人两个时刻的 SQL 条数证明不随行数线性增长）：
 *   node e2e/perf100-bed.mjs init      建项目/方案/周期/窗 + perf100_01 一人一表一附件票（2 文件）
 *   node e2e/perf100-bed.mjs measure small   小床基线（1 张考核表）
 *   node e2e/perf100-bed.mjs grow      补到 100 人（补建同事务自动物化任务），另给 02~05 存附件草稿
 *   node e2e/perf100-bed.mjs measure full    大床实测（100 张考核表）
 *   node e2e/perf100-bed.mjs teardown  停删周期（顺带验证删周期释放 PERF_SCORE 注册）→删项目→删号
 *
 * 前置：5173 dev server、8180 后端在运行；mysql 客户端可用（见 MYSQL_BIN）。
 * 环境变量：E2E_BASE（前端，默认 127.0.0.1:5173）、E2E_API（后端，默认 helpers/env.ts 同值）、
 *           E2E_CHROMIUM、MYSQL_BIN。
 */
import { chromium } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { writeFileSync, mkdirSync } from 'node:fs';
import { dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const BASE = process.env.E2E_BASE || 'http://127.0.0.1:5173';
const API_BASE = process.env.E2E_API || 'http://192.168.31.43:8180/farm2/api';
const MYSQL_BIN = process.env.MYSQL_BIN || 'D:/database/mysql57/bin/mysql.exe';
const CHROMIUM = process.env.E2E_CHROMIUM
  || 'C:\\Users\\macpl\\AppData\\Local\\ms-playwright\\chromium-1248\\chrome-win64\\chrome.exe';

const PREFIX = 'perf100_';
const PROKEY = PREFIX + 'demo';
const PROJECT_NAME = 'perf100 百人压测项目';
const CYCLE_NAME = 'perf100 百人压测周期';
const PASSWORD = '111111';
const USER_COUNT = 100;
const SAMPLE_DRAFT_USERS = 5; // perf100_01..05 各存 1 张含 2 附件的草稿票
const TICKET_TIMING_N = 30;
const RECALC_TIMING_N = 20;
const SQL_SAMPLE_TICKET_N = 5;
const SQL_SAMPLE_RECALC_N = 3;

const ADMIN = { loginname: 'sysadmin', password: PASSWORD };
const loginOf = (i) => `${PREFIX}${String(i).padStart(2, '0')}`;

/*-------------------------------- 基础设施 --------------------------------*/

function mysql(sql) {
  return execFileSync(MYSQL_BIN, ['-uroot', '-proot', 'spl_trunk', '-BNe', sql], {
    encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'],
  }).trim();
}

async function launch() {
  const browser = await chromium.launch({ headless: true, executablePath: CHROMIUM });
  const page = await browser.newPage({ viewport: { width: 1560, height: 920 } });
  return { browser, page };
}

async function uiLogin(page, account) {
  await page.evaluate(() => sessionStorage.clear()).catch(() => undefined);
  await page.goto(BASE + '/login');
  await page.locator('input[placeholder="登录名"]').fill(account.loginname);
  await page.locator('input[placeholder="登录密码"]').fill(account.password);
  await page.getByRole('button', { name: '登录' }).first().click();
  await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 20000 });
}

/** 同源 fetch 封装（自动带浏览器会话 token）；业务码非 1 直接抛错 */
async function api(page, method, url, body) {
  const out = await page.evaluate(async ({ base, m, u, b }) => {
    const token = sessionStorage.getItem('jwt') || '';
    const r = await fetch(base + u, {
      method: m,
      headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
      body: b ? JSON.stringify(b) : undefined,
    });
    return { status: r.status, text: await r.text() };
  }, { base: API_BASE, m: method, u: url, b: body });
  let json;
  try { json = JSON.parse(out.text); } catch { throw new Error(`${method} ${url} 非 JSON 响应：${out.text.slice(0, 200)}`); }
  if (json.code !== 1) { throw new Error(`${method} ${url} 失败：${json.msg ?? out.text.slice(0, 200)}`); }
  return json.data;
}

/**
 * 创建类接口取 ID：FarmResponseResult(code, String) 重载会把字符串 ID 装进 msg（data=null），
 * 与 f3-demo-seed 的 idOf 同口径，先 data 字符串、再 data.id、最后 msg。
 */
async function apiId(page, method, url, body) {
  const out = await page.evaluate(async ({ base, m, u, b }) => {
    const token = sessionStorage.getItem('jwt') || '';
    const r = await fetch(base + u, {
      method: m,
      headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
      body: b ? JSON.stringify(b) : undefined,
    });
    return { status: r.status, text: await r.text() };
  }, { base: API_BASE, m: method, u: url, b: body });
  const json = JSON.parse(out.text);
  if (json.code !== 1) { throw new Error(`${method} ${url} 失败：${json.msg ?? out.text.slice(0, 200)}`); }
  if (typeof json.data === 'string') { return json.data; }
  return json.data?.id ?? json.msg;
}

/** multipart 上传（绩效专属附件端点）；bytes 跨 evaluate 边界转 number[] */
async function uploadFile(page, name, bytes) {
  const body = await page.evaluate(async ({ base, name, bytes }) => {
    const token = sessionStorage.getItem('jwt') || '';
    const fd = new FormData();
    fd.append('file', new Blob([new Uint8Array(bytes)], { type: 'application/octet-stream' }), name);
    const r = await fetch(base + '/perfetask/attachment/upload', {
      method: 'POST', headers: { token }, body: fd,
    });
    return r.json();
  }, { base: API_BASE, name, bytes: Array.from(bytes) });
  if (body.code !== 1) { throw new Error('附件上传失败：' + (body.msg ?? 'unknown')); }
  return body.data;
}

const percentile = (xs, p) => {
  const s = [...xs].sort((a, b) => a - b);
  return s[Math.min(s.length - 1, Math.ceil(p * s.length) - 1)];
};
const round1 = (n) => Math.round(n * 10) / 10;

/*-------------------------------- 资源解析 --------------------------------*/

async function findProject(page) {
  const r = await api(page, 'POST', '/perfproject/query', {
    page: 1, pageSize: 10, rules: [{ key: 'PROKEY', value: PROKEY, compara: '=' }],
  });
  return (r?.data ?? [])[0];
}

async function findCycle(page) {
  const r = await api(page, 'POST', '/perfcycle/query', { page: 1, pageSize: 10 });
  return (r?.data ?? []).find((c) => c.NAME === CYCLE_NAME);
}

async function listPrefixUsers(page) {
  const all = [];
  for (let pageNo = 1; ; pageNo++) {
    const r = await api(page, 'POST', '/localuser/query', {
      page: pageNo, pageSize: 200,
      rules: [{ key: 'LOGINNAME', value: PREFIX + '%', compara: 'LIKE' }],
    });
    all.push(...(r.data ?? []));
    if (all.length >= (r.total ?? all.length) || !(r.data ?? []).length) { break; }
  }
  return all;
}

async function createUser(page, loginname, name) {
  await api(page, 'POST', '/localuser', { loginname, name, state: '1', type: '1' });
}

async function removePrefixUsers(page) {
  const users = await listPrefixUsers(page);
  for (const u of users) {
    await api(page, 'DELETE', '/localuser/' + u.ID).catch((e) => console.log('删号失败（忽略）：', e.message));
  }
  return users.length;
}

/** 指标库独立于项目，删项目不级联指标定义，按 INDKEY 前缀单独清（须在项目删除、挂接解除后） */
async function removePrefixIndicators(page) {
  const r = await api(page, 'POST', '/perfindicator/query', {
    page: 1, pageSize: 100,
    rules: [{ key: 'INDKEY', value: PREFIX + '%', compara: 'LIKE' }],
  });
  for (const ind of r.data ?? []) {
    await api(page, 'DELETE', '/perfindicator/' + ind.ID)
      .catch((e) => console.log('删指标失败（忽略）：', e.message));
  }
  return (r.data ?? []).length;
}

/*-------------------------------- init --------------------------------*/

async function cmdInit() {
  const { browser, page } = await launch();
  try {
    await uiLogin(page, ADMIN);

    //幂等：残留先清（周期→项目→账号）
    const oldProject = await findProject(page);
    if (oldProject) {
      console.log('发现残留项目，先清理…');
      const oldCycle = await findCycle(page);
      if (oldCycle) {
        await api(page, 'POST', '/perfcycle/stop', { cycleid: oldCycle.ID, reason: 'perf100 重跑清理' }).catch(() => undefined);
        await api(page, 'DELETE', '/perfcycle/' + oldCycle.ID).catch(() => undefined);
      }
      await api(page, 'DELETE', '/perfproject/' + oldProject.ID);
    }
    await removePrefixIndicators(page);
    await removePrefixUsers(page);

    //1. 项目 + 组骨架（对齐 f3-demo-seed 已验证可过启动校验的最小形态）
    const projectId = await apiId(page, 'POST', '/perfproject', {
      name: PROJECT_NAME, prokey: PROKEY, cycletype: '2', nograde: '1',
    });
    const design = await api(page, 'GET', `/perfproject/${projectId}/design`);
    const root = design.groups.find((g) => g.parentid === 'NONE');
    const groupId = await apiId(page, 'POST', '/perfgroup', {
      projectid: projectId, parentid: root.id, name: '压测评价组',
      grpkey: PREFIX + 'grp', grouptype: '2',
    });
    await api(page, 'PUT', '/perfgroup/' + groupId, {
      name: '压测评价组', weight: 100, childaggr: 'weighted_sum',
    });
    const unitId = await apiId(page, 'POST', '/perfeunit', {
      groupid: groupId, name: '自评', unitkey: PREFIX + 'self',
      evaltype: '1', evalref: 'NONE', failsafe: '1', unitaggr: 'avg',
      itemagg: 'weighted_sum', anonymous: '0', weight: 100, sortcode: 1,
    });

    //2. 两指标：数字计分（权重 100）+ 附件（权重 0 不计分，白名单 doc/docx/pdf）
    const numVal = {
      valuekey: 'score', name: '评分', valuetype: '3', scale: 0, minval: 0, maxval: 100,
      unit: '分', options: [], exnames: null, isrequired: '1', inputtip: null, validlen: null,
    };
    const fileVal = {
      valuekey: 'files', name: '附件材料', valuetype: '7', scale: null, minval: null, maxval: null,
      unit: null, options: [], exnames: 'doc,docx,pdf', isrequired: '1', inputtip: null, validlen: null,
    };
    const indNumId = await apiId(page, 'POST', '/perfindicator', {
      indkey: PREFIX + 'num', name: '压测评分项', targetid: 'NONE',
      typeIds: [], values: [numVal], scoreformula: null,
    });
    const indFileId = await apiId(page, 'POST', '/perfindicator', {
      indkey: PREFIX + 'file', name: '压测附件项', targetid: 'NONE',
      typeIds: [], values: [fileVal], scoreformula: null,
    });
    const giNum = await apiId(page, 'POST', '/perfgitem', { groupid: groupId, indid: indNumId, dynamicadd: '0', weight: 0 });
    const giFile = await apiId(page, 'POST', '/perfgitem', { groupid: groupId, indid: indFileId, dynamicadd: '0', weight: 0 });
    await api(page, 'PUT', '/perfgitem/' + giNum, { weight: 100, dynamicadd: '0' });

    //3. 发布（PUB-6：草稿项目不能启动周期）后启动周期（服务端强制校验，过不了会直接报错）
    await api(page, 'POST', '/perfproject/' + projectId + '/publish', {});
    const started = await api(page, 'POST', '/perfcycle/start', {
      projectid: projectId, name: CYCLE_NAME, begindate: '20261101', enddate: '20261231',
    });
    const cycleId = started.cycleId;
    console.log('周期已启动 =', cycleId);

    //4. 首人 + 考核表，再建窗→开窗物化（开窗前补建不物化，故先建表后开窗）
    await createUser(page, loginOf(1), '压测员工01');
    await api(page, 'DELETE', '/caches/clear', ['USER_MENUS_FRAME']).catch(() => undefined);
    const created = await api(page, 'POST', '/perfsheet/create', {
      cycleid: cycleId, logins: [loginOf(1)], exempttype: '0',
    });
    console.log('首表补建 =', JSON.stringify(created));

    const detail = await api(page, 'GET', '/perfcycle/' + cycleId);
    const win = (detail.windows ?? []).find((w) => w.unitId === unitId);
    if (!win.wstate) {
      await api(page, 'POST', '/perfcycle/window', {
        cycleid: cycleId, unitid: unitId, winbegin: '20261101', winend: '20261231',
      });
    }
    const advanced = await api(page, 'POST', '/perfcycle/advance', { cycleid: cycleId, unitid: unitId });
    console.log('开窗物化 =', JSON.stringify(advanced));

    //5. 首人登录：传 2 附件 + 数字分，存草稿（静态行 NONE 协议）
    const gFileId = await seedSampleDraft(page, cycleId, 1);
    if (gFileId !== giFile) { throw new Error(`方案附件挂接 ${gFileId} 与创建 ID ${giFile} 不一致`); }
    const ticket = await ownTicket(page, cycleId, loginOf(1));
    const metas = ticket.items?.find((i) => i.gitemId === gFileId)?.rows[0]?.fileMetas?.files ?? [];
    if (metas.length !== 2) { throw new Error('首票附件回显期望 2，实际 ' + metas.length); }
    console.log('INIT OK：首票附件回显', metas.length, '个；unitId=', unitId, 'gitemFile=', giFile);
  } finally {
    await browser.close();
  }
}

/**
 * 抽样员工：登录→查本人待评票→查方案（新票无票行时 /ticket.items 为空，挂接结构以 /scheme 为准）
 * →传 2 附件→存草稿（数字项 80 分、附件项 2 文件，两个挂接各一条 item，均为静态 NONE 行）。
 * 返回附件挂接 ID 供回显核对。
 */
async function seedSampleDraft(page, cycleId, idx) {
  await uiLogin(page, { loginname: loginOf(idx), password: PASSWORD });
  const ticket = await ownTicket(page, cycleId, loginOf(idx));
  const scheme = await api(page, 'GET', '/perfetask/' + ticket.etaskId + '/scheme');
  const findGitem = (valuetype) => scheme.gitems.find((g) =>
    (g.values ?? []).some((v) => v.valuetype === valuetype));
  const gNum = findGitem('3');
  const gFile = findGitem('7');
  if (!gNum || !gFile) { throw new Error('方案缺数字/附件挂接，无法播种草稿'); }
  const f1 = await uploadFile(page, `perf100_${idx}_a.doc`, Buffer.from(`perf100 bed file A ${idx}`));
  const f2 = await uploadFile(page, `perf100_${idx}_b.doc`, Buffer.from(`perf100 bed file B ${idx}`));
  await api(page, 'POST', '/perfetask/draft', {
    etaskId: ticket.etaskId,
    //带最新 etag 过乐观锁（重跑时票行已存在，null etag 会被"内容已在他处修改"拦）
    etag: ticket.etag ?? null,
    items: [
      { gitemId: gNum.gitemId, indkey: gNum.indkey, rows: [{ dynId: 'NONE', values: { score: 80 } }] },
      { gitemId: gFile.gitemId, indkey: gFile.indkey, rows: [{ dynId: 'NONE', values: { files: [f1.id, f2.id] } }] },
    ],
    dynRows: [],
  });
  return gFile.gitemId;
}

async function ownTicket(page, cycleId, loginname) {
  //员工无 /perfetask/query 点码，本人待办走 /perfetask/mine（spec27/28 同范式），再按周期过滤
  const r = await api(page, 'POST', '/perfetask/mine', { scope: 'todo', page: 1, pagesize: 50 });
  const mine = (r.data ?? []).filter((x) => x.CYCLEID === cycleId && x.TSTATE === '1' && x.RATERKEY !== 'NONE');
  if (!mine.length) { throw new Error(`${loginname} 在目标周期无待评票`); }
  return api(page, 'GET', '/perfetask/' + mine[0].ID + '/ticket');
}

/*-------------------------------- grow --------------------------------*/

async function cmdGrow() {
  const { browser, page } = await launch();
  try {
    await uiLogin(page, ADMIN);
    const project = await findProject(page);
    if (!project) { throw new Error('压测项目不存在，先跑 init'); }
    const cycle = await findCycle(page);
    if (!cycle) { throw new Error('压测周期不存在，先跑 init'); }
    //1. 补建剩余账号（已存在跳过）
    const existed = new Set((await listPrefixUsers(page)).map((u) => u.LOGINNAME));
    const fresh = [];
    for (let i = 2; i <= USER_COUNT; i++) {
      const name = loginOf(i);
      if (!existed.has(name)) {
        await createUser(page, name, '压测员工' + String(i).padStart(2, '0'));
        fresh.push(name);
      }
    }
    console.log(`新增账号 ${fresh.length} 个`);
    if (fresh.length) {
      const r = await api(page, 'POST', '/perfsheet/create', {
        cycleid: cycle.ID, logins: fresh, exempttype: '0',
      });
      console.log('批量补建 =', JSON.stringify(r));
    }

    //2. 抽样 02~05 各存附件草稿（注册行凑到 10 个文件，模拟真实附件密度）
    for (let i = 2; i <= SAMPLE_DRAFT_USERS; i++) {
      await seedSampleDraft(page, cycle.ID, i);
      console.log('附件草稿已存 =', loginOf(i));
    }

    //3. 规模核对（抽样播种后当前是员工会话，query 点码须切回管理员）
    await uiLogin(page, ADMIN);
    const sheets = await api(page, 'POST', '/perfsheet/query', { cycleid: cycle.ID, page: 1, pagesize: 500 });
    const etasks = await api(page, 'POST', '/perfetask/query', {
      rules: [{ key: 'CYCLEID', value: cycle.ID, compara: '=' }], page: 1, pageSize: 500,
    });
    const registe = mysql("SELECT COUNT(*) FROM farm2_resource_file_registe WHERE TYPE='PERF_SCORE'");
    console.log(`GROW OK：考核表 ${sheets.data.length} 张，任务 ${etasks.data.length} 条，PERF_SCORE 注册行 ${registe} 行`);
  } finally {
    await browser.close();
  }
}

/*-------------------------------- measure --------------------------------*/

/**
 * SQL 计数走 digest 摘要表（非 history_long 环形缓冲：本机缓冲仅 1000 且有后台噪声会丢事件）。
 * 窗口前 TRUNCATE 归零，窗口后按归一化 SQL 形态读 COUNT_STAR——同形态语句天然聚合计数，
 * 每调用条数=合计/N；后台零星噪声呈现 COUNT_STAR=1 的杂项形态，不影响目标表计数。
 */
function psEnsureDigest() {
  mysql(`UPDATE performance_schema.setup_consumers SET ENABLED='YES'
         WHERE NAME='events_statements_summary_by_digest'`);
}
function psResetDigest() {
  mysql('TRUNCATE TABLE performance_schema.events_statements_summary_by_digest');
}
function psDigestRows() {
  const out = execFileSync(MYSQL_BIN, [
    '-uroot', '-proot', 'spl_trunk', '-BNe',
    `SELECT DIGEST_TEXT, COUNT_STAR FROM performance_schema.events_statements_summary_by_digest
     WHERE SCHEMA_NAME='spl_trunk' AND DIGEST_TEXT IS NOT NULL`,
  ], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim();
  if (!out) { return []; }
  return out.split('\n').map((line) => {
    const tab = line.lastIndexOf('\t');
    return { digest: line.slice(0, tab), count: Number(line.slice(tab + 1)) };
  });
}

function classifySql(rows, calls) {
  const sum = (re) => rows.filter((r) => re.test(r.digest)).reduce((a, r) => a + r.count, 0);
  const perCall = (n) => Math.round((n / calls) * 100) / 100;
  const total = rows.reduce((a, r) => a + r.count, 0);
  return {
    calls,
    totalPerCall: perCall(total),
    perfOrFilesPerCall: perCall(sum(/perf_|farm2_resource_file/i)),
    perfScorePerCall: perCall(sum(/perf_score/i)),
    perfEtaskPerCall: perCall(sum(/perf_etask/i)),
    registePerCall: perCall(sum(/farm2_resource_file_registe/i)),
    resourceFilePerCall: perCall(sum(/farm2_resource_file(?!_registe)/i)),
    shapes: rows.filter((r) => /perf_|farm2_resource_file/i.test(r.digest))
      .map((r) => ({ count: r.count, perCall: perCall(r.count), digest: r.digest.slice(0, 120) })),
  };
}

async function cmdMeasure(phase) {
  const { browser, page } = await launch();
  try {
    await uiLogin(page, ADMIN);
    const cycle = await findCycle(page);
    if (!cycle) { throw new Error('压测周期不存在，先跑 init'); }
    const project = await findProject(page);
    const design = await api(page, 'GET', `/perfproject/${project.ID}/design`);
    const giFile = design.gitems.find((g) => g.indkey === PREFIX + 'file').id;

    const sheets = await api(page, 'POST', '/perfsheet/query', { cycleid: cycle.ID, page: 1, pagesize: 500 });
    const etasks = await api(page, 'POST', '/perfetask/query', {
      rules: [{ key: 'CYCLEID', value: cycle.ID, compara: '=' }], page: 1, pageSize: 500,
    });
    const sampleSheet = sheets.data.find((s) => s.OBJKEY === loginOf(1));
    const sampleTask = etasks.data.find((t) => t.RATERKEY === loginOf(1) && t.TSTATE === '1');
    if (!sampleSheet || !sampleTask) { throw new Error('抽样票/考核表缺失'); }

    //员工会话：取票计时（页面内 performance.now，不含跨进程开销）
    await uiLogin(page, { loginname: loginOf(1), password: PASSWORD });
    const ticketMs = await page.evaluate(async ({ base, id, n }) => {
      const token = sessionStorage.getItem('jwt') || '';
      const one = async () => {
        const t0 = performance.now();
        const r = await fetch(base + '/perfetask/' + id + '/ticket', { headers: { token } });
        if (!r.ok) { throw new Error('取票 HTTP ' + r.status); }
        await r.json();
        return performance.now() - t0;
      };
      await one(); //热身（连接/缓存预热剔除）
      const xs = [];
      for (let i = 0; i < n; i++) { xs.push(await one()); }
      return xs;
    }, { base: API_BASE, id: sampleTask.ID, n: TICKET_TIMING_N });

    //取票 SQL 条数窗口（digest 归零→N 次同形态调用→按归一化语句汇总）
    psEnsureDigest();
    psResetDigest();
    await page.evaluate(async ({ base, id, n, token }) => {
      for (let i = 0; i < n; i++) {
        const r = await fetch(base + '/perfetask/' + id + '/ticket', { headers: { token } });
        await r.json();
      }
    }, {
      base: API_BASE, id: sampleTask.ID, n: SQL_SAMPLE_TICKET_N,
      token: await page.evaluate(() => sessionStorage.getItem('jwt') || ''),
    });
    const ticketSql = classifySql(psDigestRows(), SQL_SAMPLE_TICKET_N);

    //管理员会话：重算计时
    await uiLogin(page, ADMIN);
    const recalcMs = await page.evaluate(async ({ base, sheetId, n }) => {
      const token = sessionStorage.getItem('jwt') || '';
      const one = async () => {
        const t0 = performance.now();
        const r = await fetch(base + '/perfsheet/' + sheetId + '/recalc', { method: 'POST', headers: { token } });
        if (!r.ok) { throw new Error('重算 HTTP ' + r.status); }
        await r.json();
        return performance.now() - t0;
      };
      await one();
      const xs = [];
      for (let i = 0; i < n; i++) { xs.push(await one()); }
      return xs;
    }, { base: API_BASE, sheetId: sampleSheet.ID, n: RECALC_TIMING_N });

    //重算 SQL 条数窗口（digest 重新归零）
    psResetDigest();
    await page.evaluate(async ({ base, sheetId, n, token }) => {
      for (let i = 0; i < n; i++) {
        const r = await fetch(base + '/perfsheet/' + sheetId + '/recalc', { method: 'POST', headers: { token } });
        await r.json();
      }
    }, {
      base: API_BASE, sheetId: sampleSheet.ID, n: SQL_SAMPLE_RECALC_N,
      token: await page.evaluate(() => sessionStorage.getItem('jwt') || ''),
    });
    const recalcSql = classifySql(psDigestRows(), SQL_SAMPLE_RECALC_N);

    const report = {
      phase, measuredAt: new Date().toISOString(),
      population: { sheets: sheets.data.length, etasks: etasks.data.length, sampleGitem: giFile },
      ticket: {
        n: TICKET_TIMING_N,
        p50Ms: round1(percentile(ticketMs, 0.5)),
        p95Ms: round1(percentile(ticketMs, 0.95)),
        maxMs: round1(Math.max(...ticketMs)),
        thresholdMs: 800,
        pass: percentile(ticketMs, 0.95) <= 800,
        sql: ticketSql,
      },
      recalc: {
        n: RECALC_TIMING_N,
        p50Ms: round1(percentile(recalcMs, 0.5)),
        p95Ms: round1(percentile(recalcMs, 0.95)),
        maxMs: round1(Math.max(...recalcMs)),
        thresholdMs: 500,
        pass: percentile(recalcMs, 0.95) <= 500,
        sql: recalcSql,
      },
    };
    const out = here + '/report/perf100-' + phase + '.json';
    mkdirSync(dirname(out), { recursive: true });
    writeFileSync(out, JSON.stringify(report, null, 2));
    console.log(JSON.stringify(report, null, 2));
    console.log('报告已写 =', out);
    //审查 L7：阈值只报告不拦截会让 CI/人工只看退出码漏判，超标即非零退出
    if (!report.ticket.pass || !report.recalc.pass) {
      throw new Error('性能阈值未达标：取票 P95=' + report.ticket.p95Ms + 'ms / 重算 P95=' + report.recalc.p95Ms + 'ms');
    }
  } finally {
    await browser.close();
  }
}

/*-------------------------------- teardown --------------------------------*/

async function cmdTeardown() {
  const { browser, page } = await launch();
  try {
    await uiLogin(page, ADMIN);
    const registeBefore = mysql("SELECT COUNT(*) FROM farm2_resource_file_registe WHERE TYPE='PERF_SCORE'");
    const cycle = await findCycle(page);
    //本床注册基线：删周期前先数清属于本床票行的注册，teardown 后必须精确归零（共享床数据不在此口径）
    const bedRegBefore = cycle
      ? Number(mysql(`SELECT COUNT(*) FROM farm2_resource_file_registe WHERE TYPE='PERF_SCORE'
          AND APPID IN (SELECT ID FROM perf_score WHERE CYCLEID='${cycle.ID}')`))
      : 0;
    if (cycle) {
      await api(page, 'POST', '/perfcycle/stop', { cycleid: cycle.ID, reason: 'perf100 压测结束清理' }).catch((e) =>
        console.log('停周期失败（继续删）：', e.message));
      await api(page, 'DELETE', '/perfcycle/' + cycle.ID);
      console.log('周期已删除 =', cycle.ID);
    }
    const project = await findProject(page);
    if (project) {
      await api(page, 'DELETE', '/perfproject/' + project.ID);
      console.log('项目已删除 =', project.ID);
    }
    const indN = await removePrefixIndicators(page);
    const userN = await removePrefixUsers(page);
    await api(page, 'DELETE', '/caches/clear', ['USER_MENUS_FRAME']).catch(() => undefined);
    //digest 采集器恢复 MySQL 默认（启用态），仅清空累计摘要，不改变实例配置
    mysql('TRUNCATE TABLE performance_schema.events_statements_summary_by_digest');

    const registeAfter = mysql("SELECT COUNT(*) FROM farm2_resource_file_registe WHERE TYPE='PERF_SCORE'");
    const residualSheets = mysql("SELECT COUNT(*) FROM perf_sheet WHERE ID LIKE '" + PREFIX + "%' OR CYCLEID IN "
      + "(SELECT ID FROM perf_cycle WHERE NAME='" + CYCLE_NAME + "')");
    const expectedAfter = Number(registeBefore) - bedRegBefore;
    const summary = {
      usersRemoved: userN,
      indicatorsRemoved: indN,
      bedRegistrations: { before: bedRegBefore, expectedAfter: 0 },
      registePerfScore: { before: Number(registeBefore), after: Number(registeAfter), expectedAfter },
      residualSheets: Number(residualSheets),
    };
    console.log(JSON.stringify(summary, null, 2));
    //审查 L7：teardown 必须自证干净——本床注册精确全释放（总数恰降 bedRegBefore）、考核表零残留；
    //不满足即非零退出，防止"清理失败但脚本成功"
    if (summary.residualSheets !== 0 || Number(registeAfter) !== expectedAfter) {
      throw new Error('teardown 残留异常：' + JSON.stringify(summary));
    }
  } finally {
    await browser.close();
  }
}

/*-------------------------------- 入口 --------------------------------*/

const [, , cmd, arg] = process.argv;
try {
  if (cmd === 'init') { await cmdInit(); }
  else if (cmd === 'grow') { await cmdGrow(); }
  else if (cmd === 'measure') { await cmdMeasure(arg || 'unknown'); }
  else if (cmd === 'teardown') { await cmdTeardown(); }
  else {
    console.log('用法：node e2e/perf100-bed.mjs <init|grow|measure <small|full>|teardown>');
    process.exit(1);
  }
} catch (e) {
  console.error('perf100-bed 失败：', e.message);
  process.exit(1);
}
