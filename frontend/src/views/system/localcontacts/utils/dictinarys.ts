/** 联系方式类型选项（码值与后端 org.farm2.luser.enums.ContactType 一一对应） */
export interface ContactModelOption {
  value: string;
  label: string;
  /** 值格式正则（前端校验，与后端同口径） */
  pattern: RegExp;
  placeholder: string;
}

export const CONTACT_MODEL_OPTIONS: ContactModelOption[] = [
  { value: 'MOBILE', label: '手机', pattern: /^1[3-9]\d{9}$/, placeholder: '11 位手机号，1 开头' },
  { value: 'EMAIL', label: '邮箱', pattern: /^[\w.+-]+@[\w-]+\.[\w.-]+$/, placeholder: '如 user@example.com' },
  { value: 'TELEPHONE', label: '座机', pattern: /^0\d{2,3}-?\d{7,8}$/, placeholder: '区号-号码，如 010-12345678' },
  { value: 'QQ', label: 'QQ', pattern: /^[1-9]\d{4,9}$/, placeholder: '5-10 位 QQ 号' },
  { value: 'WECHAT', label: '微信', pattern: /^[a-zA-Z][a-zA-Z0-9_-]{5,19}$/, placeholder: '6-20 位，字母开头' },
  { value: 'DINGTALK', label: '钉钉', pattern: /^\d+$/, placeholder: '钉钉号（纯数字）' },
];

const MODEL_LABEL_MAP: Record<string, string> = Object.fromEntries(
  CONTACT_MODEL_OPTIONS.map(o => [o.value, o.label]),
);

/** el-table formatter：MODEL 码值 → 中文名（回退显示码值） */
const formatMODEL = (row: { MODEL?: string }) => MODEL_LABEL_MAP[row.MODEL || ''] || row.MODEL || '';

/** 按码值取中文名 */
const modelLabel = (model?: string) => (model ? MODEL_LABEL_MAP[model] || model : '');

/** 按码值取选项定义 */
const modelOption = (model?: string) => CONTACT_MODEL_OPTIONS.find(o => o.value === model);

const dic = {
  CONTACT_MODEL_OPTIONS,
  formatMODEL,
  modelLabel,
  modelOption,
};

export default dic;
