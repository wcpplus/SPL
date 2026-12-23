import { test, expect, type Page } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { apiFetch, seedIndicator, teardownE2E } from '../helpers/api';
import { createConfirmProject, uniqueProkey, type ConfirmProjectBed } from '../helpers/confirmbed';

/**GET /perfindicator/{id}/refprojects 返回行（仅声明断言用到的字段，spec 内本地定义不引 src） */
interface RefProject {
  projectid: string;
  pubstate: string;
  gitemcount: number;
  groups: Array<{ groupid: string; groupname: string; grouptype: string }>;
}

/**
 * 指标管理"方案引用"列与引用清单弹窗（2026-12-09）。
 * 前置：5173 dev + 8180 后端在线；sysadmin/111111。
 * 数据：全部 e2e_ 前缀（confirmbed 自带床：项目+环评组+单元+指标+挂接），afterEach teardownE2E 自清，可重复执行。
 * 覆盖：
 *  ①后端清单接口：同指标跨两方案=按方案去重 2 行，gitemcount 各组 1；
 *  ②列表 REFCOUNT 列：被两方案引用显示 2，无引用指标显示灰色 0 且无链接；
 *  ③弹窗：两方案名/草稿态/涉及评价组；点方案名路由跳考核项目页并自动开设计器（?designer= 直达）。
 */

test.beforeEach(async ({ page }) => {
  await uiLogin(page);
  await page.goto('/system/perfindicator');
  await page.getByRole('button', { name: '新建指标' }).waitFor({ state: 'visible' });
});

test.afterEach(async ({ page }) => {
  //按 e2e_ 前缀删项目（级联组/单元/挂接）再删指标，顺序与挂接删除保护兼容
  await teardownE2E(page).catch(() => undefined);
});

/**关键字搜索后取唯一命中行（搜索框映射 NAME/INDKEY） */
async function searchAndSingleRow(page: Page, keyword: string) {
  const search = page.locator('input[placeholder="标识|名称"]');
  await search.fill(keyword);
  await search.press('Enter');
  const row = page.locator('.el-table__row').first();
  await row.waitFor({ state: 'visible', timeout: 10000 });
  await expect(page.locator('.el-table__row')).toHaveCount(1);
  return row;
}

test('引用数列→清单弹窗→跳转方案设计器全链路', async ({ page }) => {
  //①造床：两项目各挂自身指标；再把床1指标跨项目挂到床2的环评组（床1指标=2 方案引用）
  const bed1: ConfirmProjectBed = await createConfirmProject(page, {
    prokey: uniqueProkey('rpa'), name: 'E2E引用床甲', needMgrConfirm: '0',
  });
  const bed2: ConfirmProjectBed = await createConfirmProject(page, {
    prokey: uniqueProkey('rpb'), name: 'E2E引用床乙', needMgrConfirm: '0',
  });
  await apiFetch(page, 'POST', '/perfgitem', {
    groupid: bed2.groupId, indid: bed1.indicatorId, dynamicadd: '0', weight: 0,
  });

  //②后端清单接口锁口径：2 个方案各 1 处挂接，均为草稿态
  const refs = await apiFetch<RefProject[]>(
    page, 'GET', `/perfindicator/${bed1.indicatorId}/refprojects`);
  expect(refs).toHaveLength(2);
  expect(refs.map((r) => r.projectid).sort()).toEqual([bed1.projectId, bed2.projectId].sort());
  expect(refs.every((r) => r.gitemcount === 1 && r.pubstate === '0')).toBeTruthy();
  expect(refs.every((r) => r.groups[0]?.groupname === '确认评价组')).toBeTruthy();

  //③列表引用列：床1指标显示可点的 2
  const indName = 'E2E引用床甲-评分项';
  const row = await searchAndSingleRow(page, indName);
  await expect(row.locator('.ref-link')).toHaveText('2');

  //④点开弹窗：两方案名、草稿标签、评价组名都在。
  //  普通列元素被左右固定列的 sticky .cell 浮层盖住，几何点击（含 force）落点会被浮层抢走；
  //  直接在 DOM 元素上派发 click，Vue 的 @click 必收到（元素存在性已由上一条 toHaveText 保证）
  await row.locator('.ref-link').evaluate((el) => el.click());
  const drawer = page.locator('.el-drawer.farm2-data-form:visible').last();
  await drawer.waitFor({ state: 'visible', timeout: 10000 });
  await expect(drawer).toContainText('方案引用');
  await expect(drawer).toContainText('被 2 个方案引用');
  await expect(drawer).toContainText('E2E引用床甲');
  await expect(drawer).toContainText('E2E引用床乙');
  await expect(drawer.locator('.el-tag', { hasText: '草稿' })).toHaveCount(2);
  await expect(drawer.locator('.group-tag', { hasText: '确认评价组' })).toHaveCount(2);

  //⑤点方案名=路由跳考核项目页带 designer query，方案页挂载后自动开设计器
  await drawer.locator('.proj-link', { hasText: 'E2E引用床甲' }).click();
  await page.waitForURL(new RegExp('/system/perfproject\\?designer=' + bed1.projectId));
  const designer = page.locator('.perf-design-drawer');
  await designer.waitFor({ state: 'visible', timeout: 15000 });
  await expect(designer).toContainText('E2E引用床甲');
});

test('无引用指标显示灰色 0 且不可点', async ({ page }) => {
  await seedIndicator(page, {
    indkey: 'rp_zero', name: '无引用指标',
    values: [{ valuekey: 'value', name: '得分', valuetype: '3' }],
  });

  const row = await searchAndSingleRow(page, 'e2e_无引用指标');
  await expect(row.locator('.ref-zero')).toHaveText('0');
  await expect(row.locator('.ref-link')).toHaveCount(0);
});
