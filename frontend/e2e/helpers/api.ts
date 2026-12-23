import type { Page } from '@playwright/test';
import { API_BASE, PREFIX } from './env';

/**
 * 在浏览器页面上下文内调后端 API（复用 sessionStorage 的 jwt，token 不出浏览器进程）。
 * 业务数据均为 E2E_ 前缀的测试数据。
 */
export async function apiFetch<T = unknown>(
  page: Page,
  method: string,
  path: string,
  body?: unknown,
): Promise<T> {
  const result = await page.evaluate(
    async ({ base, method, path, body }) => {
      const token = sessionStorage.getItem('jwt') || '';
      const resp = await fetch(base + path, {
        method,
        headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
        body: body === undefined ? undefined : JSON.stringify(body),
      });
      const json = await resp.json().catch(() => ({}));
      return { status: resp.status, json };
    },
    { base: API_BASE, method, path, body },
  );
  const wrapped = result as { status: number; json: { code: number; msg?: string; data: T } };
  if (wrapped.json.code !== 1) {
    throw new Error(`API ${method} ${path} 失败: ${wrapped.status} ${wrapped.json.msg ?? ''}`);
  }
  return wrapped.json.data;
}

export interface SeedOption {
  label: string;
  value: string;
  score: number;
}

export interface SeedValue {
  valuekey: string;
  name: string;
  valuetype: string; // 3 数字 / 11 选项 / 2 长文本
  scale?: number;
  //数值型指标的区间上下限，落 perf_ivalue.MINVAL/MAXVAL；F6-4 达标率（count_ratio）判据依赖 MAXVAL
  minval?: number | null;
  maxval?: number | null;
  options?: SeedOption[];
}

export interface SeedIndicator {
  indkey: string;
  name: string;
  values: SeedValue[];
  scoreformula?: string | null;
}

/** 预置指标库指标（指标定义 UI 不是本轮验证对象，走 API 预置） */
export async function seedIndicator(page: Page, ind: SeedIndicator): Promise<string> {
  const created = await apiFetch<string | { id: string }>(page, 'POST', '/perfindicator', {
    indkey: PREFIX + ind.indkey,
    name: PREFIX + ind.name,
    targetid: 'NONE',
    typeIds: [],
    values: ind.values.map((v) => ({
      valuekey: v.valuekey,
      name: v.name,
      valuetype: v.valuetype,
      scale: v.scale ?? 2,
      minval: v.minval ?? null,
      maxval: v.maxval ?? null,
      unit: null,
      options: v.options ?? [],
      exnames: null,
      isrequired: '0',
      inputtip: null,
      validlen: null,
    })),
    scoreformula: ind.scoreformula ?? null,
  });
  //7116703d 起 perf 控制器建主键统一 IdResult 包装（data={id}），归一为裸字符串维持本 helper 的历史契约；
  //裸字符串返回（旧构建/其他模块）原样透传
  return typeof created === 'string' ? created : created.id;
}

/** 解包 IdResult 风格的建主键响应（{id}→id 字符串），供直接调 apiFetch 的用例复用 */
export function unwrapId(r: string | { id: string } | null | undefined): string {
  return typeof r === 'string' ? r : (r?.id ?? '');
}

interface Row {
  ID?: string;
  PROKEY?: string;
  INDKEY?: string;
}

async function queryAll(page: Page, path: string, ruleKey: string, prefixVal: string): Promise<Row[]> {
  const data = await apiFetch<{ data: Row[] }>(page, 'POST', path, {
    page: 1,
    pageSize: 500,
    rules: [{ key: ruleKey, value: prefixVal + '%', compara: 'LIKE' }],
  });
  return (data as unknown as { data?: Row[] }).data ?? (data as unknown as Row[]) ?? [];
}

/** 删除全部 E2E_ 前缀项目（后端级联删除组/单元/挂接/引用行）与指标 */
export async function teardownE2E(page: Page): Promise<void> {
  const projects = await queryAll(page, '/perfproject/query', 'PROKEY', PREFIX).catch(() => []);
  for (const p of projects) {
    if (p.ID) {
      await apiFetch(page, 'DELETE', '/perfproject/' + p.ID).catch(() => undefined);
    }
  }
  const indicators = await queryAll(page, '/perfindicator/query', 'INDKEY', PREFIX).catch(() => []);
  for (const i of indicators) {
    if (i.ID) {
      await apiFetch(page, 'DELETE', '/perfindicator/' + i.ID).catch(() => undefined);
    }
  }
}
