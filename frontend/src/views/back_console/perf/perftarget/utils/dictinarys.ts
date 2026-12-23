/**目标域字典转义函数（目标管理页/标签管理弹窗/变更历史共用）*/

/**状态：1启用、0禁用、9删除（F2 目标管理页表格列 formatter 用） */
const formatSTATE = (row: { STATE: string }) => {
  return row.STATE === '1' ? '启用' : row.STATE === '0' ? '禁用' : '删除';
};

/**标签色板（对齐系统主题色：蓝绿=base.css 主题 primary/success，红橙=主题 danger/warning，
 * 紫青=门户分类板，黄=明亮扁平纯色；灰=EP info。
 * 注：标签是"标识"语义非警戒语义，红橙黄入板系用户拍板（2026-10-23），不影响门户看板"红橙=警戒"纪律） */
export const TAG_COLOR_MAP: Record<string, string> = {
  BLUE: '#4379c6',
  GREEN: '#4fbe87',
  PURPLE: '#7E6BC4',
  CYAN: '#3FA7D6',
  YELLOW: '#F2C94C',
  ORANGE: '#e6a23c',
  RED: '#ef6d59',
  GRAY: '#909399',
};

/**色板值→展示色（空/未知=默认浅灰） */
const tagColor = (color: string): string => {
  return TAG_COLOR_MAP[color] || '#A8ABB2';
};

/**目标层级 */
export const TGTLEVEL_MAP: Record<string, string> = {
  '1': '企业', '2': '部门', '3': '岗位', '4': '个人',
};
const formatTGTLEVEL = (row: { TGTLEVEL: string }) => TGTLEVEL_MAP[row.TGTLEVEL] || row.TGTLEVEL;

/**层级色签（蓝绿紫青，同分类板语言） */
const levelColor = (level: string): string => {
  return { '1': TAG_COLOR_MAP.BLUE, '2': TAG_COLOR_MAP.GREEN, '3': TAG_COLOR_MAP.PURPLE, '4': TAG_COLOR_MAP.CYAN }[level]
    || TAG_COLOR_MAP.GRAY;
};

/**考核节奏 */
const formatCYCLETYPE = (row: { CYCLETYPE: string }) => {
  return { '1': '月', '2': '季', '3': '半年', '4': '年', '5': '不限' }[row.CYCLETYPE] || row.CYCLETYPE;
};

/**可见范围 */
const formatVISRANGE = (row: { VISRANGE: string }) => {
  return row.VISRANGE === '1' ? '全员公开' : '按数据权限';
};

/**14 位时间→yyyy-MM-dd HH:mm */
const formatTime14 = (time14: string): string => {
  if (!time14 || time14.length < 12) return time14 || '';
  return `${time14.substring(0, 4)}-${time14.substring(4, 6)}-${time14.substring(6, 8)} ${time14.substring(8, 10)}:${time14.substring(10, 12)}`;
};

/**8 位日期→yyyy-MM-dd */
const formatDate8 = (date8: string): string => {
  if (!date8 || date8.length !== 8) return date8 || '';
  return `${date8.substring(0, 4)}-${date8.substring(4, 6)}-${date8.substring(6, 8)}`;
};

/**审计动作 */
export const AUDIT_ACTION_MAP: Record<string, string> = {
  EDIT: '变更', DISABLE: '禁用', ENABLE: '恢复', DELETE: '删除', ALIGN_DEL: '对齐级联清理',
};
const formatACTION = (row: { ACTION: string }) => AUDIT_ACTION_MAP[row.ACTION] || row.ACTION;

/**审计字段名翻译（变更历史"旧→新"展示用） */
export const AUDIT_FIELD_MAP: Record<string, string> = {
  NAME: '名称', TGTLEVEL: '层级', ORGID: '绑定机构', POSTID: '绑定岗位', OWNERKEY: '绑定人员',
  TGTFORM: '形态', CYCLETYPE: '考核节奏', BEGINDATE: '有效期起', ENDDATE: '有效期止',
  VISRANGE: '可见范围', TAGS: '标签', CONTENT: '描述', STATE: '状态', VERSION: '版本号',
};

export default {
  formatSTATE,
  tagColor,
  levelColor,
  formatTGTLEVEL,
  formatCYCLETYPE,
  formatVISRANGE,
  formatTime14,
  formatDate8,
  formatACTION,
};
