import farmTableUtils from "@/hook/farmTableUtils";
/**
 * 用户状态：转义 用于el-table-column 的 :formatter="dic.formatSTATE" 转义数据列表数据值
 * @param _row
 * @param _column
 * @param cellValue
 * @returns
 */
const formatSTATE = (_row: never, _column: never, cellValue: string) => {
  const dic: { [key: string]: string } = {
    "0": "禁用",
    "1": "可用",
    "8": "停用",
    "9": "删除",
  };
  return dic[cellValue] || "未知";
};

/**
 * 员工生命周期状态：转义 用于 el-tag（数据来源 hremplifecycle/currentstates 的 STATUSCODE；
 * 1试用 2正式 3离职 4退休）
 */
const formatLIFECYCLE = (cellValue: string) => {
  const dic: { [key: string]: string } = {
    "1": "试用",
    "2": "正式",
    "3": "离职",
    "4": "退休",
  };
  return dic[cellValue] || "未知";
};

/**
 * 用户类型：转义 用于el-table-column 的 :formatter="dic.formatSTATE" 转义数据列表数据值
 * @param _row
 * @param _column
 * @param cellValue
 * @returns
 */
const formatTYPE = (_row: never, _column: never, cellValue: string) => {
  const dic: { [key: string]: string } = {
    "3": "管理员",
    "1": "系统用户",
    "4": "受限用户",
    "9": "接口用户",
  };
  return dic[cellValue] || "未知";
};
/**
 * 格式化时间
 * @param _row
 * @param _column
 * @param cellValue
 * @returns
 */
const formatTime = (_row: never, _column: never, cellValue: string) => {
  return farmTableUtils.formatDateTime(cellValue);
};
export default { formatSTATE, formatTYPE, formatLIFECYCLE, formatTime };
