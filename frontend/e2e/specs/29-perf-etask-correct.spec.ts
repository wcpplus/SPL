import { test, expect, type Page } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { apiFetch } from '../helpers/api';
import { detailOf, windowByUnit, type Row } from '../helpers/perfcycle';
import {
  type TestAccount,
  myMine, unitRaters,
  adminReopen, adminReassign, adminClose,
  expectApiError, etaskById, queryReopenFlagged, getTicket,
} from '../helpers/etask';
import { scoreDialog, footerButton, submitWithFallback, hasFilledValue }
  from '../helpers/scoreDialog';
import {
  createConfirmProject, startConfirmCycle, createBedAccount, uniqueProkey,
  teardownConfirmBed, type ConfirmCycleBed,
} from '../helpers/confirmbed';

/**
 * F3-4 管理员任务纠错真机端到端（点码 090：统一重开/任务改派/人工关闭 + 考核表再关闭）。
 *
 * 2026-12 改造为自带舞台型：双环评组各带一个本人开窗单元，empA/empB 各持本人票，
 * A 段真实关闭单元 A 的窗复刻定格场景，不再依赖共享测试床的双开窗单元。
 * 场景（serial 状态接力）：
 *  A 关窗定格准备：empA 票随关窗 TSTATE 1→4（CLOSESOURCE=1）
 *  B 补评特许交票：/reopen（无原因验 NOTE 置 NULL）→员工 /mine 可见（S1 锁点）→真实提交清标记
 *  C 返工转草稿：源态 2 /reopen 带原因 →票行 submitted=0、员工面黄色「重开说明」→重新提交
 *  D 关窗改派：/reassign 给 empB →任务归一待评+特许随迁，旧人 /mine 消失、新人见继承草稿（S1 端到端）
 *  E 改派后重新提交：新人提交已交草稿票成功（afterCommit 重算不阻塞，黄金值归单测）
 *  F 人工关闭：/close 置 CLOSESOURCE=2 →086 集合编辑自动通道被点名拒绝 →手动 /reopen 可救回
 *  G 再关闭拦截：有待评票时 /perfsheet/{id}/reclose 被原子硬校拒绝（放行路径归 PerfSheetRecloseTest）
 *  H 待再关闭角标：detail.progress.reopenCnt 计数 + reopenFlag=1 钻取查询命中
 *  I 管理员只读查看：admin/ticket、admin/scheme 旁路属主（093），员工角色调 admin 端点被拒
 *  J 开窗期待评票操作列（D-65）：查看+更多下拉，两个改派同收纳；API 验开窗过户 REOPENFLAG=0
 *
 * 原 D-62 同组双单元兄弟拦截用例移除：自带床每组一个单元不满足前置，该守卫由 PerfEtaskCorrectTest 单测硬覆盖。
 * SQL 谓词分层：NOT EXISTS/原子 NOT IN/标记清零等谓词语义归后端单测，本 spec 锁服务编排与 HTTP 契约。
 *
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/29-perf-etask-correct.spec.ts
 */

const REOPEN_REASON = 'spec29 自动化：请按新要求返工';
const CLOSE_REASON = 'spec29 自动化：本期无需填写';

/** 相对今天的 yyyyMMdd 日期 */
function d8(offsetDays = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
}

test.describe.serial('F3-4 管理员任务纠错（090 十场景真机链路，自带床）', () => {
  const prokey = uniqueProkey('corr');
  let empA: TestAccount;
  let empB: TestAccount;
  /** 全新第三方账号，任何单元都无票，避免撞键预检抢先于兄弟守卫触发 */
  let empC: TestAccount;

  let bed: ConfirmCycleBed | null = null;
  /** 关窗单元（WSTATE 2→3）与保开窗单元（含组名/单元名，供 J 用例 UI 双锚定位） */
  let closedUnit: Row;
  let openUnit: Row;
  /** empA 在关窗单元的主票（B/C/D 接力）；empB 在开窗单元的票（F 人工关闭） */
  let tA = '';
  let tB = '';
  /** 主票所属考核表（G 再关闭） */
  let sheetA = '';
  let cycleId = '';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
  });

  test('A 准备：双组双单元自带床→挂票→真实关窗定格', async ({ page }) => {
    //第一组（confirmbed 默认：环评组+本人单元+数字评分指标，windjson 开窗节奏）
    const projectBed = await createConfirmProject(page, {
      prokey,
      name: `纠错验收_${prokey}`,
      needMgrConfirm: '0',
      needConfirm: '0',
      windjson: '{"start":"D-30","end":"D+10"}',
    });

    //第二环评组+本人 B 单元（同指标挂接，同样开窗节奏）
    const design0 = await apiFetch<{ groups: Row[] }>(page, 'GET', `/perfproject/${projectBed.projectId}/design`);
    const root = design0.groups.find((g) => g.parentid === 'NONE' || g.PARENTID === 'NONE')!;
    const groupBId = await apiFetch<{ id: string } | string>(page, 'POST', '/perfgroup', {
      projectid: projectBed.projectId, parentid: root.id, name: '纠错二组',
      grpkey: prokey + '_g2', grouptype: '2',
    }).then((r) => (typeof r === 'string' ? r : r.id));
    //根组下两个子组权重和须=100，两组各 50（组内单元/挂接仍各占 100）
    await apiFetch(page, 'PUT', '/perfgroup/' + groupBId, {
      name: '纠错二组', weight: 50, childaggr: 'weighted_sum',
    });
    await apiFetch(page, 'PUT', '/perfgroup/' + projectBed.groupId, {
      name: '确认评价组', weight: 50, childaggr: 'weighted_sum',
    });
    const unitBId = await apiFetch<{ id: string } | string>(page, 'POST', '/perfeunit', {
      groupid: groupBId, name: '本人B', unitkey: prokey + '_u2',
      evaltype: '1', evalref: 'NONE', failsafe: '1',
      unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0', weight: 100, sortcode: 1,
      windjson: '{"start":"D-30","end":"D+10"}',
    }).then((r) => (typeof r === 'string' ? r : r.id));
    const gitemBId = await apiFetch<{ id: string } | string>(page, 'POST', '/perfgitem', {
      groupid: groupBId, indid: projectBed.indicatorId, dynamicadd: '0', weight: 0,
    }).then((r) => (typeof r === 'string' ? r : r.id));
    await apiFetch(page, 'PUT', '/perfgitem/' + gitemBId, { weight: 100, dynamicadd: '0' });

    const cycleBed = await startConfirmCycle(page, projectBed, `纠错周期_${prokey}`, d8(-30), d8(15));
    bed = cycleBed;
    cycleId = cycleBed.cycleId;

    empA = await createBedAccount(page, prokey + 'a', '纠错甲');
    empB = await createBedAccount(page, prokey + 'b', '纠错乙');
    empC = await createBedAccount(page, prokey + 'c', '纠错丙');

    //两人进花名册（本人型票随开窗物化到各自登录名）
    await apiFetch(page, 'POST', '/perfsheet/create', {
      cycleid: cycleId, logins: [empA.loginname, empB.loginname], exempttype: '0',
    });

    //两单元推进到开窗中
    for (const uid of [cycleBed.unitId, unitBId]) {
      await apiFetch(page, 'POST', '/perfcycle/advance', { cycleid: cycleId, unitid: uid });
    }
    const detail0 = await detailOf(page, cycleId);
    const winA = windowByUnit(detail0, cycleBed.unitId)!;
    const winB = windowByUnit(detail0, unitBId)!;
    expect([winA.wstate, winB.wstate], '两单元均应开窗中 WSTATE=2').toEqual(['2', '2']);
    closedUnit = { ...winA, groupName: '确认评价组', unitName: '本人' };
    openUnit = { ...winB, groupName: '纠错二组', unitName: '本人B' };

    //取回两人的本人票
    const mine = await apiFetch<Row>(page, 'POST', '/perfetask/query', {
      rules: [{ key: 'CYCLEID', value: cycleId, compara: '=' }],
      page: 1, pageSize: 200,
    });
    const tARow = (mine.data ?? []).find((t: Row) => t.UNITID === cycleBed.unitId && t.RATERKEY === empA.loginname);
    const tBRow = (mine.data ?? []).find((t: Row) => t.UNITID === unitBId && t.RATERKEY === empB.loginname);
    expect(tARow && tBRow, '两账号各应有一张本人待评票').toBeTruthy();
    tA = String(tARow!.ID);
    tB = String(tBRow!.ID);
    sheetA = String(tARow!.SHEETID);

    //真实关窗 A：未交测试票随定格 1→4
    const r = await apiFetch<Row>(page, 'POST', '/perfcycle/window/close', {
      cycleid: cycleId, unitid: closedUnit.unitId,
    });
    expect(r.closed).toBe(true);

    const after = await detailOf(page, cycleId);
    expect(windowByUnit(after, closedUnit.unitId)?.wstate).toBe('3');
    const closedTicket = await etaskById(page, cycleId, tA);
    expect(closedTicket?.TSTATE).toBe('4');
    expect(String(closedTicket?.CLOSESOURCE ?? '')).toBe('1');
  });

  test('B 补评：无原因重开→员工登录可见可交→提交清特许标记', async ({ page }) => {
    //不传原因：服务端 trimToNull 显式清 NOTE
    await adminReopen(page, tA, null);
    let row = await etaskById(page, cycleId, tA);
    expect(row?.TSTATE).toBe('1');
    expect(row?.REOPENFLAG).toBe('1');
    expect(row?.SUBMITTIME ?? '').toBe('');
    expect(row?.NOTE ?? null).toBeNull();

    //S1 锁点：关窗重开后员工本人 /mine 必须看到该票（/mine 默认只收 TSTATE=1）
    await uiLogin(page, empA);
    const todos = await myMine(page);
    expect(todos.some((t) => t.ID === tA)).toBe(true);

    //真实 UI 填写并提交（三档降值重试，关窗态凭 REOPENFLAG 获交票资格）
    await page.goto('/system/perfetask');
    await page.locator('.farm2-data-table .el-table__row').first()
      .getByRole('button', { name: '评分' }).click();
    const dlg = scoreDialog(page);
    await dlg.waitFor({ state: 'visible' });
    await submitWithFallback(page, dlg);

    await uiLogin(page);
    row = await etaskById(page, cycleId, tA);
    expect(row?.TSTATE).toBe('2');
    //提交成功 clearSubmitFlags：特许标记清零，角标不残留
    expect(row?.REOPENFLAG).toBe('0');
  });

  test('C 返工：已交票带原因重开→票转草稿+黄色重开说明→重新提交', async ({ page }) => {
    await adminReopen(page, tA, REOPEN_REASON);
    let row = await etaskById(page, cycleId, tA);
    expect(row?.TSTATE).toBe('1');
    expect(row?.REOPENFLAG).toBe('1');
    expect(String(row?.NOTE ?? '')).toContain('spec29');

    //员工面 NOTE 三语义：重开特许票显黄色「重开说明」而非红色退票
    await uiLogin(page, empA);
    //getTicket 带属主硬校，必须员工本人会话调用；票行转草稿（源态 2 返工：SUBMITTED 1→0）
    const ticket = await getTicket(page, tA);
    const submittedRows = (ticket.items ?? []).flatMap((it) => it.rows).filter((r) => r.submitted === '1');
    expect(submittedRows.length, '返工后不应残留已交票行').toBe(0);

    await page.goto('/system/perfetask');
    const listRow = page.locator('.farm2-data-table .el-table__row').first();
    await expect(listRow.locator('.etask-note')).toContainText('重开说明');
    await listRow.getByRole('button', { name: '评分' }).click();
    const dlg = scoreDialog(page);
    await dlg.waitFor({ state: 'visible' });
    await expect(dlg.locator('.el-alert--warning').filter({ hasText: '重开说明' })).toBeVisible();

    //重新提交回态 2，为 D 准备已交源票
    await submitWithFallback(page, dlg);
    await uiLogin(page);
    row = await etaskById(page, cycleId, tA);
    expect(row?.TSTATE).toBe('2');
  });

  test('D 关窗任务改派：归一待评+特许随迁，旧人消失新人继承（S1 端到端）', async ({ page }) => {
    //empB 仅挂在开窗单元，关窗单元无其票，不撞 uk
    await adminReassign(page, tA, empB.loginname);
    const row = await etaskById(page, cycleId, tA);
    expect(row?.RATERKEY).toBe(empB.loginname);
    expect(row?.TSTATE).toBe('1');
    //关窗改派：新人拿特许交票资格（D-34 标记随迁），关闭来源复位定格口径
    expect(row?.REOPENFLAG).toBe('1');
    expect(row?.CLOSESOURCE).toBe('1');
    expect(row?.SUBMITTIME ?? '').toBe('');

    //旧人 /mine 消失
    await uiLogin(page, empA);
    const oldTodos = await myMine(page, 'all');
    expect(oldTodos.some((t) => t.ID === tA)).toBe(false);

    //新人 /mine 可见，且继承的草稿内容原样可编辑（按关窗单元名定位 tA 所在行）
    await uiLogin(page, empB);
    const newTodos = await myMine(page);
    expect(newTodos.some((t) => t.ID === tA)).toBe(true);
    await page.goto('/system/perfetask');
    const tARow = page.locator('.farm2-data-table .el-table__row')
      .filter({ hasText: String(closedUnit.unitName) }).first();
    await tARow.getByRole('button', { name: '评分' }).click();
    const dlg = scoreDialog(page);
    await dlg.waitFor({ state: 'visible' });
    expect(await hasFilledValue(dlg), '改派后新人应看到继承的已填草稿内容').toBe(true);
    await footerButton(dlg, /关\s*闭/).click();
    await dlg.waitFor({ state: 'hidden' });
  });

  test('E 新人提交继承票：草稿转已交，重算 afterCommit 不阻塞', async ({ page }) => {
    await uiLogin(page, empB);
    await page.goto('/system/perfetask');
    const tARow = page.locator('.farm2-data-table .el-table__row')
      .filter({ hasText: String(closedUnit.unitName) }).first();
    await tARow.getByRole('button', { name: '评分' }).click();
    const dlg = scoreDialog(page);
    await dlg.waitFor({ state: 'visible' });
    await submitWithFallback(page, dlg);

    await uiLogin(page);
    const row = await etaskById(page, cycleId, tA);
    expect(row?.TSTATE).toBe('2');
    expect(row?.REOPENFLAG).toBe('0');
  });

  test('F 人工关闭：CLOSESOURCE=2 自动通道不恢复，手动重开可救', async ({ page }) => {
    await adminClose(page, tB, CLOSE_REASON);
    let row = await etaskById(page, cycleId, tB);
    expect(row?.TSTATE).toBe('4');
    expect(row?.CLOSESOURCE).toBe('2');
    expect(row?.REOPENFLAG).toBe('0');
    expect(String(row?.NOTE ?? '')).toContain('spec29');

    //086 集合编辑自动通道：reopenByIds 带 CLOSESOURCE='1' 过滤，整笔点名回滚（无假成功）
    const msg = await expectApiError(page, 'POST', '/perfetask/assign',
      await assignBodyWithRater(page, tB, empB.loginname));
    expect(msg).toContain('人工关闭任务未自动恢复');

    //手动纠错通道可救人工关闭票（双轨语义：专用 /reopen 不带 CLOSESOURCE 谓词）
    await adminReopen(page, tB, null);
    row = await etaskById(page, cycleId, tB);
    expect(row?.TSTATE).toBe('1');
  });

  test('G 再关闭硬校：有待评票时 reclose 被原子拦截', async ({ page }) => {
    //tA 此刻已交（态2），先重开造一张确定的待评票，sheetA 必然存在 TSTATE=1
    await adminReopen(page, tA, 'spec29 再关闭拦截准备');
    const msg = await expectApiError(page, 'POST',
      '/perfsheet/' + encodeURIComponent(sheetA) + '/reclose', {});
    expect(msg).toContain('待评价任务');

    //放行路径（整 sheet 无待评→SSTATE 5）依赖其他单元状态，归 PerfSheetRecloseTest 原子 SQL 单测
  });

  test('H 待再关闭角标：progress.reopenCnt 计数与 reopenFlag=1 钻取', async ({ page }) => {
    //G 已把 tA 置为 TSTATE=1+REOPENFLAG=1
    const detail = await detailOf(page, cycleId);
    const progressRow = (detail.progress as Row[] ?? []).find(
      (r) => r.groupId === closedUnit.groupId && r.unitId === closedUnit.unitId,
    );
    expect(progressRow, '看板应有关窗单元对应进度行').toBeTruthy();
    expect(Number(progressRow!.reopenCnt ?? 0), '待再关闭计数应 ≥1').toBeGreaterThanOrEqual(1);

    //钻取四段的服务端段：reopenFlag 白名单参数化查询命中 tA
    const flagged = await queryReopenFlagged(page, cycleId);
    expect(flagged.some((t) => t.ID === tA)).toBe(true);

    //负向：非法 reopenFlag 被服务端白名单忽略，不拼规则（返回量不被异常收窄），注入串不报错
    const all = await apiFetch<Row>(page, 'POST', '/perfetask/query', {
      rules: [{ key: 'CYCLEID', value: cycleId, compara: '=' }],
      reopenFlag: "9'); DROP TABLE--",
      page: 1, pageSize: 200,
    });
    expect((all.data ?? []).length).toBeGreaterThan(0);
  });

  test('I 管理员只读查看：admin 端点旁路属主，员工角色被拒', async ({ page }) => {
    //管理员（093）可取任意真人票，响应与员工端点同形（tA 此刻为 G/H 造的重开待评票）
    const adminView = await apiFetch<{ etaskId: string; tstate: string }>(
      page, 'GET', '/perfetask/admin/' + tA + '/ticket');
    expect(adminView.etaskId).toBe(tA);
    expect(adminView.tstate).toBe('1');
    const adminScheme = await apiFetch<{ etaskId: string }>(
      page, 'GET', '/perfetask/admin/' + tA + '/scheme');
    expect(adminScheme.etaskId).toBe(tA);

    //ROLE-EMP 无 093：员工会话调 admin 端点必须被拒（横向越权防线）
    await uiLogin(page, empA);
    const msg = await expectApiError(page, 'GET', '/perfetask/admin/' + tA + '/ticket');
    expect(msg).toBeTruthy();
    //员工本人端点仍只够得着自己的票（属主硬条不被 admin 通道削弱）
    await uiLogin(page);
  });

  test('J 开窗期待评票操作列：查看+更多下拉，两个改派同收纳（D-65）+开窗过户无特许', async ({ page }) => {
    //背景：D-65 操作列瘦身——外面只留「查看」，其余动作收进「更多」下拉（三组横线分隔）。
    //tB 在开窗单元且 F 末段已救回 TSTATE=1。UI 锁下拉菜单项（本切片真正的回归点），过户语义走 API 断言。
    await page.goto('/system/perfcycle');
    //2026-12：列表入口「详情」改名「考核管理」，周期详情由弹窗改右侧抽屉 .pd-drawer
    await page.getByRole('row').filter({ hasText: bed!.cycleName })
      .getByRole('button', { name: '考核管理' }).first().click();
    const detail = page.locator('.pd-drawer:visible').last();
    await detail.waitFor({ state: 'visible', timeout: 10000 });
    await detail.getByRole('tab', { name: '评价进度' }).click();

    //看板行按组+单元双锚，点「待评」红数下钻（钻取预设组/单元+tstate=1）
    const boardRow = detail.getByRole('row')
      .filter({ hasText: String(openUnit.groupName) })
      .filter({ hasText: String(openUnit.unitName) });
    await boardRow.locator('.pd-num-danger').first().click();
    const drill = page.locator('.el-dialog').filter({ hasText: '评价任务钻取' }).last();
    await expect(drill).toBeVisible();

    //评价人搜索收窄到 empB，规避同名历史账号行
    drill.locator('.et-search input').nth(1).fill(empB.name);
    await drill.getByRole('button', { name: '查询' }).click();
    const targetRow = drill.getByRole('row').filter({ hasText: empB.name }).first();
    await expect(targetRow).toBeVisible();
    //D-65 核心回归：行面只有「查看」+「更多」两个入口；点开下拉，两个改派菜单项都在（弹层 teleport 到 body）
    await expect(targetRow.getByRole('button', { name: '查看' })).toBeVisible();
    const moreBtn = targetRow.getByRole('button', { name: /更多/ });
    await expect(moreBtn).toBeVisible();
    await moreBtn.click();
    const menu = page.locator('.et-more-menu:visible').last();
    //EP dropdown-item 的 role 为动态绑定，统一用 class+文本定位不依赖 role 名
    await expect(menu.locator('.el-dropdown-menu__item', { hasText: '评价改派' })).toBeVisible();
    await expect(menu.locator('.el-dropdown-menu__item', { hasText: '任务改派' })).toBeVisible();
    //分组横线：本格同时有改派组与纠错组（人工关闭），至少一条分隔线
    expect(await menu.locator('.el-dropdown-menu__item--divided').count()).toBeGreaterThanOrEqual(1);
    await page.keyboard.press('Escape');
    await expect(menu).toBeHidden();

    //API 过户：开窗改派 REOPENFLAG=0（普通待评票，无关窗特许），随后改派回 empB 保清理假设
    await adminReassign(page, tB, empC.loginname);
    let row = await etaskById(page, cycleId, tB);
    expect(row?.RATERKEY).toBe(empC.loginname);
    expect(row?.TSTATE).toBe('1');
    expect(row?.REOPENFLAG).toBe('0');
    await adminReassign(page, tB, empB.loginname);
    row = await etaskById(page, cycleId, tB);
    expect(row?.RATERKEY).toBe(empB.loginname);
    expect(row?.TSTATE).toBe('1');
  });

  //全量自清：停删周期→级联删项目（两组/票/窗/考核表）→删指标→purge HR→删三号→清缓存
  test.afterAll(async ({ browser }) => {
    const page = await browser.newPage();
    try {
      await uiLogin(page);
      if (bed) {
        await teardownConfirmBed(page, bed, [empA, empB, empC]);
      }
      console.log('spec29 自带床清理完成，账号=', empA?.loginname, empB?.loginname, empC?.loginname);
    } finally {
      await page.close();
    }
  });
});

/** 构造 086 集合编辑请求体：读出单元当前评价人并把目标 login 保留在集合内（触发重开校验） */
async function assignBodyWithRater(page: Page, etaskId: string, login: string) {
  const current = await unitRaters(page, etaskId);
  const keys = current.map((r) => String(r.raterKey));
  if (!keys.includes(login)) {
    keys.push(login);
  }
  return { id: etaskId, raterkeys: keys };
}
