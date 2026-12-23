import farmTableUtils from "@/hook/farmTableUtils";
import farmViewUtils from "@/hook/farmViewUtils";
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
    "1": "可用", //1开放、0禁用、2待审核、3归档、9删除
    "0": "禁用",
    "2": "待审核",
    "3": "归档",
    "4": "未通过审核",
    "9": "删除",
  };
  return dic[cellValue] || "未知";
};
const formatEDITPOP = (_row: never, _column: never, cellValue: string) => {
  const dic: { [key: string]: string } = {
    "1": "分类",
    "0": "私有",
  };
  return dic[cellValue] || "未知";
};
/**
 * 知识类型：
 *
 *  import dic from './utils/dictinarys'
 * 转义 用于el-table-column 的 :formatter="dic.formatModel" 转义数据列表数据值
 * @param _row
 * @param _column
 * @param cellValue
 * @returns
 */
const formatModel = (_row: never, _column: never, cellValue: string) => {
  const dic: { [key: string]: string } = {
    "1": "文档知识", //知识模型：1文档知识，2资源知识
    "2": "资源知识",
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
const formatSNO = (_row: never, _column: never, num: number) => {
  return farmViewUtils.formatSNO(num);
};
export default {
  formatSTATE,
  formatTime,
  formatModel,
  formatEDITPOP,
  formatSNO,
};
