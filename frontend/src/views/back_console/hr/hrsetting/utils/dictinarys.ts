import farmTableUtils from "@/hook/farmTableUtils";
/**
 * 数据状态：
 * 转义 用于el-table-column 的 :formatter="dic.formatSTATE" 转义数据列表数据值
 */
const formatSTATE = (_row: never, _column: never, cellValue: string) => {
  const dic: { [key: string]: string } = {
    "0": "禁用",
    "1": "开放",
  };
  return dic[cellValue] || "未知";
};

/**
 * 转义 用于el-table-column 的 :formatter="dic.formatTime" 格式化时间
 */
const formatTime = (_row: never, _column: never, cellValue: string) => {
  return farmTableUtils.formatDateTime(cellValue);
};
export default { formatSTATE, formatTime };
