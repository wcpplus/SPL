import { defineConfig } from '@playwright/test';
import { fileURLToPath } from 'node:url';

//产物路径锚定配置文件目录：outputDir 的相对路径实测按运行 cwd 解析，
//从 frontend/ 运行时会落到 frontend/test-results（绕过 e2e/.gitignore）
const here = fileURLToPath(new URL('.', import.meta.url));

/**
 * F6-2 L3 真实录入验收（Playwright）。
 * 前置：
 *  1. 前端 dev server：frontend 目录 npm run dev（默认 5173，index.html 的
 *     data-config-base-url 指向后端，可被 E2E_API 覆盖同源场景）；
 *  2. 后端 8180 已加载最新 farm2-perf（含 POST /api/perfproject/{id}/validate）；
 *  3. 开发库内置 sysadmin/111111（免图形验证码）。
 * 运行：npx playwright test（在 frontend 目录）
 * 数据：所有方案/指标统一 E2E_ 前缀，afterEach 调接口清理，可重复执行。
 */
export default defineConfig({
  testDir: './specs',
  //产物（截图/trace）锚定 e2e/ 内（相对路径实测按运行 cwd 解析，会错位到 frontend/）
  outputDir: `${here}test-results`,
  timeout: 90000,
  expect: { timeout: 10000 },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [
    ['list'],
    ['html', { open: 'never', outputFolder: `${here}report` }],
  ],
  projects: [
    {
      name: 'chromium-local',
      use: {
        //本机已装完整 chromium-1248（无需下载 headless shell）；E2E_CHROMIUM 可覆盖
        launchOptions: {
          executablePath:
            process.env.E2E_CHROMIUM
            || 'C:\\Users\\macpl\\AppData\\Local\\ms-playwright\\chromium-1248\\chrome-win64\\chrome.exe',
        },
      },
    },
  ],
  use: {
    baseURL: process.env.E2E_BASE || 'http://127.0.0.1:5173',
    actionTimeout: 15000,
    navigationTimeout: 30000,
    trace: 'retain-on-failure',
    //video 需额外 ffmpeg 二进制，默认关；需要时 npx playwright install ffmpeg 后改 retain-on-failure
    video: 'off',
    screenshot: 'only-on-failure',
  },
});
