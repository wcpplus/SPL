import farmTableUtils from "@/hook/farmTableUtils";
/**
 * 用户状态：
 * 
 *  import dic from './utils/dictinarys'
 * 转义 用于el-table-column 的 :formatter="dic.formatSTATE" 转义数据列表数据值
 * @param _row
 * @param _column
 * @param cellValue
 * @returns
 */
const formatSTATE = (_row: never, _column: never, cellValue: string) => {
  const dic: { [key: string]: string } = {
    "0": "禁用",
    "1": "可用",
  };
  return dic[cellValue] || "未知";
};


/**
 * import dic from './utils/dictinarys'
 * 转义 用于el-table-column 的 :formatter="dic.formatTime" 转义数据列表数据值
 * 格式化时间
 * @param _row
 * @param _column
 * @param cellValue
 * @returns
 */
const formatTime = (_row: never, _column: never, cellValue: string) => {
  return farmTableUtils.formatDateTime(cellValue);
};

/**
 * 实现类（classkey）格式化
 * 用于el-table-column 的 :formatter="dic.formatClasskey"
 * 直接展示原始类名（与表中存储一致）；如需友好名请走 /loadAllVars 接口或新建字典接口
 * @param _row
 * @param _column
 * @param cellValue
 * @returns
 */
const formatClasskey = (_row: never, _column: never, cellValue: string) => {
  return cellValue || '-';
};
export default { formatSTATE, formatTime, formatClasskey };
