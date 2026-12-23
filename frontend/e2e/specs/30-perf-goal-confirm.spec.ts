import { test, expect, type Page } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { ACCOUNT } from '../helpers/env';
import { apiFetch } from '../helpers/api';
import { expectApiError, type TestAccount } from '../helpers/etask';
import { detailOf, type Row } from '../helpers/perfcycle';
import {
  createConfirmProject, startConfirmCycle, createBedAccount, linkManager,
  teardownConfirmBed, uniqueProkey, type ConfirmCycleBed,
} from '../helpers/confirmbed';

/**
 * F1b 目标确认真机端到端（spec30，D-66~D-74）。
 *
 * 十场景（serial 状态接力），全程 e2e_ 前缀专用项目+自建周期，afterAll 自清，不碰共享床：
 *  A 造床：双签项目（员工甲有上级/员工乙 NONE）+仅本人项目（员工丙），汇报链走 HR 真实接口
 *  B 员工甲本人签：一签后表仍停留待确认，待办列表该行消失
 *  C 非属主签他人表被服务端硬拒
 *  D 上级复核：双签齐考核表自动 1→2（NOT EXISTS 自动推进的表级前提）
 *  E NONE 无上级：复核端点拒绝（仅管理员强制可救）
 *  F 管理员强制确认：混合不存在 ID 时部分失败不连坐，真人表双签补齐进执行
 *  G 仅本人模式：员工自签即推进，MGR 位占位 1 且无复核时间
 *  H 知情卡硬隔离：员工可调本人端点、碰 admin 端点被拒；admin 旁路通、员工端点对 admin 拒
 *  I 改期护栏（过去日拒绝）+卡片四数与 confirmFilter 下钻行数对账
 *  J 管理端真机 UI：周期详情确认卡片→胶囊下钻→管理员知情卡
 *  K 周期级强制推进 + 推进后写操作全护栏
 *
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/30-perf-goal-confirm.spec.ts
 */

/** yyyyMMdd 工具（截止日用） */
function d8(offsetDays: number): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
}

/** 周期内按登录名定位考核表（keyword 命中 OBJKEY/OBJNAME，再精确收口） */
async function findSheet(page: Page, cycleId: string, login: string): Promise<Row> {
  const r = await apiFetch<Row>(page, 'POST', '/perfsheet/query', {
    cycleid: cycleId, keyword: login, page: 1, pagesize: 20,
  });
  const row = (r.data ?? []).find((x: Row) => x.OBJKEY === login);
  expect(row, `周期 ${cycleId} 内应存在 ${login} 的考核表`).toBeTruthy();
  return row!;
}

/**
 * 员工/上级视角查本人相关考核表（096 confirm-mine，ROLE-EMP 有权；
 * /perfsheet/query 是 081 管理员端点，员工 JWT 会被权限拦）。
 * scope=normal（默认绩效记录，CSTATE∈1~7，含未结束与已发布），签完字的表仍在本档，不再从列表消失。
 */
async function mineSheet(page: Page, sheetId: string): Promise<Row> {
  const r = await apiFetch<Row>(page, 'POST', '/perfsheet/confirm-mine', {
    scope: 'normal', page: 1, pagesize: 50,
  });
  const row = (r.data ?? []).find((x: Row) => x.ID === sheetId);
  expect(row, `confirm-mine(normal) 内应存在考核表 ${sheetId}`).toBeTruthy();
  return row!;
}

/** confirmFilter 单口径总行数（pagesize=1 只消费 totalSize） */
async function filterCount(page: Page, cycleId: string, confirmFilter: string): Promise<number> {
  const r = await apiFetch<Row>(page, 'POST', '/perfsheet/query', {
    cycleid: cycleId, confirmFilter, page: 1, pagesize: 1,
  });
  return r.totalSize ?? 0;
}

test.describe.serial('F1b 目标确认（双签/仅本人/强制/下钻/硬隔离 真机链路）', () => {
  const ts = Date.now();
  const emp1: TestAccount = { loginname: `e2e_cfm_e1_${ts}`, name: '确认员工甲', password: '111111' };
  const mgr1: TestAccount = { loginname: `e2e_cfm_m1_${ts}`, name: '确认上级甲', password: '111111' };
  const emp2: TestAccount = { loginname: `e2e_cfm_e2_${ts}`, name: '确认员工乙', password: '111111' };
  const emp3: TestAccount = { loginname: `e2e_cfm_e3_${ts}`, name: '仅本人员工丙', password: '111111' };

  let dualBed: ConfirmCycleBed;
  let selfBed: ConfirmCycleBed;
  let sheet1: Row;
  let sheet2: Row;
  let sheet3: Row;
  /**K 场景追加账号，并入双签床 afterAll 清理（purge HR 数据+删号）*/
  const cleanupAccounts: TestAccount[] = [];

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
  });

  test('A 造床：双签+仅本人两项目，汇报链，启动两周期', async ({ page }) => {
    //上级账号必须先建（HR 造链前置）
    await createBedAccount(page, mgr1.loginname, mgr1.name);
    await createBedAccount(page, emp1.loginname, emp1.name);
    await createBedAccount(page, emp2.loginname, emp2.name);
    await linkManager(page, emp1.loginname, mgr1.loginname);

    const dualProject = await createConfirmProject(page, {
      prokey: uniqueProkey('dual'), name: `E2E确认双签_${ts}`, needMgrConfirm: '1',
    });
    dualBed = await startConfirmCycle(page, dualProject, `E2E确认双签周期_${ts}`);

    await createBedAccount(page, emp3.loginname, emp3.name);
    const selfProject = await createConfirmProject(page, {
      prokey: uniqueProkey('self'), name: `E2E仅本人_${ts}`, needMgrConfirm: '0',
    });
    selfBed = await startConfirmCycle(page, selfProject, `E2E仅本人周期_${ts}`);

    //新 localuser 不在启动花名册内（perf100-bed 同范式）：启动后走补建端点造考核表，
    //F1b 接线保证 CSTATE=2 时补建表即待确认态，仅本人床同事务占位 MGR=1/时间 NULL
    await apiFetch(page, 'POST', '/perfsheet/create', {
      cycleid: dualBed.cycleId, logins: [emp1.loginname, emp2.loginname], exempttype: '0',
    });
    await apiFetch(page, 'POST', '/perfsheet/create', {
      cycleid: selfBed.cycleId, logins: [emp3.loginname], exempttype: '0',
    });

    sheet1 = await findSheet(page, dualBed.cycleId, emp1.loginname);
    sheet2 = await findSheet(page, dualBed.cycleId, emp2.loginname);
    sheet3 = await findSheet(page, selfBed.cycleId, emp3.loginname);

    //启动即待目标确认；甲有上级快照、乙无上级
    expect(sheet1.SSTATE).toBe('1');
    expect(sheet1.MGRKEY).toBe(mgr1.loginname);
    expect(sheet2.MGRKEY).toBe('NONE');
    expect(sheet1.SELFCONFIRM).toBe('0');

    //详情视图：快照两开关+统计随详情同返（扩2，零新端点）
    const dualDetail = await detailOf(page, dualBed.cycleId);
    expect(dualDetail.cycle.needConfirm).toBe(true);
    expect(dualDetail.cycle.needMgrConfirm).toBe(true);
    expect(dualDetail.confirmStats, '需确认周期必带 confirmStats').toBeTruthy();
    const selfDetail = await detailOf(page, selfBed.cycleId);
    expect(selfDetail.cycle.needMgrConfirm).toBe(false);
  });

  test('B 员工甲本人签：一签不推进，默认绩效记录档该行仍在', async ({ page }) => {
    await uiLogin(page, emp1);
    const mineBefore = await apiFetch<Row>(page, 'POST', '/perfsheet/confirm-mine', {
      scope: 'normal', page: 1, pagesize: 50,
    });
    expect((mineBefore.data ?? []).some((r: Row) => r.ID === sheet1.ID)).toBe(true);

    await apiFetch(page, 'POST', `/perfsheet/${sheet1.ID}/confirm`);

    sheet1 = await mineSheet(page, sheet1.ID);
    expect(sheet1.SELFCONFIRM).toBe('1');
    expect(sheet1.SELFCONFIRMTIME, '本人签字时间必须落库').toBeTruthy();
    expect(sheet1.MGRCONFIRM).toBe('0');
    expect(sheet1.SSTATE, '双签缺上级复核，表停留待确认').toBe('1');

    //normal 档按周期状态筛选而非待办状态，签完字行不消失，待办强度改由行标签与 SSTATE 置顶表达
    const mineAfter = await apiFetch<Row>(page, 'POST', '/perfsheet/confirm-mine', {
      scope: 'normal', page: 1, pagesize: 50,
    });
    const signedRow = (mineAfter.data ?? []).find((r: Row) => r.ID === sheet1.ID);
    expect(signedRow, '本人签字后默认绩效记录档仍应保留该行').toBeTruthy();
    expect(signedRow?.CSTATE, '行富化周期态（CSTATE=2 目标确认中）').toBe('2');
  });

  test('C 非属主签他人表被拒', async ({ page }) => {
    //员工甲不是员工乙的属主也不是其上级
    const msg = await expectApiError(page, 'POST', `/perfsheet/${sheet2.ID}/confirm`);
    expect(msg.length, '失败必须带友好原因').toBeGreaterThan(0);
  });

  test('D 上级复核后双签齐，考核表自动 1→2', async ({ page }) => {
    await uiLogin(page, mgr1);
    const mine = await apiFetch<Row>(page, 'POST', '/perfsheet/confirm-mine', {
      scope: 'normal', page: 1, pagesize: 50,
    });
    expect((mine.data ?? []).some((r: Row) => r.ID === sheet1.ID)).toBe(true);

    await apiFetch(page, 'POST', `/perfsheet/${sheet1.ID}/mgrconfirm`);

    sheet1 = await mineSheet(page, sheet1.ID);
    expect(sheet1.MGRCONFIRM).toBe('1');
    expect(sheet1.MGRCONFIRMTIME, '复核时间必须落库（区别于仅本人占位）').toBeTruthy();
    expect(sheet1.SSTATE, '双签齐自动推进到执行中').toBe('2');
  });

  test('E 无上级（NONE）复核端点拒绝', async ({ page }) => {
    await uiLogin(page);
    const msg = await expectApiError(page, 'POST', `/perfsheet/${sheet2.ID}/mgrconfirm`);
    expect(msg.length).toBeGreaterThan(0);
  });

  test('F 管理员强制确认：部分失败不连坐，真人表补齐双签', async ({ page }) => {
    const ghostId = `e2e_cfm_ghost_${ts}`;
    const r = await apiFetch<{ total: number; succeeded: number; items: Array<{ unitId: string; success: boolean }> }>(
      page, 'POST', '/perfsheet/force-confirm', { ids: [sheet2.ID, ghostId] });
    expect(r.total).toBe(2);
    expect(r.succeeded).toBe(1);
    const ghost = r.items.find((i) => i.unitId === ghostId);
    expect(ghost?.success).toBe(false);

    sheet2 = await findSheet(page, dualBed.cycleId, emp2.loginname);
    expect(sheet2.SELFCONFIRM).toBe('1');
    expect(sheet2.MGRCONFIRM).toBe('1');
    expect(sheet2.SSTATE, '管理员代置双签后自动推进').toBe('2');
  });

  test('G 仅本人模式：员工自签即推进，上级位占位无时间', async ({ page }) => {
    await uiLogin(page, emp3);
    await apiFetch(page, 'POST', `/perfsheet/${sheet3.ID}/confirm`);

    sheet3 = await mineSheet(page, sheet3.ID);
    expect(sheet3.SELFCONFIRM).toBe('1');
    expect(sheet3.MGRCONFIRM, '仅本人模式启动即占位 1').toBe('1');
    expect(sheet3.MGRCONFIRMTIME ?? null, '占位不等于复核，时间恒 null').toBeNull();
    expect(sheet3.SSTATE, '本人一签即推进').toBe('2');

    //已推进表复核端点硬拦
    await uiLogin(page);
    await expectApiError(page, 'POST', `/perfsheet/${sheet3.ID}/mgrconfirm`);
  });

  test('H 知情卡双端点硬隔离（096 员工 / 081 管理员）', async ({ page }) => {
    //员工视角：本人端点通，admin 旁路被点码拦
    await uiLogin(page, emp3);
    const own = await apiFetch<Row>(page, 'GET', `/perfsheet/${sheet3.ID}/confirm-scheme`);
    expect(own.header.mgrMode, '仅本人周期知情卡头部 mgrMode=false').toBe(false);
    await expectApiError(page, 'GET', `/perfsheet/admin/${sheet3.ID}/confirm-scheme`);

    //管理员视角：admin 旁路通（无属主条），员工端点属主校验仍拦
    await uiLogin(page);
    const adminView = await apiFetch<Row>(page, 'GET', `/perfsheet/admin/${sheet1.ID}/confirm-scheme`);
    expect(adminView.header.mgrMode).toBe(true);
    await expectApiError(page, 'GET', `/perfsheet/${sheet1.ID}/confirm-scheme`);

    //树形分区：根=聚合组（grouptype=1），评价组（grouptype=2）挂其下且指标提为组级直属
    expect(adminView.sections.length).toBeGreaterThan(0);
    const root = adminView.sections[0];
    expect(root.grouptype).toBe('1');
    const evalNode = root.children[0];
    expect(evalNode.grouptype).toBe('2');
    expect(evalNode.gitems.length).toBeGreaterThan(0);
    //单元只承载评价人，不再挂指标；指标值槽随组级 gitem 出一次
    expect(evalNode.units[0].gitems).toBeUndefined();
    expect(evalNode.gitems[0].values.length).toBeGreaterThan(0);
  });

  test('I 改期护栏 + 卡片统计与下钻四口径对账', async ({ page }) => {
    const newDeadline = d8(5);
    await apiFetch(page, 'POST', '/perfcycle/confirm-deadline', {
      cycleId: dualBed.cycleId, deadline: newDeadline,
    });
    const changed = await detailOf(page, dualBed.cycleId);
    expect(changed.cycle.confirmdeadline).toBe(newDeadline);

    //过去日期硬拒
    await expectApiError(page, 'POST', '/perfcycle/confirm-deadline', {
      cycleId: dualBed.cycleId, deadline: d8(-1),
    });

    //三胶囊+特殊处理数与 query confirmFilter 行数严格同口径
    const detail = await detailOf(page, dualBed.cycleId);
    const stats = detail.confirmStats;
    expect(await filterCount(page, dualBed.cycleId, 'due')).toBe(stats.dueTotal);
    expect(await filterCount(page, dualBed.cycleId, 'done')).toBe(stats.doneCount);
    expect(await filterCount(page, dualBed.cycleId, 'pending')).toBe(stats.pendingCount);
    expect(await filterCount(page, dualBed.cycleId, 'exempt')).toBe(stats.exemptCount);
    //甲乙两张表已完成，done 至少为 2
    expect(stats.doneCount).toBeGreaterThanOrEqual(2);
  });

  test('J 管理端真机 UI：确认卡片→胶囊下钻→管理员知情卡', async ({ page }) => {
    await page.goto('/system/perfcycle');
    //最新周期默认 CTIME DESC 在首屏；行内点详情
    const cycleRow = page.locator('.el-table__row', { hasText: dualBed.cycleName }).first();
    await cycleRow.getByRole('button', { name: '详情' }).click();

    const detailDialog = page.locator('.el-dialog:visible', { hasText: '周期详情' }).first();
    await expect(detailDialog).toBeVisible();
    //确认卡片在周期管理 tab，三胶囊+特殊处理口径齐活（标题带模式后缀，用包含匹配）
    await expect(detailDialog).toContainText('目标确认');
    await expect(detailDialog).toContainText('应确认');
    await expect(detailDialog).toContainText('已完成');
    await expect(detailDialog).toContainText('待确认');

    //点应确认胶囊开下钻（应确认恒≥2 不为 0；预设口径进标题）
    await detailDialog.locator('.pcc-chip', { hasText: '应确认' }).click();
    const drill = page.locator('.el-dialog:visible', { hasText: '确认下钻·应确认' }).first();
    await expect(drill).toBeVisible();
    await expect(drill.locator('.el-table__row').first()).toBeVisible();

    //首行知情卡：admin 旁路打开，无签字按钮（管理员只读）
    await drill.locator('.el-table__row').first().getByRole('button', { name: '知情卡' }).click();
    const scheme = page.locator('.el-dialog:visible', { hasText: '目标确认知情卡' }).first();
    await expect(scheme).toBeVisible();
    await expect(scheme.getByRole('button', { name: '确认目标' })).toHaveCount(0);
    await expect(scheme.getByRole('button', { name: '复核确认' })).toHaveCount(0);
    //统一折叠树必须真渲染（防组件名解析失败导致考核内容空白的回归）：组行+单元行+指标叶子
    await expect(scheme.locator('.cst-row').first()).toBeVisible();
    await expect(scheme.locator('.csu-row').first()).toBeVisible();
    await expect(scheme.locator('.csu-leaf').first()).toBeVisible();
    await scheme.getByRole('button', { name: '关 闭' }).click();
    await expect(scheme).toBeHidden();

    await drill.getByRole('button', { name: '取消' }).click();
    await expect(drill).toBeHidden();
    await detailDialog.getByRole('button', { name: '取消' }).click();
    await expect(detailDialog).toBeHidden();
  });

  test('K 强制推进=代齐待确认签位再推进，推进后写操作全护栏', async ({ page }) => {
    //方案 A：再造一名未确认员工并补建表，制造真实的待确认人
    const emp4: TestAccount = {
      loginname: `e2e_cfm_e4_${ts}`, name: '强制推进代签丁', password: '111111',
    };
    await createBedAccount(page, emp4.loginname, emp4.name);
    await apiFetch(page, 'POST', '/perfsheet/create', {
      cycleid: dualBed.cycleId, logins: [emp4.loginname], exempttype: '0',
    });
    const pendingSheet = await findSheet(page, dualBed.cycleId, emp4.loginname);
    expect(pendingSheet.SSTATE).toBe('1');
    expect(pendingSheet.SELFCONFIRM).toBe('0');
    expect(await filterCount(page, dualBed.cycleId, 'pending')).toBeGreaterThan(0);

    await apiFetch(page, 'POST', '/perfcycle/confirm-advance', { cycleId: dualBed.cycleId });
    const advanced = await detailOf(page, dualBed.cycleId);
    expect(advanced.cycle.cstate).toBe('3');

    //代签生效：两签位补齐、表自动进执行中，卡片待确认归零（不再有"人还挂待确认"的半吊子状态）
    const forced = await findSheet(page, dualBed.cycleId, emp4.loginname);
    expect(forced.SELFCONFIRM).toBe('1');
    expect(forced.MGRCONFIRM).toBe('1');
    expect(forced.SSTATE).toBe('2');
    expect(advanced.confirmStats.pendingCount).toBe(0);
    const pendingId = forced.ID;

    //非目标确认中：改期拒（直抛端点信封 code=0）
    await expectApiError(page, 'POST', '/perfcycle/confirm-deadline', {
      cycleId: dualBed.cycleId, deadline: d8(9),
    });
    //批量端点信封恒 code=1，护栏失败体现在 items 明细（部分失败不连坐的同一机制）
    const fr = await apiFetch<{
      items: Array<{ unitId: string; success: boolean; error?: string }>;
    }>(page, 'POST', '/perfsheet/force-confirm', { ids: [pendingId] });
    expect(fr.items[0].success).toBe(false);
    expect(fr.items[0].error ?? '').toContain('周期');
    //只读统计仍随详情返回（卡片保展示）
    expect(advanced.confirmStats).toBeTruthy();

    //emp4 的清理并入双签床 afterAll（purge HR 数据+删号）
    cleanupAccounts.push(emp4);
  });

  test.afterAll(async ({ browser }) => {
    const page = await browser.newPage();
    try {
      await uiLogin(page, ACCOUNT);
      await teardownConfirmBed(page, dualBed, [emp1, mgr1, emp2, ...cleanupAccounts]).catch((e) =>
        console.log('双签床清理失败：', (e as Error).message));
      await teardownConfirmBed(page, selfBed, [emp3]).catch((e) =>
        console.log('仅本人床清理失败：', (e as Error).message));
    } finally {
      await page.close();
    }
  });
});
