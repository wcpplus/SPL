import { test, expect, type Page, type Route } from '@playwright/test';
import { uiLogin } from '../helpers/auth';

/**
 * P7-3 绩效菜单链接 E2E（spec43）。
 *
 * 不依赖真实大模型：登录后向 ai_msg 的消息容器注入固定 <a>，验证事件委托与跳转逻辑。
 * 覆盖：
 * 1. PC 有权限的 /system/perf 链接走 SPA（pushState，query/hash 保留）；
 * 2. <a><strong> 嵌套文案也能命中（closest('a')）；
 * 3. 无菜单权限不跳转并提示（mock /current/user 空菜单）；
 * 4. 非 perf 历史链接维持 window.open 原行为；
 * 5. 移动端 UA 不跳 PC 后台页，提示电脑端使用。
 *
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/43-perf-agent-links.spec.ts
 */
const AI_PAGE = '/aimin?appkey=APP_QA_HR';
const MSG_BOX = '.llm-chat-msg-box';
const CONFIRM_PATH = '/system/perfconfirm';
const LEGACY_PATH = '/fqa/view/0123456789abcdef0123456789abcdef';

interface WindowProbe {
  __pushed?: boolean;
  __opened?: Array<[string, string | undefined]>;
}

async function chooseCurrentPage(page: Page) {
  const card = page.locator('.perf-link-choice');
  await card.waitFor({ state: 'visible' });
  await card.getByRole('button', { name: '当前页打开' }).click();
}

async function injectLink(page: Page, href: string, innerHtml = '目标确认') {
  const box = page.locator(MSG_BOX);
  await box.waitFor({ state: 'visible' });
  await box.evaluate((el, payload) => {
    const div = document.createElement('div');
    div.className = 'sys';
    const anchor = document.createElement('a');
    anchor.setAttribute('href', payload.href);
    anchor.innerHTML = payload.innerHtml; // 测试固定字符串
    div.appendChild(anchor);
    el.appendChild(div);
  }, { href, innerHtml });
}

test.describe.serial('绩效助手菜单链接 E2E', () => {
  let page: Page;

  test.beforeAll(async ({ browser }) => {
    page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    await uiLogin(page);
  });

  test.afterAll(async () => {
    await page.close().catch(() => undefined);
  });

  test.beforeEach(async () => {
    // 清掉上一例可能 mock 出的空菜单缓存（LOCAL_USER），保留 jwt；否则后续权限校验会被污染
    await page.evaluate(() => sessionStorage.removeItem('LOCAL_USER'));
    await page.goto(AI_PAGE);
    await page.evaluate(() => localStorage.removeItem('AI_PERF_LINK_OPEN_MODE_V1'));
    await page.locator(MSG_BOX).waitFor({ state: 'visible' });
  });

  test('1. PC 有权限绩效链接走 SPA，query/hash 保留', async () => {
    await page.evaluate(() => {
      const w = window as unknown as WindowProbe;
      w.__pushed = false;
      const original = history.pushState;
      history.pushState = function (...args) {
        w.__pushed = true;
        return original.apply(this, args);
      };
    });
    await injectLink(page, `${CONFIRM_PATH}?cycleid=x#h`);
    await page.locator(`${MSG_BOX} a[href^="${CONFIRM_PATH}"]`).click();
    await chooseCurrentPage(page);

    await page.waitForURL(new RegExp(`${CONFIRM_PATH}\\?cycleid=x#h$`));
    const pushed = await page.evaluate(() => (window as unknown as WindowProbe).__pushed);
    expect(pushed, '应走 router.push/history.pushState 而非整页跳转').toBe(true);
  });

  test('2. 加粗嵌套链接也能命中事件委托', async () => {
    await injectLink(page, CONFIRM_PATH, '<strong>目标确认</strong>');
    await page.locator(`${MSG_BOX} a strong`).click();
    await chooseCurrentPage(page);
    await page.waitForURL(new RegExp(`${CONFIRM_PATH}$`));
  });

  test('3. 无菜单权限：不跳转并给出授权提示', async () => {
    await page.evaluate(() => sessionStorage.removeItem('LOCAL_USER'));
    await page.route('**/api/current/user', (route: Route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 1,
          data: {
            user: { loginname: 'alice', name: '爱丽丝' },
            appMenus: [],
            frameMenus: [],
            implicitActions: [],
            concreteActions: [],
          },
        }),
      }));
    await page.reload();
    await page.locator(MSG_BOX).waitFor({ state: 'visible' });

    await injectLink(page, CONFIRM_PATH);
    await page.locator(`${MSG_BOX} a[href="${CONFIRM_PATH}"]`).click();
    await page.waitForTimeout(300);

    expect(page.url(), '无权时不得跳转到后台页').not.toContain(CONFIRM_PATH);
    await expect(page.locator('.perf-link-choice')).toHaveCount(0);
    await expect(page.locator('.el-notification__content'))
      .toContainText('没有菜单权限', { timeout: 5000 });
    await page.unroute('**/api/current/user');
  });

  test('4. 非 perf 历史链接维持 window.open 原行为', async () => {
    await page.evaluate(() => {
      const w = window as unknown as WindowProbe;
      w.__opened = [];
      window.open = ((url?: string | URL, target?: string) => {
        w.__opened?.push([String(url), target]);
        return null;
      }) as typeof window.open;
    });
    await injectLink(page, LEGACY_PATH);
    await page.locator(`${MSG_BOX} a[href^="/fqa/view/"]`).click();

    const opened = await page.evaluate(() => (window as unknown as WindowProbe).__opened);
    expect(opened?.[0]?.[0]).toBe(LEGACY_PATH);
    expect(opened?.[0]?.[1]).toBe('_self');
  });

  test('5. 勾选“1小时内不再询问”后，再次点击直接按记忆方式打开', async () => {
    await injectLink(page, CONFIRM_PATH);
    await page.locator(`${MSG_BOX} a[href="${CONFIRM_PATH}"]`).click();
    const card = page.locator('.perf-link-choice');
    await card.waitFor({ state: 'visible' });
    await card.locator('.el-checkbox').click();
    await card.getByRole('button', { name: '当前页打开' }).click();
    await page.waitForURL(new RegExp(`${CONFIRM_PATH}$`));

    // 重新进入 AI 页，记忆仍在（localStorage，1 小时有效）
    await page.goto(AI_PAGE);
    await page.locator(MSG_BOX).waitFor({ state: 'visible' });
    await injectLink(page, CONFIRM_PATH);
    await page.locator(`${MSG_BOX} a[href="${CONFIRM_PATH}"]`).click();
    await expect(page.locator('.perf-link-choice')).toHaveCount(0);
    await page.waitForURL(new RegExp(`${CONFIRM_PATH}$`));
  });

  test('6. 非绩效的用户管理链接同样走 SPA 与菜单校验', async () => {
    await injectLink(page, '/system/localuser', '用户管理');
    await page.locator(`${MSG_BOX} a[href="/system/localuser"]`).click();
    await chooseCurrentPage(page);
    await page.waitForURL('**/system/localuser');
  });

  test('7. 移动端不跳 PC 后台页，提示电脑端使用', async ({ browser }) => {
    const context = await browser.newContext({
      userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) '
        + 'AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1',
      isMobile: true,
      viewport: { width: 390, height: 844 },
    });
    const mobilePage = await context.newPage();
    try {
      await uiLogin(mobilePage);
      await mobilePage.goto(AI_PAGE);
      await mobilePage.locator(MSG_BOX).waitFor({ state: 'visible' });
      await injectLink(mobilePage, CONFIRM_PATH);
      await mobilePage.locator(`${MSG_BOX} a[href="${CONFIRM_PATH}"]`).click();
      await mobilePage.waitForTimeout(300);

      expect(mobilePage.url()).not.toContain(CONFIRM_PATH);
      await expect(mobilePage.locator('.el-notification__content'))
        .toContainText('电脑端使用', { timeout: 5000 });
    } finally {
      await context.close();
    }
  });
});
