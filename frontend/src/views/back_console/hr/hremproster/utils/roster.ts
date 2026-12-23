/** 员工管理行（与 hremproster.openapi.yaml 的 RosterRow 对应；DataResult 行键大写） */
export interface RosterRow {
  //用户/机构透传列
  ID: string;
  LOGINNAME: string;
  NAME: string;
  STATE: string;
  TYPE: string;
  ORGID: string;
  ORGNAME: string;
  PHOTOID?: string;
  LOGINTIME?: string;
  CTIME?: string;
  NOTE?: string;
  //HR 富化列（当前页后端一次补齐）
  POSITIONID?: string;
  POSITIONNAME?: string;
  SERIESNAME?: string;
  LEVELNAME?: string;
  DUTYNAME?: string;
  /** 任职状态码 1试用 2正式 3离职 4退休；未入职为 null */
  STATUSCODE?: string;
  /** true=无生命周期事件但有主岗的正式推定 */
  STATUSINFERRED?: boolean | string;
  /** 入职日期 yyyyMMdd（EVENT=1 有效事件），无入职事件为 null */
  ENTRYDATE?: string;
  [key: string]: unknown;
}

/** 任职状态筛选项（0 未入职为虚拟分类：全集差集） */
//员工状态选项已上移 HR 域共享：views/back_console/hr/utils/empStatusOptions.ts（员工管理/合同台账两处复用）
export { STATUS_OPTIONS } from '../../utils/empStatusOptions';

/** 员工管理后端识别的高级筛选 rule key（其余 key 后端拒绝） */
export const ADV_RULE_KEYS = [
  'HR_STATUS', 'POSITIONID', 'SERIESID', 'LEVELID', 'DUTYID', 'ENTRYDATE_FROM', 'ENTRYDATE_TO',
] as const;

//------------- 档案动态字段（v0.14.1，D9：展示+筛选）-------------

/** 档案字段元数据项（GET /api/hremproster/profilefields） */
export interface ProfileFieldMeta {
  fieldkey: string;
  name: string;
  /** 1文本 2多行 3数字 4日期 5字典单选 6字典多选 11选项单选 12选项多选 15机构选择
   *  17身份证号(文本like) 18性别/19学历(内禀选项，options 同 11/12 结构下发) */
  fieldtype: string;
  /** 内置选项（fieldtype=11/12）或内禀选项（18/19） */
  options?: { label: string; value: string }[];
  /** 字典项（fieldtype=5/6） */
  dicItems?: { keyid: string; name: string }[];
}

/** 档案字段元数据响应 */
export interface ProfileFieldsMeta {
  version: string;
  fields: ProfileFieldMeta[];
}

/** PF_ 动态筛选条件值（抽屉表单模型；提交时翻译成 PF_ 规则） */
export interface PfFilterValue {
  /** 文本(1/2)模糊值 */
  text?: string;
  /** 值类(5/6/11/12/15)选中值（多选；机构单选取数组首元素） */
  values?: string[];
  /** 机构选中名（15，回显用） */
  orgName?: string;
  /** 数字(3)/日期(4)区间界值 */
  from?: string;
  to?: string;
}
