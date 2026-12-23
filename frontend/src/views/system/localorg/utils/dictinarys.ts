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
 * 转义 用于el-table-column 的 :formatter="dic.formatSTATE" 转义数据列表数据值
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
 * v0.4.2 E: 来源转义（LOCAL / WECOM / DINGTALK / FEISHU）
 */
const formatSOURCE = (_row: never, _column: never, cellValue: string) => {
  const dic: { [key: string]: string } = {
    "LOCAL":    "本地",
    "WECOM":    "企业微信",
    "DINGTALK": "钉钉",
    "FEISHU":   "飞书",
  };
  return dic[cellValue] || cellValue || "本地";
};
export default { formatSTATE, formatTime, formatSOURCE };
