/**数据注册页字典转义（F6-1；码值与后端 PerfDataSubjectEnum/DDL 注释对齐）*/

/**主体类型：1人/2机构/3公司 */
export const SUBJECT_MAP: Record<string, string> = {
  '1': '人',
  '2': '机构',
  '3': '公司',
};

/**注册行状态：1启用/0停用/9删除 */
const formatSTATE = (row: { STATE: string }) => {
  return row.STATE === '1' ? '启用' : row.STATE === '0' ? '停用' : '删除';
};

/**池行来源：1HTTP/2Excel/3事件/4手工录入 */
export const SOURCE_MAP: Record<string, string> = {
  '1': 'HTTP 推送',
  '2': 'Excel 导入',
  '3': '事件注入',
  '4': '手工录入',
};

/**批次态：1全成/2部分成功（含全败） */
export const LSTATE_MAP: Record<string, string> = {
  '1': '全部成功',
  '2': '部分成功',
};

/**僵尸原因码→中文（F6-1 仅 IVALUE_LOST，后续维度随 F6-2 扩） */
export const ZOMBIE_REASON_MAP: Record<string, string> = {
  IVALUE_LOST: '指标值已删除或停用',
};

/**僵尸原因串转中文标签（逗号分隔多原因） */
export const zombieText = (flags?: string | null): string => {
  if (!flags) {
    return '';
  }
  return flags.split(',').map((f) => ZOMBIE_REASON_MAP[f] ?? f).join('；');
};

/**14 位时间→yyyy-MM-dd HH:mm */
const formatTime14 = (time14?: string | null): string => {
  if (!time14 || time14.length < 12) {
    return time14 || '';
  }
  return `${time14.substring(0, 4)}-${time14.substring(4, 6)}-${time14.substring(6, 8)} `
    + `${time14.substring(8, 10)}:${time14.substring(10, 12)}`;
};

/**8 位日期→yyyy-MM-dd */
const formatDate8 = (date8?: string | null): string => {
  if (!date8 || date8.length !== 8) {
    return date8 || '';
  }
  return `${date8.substring(0, 4)}-${date8.substring(4, 6)}-${date8.substring(6, 8)}`;
};

export default {
  formatSTATE,
  formatTime14,
  formatDate8,
};
