/**
 * 指标值行排序：按后台值定义顺序排列“本人可填 + 前排回显”合并后的行。
 *
 * 背景：调用方传入的 values 可能已按本单元权限过滤，而纯回显字段来自 echoGroups。
 * 若先合并可填字段、再追加回显字段，会变成“能填的排前面”，偏离指标值配置顺序。
 * orderValues 只提供顺序，不参与字段显隐；未传时维持调用方原合并顺序（旧预览零影响）。
 */
export interface RowValueKeyLike {
  valuekey: string;
}

export const orderPerfRowLines = <T>(
  lines: T[],
  orderValues: RowValueKeyLike[] | undefined,
  keyOf: (line: T) => string,
): T[] => {
  if (!orderValues) { return lines; }
  const order = new Map<string, number>();
  orderValues.forEach((v, index) => {
    if (!order.has(v.valuekey)) { order.set(v.valuekey, index); }
  });
  const rank = (line: T): number => order.get(keyOf(line)) ?? Number.MAX_SAFE_INTEGER;
  //JS 稳定排序：不在完整值顺序里的历史/失效字段保持原相对顺序，并排在已知字段之后。
  return [...lines].sort((a, b) => rank(a) - rank(b));
};
