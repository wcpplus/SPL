import type { DataQuery } from "@/types/commons/DataQuery";
import type { SortInfo } from "@/types/elementplus/SortInfo";

//执行封装排序条件
const getSortQuery = (data: SortInfo): DataQuery => {
  const query: DataQuery = { sorts: [] };
  if (data.order == "ascending") {
    query.sorts = [{ field: data.prop, sort_type: "ASC" }];
  }
  if (data.order == "descending") {
    query.sorts = [{ field: data.prop, sort_type: "DESC" }];
  }
  return query;
};

/**
 * 动态适应不同长度的日期时间格式化
 * 支持格式：
 * - 4位：年 (yyyy) → 2026
 * - 6位：年月 (yyyyMM) → 2026-02
 * - 8位：年月日 (yyyyMMdd) → 2026-02-23
 * - 12位：年月日时分 (yyyyMMddHHmm) → 2026-02-23 20:08
 * - 14位：年月日时分秒 (yyyyMMddHHmmss) → 2026-02-23 20:08:30
 *
 * @param dateTimeString 输入的时间字符串
 * @returns 格式化后的时间字符串，如果格式不支持则返回原字符串
 */
const formatDateTime = (dateTimeString: string): string => {
  // 检查输入是否为字符串
  if (typeof dateTimeString !== "string") {
    return dateTimeString;
  }

  // 去除可能的空格
  const trimmed = dateTimeString.trim();

  // 检查是否全为数字
  if (!/^\d+$/.test(trimmed)) {
    return dateTimeString;
  }

  const len = trimmed.length;

  // 根据长度动态格式化
  switch (len) {
    case 4:
      // yyyy → 2026
      return trimmed;

    case 6:
      // yyyyMM → 2026-02
      return `${trimmed.slice(0, 4)}-${trimmed.slice(4, 6)}`;

    case 8:
      // yyyyMMdd → 2026-02-23
      return `${trimmed.slice(0, 4)}-${trimmed.slice(4, 6)}-${trimmed.slice(6, 8)}`;

    case 12:
      // yyyyMMddHHmm → 2026-02-23 20:08
      return `${trimmed.slice(0, 4)}-${trimmed.slice(4, 6)}-${trimmed.slice(6, 8)} ${trimmed.slice(8, 10)}:${trimmed.slice(10, 12)}`;

    case 14:
      // yyyyMMddHHmmss → 2026-02-23 20:08:30
      return `${trimmed.slice(0, 4)}-${trimmed.slice(4, 6)}-${trimmed.slice(6, 8)} ${trimmed.slice(8, 10)}:${trimmed.slice(10, 12)}:${trimmed.slice(12, 14)}`;

    default:
      // 不支持的长度，返回原字符串
      console.warn(`不支持的时间格式长度：${len}，输入：${dateTimeString}`);
      return dateTimeString;
  }
};

export default { getSortQuery, formatDateTime };
