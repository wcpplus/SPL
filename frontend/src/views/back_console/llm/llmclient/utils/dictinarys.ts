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

const formatFunckey = (_row: unknown, _column: unknown, cellValue: string) => {
  const dic: { [key: string]: string } = {
    TALK: "对话模型",
    EMB: "向量模型",
    IMG_U: "图片理解",
  };
  return dic[cellValue] || "未知";
};

/**
 * 实现类CLASS：只展示类名，去掉包名（com.farm2.llm.client.impl.XxxImpl -> XxxImpl）
 * @param _row
 * @param _column
 * @param cellValue
 * @returns
 */
const formatImplClass = (_row: never, _column: never, cellValue: string) => {
  if (!cellValue) {
    return "";
  }
  const idx = cellValue.lastIndexOf(".");
  return idx >= 0 ? cellValue.substring(idx + 1) : cellValue;
};

export default { formatSTATE, formatTime, formatFunckey, formatImplClass };
