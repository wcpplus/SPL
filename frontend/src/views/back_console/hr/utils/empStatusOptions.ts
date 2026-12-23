/**
 * 员工任职状态选项（HR 域共享：员工管理/合同台账等页面复用）。
 * 口径与后端 HrEmpStatusClassifier 单点一致：1试用/2正式(含推定)/3离职/4退休/0未入职(虚拟分类)；
 * 后端缺省回退 "0,1,2"，全选传 "0,1,2,3,4"。
 */
export const STATUS_OPTIONS = [
  { value: '1', label: '试用' },
  { value: '2', label: '正式' },
  { value: '3', label: '离职' },
  { value: '4', label: '退休' },
  { value: '0', label: '未入职' },
] as const;
