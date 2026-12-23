import { test, expect, type Page } from '@playwright/test';
import { uiLogin } from '../helpers/auth';

/**
 * P7-3 对话本地持久化 E2E（spec44）。
 * 按"登录账号+智能应用"存 localStorage；打开 /aimin 恢复；只有手动"清空记录"才删除。
 * 不依赖真实大模型：直接写入固定历史消息后 reload。
 */
const AI_PAGE = '/aimin?appkey=APP_QA_HR';
const MSG_BOX = '.llm-chat-msg-box';
const STORAGE_KEY = 'AI_CHAT_V1:sysadmin:APP_QA_HR';
const MARK = '历史回答P44恢复标记';

test.describe.serial('AI 对话持久化 E2E', () => {
  let page: Page;

  test.beforeAll(async ({ browser }) => {
    page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    await uiLogin(page);
  });

  test.afterAll(async () => {
    await page.evaluate((key) => localStorage.removeItem(key), STORAGE_KEY).catch(() => undefined);
    await page.close().catch(() => undefined);
  });

  test('刷新后恢复历史，手动清空后本地记录删除且不再恢复', async () => {
    await page.goto(AI_PAGE);
    await page.locator(MSG_BOX).waitFor({ state: 'visible' });
    await page.evaluate(({ key, mark }) => {
      localStorage.setItem(key, JSON.stringify([
        { msg: '历史提问P44', type: 'user', id: 'p44-u1' },
        {
          msg: '<span class="skc_line_think">调用工具：perf_user_menus<br>'
            + '结果：<a href="/system/perfconfirm">我的评价</a></span>'
            + `<p>${mark}</p><p>正式回答：<a href="/system/perfconfirm">我的评价</a></p>`,
          type: 'sys',
          id: 'p44-s1',
        },
      ]));
    }, { key: STORAGE_KEY, mark: MARK });

    await page.reload();
    await expect(page.locator(MSG_BOX)).toContainText(MARK, { timeout: 10000 });
    await expect(page.locator('.welcome-area')).toHaveCount(0);

    // 思考区里的菜单链接去掉 href（纯文本不可点），正式回答中的链接保留
    const traceLink = page.locator('.skc_line_think a').first();
    await expect(traceLink).toHaveCount(1);
    expect(await traceLink.evaluate(a => a.hasAttribute('href'))).toBe(false);
    await expect(page.locator('p a[href^="/system/perf"]')).toHaveCount(1);

    await page.getByTitle('清空记录').click();
    await expect(page.locator(MSG_BOX)).not.toContainText(MARK);
    const storedAfterClear = await page.evaluate((key) => localStorage.getItem(key), STORAGE_KEY);
    expect(storedAfterClear, '手动清空应删除 localStorage 记录').toBeNull();

    await page.reload();
    await expect(page.locator(MSG_BOX)).not.toContainText(MARK);
    await expect(page.locator('.welcome-area')).toBeVisible();
  });
});
