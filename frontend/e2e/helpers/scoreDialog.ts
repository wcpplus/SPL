import type { Page, Locator } from '@playwright/test';

/**
 * 评分大窗（perfetask_score_win）UI 操作共享设施（spec27 员工流 / spec29 F3-4 纠错复用）。
 * 定位以组件内稳定 class 为锚：.psw-footer 避开头部 X 的同名"关闭"按钮，
 * .gp-* 是 perf_row_form 评分行的稳定前缀。
 */

/** 评分窗可见态（以 .psw-footer 为独有锚点，避开头部 X 按钮的同名"关闭"干扰） */
export function scoreDialog(page: Page): Locator {
  return page.locator('.el-dialog:visible').filter({ has: page.locator('.psw-footer') }).last();
}

/** 评分窗 footer 内按钮（头部 X 的 aria-label 中文也是"关闭"，全局按名匹配会撞两个） */
export function footerButton(dlg: Locator, name: RegExp): Locator {
  return dlg.locator('.psw-footer').getByRole('button', { name });
}

/**
 * 把评分窗内全部可写控件填一遍（数字/单选项行内直录，长文本/多选项走点槽紧凑窗）。
 * 数字统一取 numValue，提交越界时由调用方降档重试。
 */
export async function fillAllWritable(page: Page, dlg: Locator, numValue: number): Promise<void> {
  //openWin 先开窗后异步取票/方案，等指标卡渲染完再动手（否则首批控件 count=0 静默漏填）
  await dlg.locator('.gp-card').first().waitFor({ state: 'visible', timeout: 10000 });
  //① 行内数字框
  const nums = dlg.locator('.gp-inline--num input');
  for (let i = 0; i < await nums.count(); i++) {
    const input = nums.nth(i);
    if (await input.isDisabled()) { continue; }
    await input.fill(String(numValue));
    await input.blur();
  }
  //② 行内少选项单选：每个 radio-group 只点第一个
  const optGroups = dlg.locator('.gp-inline--opts');
  for (let i = 0; i < await optGroups.count(); i++) {
    const firstRadio = optGroups.nth(i).locator('.el-radio').first();
    if (await firstRadio.count() && !(await firstRadio.locator('input').isDisabled().catch(() => true))) {
      await firstRadio.click();
    }
  }
  //③ 行内短文本（valuetype=1 走 inlineKind=text，不是点槽；v001/v002 类必填项就在这里）
  const texts = dlg.locator('.gp-inline--text input');
  for (let i = 0; i < await texts.count(); i++) {
    const input = texts.nth(i);
    if (await input.isDisabled()) { continue; }
    await input.fill('e2e 自动化填写文本');
    await input.blur();
  }
  //④ 行内日期
  const dates = dlg.locator('.gp-inline--date input');
  for (let i = 0; i < await dates.count(); i++) {
    const input = dates.nth(i);
    if (await input.isDisabled()) { continue; }
    await input.fill('2026-11-09');
    await input.blur();
  }
  //⑤ 点槽控件（长文本/多选项等）：逐个开紧凑录入窗，按真实 DOM 分流填后确定
  const slots = dlg.locator('button.gp-slot:not(.gp-slot-disabled)');
  for (let i = 0; i < await slots.count(); i++) {
    const slot = slots.nth(i);
    if (!(await slot.isVisible().catch(() => false))) { continue; }
    await slot.click();
    const compact = pageCompactDialog(page);
    await compact.waitFor({ state: 'visible', timeout: 8000 });
    await fillCompactDialog(compact, numValue);
    await compact.getByRole('button', { name: /确\s*定/ }).click();
    await compact.waitFor({ state: 'hidden', timeout: 8000 });
  }
}

/**
 * 提交（含确认框）三档降值重试：80→50→10 适配不同指标区间，以 submit 响应 code=1 为准。
 * 成功后评分窗自动关闭；全失败抛错并带出最后一次服务端驳回 msg。
 */
export async function submitWithFallback(page: Page, dlg: Locator): Promise<void> {
  let lastMsg = '';
  for (const val of [80, 50, 10]) {
    await fillAllWritable(page, dlg, val);
    const respP = page.waitForResponse((r) => r.url().includes('/perfetask/submit'));
    await footerButton(dlg, /提\s*交/).click();
    await confirmBox(page, '确认提交');
    const resp = await respP;
    const body = await resp.json().catch(() => ({})) as { code?: number; msg?: string };
    if (body.code === 1) {
      await dlg.waitFor({ state: 'hidden', timeout: 8000 });
      return;
    }
    lastMsg = body.msg ?? String(resp.status());
    const errs = await dlg.locator('.gp-card__err:visible').allInnerTexts().catch(() => []);
    console.log(`提交值 ${val} 被驳回 msg=`, lastMsg, '字段错误=', errs.join('|') || '(无显式错误)');
  }
  throw new Error('三档取值均未通过提交校验，最后驳回原因：' + lastMsg);
}

/**
 * 紧凑录入窗（perfindicator_preview_value_win）按控件类型分流：
 * 单选 .vv-opt → 长文本 textarea → 数字 el-input-number → 短文本/日期 el-input。
 */
async function fillCompactDialog(compact: Locator, numValue: number): Promise<void> {
  const radio = compact.locator('.vv-opt').first();
  if (await radio.count()) {
    await radio.click();
    return;
  }
  const textarea = compact.locator('textarea').first();
  if (await textarea.count()) {
    await textarea.fill('e2e 自动化填写的长文本内容');
    return;
  }
  const num = compact.locator('.el-input-number input').first();
  if (await num.count()) {
    await num.fill(String(numValue));
    await num.blur();
    return;
  }
  const input = compact.locator('.el-input input').first();
  if (await input.count()) {
    await input.fill('e2e 自动化填写');
    await input.blur();
  }
}

/** 紧凑录入窗（el-dialog，内含 .vv-body 是独有锚点） */
function pageCompactDialog(page: Page): Locator {
  return page.locator('.el-dialog:visible').filter({ has: page.locator('.vv-body') }).last();
}

/** 窗内是否已有填好的值（数字/文本/日期非空、单选选中、槽已填，任一成立即可） */
export async function hasFilledValue(dlg: Locator): Promise<boolean> {
  if (await dlg.locator('.gp-slot-filled').count()) { return true; }
  if (await dlg.locator('.gp-inline--opts .el-radio.is-checked').count()) { return true; }
  const filledInputs = dlg.locator('.gp-inline--num input, .gp-inline--text input, .gp-inline--date input');
  for (let i = 0; i < await filledInputs.count(); i++) {
    if ((await filledInputs.nth(i).inputValue().catch(() => '')).trim() !== '') { return true; }
  }
  return false;
}

/** 确认类 ElMessageBox（提交确认/撤回确认）点确认钮 */
export async function confirmBox(page: Page, buttonText: string): Promise<void> {
  const box = page.locator('.el-message-box:visible').last();
  await box.waitFor({ state: 'visible', timeout: 8000 });
  await box.getByRole('button', { name: buttonText }).click();
  await box.waitFor({ state: 'hidden', timeout: 8000 });
}

/**
 * 动作触发并等接口业务成功（code=1）。FarmNotice 走 ElNotification 且 3 秒即逝，
 * 通知断言易 flaky，以接口响应为准（仓内 spec23 waitForResponse 同范式）。
 */
export async function waitApiOk(
  page: Page,
  urlPart: string,
  action: () => Promise<void>,
): Promise<void> {
  const respP = page.waitForResponse((r) => r.url().includes(urlPart));
  await action();
  const resp = await respP;
  const body = await resp.json().catch(() => ({})) as { code?: number; msg?: string };
  if (body.code !== 1) {
    throw new Error(`API ${urlPart} 业务失败: ${body.msg ?? resp.status()}`);
  }
}
