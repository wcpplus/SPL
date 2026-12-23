/**指标域字典（指标管理页/表单/预览共用；R23 值类型编码对齐动态表单 FormFieldType）*/

/**
 * 值类型（R23 平权模型，占用 farm2-form FormFieldType 同一编码空间；本批白名单 6 种）：
 * 3数字 / 11选项单选 / 1文本 / 2长文本 / 4日期 / 7附件。
 * 后续放开 12多选/5字典/14时间只改白名单与渲染器，perf_ivalue 表结构不变。
 */
export const VALUE_TYPE_OPTIONS = [
  { value: '3', label: '数字' },
  { value: '11', label: '选项单选' },
  { value: '1', label: '文本' },
  { value: '2', label: '长文本' },
  { value: '4', label: '日期' },
  { value: '7', label: '附件' },
];
const VALUE_TYPE_MAP: Record<string, string> = Object.fromEntries(
  VALUE_TYPE_OPTIONS.map((o) => [o.value, o.label]));
/**数字/选项=可计分类型（得分四态判定） */
export const SCORABLE_TYPES = ['3', '11'];
/**文本族（挂长度上限） */
export const TEXT_LIKE_TYPES = ['1', '2'];

const formatValueType = (t: string) => VALUE_TYPE_MAP[t] || t;

/**14 位时间→yyyy-MM-dd HH:mm */
const formatTime14 = (time14: string): string => {
  if (!time14 || time14.length < 12) return time14 || '';
  return `${time14.substring(0, 4)}-${time14.substring(4, 6)}-${time14.substring(6, 8)} `
    + `${time14.substring(8, 10)}:${time14.substring(10, 12)}`;
};

/**14 位时间→yyyy-MM-dd（只到日） */
const formatDate14 = (time14: string): string => {
  if (!time14 || time14.length < 8) return time14 || '';
  return `${time14.substring(0, 4)}-${time14.substring(4, 6)}-${time14.substring(6, 8)}`;
};

export default {
  formatValueType,
  formatTime14,
  formatDate14,
};
