/**
 * 合同台账共享类型与常量（与后端 hr_contract / 契约 hrcontract.openapi.yaml 对齐）
 */

/** 台账行（query 返回，大写键；富化列后端已译） */
export interface ContractRow {
  ID: string;
  USERKEY: string;
  CTTYPE: string;
  CTTYPENAME: string;
  CTNO: string;
  CTSTART: string;
  CTEND: string;
  CTTERMINATE: string;
  CTNOTE?: string;
  SRCKEY?: string;
  CTIME?: string;
  FILES?: FileMeta[];
  EMPNAME: string;
  EMPLOGINNAME: string;
  PHOTOID?: string;
  ORGID?: string;
  ORGNAME?: string;
  POSITIONNAME?: string;
  /** 1生效中 2 30天内 3 60天内 4已到期 5已解除 6无固定期限（后端现算，六档互斥） */
  EXPIRESTATUS: string;
  DAYSLEFT?: number | null;
}

/** 附件元数据（后端 FILES 反解） */
export interface FileMeta {
  id: string;
  title?: string;
  filename?: string;
  exname?: string;
  filesize?: number;
}

/** 到期状态档（与后端 EXPIRE_STATUS 筛选同口径，六档互斥） */
export const EXPIRE_STATUS_OPTIONS = [
  { value: '2', label: '30天内到期', type: 'danger' },
  { value: '3', label: '60天内到期', type: 'warning' },
  { value: '1', label: '生效中', type: 'success' },
  { value: '4', label: '已到期', type: 'info' },
  { value: '5', label: '已解除', type: 'info' },
  { value: '6', label: '无固定期限', type: '' },
] as const;

/** 'NONE' 空值口径（与后端一致） */
export const NONE = 'NONE';

/** 合同类型字典 KEY */
export const DICT_CONTRACT_TYPE = 'HR_CONTRACT_TYPE';

/** 附件扩展名白名单（合同扫描件；透传 profile_file_field） */
export const CONTRACT_FILE_EXNAMES = ['pdf', 'jpg', 'jpeg', 'png'];

/** 附件数上限（防 JSON 超长的交互防呆，后端 CTFILES 为 text 实际充裕） */
export const CONTRACT_FILE_MAX = 20;
