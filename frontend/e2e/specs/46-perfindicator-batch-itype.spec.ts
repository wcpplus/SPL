import { test, expect, type Page, type Locator } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { apiFetch, seedIndicator, teardownE2E } from '../helpers/api';
import { PREFIX } from '../helpers/env';

/**
 * 指标批量设置分类 + 「未分类」虚拟节点闭环（2026-12-09）。
 * 前置：5173 dev + 8180 后端在线；sysadmin/111111。
 * 数据：全部 e2e_ 前缀（2 分类 + 2 无分类指标），afterEach 先删指标解除 rel 引用再删分类，可重复执行。
 * 覆盖：未分类节点筛选→追加归属→替换归属→替换留空清空（二次确认）→API 核验归属变化；
 *      无勾选时批量分类按钮禁用。
 */

test.beforeEach(async ({ page }) => {
  await uiLogin(page);
  await page.goto('/system/perfindicator');
  await page.getByRole('button', { name: '新建指标' }).waitFor({ state: 'visible' });
});

test.afterEach(async ({ page }) => {
  //顺序关键：teardownE2E 先删指标解除 perf_itype_rel 引用，分类删除保护才不会拦
  await teardownE2E(page).catch(() => undefined);
  await cleanupTypes(page);
});

/**通知（FarmNotice 走 ElNotification，3 秒自关，动作后立即等）*/
const expectNotice = async (page: Page, text: string): Promise<void> => {
  await page.locator('.el-notification__content').filter({ hasText: text }).first()
    .waitFor({ state: 'visible', timeout: 8000 });
};

/**删除全部 e2e_ 前缀分类（teardownE2E 不管分类，本 spec 自带清理）*/
async function cleanupTypes(page: Page): Promise<void> {
  const resp = await apiFetch<{ data?: Array<{ ID: string }> }>(page, 'POST', '/perfitype/query', {
    page: 1,
    pageSize: 200,
    rules: [{ key: 'NAME', value: PREFIX + '%', compara: 'LIKE' }],
  });
  const rows = (resp as unknown as { data?: Array<{ ID: string }> }).data ?? [];
  for (const r of rows) {
    await apiFetch(page, 'DELETE', '/perfitype/' + r.ID).catch(() => undefined);
  }
}

/**建根级分类，返回 ID */
async function createType(page: Page, name: string): Promise<string> {
  const r = await apiFetch<{ id: string } | string>(page, 'POST', '/perfitype', {
    name,
    parentid: 'NONE',
  });
  return typeof r === 'string' ? r : r.id;
}

/**搜 e2e_bi 公共前缀并勾选命中的全部行 */
async function searchAndCheckBoth(page: Page): Promise<void> {
  const search = page.locator('input[placeholder="标识|名称"]');
  await search.fill('e2e_bi');
  await search.press('Enter');
  const rows = page.locator('.el-table__row');
  await rows.first().waitFor({ state: 'visible', timeout: 10000 });
  expect(await rows.count()).toBe(2);
  for (const r of await rows.all()) {
    await r.locator('.el-checkbox').click();
  }
}

/**在弹窗的分类树多选下拉中勾选指定分类（default-expand-all 全渲染），选完 Esc 收下拉。
 * 注意：el-tree-select 根节点类名是 .el-select（不是 .el-tree-select），弹层 teleport 到 body */
async function pickTreeTypes(page: Page, dlg: Locator, names: string[]): Promise<void> {
  await dlg.locator('.el-select').first().click();
  const popper = page.locator('.el-popper:visible').filter({ has: page.locator('.el-tree') }).last();
  await popper.waitFor({ state: 'visible' });
  for (const n of names) {
    await popper.getByText(n, { exact: true }).click();
  }
  await page.keyboard.press('Escape');
}

/**取指标详情的归属分类 ID 数组 */
async function detailTypeIds(page: Page, id: string): Promise<string[]> {
  const d = await apiFetch<{ typeIds: string[] }>(page, 'GET', `/perfindicator/${id}`);
  return d.typeIds;
}

test('未分类筛选→批量追加→替换→清空归属全链路', async ({ page }) => {
  //①造床：2 个根级分类 + 2 个无分类指标（seedIndicator 固定 typeIds:[]）
  const typeA = await createType(page, PREFIX + '分类甲');
  const typeB = await createType(page, PREFIX + '分类乙');
  const idA = await seedIndicator(page, {
    indkey: 'bi_a', name: '批量分类A',
    values: [{ valuekey: 'value', name: '得分', valuetype: '3' }],
  });
  const idB = await seedIndicator(page, {
    indkey: 'bi_b', name: '批量分类B',
    values: [{ valuekey: 'value', name: '得分', valuetype: '3' }],
  });

  //②左树虚拟根下点「未分类」虚拟节点，列表过滤为无归属指标
  const tree = page.locator('.farm2-tree').first();
  await tree.getByText('未分类', { exact: true }).first().waitFor({ state: 'visible', timeout: 10000 });
  await tree.getByText('未分类', { exact: true }).first().click();
  await searchAndCheckBoth(page);
  await expect(page.getByRole('button', { name: /批量分类（2）/ })).toBeVisible();

  //③追加归属：选分类甲执行
  await page.getByRole('button', { name: /批量分类/ }).click();
  let dlg = page.locator('.el-dialog:visible').last();
  await expect(dlg).toBeVisible();
  //el-radio 原生 input 隐藏，断言/点击都走 .el-radio 包装层（项目惯例）
  await expect(dlg.locator('.el-radio').filter({ hasText: '追加归属' })).toHaveClass(/is-checked/);
  await pickTreeTypes(page, dlg, [PREFIX + '分类甲']);
  await dlg.getByRole('button', { name: '执行批量设置' }).click();
  await expectNotice(page, '批量分类完成');
  expect(await detailTypeIds(page, idA)).toEqual([typeA]);
  expect(await detailTypeIds(page, idB)).toEqual([typeA]);

  //追加后两指标已离开「未分类」列表（正确行为）；切回虚拟根「指标分类」=全部再继续操作
  await tree.getByText('指标分类', { exact: true }).first().click();

  //④替换归属：切替换模式选分类乙，原分类甲被整体换掉
  await searchAndCheckBoth(page);
  await page.getByRole('button', { name: /批量分类/ }).click();
  dlg = page.locator('.el-dialog:visible').last();
  await dlg.locator('.el-radio').filter({ hasText: '替换归属' }).click();
  await pickTreeTypes(page, dlg, [PREFIX + '分类乙']);
  await dlg.getByRole('button', { name: '执行批量设置' }).click();
  await expectNotice(page, '批量分类完成');
  expect(await detailTypeIds(page, idA)).toEqual([typeB]);
  expect(await detailTypeIds(page, idB)).toEqual([typeB]);

  //⑤替换留空=清空全部归属，破坏性操作弹二次确认
  await searchAndCheckBoth(page);
  await page.getByRole('button', { name: /批量分类/ }).click();
  dlg = page.locator('.el-dialog:visible').last();
  await dlg.locator('.el-radio').filter({ hasText: '替换归属' }).click();
  await dlg.getByRole('button', { name: '执行批量设置' }).click();
  const box = page.locator('.el-message-box:visible');
  await box.waitFor({ state: 'visible' });
  await expect(box).toContainText('移出全部分类');
  await box.getByRole('button', { name: '仍要清空' }).click();
  await expectNotice(page, '批量分类完成');
  expect(await detailTypeIds(page, idA)).toEqual([]);
  expect(await detailTypeIds(page, idB)).toEqual([]);

  //⑥清空后两指标回到「未分类」：重新点未分类节点+关键字搜索，应仍为 2 条
  await tree.getByText('未分类', { exact: true }).first().click();
  await searchAndCheckBoth(page);
});

test('未勾选指标时批量分类按钮禁用', async ({ page }) => {
  await expect(page.getByRole('button', { name: '批量分类' })).toBeDisabled();
});
