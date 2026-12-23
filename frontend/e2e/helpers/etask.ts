import type { Page } from '@playwright/test';
import { apiFetch } from './api';
import { API_BASE } from './env';
import { type Row } from './perfcycle';

/**
 * 评价任务真机设施（spec27/28/29 自带床共用）：
 * 测试账号供给（建/删/菜单缓存）、/mine 待办、管理员纠错三件套（退回/重开/改派/关闭）、
 * 附件上传与取票、只读属主校验。全部走真实 HTTP（apiFetch 复用浏览器内 JWT），
 * 与生产前端同一套接口契约。
 */

/** 测试员工固定密码=farm2.config.password.default 出厂值 111111（farm2config.xml 实证） */
export const TEST_USER_PASSWORD = '111111';

export interface TestAccount {
  loginname: string;
  name: string;
  password: string;
}

/** 按登录名查本地用户（DataResult 大写列；查无返 undefined） */
export async function findLocalUser(page: Page, loginname: string): Promise<Row | undefined> {
  const r = await apiFetch<Row>(page, 'POST', '/localuser/query', {
    page: 1,
    pageSize: 10,
    rules: [{ key: 'LOGINNAME', value: loginname, compara: '=' }],
  });
  return (r.data ?? []).find((u: Row) => u.LOGINNAME === loginname);
}

/**
 * 建测试员工账号（幂等：同名残留先逻辑删除再建）。
 * 不传 password——后端 encodePassword 对空密码落系统默认密码；
 * 不显式赋 role：ROLE-EMP 经 farm2config.xml 默认角色虚拟合并自动生效（D-38），
 * 新账号天然持有 029 菜单+087/088 点码。
 */
export async function createTestUser(page: Page, account: TestAccount): Promise<string> {
  const stale = await findLocalUser(page, account.loginname).catch(() => undefined);
  if (stale?.ID) {
    await apiFetch(page, 'DELETE', '/localuser/' + stale.ID).catch(() => undefined);
  }
  const id = await apiFetch<string>(page, 'POST', '/localuser', {
    loginname: account.loginname,
    name: account.name,
    state: '1',
    type: '1',
  });
  return id as unknown as string;
}

/** 按登录名逻辑删除测试账号（容错：不存在视为已清理） */
export async function deleteTestUser(page: Page, loginname: string): Promise<void> {
  const user = await findLocalUser(page, loginname).catch(() => undefined);
  if (user?.ID) {
    await apiFetch(page, 'DELETE', '/localuser/' + user.ID).catch(() => undefined);
  }
}

/** 清后台菜单缓存（建号/授权后必做，否则旧会话菜单帧不含 029） */
export async function clearUserMenuCache(page: Page): Promise<void> {
  await apiFetch(page, 'DELETE', '/caches/clear', ['USER_MENUS_FRAME']);
}

/** D-50 单元当前在评真人票（GET /unit-raters） */
export async function unitRaters(page: Page, anchorEtaskId: string): Promise<Row[]> {
  return apiFetch<Row[]>(page, 'GET', '/perfetask/unit-raters?id=' + encodeURIComponent(anchorEtaskId));
}

/** 员工本人 /mine 待办（scope: todo=仅待评 / all=含已交历史） */
export async function myMine(page: Page, scope: 'todo' | 'all' = 'todo'): Promise<Row[]> {
  const r = await apiFetch<Row>(page, 'POST', '/perfetask/mine', {
    scope,
    page: 1,
    pagesize: 50,
  });
  return r.data ?? [];
}

/** 089 管理员退回（原因必填≤512 字） */
export async function adminReturnTicket(
  page: Page,
  etaskId: string,
  reason: string,
): Promise<void> {
  await apiFetch(page, 'POST', '/perfetask/return', { id: etaskId, reason });
}

/*--------------------------------- F3-4 任务纠错（090） ---------------------------------*/

/** F3-4 统一重开（已交 2/已关 4 → 待评 1+特许标记；原因可选，null/空白服务端清 NOTE） */
export async function adminReopen(
  page: Page,
  etaskId: string,
  reason?: string | null,
): Promise<void> {
  await apiFetch(page, 'POST', '/perfetask/reopen', { id: etaskId, reason: reason ?? null });
}

/** F3-4 任务改派（票/动态行整体过户并归一待评态；不录原因） */
export async function adminReassign(
  page: Page,
  etaskId: string,
  targetRaterKey: string,
): Promise<void> {
  await apiFetch(page, 'POST', '/perfetask/reassign', { id: etaskId, targetRaterKey });
}

/** F3-4 人工关闭（待评 1 → 已关 4，CLOSESOURCE=2；原因可选） */
export async function adminClose(
  page: Page,
  etaskId: string,
  reason?: string | null,
): Promise<void> {
  await apiFetch(page, 'POST', '/perfetask/close', { id: etaskId, reason: reason ?? null });
}

/**
 * F3-4 业务失败取消息（apiFetch 对 code!=1 直接抛错）：
 * 负向断言专用，预期失败时返回错误消息字符串，意外成功抛错让用例显红。
 */
export async function expectApiError(
  page: Page,
  method: string,
  path: string,
  body?: unknown,
): Promise<string> {
  const result = await page.evaluate(
    async ({ base, method, path, body }) => {
      const token = sessionStorage.getItem('jwt') || '';
      const resp = await fetch(base + path, {
        method,
        headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
        body: body === undefined ? undefined : JSON.stringify(body),
      });
      return resp.json().catch(() => ({}));
    },
    { base: API_BASE, method, path, body },
  );
  const wrapped = result as { code: number; msg?: string };
  if (wrapped.code === 1) {
    throw new Error(`预期 ${method} ${path} 业务失败，但返回成功`);
  }
  return wrapped.msg ?? 'unknown error';
}

/** 按 ID 查单条评价任务（093 管理员查询，循环内调用控制 pageSize） */
export async function etaskById(page: Page, cycleId: string, etaskId: string): Promise<Row | undefined> {
  const r = await apiFetch<Row>(page, 'POST', '/perfetask/query', {
    rules: [
      { key: 'CYCLEID', value: cycleId, compara: '=' },
      { key: 'ID', value: etaskId, compara: '=' },
    ],
    page: 1,
    pageSize: 10,
  });
  return (r.data ?? []).find((t: Row) => t.ID === etaskId);
}

/** F3-4 待再关闭钻取：reopenFlag=1 白名单过滤（服务端参数化规则） */
export async function queryReopenFlagged(page: Page, cycleId: string): Promise<Row[]> {
  const r = await apiFetch<Row>(page, 'POST', '/perfetask/query', {
    rules: [{ key: 'CYCLEID', value: cycleId, compara: '=' }],
    reopenFlag: '1',
    page: 1,
    pageSize: 200,
  });
  return r.data ?? [];
}

/*--------------------------------- F3-3 附件 ---------------------------------*/

/** 附件槽定位结果（方案内第一个 valuetype=7 的可填值定义） */
export interface FileSlot {
  gitemId: string;
  indkey: string;
  valuekey: string;
  name: string;
  exnames: string | null;
  /** 挂接是否动态指标（dynamicadd=1）：动态行草稿须走 rowKey+dynRows 协议，不能发 dynId=NONE */
  dynamic: boolean;
}

/**
 * 查任务方案内第一个附件型值槽（valuetype=7，且不在只看不填宇宙）。
 * 测试床方案未挂附件指标时返回 undefined——spec28 据此条件 skip，不擅自改业务方案。
 */
export async function findFileSlot(page: Page, etaskId: string): Promise<FileSlot | undefined> {
  const scheme = await apiFetch<{
    gitems?: Array<{ gitemId: string; indkey?: string | null; dynamicadd?: string; values: Array<{ valuekey: string; name: string; valuetype: string; exnames?: string | null }> }>;
    universe?: Record<string, string[]> | null;
  }>(page, 'GET', '/perfetask/' + etaskId + '/scheme');
  const universe = scheme.universe ?? {};
  for (const g of scheme.gitems ?? []) {
    //宇宙空数组=只看不填，该挂接整体跳过
    if (Array.isArray(universe[g.gitemId]) && universe[g.gitemId].length === 0) {
      continue;
    }
    const allowed = new Set(universe[g.gitemId] ?? []);
    const hit = g.values.find(
      (v) => v.valuetype === '7' && (allowed.size === 0 || allowed.has(v.valuekey)),
    );
    if (hit) {
      return {
        gitemId: g.gitemId,
        indkey: g.indkey ?? '',
        valuekey: hit.valuekey,
        name: hit.name,
        exnames: hit.exnames ?? null,
        dynamic: g.dynamicadd === '1',
      };
    }
  }
  return undefined;
}

export interface UploadedFile {
  id: string;
  title?: string | null;
  filename?: string | null;
  exname?: string | null;
  filesize?: number | null;
}

/**
 * F3-3 绩效专属上传（multipart，点码 094）。在浏览器上下文内发 FormData 复用会话 token；
 * buffer 转 number[] 以跨 evaluate 边界序列化。
 */
export async function uploadAttachment(
  page: Page,
  file: { name: string; mime: string; buffer: Buffer },
  exNames?: string,
): Promise<UploadedFile> {
  const bytes = Array.from(file.buffer);
  const body = await page.evaluate(
    async ({ base, bytes, name, mime, exNames }) => {
      const token = sessionStorage.getItem('jwt') || '';
      const fd = new FormData();
      fd.append('file', new Blob([new Uint8Array(bytes)], { type: mime }), name);
      if (exNames) {
        fd.append('exNames', exNames);
      }
      const resp = await fetch(base + '/perfetask/attachment/upload', {
        method: 'POST',
        headers: { token },
        body: fd,
      });
      return resp.json() as Promise<{ code: number; msg?: string; data: UploadedFile }>;
    },
    { base: API_BASE, bytes, name: file.name, mime: file.mime, exNames: exNames ?? null },
  );
  if (body.code !== 1) {
    throw new Error('附件上传失败: ' + (body.msg ?? 'unknown'));
  }
  return body.data;
}

/** 取票（员工属主校验在服务端） */
export async function getTicket(page: Page, etaskId: string): Promise<{
  items?: Array<{ gitemId: string; rows: Array<{ dynId: string; fileMetas?: Record<string, UploadedFile[]> | null }> }>;
}> {
  return apiFetch(page, 'GET', '/perfetask/' + etaskId + '/ticket');
}
