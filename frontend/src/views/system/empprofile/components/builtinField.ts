/**
 * 内禀固定选项字段（18 性别 / 19 学历 / 21 籍贯）与身份证号（17）的前端单一数据源。
 * 后端对应 org.farm2.form.service.impl.FormBuiltinOptions / FormIdCardRule，
 * 选项集与校验算法两侧必须保持一致。
 */

export interface BuiltinOption {
  value: string;
  label: string;
}

/** 性别（MALE/FEMALE 两项） */
export const GENDER_OPTIONS: BuiltinOption[] = [
  { value: 'MALE', label: '男' },
  { value: 'FEMALE', label: '女' },
];

/** 学历（实务精简集 7 项，短码） */
export const EDUCATION_OPTIONS: BuiltinOption[] = [
  { value: 'DOCTOR', label: '博士研究生' },
  { value: 'MASTER', label: '硕士研究生' },
  { value: 'BACHELOR', label: '大学本科' },
  { value: 'COLLEGE', label: '大学专科' },
  { value: 'POLYTECH', label: '中专/中技' },
  { value: 'HIGH', label: '高中' },
  { value: 'JUNIOR', label: '初中及以下' },
];

/** 籍贯（GB/T 2260 省级区划 34 项，取前两位数字码；一期只到省级） */
export const NATIVE_PLACE_OPTIONS: BuiltinOption[] = [
  { value: '11', label: '北京市' }, { value: '12', label: '天津市' },
  { value: '13', label: '河北省' }, { value: '14', label: '山西省' },
  { value: '15', label: '内蒙古自治区' },
  { value: '21', label: '辽宁省' }, { value: '22', label: '吉林省' },
  { value: '23', label: '黑龙江省' },
  { value: '31', label: '上海市' }, { value: '32', label: '江苏省' },
  { value: '33', label: '浙江省' }, { value: '34', label: '安徽省' },
  { value: '35', label: '福建省' }, { value: '36', label: '江西省' },
  { value: '37', label: '山东省' },
  { value: '41', label: '河南省' }, { value: '42', label: '湖北省' },
  { value: '43', label: '湖南省' }, { value: '44', label: '广东省' },
  { value: '45', label: '广西壮族自治区' }, { value: '46', label: '海南省' },
  { value: '50', label: '重庆市' }, { value: '51', label: '四川省' },
  { value: '52', label: '贵州省' }, { value: '53', label: '云南省' },
  { value: '54', label: '西藏自治区' },
  { value: '61', label: '陕西省' }, { value: '62', label: '甘肃省' },
  { value: '63', label: '青海省' }, { value: '64', label: '宁夏回族自治区' },
  { value: '65', label: '新疆维吾尔自治区' },
  { value: '71', label: '台湾省' },
  { value: '81', label: '香港特别行政区' }, { value: '82', label: '澳门特别行政区' },
];

const BUILTIN_OPTIONS: Record<string, BuiltinOption[]> = {
  '18': GENDER_OPTIONS,
  '19': EDUCATION_OPTIONS,
  '21': NATIVE_PLACE_OPTIONS,
};

/** 是否内禀固定选项类型（18/19/21） */
export const isBuiltinOptionType = (fieldtype?: string): boolean =>
  fieldtype === '18' || fieldtype === '19' || fieldtype === '21';

/** 内禀选项清单（非内禀类型返回空数组） */
export const builtinOptionsOf = (fieldtype?: string): BuiltinOption[] =>
  fieldtype ? BUILTIN_OPTIONS[fieldtype] ?? [] : [];

/** code → 展示名（查不到回退 code 本身） */
export const builtinLabelOf = (fieldtype: string | undefined, code: unknown): string => {
  const s = String(code ?? '');
  return builtinOptionsOf(fieldtype).find(o => o.value === s)?.label ?? s;
};

const ID_CARD_PATTERN = /^\d{17}[\dXx]$/;
const ID_CARD_WEIGHTS = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2];
const ID_CARD_CHECK_CODES = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'];

/** 真实日历日期校验（yyyyMMdd，拒绝 20260231；年份 1900~当前年，与后端 FormIdCardRule 同口径） */
const isValidBirth = (s: string): boolean => {
  if (!/^\d{8}$/.test(s)) return false;
  const y = Number(s.substring(0, 4));
  if (y < 1900 || y > new Date().getFullYear()) return false;
  const m = Number(s.substring(4, 6));
  const d = Number(s.substring(6, 8));
  const dt = new Date(y, m - 1, d);
  return dt.getFullYear() === y && dt.getMonth() === m - 1 && dt.getDate() === d;
};

/**
 * 18 位居民身份证号校验：格式 + 出生日期真实日历 + GB 11643 MOD-11 校验位。
 * 不支持 15 位旧号。入参请先 trim。
 */
export const isValidIdCard = (value: unknown): boolean => {
  const s = String(value ?? '').trim();
  if (!ID_CARD_PATTERN.test(s)) return false;
  if (!isValidBirth(s.substring(6, 14))) return false;
  let sum = 0;
  for (let i = 0; i < 17; i++) sum += Number(s[i]) * ID_CARD_WEIGHTS[i];
  return ID_CARD_CHECK_CODES[sum % 11] === s[17].toUpperCase();
};
