/** 门户展示格式化工具（HR 全库日期为 yyyyMMdd 字符串，'NONE' 表无固定期限/空） */

/** '20230701' → '2023-07-01'；空/非法返回 null */
export function fmtDate(d?: string | null): string | null {
  if (!d || d === 'NONE' || d.length !== 8) return null;
  return `${d.slice(0, 4)}-${d.slice(4, 6)}-${d.slice(6, 8)}`;
}

/** '20270630' → '2027-06'（合同到期砖）；'NONE' 显无固定期限 */
export function fmtMonth(d?: string | null): string {
  if (!d || d === 'NONE') return '无固定期限';
  if (d.length !== 8) return d;
  return `${d.slice(0, 4)}-${d.slice(4, 6)}`;
}

/** 今天：'2026-10-13（周二）' */
export function todayText(): string {
  const now = new Date();
  const week = ['日', '一', '二', '三', '四', '五', '六'][now.getDay()];
  const p = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${p(now.getMonth() + 1)}-${p(now.getDate())}（周${week}）`;
}
