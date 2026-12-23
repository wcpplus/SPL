import type { Page } from '@playwright/test';
import { ACCOUNT } from './env';

export interface LoginAccount {
  loginname: string;
  password: string;
}

/**
 * 走真实登录界面登录（JWT 在 sessionStorage，每个浏览器上下文独立，
 * 故每个 spec 直接 UI 登录、不落凭据文件）。登录成功的标志=离开 /login。
 *
 * M5（spec27）起支持任意账号：不传参仍用 env.ts 的 sysadmin，26 个老 spec 零影响；
 * 同 page 切换身份时先清 sessionStorage，避免旧 JWT 被路由守卫直接弹走登录页。
 */
export async function uiLogin(page: Page, account: LoginAccount = ACCOUNT): Promise<void> {
  await page.evaluate(() => sessionStorage.clear()).catch(() => undefined);
  await page.goto('/login');
  await page.locator('input[placeholder="登录名"]').fill(account.loginname);
  await page.locator('input[placeholder="登录密码"]').fill(account.password);
  //sysadmin 免图形验证码，imgcode=false 时验证码输入框不渲染；有则等待人工/环境处理
  const codeInput = page.locator('input[placeholder="验证码"]');
  if (await codeInput.isVisible().catch(() => false)) {
    throw new Error('出现图形验证码：测试账户应免验证码，检查后端 imgcode 配置');
  }
  await page.getByRole('button', { name: '登录' }).first().click();
  await page.waitForURL((url) => !url.pathname.startsWith('/login'), { timeout: 20000 });
}
