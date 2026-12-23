import farmTableUtils from "@/hook/farmTableUtils";
/**
 * 任职/汇报记录状态（与 hr_emp_position/hr_emp_manager 的 STATE 列 COMMENT 一致）：
 * 转义 用于el-table-column 的 :formatter="dic.formatSTATE"
 */
const formatSTATE = (_row: never, _column: never, cellValue: string) => {
  const dic: { [key: string]: string } = {
    "0": "作废",
    "1": "有效",
  };
  return dic[cellValue] || "未知";
};

/**
 * 变动类型（与 hr_emp_position.CHANGETYPE 列 COMMENT 一致：1入职、2调岗、3兼职调整、4晋升/降级、9初始化）
 */
const formatCHANGETYPE = (_row: never, _column: never, cellValue: string) => {
  const dic: { [key: string]: string } = {
    "1": "入职",
    "2": "调岗",
    "3": "兼职调整",
    "4": "晋升/降级",
    "9": "初始化",
  };
  return dic[cellValue] || cellValue;
};

/**
 * 生命周期事件（hr_emp_lifecycle.EVENT：1入职、2转正、3离职、4退休）
 */
const formatEVENT = (_row: never, _column: never, cellValue: string) => {
  const dic: { [key: string]: string } = {
    "1": "入职",
    "2": "转正",
    "3": "离职",
    "4": "退休",
  };
  return dic[cellValue] || cellValue;
};

/**
 * 结束日期（NONE 显示为"至今"）
 */
const formatENDDATE = (_row: never, _column: never, cellValue: string) => {
  if (!cellValue || cellValue === 'NONE') return '至今';
  return cellValue;
};

/**
 * 时间格式化
 */
const formatTime = (_row: never, _column: never, cellValue: string) => {
  return farmTableUtils.formatDateTime(cellValue);
};

/**
 * 当前日期 yyyyMMdd（生效日期默认值）
 */
const today = (): string => {
  const d = new Date();
  return '' + d.getFullYear() + String(d.getMonth() + 1).padStart(2, '0') + String(d.getDate()).padStart(2, '0');
};
export default { formatSTATE, formatCHANGETYPE, formatEVENT, formatENDDATE, formatTime, today };
