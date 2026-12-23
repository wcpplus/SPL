import { test, expect, type Page, type Locator } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { apiFetch, teardownE2E } from '../helpers/api';
import { formItem, selectOption } from '../helpers/ui';

/**
 * 指标库得分公式编辑器换代（2026-11-27，旧 formula_insert_win 退役，LIB 场景）真机回归。
 * 前置：5173 dev + 8180 后端在线；sysadmin/111111。
 * 数据：全部 E2E_ 前缀指标，afterEach 走 teardownE2E 物理清理，可重复执行。
 * 覆盖：新建全链路/变量树三组/连点不关窗/静态校验绿字与红字/保存闸/佐证值不入树/
 *      跨指标中性放行/无计分值灰化/存量公式无损回显。
 */

test.beforeEach(async ({ page }) => {
  await uiLogin(page);
  await page.goto('/system/perfindicator');
  await page.getByRole('button', { name: '新建指标' }).waitFor({ state: 'visible' });
});

test.afterEach(async ({ page }) => {
  await teardownE2E(page).catch(() => undefined);
});

/**可见抽屉（指标新建/编辑）*/
const drawer = (page: Page): Locator => page.locator('.el-drawer:visible').last();
/**可见公式编辑器大弹窗*/
const formulaDialog = (page: Page): Locator =>
  page.locator('.farm-section-dialog:visible').last();
/**通知（FarmNotice 走 ElNotification，3 秒自关，动作后立即等）*/
const expectNotice = async (page: Page, text: string): Promise<void> => {
  await page.locator('.el-notification__content').filter({ hasText: text }).first()
    .waitFor({ state: 'visible', timeout: 8000 });
};

/**抽屉内添加一个指标值（默认数字型；typeLabel 传"文本"等切类型）*/
async function addValue(
  page: Page, name: string, key: string, typeLabel?: string, isAssist = false,
): Promise<void> {
  await drawer(page).getByRole('button', { name: '添加值' }).click();
  const dlg = page.locator('.el-dialog:visible').last();
  await dlg.waitFor({ state: 'visible' });
  await formItem(page, '值名称', dlg).locator('input').fill(name);
  await formItem(page, '值标识', dlg).locator('input').fill(key);
  if (typeLabel) {
    await selectOption(page, formItem(page, '值类型', dlg).locator('.el-select'), typeLabel);
  }
  if (isAssist) {
    await formItem(page, '佐证值', dlg).locator('.el-switch').click();
  }
  await dlg.getByRole('button', { name: /确\s*定/ }).click();
  await dlg.waitFor({ state: 'hidden' });
}

/**关抽屉（farm2-data-form 抽屉 with-header=false 无 X，统一走底部"取消"），遇脏确认点确定丢弃*/
async function closeDrawerDiscard(page: Page): Promise<void> {
  const d = drawer(page);
  await d.getByRole('button', { name: '取消' }).click();
  const box = page.locator('.el-message-box:visible');
  if (await box.count()) {
    await box.getByRole('button', { name: '确定' }).click();
  }
  await d.waitFor({ state: 'hidden', timeout: 8000 });
}

/**列表按标识搜索并返回命中行*/
async function searchRow(page: Page, indkey: string): Promise<Locator> {
  const search = page.locator('input[placeholder="标识|名称"]');
  await search.fill(indkey);
  await search.press('Enter');
  const row = page.locator('.el-table__row').filter({ hasText: indkey }).first();
  await row.waitFor({ state: 'visible', timeout: 10000 });
  return row;
}

test('新建指标：多计分值无公式被拦→LIB 编辑器连点/校验/回显/提交全链路', async ({ page }) => {
  //①新建抽屉，填主字段
  await page.getByRole('button', { name: '新建指标' }).click();
  const d = drawer(page);
  await formItem(page, '指标名称', d).locator('input').fill('E2E_LIB 新建指标A');
  await formItem(page, '指标标识', d).locator('input').fill('e2e_lib_a');

  //②两个数字计分值
  await addValue(page, '完成率', 'value');
  await addValue(page, '质量分', 'v2');
  await expect(d.locator('.iv-row')).toHaveCount(2);

  //③无公式直接提交→保存闸拦截（多计分值必须配公式）
  await d.getByRole('button', { name: '提交创建' }).click();
  await expectNotice(page, '必须配置得分公式');
  await expect(d).toBeVisible();

  //④开 LIB 编辑器，验变量树三组与数字型四属性
  await d.locator('.lfe-strip').click();
  const fed = formulaDialog(page);
  await expect(fed).toBeVisible();
  await expect(fed.locator('.el-tree')).toContainText('函数模板');
  await expect(fed.locator('.el-tree')).toContainText('内置参数');
  await expect(fed.locator('.el-tree')).toContainText('本指标值（e2e_lib_a）');
  await expect(fed.locator('.el-tree')).toContainText('完成率（value）');
  await expect(fed.locator('.el-tree')).toContainText('目标值');

  //⑤点叶子插入且弹窗不关（连点）；取完成率的"本期实际值"
  const rawLeaf = fed.locator('.formula-leaf').filter({ hasText: '本期实际值' }).first();
  await rawLeaf.click();
  await expect(fed.locator('textarea')).toHaveValue('{grp.unit.item.e2e_lib_a.value}');
  await expect(fed).toBeVisible();

  //⑥清空后点 sum 函数模板（双计分值→双参真实 key），静态校验出绿字
  await fed.locator('textarea').fill('');
  await fed.locator('.formula-leaf').filter({ hasText: 'sum 求和' }).click();
  await expect(fed.locator('textarea')).toHaveValue('sum({grp.unit.item.e2e_lib_a.value}, {grp.unit.item.e2e_lib_a.v2})');
  await fed.getByRole('button', { name: '校验' }).click();
  await expect(fed.locator('.fed-ok')).toContainText('静态校验通过');

  //⑦保存回写→弹窗关、回显条出中文蓝标签
  await fed.getByRole('button', { name: '保存' }).click();
  await fed.waitFor({ state: 'hidden' });
  await expect(d.locator('.lfe-strip .lfe-seg--name').first()).toContainText('完成率');

  //⑧抽屉提交→成功通知→落库内容核验
  await d.getByRole('button', { name: '提交创建' }).click();
  await expectNotice(page, '创建成功');
  await d.waitFor({ state: 'hidden', timeout: 8000 });

  const query = await apiFetch<{ data?: Array<{ ID: string }> }>(page, 'POST', '/perfindicator/query', {
    page: 1, pageSize: 10,
    rules: [{ key: 'INDKEY', value: 'e2e_lib_a', compara: '=' }],
  });
  const id = (query as unknown as { data?: Array<{ ID: string }> }).data?.[0]?.ID;
  expect(id, 'e2e_lib_a 应已落库').toBeTruthy();
  const detail = await apiFetch<{ scoreformula: string }>(page, 'GET', `/perfindicator/${id}`);
  expect(detail.scoreformula).toBe('sum({grp.unit.item.e2e_lib_a.value}, {grp.unit.item.e2e_lib_a.v2})');
});

test('编辑指标：佐证值不入树/坏公式红字/跨指标中性放行并落库', async ({ page }) => {
  //①API 造指标：1 计分值 qty + 1 佐证值 proof（seedIndicator 不支持 isassist，本用例自造载荷）
  const created = await apiFetch<unknown>(page, 'POST', '/perfindicator', {
    indkey: 'e2e_lib_b',
    name: 'E2E_LIB 佐证指标B',
    targetid: 'NONE',
    typeIds: [],
    values: [
      { valuekey: 'qty', name: '数量', valuetype: '3', scale: 2, minval: null, maxval: null,
        unit: null, options: [], exnames: null, isrequired: '0', isassist: '0', inputtip: null, validlen: null },
      { valuekey: 'proof', name: '留痕材料', valuetype: '3', scale: 2, minval: null, maxval: null,
        unit: null, options: [], exnames: null, isrequired: '0', isassist: '1', inputtip: null, validlen: null },
    ],
    scoreformula: null,
  });
  const id = (created as { id?: string })?.id ?? (created as string);
  expect(id).toBeTruthy();

  //②列表搜索→编辑，回显条存在
  const row = await searchRow(page, 'e2e_lib_b');
  await row.getByRole('button', { name: '编辑' }).click();
  const d = drawer(page);
  await expect(d.locator('.lfe-strip')).toBeVisible();

  //③开编辑器：佐证值不进树，计分值在树
  await d.locator('.lfe-strip').click();
  const fed = formulaDialog(page);
  const treeText = await fed.locator('.el-tree').innerText();
  expect(treeText).toContain('数量（qty）');
  expect(treeText).not.toContain('proof');
  expect(treeText).not.toContain('留痕材料');

  //④引用佐证值→静态红字
  await fed.locator('textarea').fill('{grp.unit.item.e2e_lib_b.proof}');
  await fed.getByRole('button', { name: '校验' }).click();
  await expect(fed.locator('.fed-err')).toContainText('佐证值');

  //⑤拼错函数名→红字（7 函数白名单）
  await fed.locator('textarea').fill('foo(1)');
  await fed.getByRole('button', { name: '校验' }).click();
  await expect(fed.locator('.fed-err')).toContainText('不支持的函数');

  //⑥跨指标引用→中性放行出绿字（指标库阶段无挂接上下文）
  await fed.locator('textarea').fill('{grp.unit.item.e2e_other.x}');
  await fed.getByRole('button', { name: '校验' }).click();
  await expect(fed.locator('.fed-ok')).toBeVisible();
  await fed.getByRole('button', { name: '保存' }).click();
  await fed.waitFor({ state: 'hidden' });

  //⑦回显条显中性灰标签"跨指标 …"，提交修改落库
  await expect(d.locator('.lfe-seg--var').first()).toContainText('跨指标 e2e_other·x');
  await d.getByRole('button', { name: '提交修改' }).click();
  await expectNotice(page, '更新成功');
  await d.waitFor({ state: 'hidden', timeout: 8000 });

  const detail = await apiFetch<{ scoreformula: string }>(page, 'GET', `/perfindicator/${id}`);
  expect(detail.scoreformula).toBe('{grp.unit.item.e2e_other.x}');
});

test('纯文本值指标：函数组灰化且公式校验判不计分，放弃不落库', async ({ page }) => {
  await page.getByRole('button', { name: '新建指标' }).click();
  const d = drawer(page);
  await formItem(page, '指标名称', d).locator('input').fill('E2E_LIB 文本指标C');
  await formItem(page, '指标标识', d).locator('input').fill('e2e_lib_c');
  await addValue(page, '备注', 'note', '文本');

  await d.locator('.lfe-strip').click();
  const fed = formulaDialog(page);
  //函数模板组整组灰化，提示不能配置得分公式
  await expect(fed.locator('.el-tree')).toContainText('本指标无非佐证计分值');
  await expect(fed.locator('.formula-node--disabled').first()).toBeVisible();

  //手敲公式也被静态闸拒（不计分指标）
  await fed.locator('textarea').fill('1+1');
  await fed.getByRole('button', { name: '校验' }).click();
  await expect(fed.locator('.fed-err')).toContainText('不计分指标');

  //取消关弹窗，再放弃抽屉（脏确认）→列表无此指标
  await fed.getByRole('button', { name: '取消' }).click();
  await fed.waitFor({ state: 'hidden' });
  await closeDrawerDiscard(page);

  const query = await apiFetch<{ data?: unknown[] }>(page, 'POST', '/perfindicator/query', {
    page: 1, pageSize: 10,
    rules: [{ key: 'INDKEY', value: 'e2e_lib_c', compara: '=' }],
  });
  expect((query as unknown as { data?: unknown[] }).data ?? []).toHaveLength(0);
});

test('存量公式无损回显：编辑开窗原文一致且人话分段', async ({ page }) => {
  const formula = 'sum({grp.unit.item.e2e_lib_d.value})';
  await apiFetch(page, 'POST', '/perfindicator', {
    indkey: 'e2e_lib_d',
    name: 'E2E_LIB 存量指标D',
    targetid: 'NONE',
    typeIds: [],
    values: [{ valuekey: 'value', name: '得分', valuetype: '3', scale: 2, minval: null, maxval: null,
      unit: null, options: [], exnames: null, isrequired: '0', isassist: '0', inputtip: null, validlen: null }],
    scoreformula: formula,
  });

  const row = await searchRow(page, 'e2e_lib_d');
  await row.getByRole('button', { name: '编辑' }).click();
  const d = drawer(page);
  //回显条：蓝标签=值中文名
  await expect(d.locator('.lfe-seg--name').first()).toContainText('得分');

  await d.locator('.lfe-strip').click();
  const fed = formulaDialog(page);
  await expect(fed.locator('textarea')).toHaveValue(formula);
  await fed.getByRole('button', { name: '取消' }).click();
  await fed.waitFor({ state: 'hidden' });
  //无脏改，抽屉取消直接关
  await d.getByRole('button', { name: '取消' }).click();
  await d.waitFor({ state: 'hidden', timeout: 8000 });
});
