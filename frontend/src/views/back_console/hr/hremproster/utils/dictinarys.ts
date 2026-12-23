/**
 * 员工管理字典/格式化：
 * 任职状态/账号状态/权限类型直接复用用户管理的字典，不复制（单点维护）；
 * 本文件只补员工管理特有的入职日期格式化。
 */
import localDic from '@/views/system/localuser/utils/dictinarys';

/** 入职日期 yyyyMMdd → yyyy-MM-dd（el-table formatter；空值/异常值显示 —） */
const formatEntryDate = (_row: unknown, _column: unknown, cellValue: unknown): string => {
  const text = cellValue == null ? '' : String(cellValue);
  if (text.length !== 8) return '—';
  return `${text.slice(0, 4)}-${text.slice(4, 6)}-${text.slice(6, 8)}`;
};

export default { ...localDic, formatEntryDate };
