import { test, expect, type Page, type Locator } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { apiFetch } from '../helpers/api';
import { detailOf, ensureWindowRow, windowByUnit, sheetsOf, type Row } from '../helpers/perfcycle';
import {
  findFileSlot,
  uploadAttachment,
  getTicket,
  myMine,
  adminReturnTicket,
  clearUserMenuCache,
  type FileSlot,
  type TestAccount,
} from '../helpers/etask';
import {
  createConfirmProject, startConfirmCycle, createBedAccount, uniqueProkey,
  teardownConfirmBed, type ConfirmCycleBed,
} from '../helpers/confirmbed';

/**
 * F3-3 M5 spec28：评分附件全链路（D-53~D-56）。
 *
 * 2026-12 改造为自带舞台型：不再依赖共享测试床「联创新港」项目（该手工床在开发库缺失且无种子），
 * A 段自建 e2e_ 前缀项目（环评组+本人单元+数字评分与必填附件两值），发布起周期、建考核表、
 * 开窗物化本人待办票；afterAll 经 teardownConfirmBed 全量自清，任何空库可重复执行。
 *
 * 剧本不变：员工绩效专属端点上传（094 授权证据）→ API 存草稿（附件 ID 数组）→
 * 取票验 fileMetas 回显 → UI 紧凑窗清单/移除/摘要联动 → 必填空数组红字拦截 →
 * 重新上传后全量提交成功 → 已交票只读查看仅预览/下载 → 清理。
 *
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/28-perfetask-attachment.spec.ts
 */

/** 相对今天的 yyyyMMdd 日期 */
function d8(offsetDays = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
}

/** 评分窗（以 .psw-footer 独有锚点定位，避开头部同名"关闭"按钮） */
function scoreDialog(page: Page): Locator {
  return page.locator('.el-dialog:visible').filter({ has: page.locator('.psw-footer') }).last();
}

/** 附件紧凑录入窗（内含 .vv-body 与附件清单） */
function compactDialog(page: Page): Locator {
  return page.locator('.el-dialog:visible').filter({ has: page.locator('.vv-body') }).last();
}

function footerButton(dlg: Locator, name: RegExp): Locator {
  return dlg.locator('.psw-footer').getByRole('button', { name });
}

async function confirmBox(page: Page, buttonText: string): Promise<void> {
  const box = page.locator('.el-message-box:visible').last();
  await box.waitFor({ state: 'visible', timeout: 8000 });
  await box.getByRole('button', { name: buttonText }).click();
  await box.waitFor({ state: 'hidden', timeout: 8000 });
}

/**
 * 按槽位白名单造最小合法文件（内容不参与业务，仅过 multipart 与大小校验）：
 * 取 exnames 首个允许后缀，无指标白名单时回落 pdf（走全局规则）。
 */
function fakeSlotFile(slot: FileSlot, name: string): { name: string; mime: string; buffer: Buffer } {
  const ext = slot.exnames ? slot.exnames.split(',')[0].trim().toLowerCase() : 'pdf';
  return { name: `${name}.${ext}`, mime: 'application/octet-stream', buffer: Buffer.from(`spec28 ${name}`) };
}

test.describe.serial('F3-3 评分附件全链路（094 上传/平衡/回显/必填，自带床）', () => {
  const prokey = uniqueProkey('att');
  let account: TestAccount;
  let bed: ConfirmCycleBed | null = null;
  let myEtaskId = '';
  let slot: FileSlot | undefined;

  test('A 管理员准备：自建附件床+开窗物化本人票+员工探测附件槽', async ({ page }) => {
    await uiLogin(page);

    //定义层：免确认不定档项目；本人单元带开窗节奏；指标含数字评分（选填）+必填附件（doc/docx 白名单）
    const projectBed = await createConfirmProject(page, {
      prokey,
      name: `附件验收_${prokey}`,
      needMgrConfirm: '0',
      needConfirm: '0',
      windjson: '{"start":"D-30","end":"D+10"}',
      values: [
        { valuekey: 'score', name: '综合评分', valuetype: '3', isrequired: '0',
          scale: 0, minval: 0, maxval: 100, unit: '分' },
        { valuekey: 'attach', name: '佐证附件', valuetype: '7', isrequired: '1',
          exnames: 'doc,docx' },
      ],
    });
    const cycleBed = await startConfirmCycle(page, projectBed, `附件验收周期_${prokey}`, d8(-30), d8(15));
    bed = cycleBed;

    //姓名受 2~8 字符校验，用固定短名；登录名 prokey 唯一，重跑靠 createTestUser 同名先逻辑删幂等
    account = await createBedAccount(page, prokey, '附件员工');
    await clearUserMenuCache(page);

    //花名册：员工本人进考核表（本人型单元的票随开窗物化为其本人待办）
    await apiFetch(page, 'POST', '/perfsheet/create', {
      cycleid: cycleBed.cycleId, logins: [account.loginname], exempttype: '0',
    });
    //周期启动会给库内在岗账号自动建表，总数随环境种子变化；只断言本人进了本期花名册
    const sheets = await sheetsOf(page, cycleBed.cycleId);
    expect(sheets.some((s) => s.OBJKEY === account.loginname), '员工本人应在本期花名册').toBe(true);

    //开窗：windjson 已随启动物化窗口行（无行时 ensureWindowRow 补建），advance 推进到开窗中
    await ensureWindowRow(page, cycleBed.cycleId, { unitId: cycleBed.unitId } as Row, d8(-30), d8(15));
    await apiFetch(page, 'POST', '/perfcycle/advance', {
      cycleid: cycleBed.cycleId, unitid: cycleBed.unitId,
    });
    const win = windowByUnit(await detailOf(page, cycleBed.cycleId), cycleBed.unitId);
    expect(win?.wstate, '单元窗应处于开窗中（WSTATE=2）').toBe('2');

    //本人型=自己评自己：按周期+本人登录名应查到恰好 1 张真人待评票
    const q = await apiFetch<Row>(page, 'POST', '/perfetask/query', {
      rules: [
        { key: 'CYCLEID', value: cycleBed.cycleId, compara: '=' },
        { key: 'RATERKEY', value: account.loginname, compara: '=' },
      ],
      page: 1,
      pageSize: 10,
    });
    const mine = (q.data ?? []).filter((r: Row) => r.TSTATE === '1' && r.RATERKEY !== 'NONE');
    expect(mine.length, '开窗后员工应有 1 张待评票').toBe(1);
    myEtaskId = String(mine[0].ID);

    // /scheme 有属主校验，切员工身份再探测附件槽；自带床保证附件槽必然存在，探测不到直接失败
    await uiLogin(page, account);
    slot = await findFileSlot(page, myEtaskId);
    expect(slot, '自带床含必填附件指标，附件槽必然存在').toBeTruthy();
    console.log('附件槽=', slot!.gitemId, slot!.valuekey, '白名单=', slot!.exnames || '(全局)');
  });

  test('B 员工上传：094 绩效专属端点授权与双文件落临时态', async ({ page }) => {
    await uiLogin(page, account);

    //未授 files.upload 的员工经绩效专属端点成功=094 点码+ROLE-EMP 授权链路通
    const f1 = await uploadAttachment(page, fakeSlotFile(slot!, 'e2e_附件一'));
    const f2 = await uploadAttachment(page, fakeSlotFile(slot!, 'e2e_attach_two'));
    const expectedExt = slot!.exnames ? slot!.exnames.split(',')[0].trim().toLowerCase() : 'pdf';
    expect(f1.id).toHaveLength(32);
    expect(f2.id).toHaveLength(32);
    expect(f1.exname?.toLowerCase()).toBe(expectedExt);

    //存为草稿：附件 ID 数组随票保存，服务端平衡注册（PERF_SCORE+评分行 ID）
    //动态指标新行须走 rowKey+dynRows 同事务注册协议（与 UI buildDto 同构），静态指标才是 dynId=NONE
    const values = { [slot!.valuekey]: [f1.id, f2.id] };
    const rowKey = 'rk-spec28-' + Date.now();
    const items = [{
      gitemId: slot!.gitemId,
      indkey: slot!.indkey,
      rows: slot!.dynamic ? [{ rowKey, values }] : [{ dynId: 'NONE', values }],
    }];
    const dynRows = slot!.dynamic
      ? [{ id: null, rowKey, indkey: slot!.indkey, valuesjson: JSON.stringify(values), sortcode: 1 }]
      : [];
    await apiFetch(page, 'POST', '/perfetask/draft', { etaskId: myEtaskId, items, dynRows });

    //取票回显：fileMetas 按值槽给两个持久文件，顺序=保存顺序（动态行 ID 服务端发放，统一取首行）
    const ticket = await getTicket(page, myEtaskId);
    const row = ticket.items?.find((i) => i.gitemId === slot!.gitemId)?.rows[0];
    const metas = row?.fileMetas?.[slot!.valuekey] ?? [];
    expect(metas.map((m) => m.id)).toEqual([f1.id, f2.id]);
    expect(metas[0].filename).toBeTruthy();
  });

  test('C UI 联动：槽摘要/紧凑窗清单/移除一文件', async ({ page }) => {
    await uiLogin(page, account);
    await page.goto('/system/perfetask');
    await page.locator('.farm2-data-table .el-table__row').first()
      .getByRole('button', { name: '评分' }).click();
    const dlg = scoreDialog(page);
    await dlg.locator('.gp-card').first().waitFor({ state: 'visible', timeout: 10000 });

    //附件槽摘要=已传 2 个附件
    const fileSlot = dlg.locator('button.gp-slot', { hasText: '已传 2 个附件' }).first();
    await expect(fileSlot).toBeVisible();
    await fileSlot.click();
    const compact = compactDialog(page);
    await compact.waitFor({ state: 'visible', timeout: 8000 });
    expect(await compact.locator('.vv-file-item')).toHaveCount(2);

    //移除第一个：清单变 1，确定后槽摘要联动
    await compact.locator('.vv-file-item').first().getByRole('button', { name: '移除' }).click();
    expect(await compact.locator('.vv-file-item')).toHaveCount(1);
    await compact.getByRole('button', { name: /确\s*定/ }).click();
    await compact.waitFor({ state: 'hidden', timeout: 8000 });
    await expect(dlg.locator('button.gp-slot', { hasText: '已传 1 个附件' }).first()).toBeVisible();

    //存草稿固化移除（服务端平衡：被移除文件的注册行删除）
    const respP = page.waitForResponse((r) => r.url().includes('/perfetask/draft'));
    await footerButton(dlg, /存草稿/).click();
    const resp = await respP;
    const body = await resp.json().catch(() => ({})) as { code?: number };
    expect(body.code).toBe(1);

    //取票只剩 1 个文件（动态行 ID 服务端发放，统一取首行）
    const ticket = await getTicket(page, myEtaskId);
    const ids = ticket.items?.find((i) => i.gitemId === slot!.gitemId)?.rows[0]
      ?.fileMetas?.[slot!.valuekey]?.map((m) => m.id) ?? [];
    expect(ids).toHaveLength(1);
  });

  test('D 必填报错与重新上传提交', async ({ page }) => {
    await uiLogin(page, account);
    await page.goto('/system/perfetask');
    await page.locator('.farm2-data-table .el-table__row').first()
      .getByRole('button', { name: '评分' }).click();
    const dlg = scoreDialog(page);
    await dlg.locator('.gp-card').first().waitFor({ state: 'visible', timeout: 10000 });

    //清空附件：紧凑窗点清空→确定，槽回未填态
    await dlg.locator('button.gp-slot', { hasText: '已传 1 个附件' }).first().click();
    const compact = compactDialog(page);
    await compact.waitFor({ state: 'visible', timeout: 8000 });
    await compact.getByRole('button', { name: /清\s*空/ }).click();
    await compact.getByRole('button', { name: /确\s*定/ }).click();
    await compact.waitFor({ state: 'hidden', timeout: 8000 });

    //提交触发必填红字（附件型空数组=未填）；其他指标未填也可能同时报错，只断言存在"请上传"文案
    await footerButton(dlg, /提\s*交/).click();
    await expect(dlg.locator('.gp-card__err', { hasText: '请上传' }).first()).toBeVisible({ timeout: 8000 });

    //重新上传后提交：在紧凑窗内用 UI 上传控件补一个附件，再让降档重试填充其他必填控件
    await dlg.locator('button.gp-slot', { hasText: '传附件' }).first().click();
    const compact2 = compactDialog(page);
    await compact2.waitFor({ state: 'visible', timeout: 8000 });
    await compact2.locator('input[type=file]').setInputFiles(fakeSlotFile(slot!, 'e2e_ui_upload'));
    await compact2.locator('.vv-file-item').first().waitFor({ state: 'visible', timeout: 10000 });
    await compact2.getByRole('button', { name: /确\s*定/ }).click();
    await compact2.waitFor({ state: 'hidden', timeout: 8000 });

    //回归断言：已传附件后"请上传"红字必须消失（fieldError 的 7 型分支曾在合并中丢失导致误拦提交）
    await expect(dlg.locator('.gp-card__err', { hasText: '请上传' })).toHaveCount(0);

    await submitFillingOthers(page, dlg);
    const todos = await myMine(page, 'all');
    expect(todos.find((t) => t.ID === myEtaskId)?.TSTATE).toBe('2');
  });

  test('E 已提交只读查看：附件槽可点开，窗内仅预览/下载无写控件', async ({ page }) => {
    await uiLogin(page, account);
    await page.goto('/system/perfetask');

    //切含历史，查看已交票
    const respP = page.waitForResponse((r) => r.url().includes('/perfetask/mine'));
    await page.locator('.state-switch .el-switch').click();
    await respP;
    await page.locator('.farm2-data-table .el-table__row').first()
      .getByRole('button', { name: '查看' }).click();
    const viewDlg = page.locator('.el-dialog:visible').filter({ hasText: '查看：' }).last();
    await viewDlg.waitFor({ state: 'visible', timeout: 8000 });

    //只读态附件槽仍可点击（公共件对 valuetype=7 的 disabled 例外），摘要文本可见
    const fileSlot = viewDlg.locator('button.gp-slot', { hasText: /附件/ }).first();
    await fileSlot.waitFor({ state: 'visible', timeout: 8000 });
    await fileSlot.click();
    const compact = compactDialog(page);
    await compact.waitFor({ state: 'visible', timeout: 8000 });

    //只读附件窗：无上传控件、无移除按钮、无清空/确定；有文件清单与预览/下载
    expect(await compact.locator('input[type=file]').count()).toBe(0);
    expect(await compact.getByRole('button', { name: '移除' }).count()).toBe(0);
    expect(await compact.getByRole('button', { name: /清\s*空/ }).count()).toBe(0);
    expect(await compact.getByRole('button', { name: /确\s*定/ }).count()).toBe(0);
    expect(await compact.locator('.vv-file-item').count()).toBeGreaterThan(0);
    expect(await compact.getByRole('button', { name: '预览' }).count()).toBeGreaterThan(0);
    expect(await compact.getByRole('button', { name: '下载' }).count()).toBeGreaterThan(0);

    //关闭附件窗与查看窗（只读窗 footer 是"关闭"；限定 .vv-footer 避开右上角 X 的同名可访问名）
    await compact.locator('.vv-footer').getByRole('button', { name: /关\s*闭/ }).click();
    await compact.waitFor({ state: 'hidden', timeout: 8000 });
    await viewDlg.locator('.psw-footer').getByRole('button', { name: /关\s*闭/ }).click();
    await viewDlg.waitFor({ state: 'hidden', timeout: 8000 });
  });

  /**
   * 填充弹窗型值槽（长文本 2/多选项>6 等行内控件够不着的类型；占位文案天然排除附件槽"传附件"）。
   * 逐轮抓第一个空态弹窗槽，开紧凑窗按里面的真实控件填，确定回写后槽文案变摘要、自动落到下一个。
   */
  async function fillPopupSlots(page: Page, dlg: Locator): Promise<void> {
    const emptyPopup = /填长文本|填文本|选档位|选日期|填数字/;
    for (let guard = 0; guard < 10; guard++) {
      const btn = dlg.locator('button.gp-slot', { hasText: emptyPopup }).first();
      if (await btn.count() === 0) { break; }
      if (await btn.isDisabled().catch(() => true)) { break; }
      await btn.click();
      const compact = compactDialog(page);
      await compact.waitFor({ state: 'visible', timeout: 8000 });
      const ta = compact.locator('textarea');
      if (await ta.count()) {
        await ta.first().fill('spec28 自动化长文本建议内容');
      } else {
        const radio = compact.locator('.el-radio:not(.is-disabled)').first();
        if (await radio.count()) {
          await radio.click();
        } else {
          await compact.locator('input').first().fill('spec28 自动化填写');
        }
      }
      await compact.getByRole('button', { name: /确\s*定/ }).click();
      await compact.waitFor({ state: 'hidden', timeout: 8000 });
    }
  }

  /**
   * 提交降档重试（同 spec27 范式）：先补弹窗槽（长文本等），再 80→50→10 填行内
   * 数字/单选/文本/日期；附件紧凑窗（无这些控件）自然跳过；以 submit 响应 code=1 为准。
   */
  async function submitFillingOthers(page: Page, dlg: Locator): Promise<void> {
    await fillPopupSlots(page, dlg);
    for (const val of [80, 50, 10]) {
      const nums = dlg.locator('.gp-inline--num input');
      for (let i = 0; i < await nums.count(); i++) {
        const input = nums.nth(i);
        if (await input.isDisabled()) { continue; }
        await input.fill(String(val));
        await input.blur();
      }
      const optGroups = dlg.locator('.gp-inline--opts');
      for (let i = 0; i < await optGroups.count(); i++) {
        const firstRadio = optGroups.nth(i).locator('.el-radio').first();
        if (await firstRadio.count()
          && !(await firstRadio.locator('input').isDisabled().catch(() => true))) {
          await firstRadio.click();
        }
      }
      const texts = dlg.locator('.gp-inline--text input');
      for (let i = 0; i < await texts.count(); i++) {
        const input = texts.nth(i);
        if (await input.isDisabled()) { continue; }
        await input.fill('spec28 自动化填写文本');
        await input.blur();
      }
      const dates = dlg.locator('.gp-inline--date input');
      for (let i = 0; i < await dates.count(); i++) {
        const input = dates.nth(i);
        if (await input.isDisabled()) { continue; }
        await input.fill('2026-11-10');
        await input.blur();
      }
      const respP = page.waitForResponse((r) => r.url().includes('/perfetask/submit'));
      await footerButton(dlg, /提\s*交/).click();
      await confirmBox(page, '确认提交').catch(() => undefined);
      const resp = await respP;
      const body = await resp.json().catch(() => ({})) as { code?: number; msg?: string };
      if (body.code === 1) {
        await dlg.waitFor({ state: 'hidden', timeout: 8000 });
        return;
      }
      console.log(`提交值 ${val} 被驳回：`, body.msg);
    }
    throw new Error('三档取值均未通过提交校验（检查自带床其他必填指标）');
  }

  test.afterAll(async ({ browser }) => {
    const page = await browser.newPage();
    try {
      await uiLogin(page);
      if (myEtaskId && bed) {
        const q = await apiFetch<Row>(page, 'POST', '/perfetask/query', {
          rules: [{ key: 'CYCLEID', value: bed.cycleId, compara: '=' }],
          page: 1,
          pageSize: 200,
        }).catch(() => ({ data: [] }));
        const ticket = (q.data ?? []).find((t: Row) => t.ID === myEtaskId);
        if (ticket?.TSTATE === '2') {
          await adminReturnTicket(page, myEtaskId, 'spec28 清理退票').catch(() => undefined);
        }
      }
      if (bed) {
        //停删周期→级联删项目（票/窗/考核表）→删指标→purge HR→删账号→清菜单缓存，全程容错
        await teardownConfirmBed(page, bed, account ? [account] : []);
      }
      console.log('spec28 自带床清理完成，账号=', account?.loginname);
    } finally {
      await page.close();
    }
  });
});
