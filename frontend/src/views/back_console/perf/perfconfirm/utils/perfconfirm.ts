/**
 * 我的绩效（菜单 095，F4 起由"评价确认"改名）前端类型与字典（F1b D-68~D-73）。
 * 契约：docs/2-开发指南/api-contract/farm2-perf/perfsheet.openapi.yaml
 * 双类型分型（仿 perfetask.ts）：
 *  - confirm-mine 行=DataResult 动态大写列（本文件 ConfirmRow）；
 *  - confirm-scheme=实体 JSON 小驼峰（知情卡 ConfirmSchemeView）。
 */

/** confirm-mine 请求体（后端 ConfirmTodoQuery；分页字段 pagesize 全小写，同 /mine） */
export interface ConfirmTodoBody {
  /** 周期 ID，空=全部周期 */
  cycleid?: string;
  /**
   * 空/normal=绩效记录（CSTATE∈1~7，默认，含未结束与已发布）；
   * stopped=已停止（CSTATE=8，过程数据只读）
   */
  scope?: 'normal' | 'stopped';
  /** 被考核人姓名/登录名/周期名，服务端内存过滤 */
  keyword?: string;
  page?: number;
  pagesize?: number;
}

/** confirm-mine 列表行（perf_sheet 大写列 + 富化列；动态列机制，索引签名兜底） */
export interface ConfirmRow {
  ID: string;
  CYCLEID: string;
  /** 富化列：周期名 */
  CYCLENAME?: string | null;
  /** 被考核人登录名 */
  OBJKEY: string;
  /** 被考核人姓名 */
  OBJNAME?: string | null;
  /** 直属上级登录名快照，NONE=无上级 */
  MGRKEY: string;
  /** 表态 1~9 */
  SSTATE: string;
  /** 本人签字位/时间 */
  SELFCONFIRM: string;
  SELFCONFIRMTIME?: string | null;
  /** 上级复核位/时间（仅本人模式启动即占位 1、时间恒 null） */
  MGRCONFIRM: string;
  MGRCONFIRMTIME?: string | null;
  /** 特殊处理类型，0=正常 */
  EXEMPTTYPE?: string;
  /** 富化列：周期确认截止日 yyyyMMdd，null=不限期 */
  CONFIRMDEADLINE?: string | null;
  /** 富化列（F4）：周期态 1待启动/2确认中/3执行中/4评价中/5校准中/6公示中/7已发布/8已停止 */
  CSTATE?: string;
  /** 富化列（F4）：周期起止日 yyyyMMdd，过程沟通日期选择器限幅用 */
  BEGINDATE?: string | null;
  ENDDATE?: string | null;
  /** 总分与等次仅在周期 6 公示中/7 已发布由后端返回，其余阶段字段被剥离 */
  TOTALSCORE?: string | number | null;
  GRADE?: string | null;
  /** 富化列：最终等次中文名，不定档项目为“不定档”，特殊处理无档为 null */
  GRADENAME?: string | null;
  /** R3a 富化列：本考核表未办结申诉数（1/2/3 态），无申诉缺省 0 */
  OPENAPPEALCOUNT?: number;
  [key: string]: unknown;
}

/** 待办类型（前端按当前登录人与 OBJKEY/MGRKEY 派生，服务端不分视图，D-68）；仅用于操作按钮文案派生 */
export type ConfirmTodoType = 'self' | 'mgr';

/** 表态字典（混排列只做只读展示，确认环节主要遇 1/2/9） */
export const SSTATE_DICT: Record<string, { label: string; type: 'info' | 'success' | 'warning' | 'danger' }> = {
  '1': { label: '待目标确认', type: 'warning' },
  '2': { label: '执行中', type: 'success' },
  '3': { label: '待评价', type: 'info' },
  '4': { label: '评价中', type: 'info' },
  '5': { label: '待校准', type: 'info' },
  '6': { label: '公示中', type: 'info' },
  '7': { label: '已发布', type: 'success' },
  '8': { label: '跟踪完成', type: 'success' },
  '9': { label: '特殊处理', type: 'danger' },
};

/** 周期态字典（F4 分档展示用；与后端 PerfProcessConstants 的 ACTIVE/FINISHED 集合对齐） */
export const CSTATE_DICT: Record<string, { label: string; type: 'info' | 'success' | 'warning' | 'danger' | 'primary' }> = {
  '1': { label: '待启动', type: 'info' },
  '2': { label: '确认中', type: 'warning' },
  '3': { label: '执行中', type: 'success' },
  '4': { label: '评价中', type: 'primary' },
  '5': { label: '校准中', type: 'info' },
  '6': { label: '公示中', type: 'info' },
  '7': { label: '已发布', type: 'success' },
  '8': { label: '已停止', type: 'danger' },
};

/**
 * 过程沟通（check-in/keyevent）可写周期态集合，与后端 PerfProcessConstants.WRITABLE_CSTATES 同源：
 * 仅 2 确认中/3 执行中/4 评价中可写；1 待启动、5 校准中、6 公示中、7/8 终态均由后端写门禁拒绝。
 */
export const WRITABLE_CSTATES = ['2', '3', '4'];

/**
 * 过程沟通是否只读：仅 2/3/4 态可写，其余周期态只读（含校准中 5、公示中 6、终态 7/8、待启动 1）。
 * 缺 CSTATE 富化时按可写处理，避免富化失败误锁，后端写门禁另有硬校验兜底。
 */
export const isProcessReadonlyCycle = (row: ConfirmRow): boolean =>
  !!row.CSTATE && !WRITABLE_CSTATES.includes(String(row.CSTATE));

/** 本模块端点路径集中收口 */
export const CONFIRM_API = {
  /** 混排待办（096） */
  mine: 'api/perfsheet/confirm-mine',
  /** 知情卡·员工/上级只读（096，GET） */
  scheme: (id: string) => `api/perfsheet/${id}/confirm-scheme`,
  /** 知情卡·管理员只读旁路（081，GET；无属主条，无签字按钮） */
  adminScheme: (id: string) => `api/perfsheet/admin/${id}/confirm-scheme`,
  /** 本人目标确认（097，POST） */
  selfConfirm: (id: string) => `api/perfsheet/${id}/confirm`,
  /** 上级复核确认（098，POST） */
  mgrConfirm: (id: string) => `api/perfsheet/${id}/mgrconfirm`,
} as const;

/*--------------------------------- 知情卡视图（小驼峰，对齐后端 ConfirmSchemeView） ---------------------------------*/

export interface ConfirmSchemeView {
  header: ConfirmSchemeHeader;
  targetHint?: string | null;
  targets: ConfirmTargetNode[];
  /** 分区树（聚合组→评价组）；无聚合层的老快照即评价组平铺 */
  sections: ConfirmGroupNode[];
  notices?: string[];
}

/** 组树节点：1 聚合组（children）；2 环评组/4 共评组（units 内含指标）；3 引用组仅展示组信息 */
export interface ConfirmGroupNode {
  groupId: string;
  groupName?: string | null;
  grouptype: '1' | '2' | '3' | '4';
  parentId?: string | null;
  sortcode?: number | null;
  weight?: number | null;
  childAggrText?: string | null;
  formula?: string | null;
  children?: ConfirmGroupNode[];
  /** 环评组：参与评价的单元（含评价人信息及按本单元填写模式过滤后的指标）；共评为空 */
  units?: ConfirmUnitBlock[];
  /** 共评组直接挂接的指标项；评价人仅作为指标/值的编辑授权标签 */
  gitems?: ConfirmGitemBlock[];
}

export interface ConfirmSchemeHeader {
  sheetId: string;
  cycleId: string;
  cycleName: string;
  /** 周期冻结快照中的考核项目名称；老快照可能为空 */
  projectName?: string | null;
  beginDate?: string | null;
  endDate?: string | null;
  confirmDeadline?: string | null;
  overdue: boolean;
  objName?: string | null;
  mgrKey?: string | null;
  mgrName?: string | null;
  selfConfirm: string;
  selfConfirmTime?: string | null;
  mgrConfirm: string;
  mgrConfirmTime?: string | null;
  sstate: string;
  /** true=双签，false=仅本人确认 */
  mgrMode: boolean;
}

export interface ConfirmTargetNode {
  id: string;
  name: string;
  tgtlevel?: string | null;
  parentId?: string | null;
  tags?: string[];
  children?: ConfirmTargetNode[];
}

export interface ConfirmUnitBlock {
  unitId: string;
  unitName?: string | null;
  evaltype?: string | null;
  evaltypeText?: string | null;
  weight?: number | null;
  unitAggrText?: string | null;
  itemAggrText?: string | null;
  anonymous?: string | null;
  failsafeText?: string | null;
  rater?: ConfirmRaterView | null;
  /** 本单元指标明细；values 只含“指标填写模式”中允许本单元填写的值 */
  gitems?: ConfirmGitemBlock[];
}

export interface ConfirmRaterView {
  status: 'BUILD' | 'SKIP' | 'MANUAL' | 'EXTRACT';
  names?: string[];
  displayText?: string | null;
  failText?: string | null;
  liveResolution: boolean;
}

export interface ConfirmGitemBlock {
  gitemId: string;
  indkey?: string | null;
  indname?: string | null;
  tipHtml?: string | null;
  weight?: number | null;
  dynamicadd?: string | null;
  /** 共评指标行：至少有一个值可填写的评价人通道名称 */
  editors?: string[];
  values: ConfirmValueBlock[];
  rule?: ConfirmRuleBlock | null;
}

export interface ConfirmValueBlock {
  valuekey: string;
  name?: string | null;
  valuetype?: string | null;
  valuetypeText?: string | null;
  assist: boolean;
  unit?: string | null;
  scale?: number | null;
  minval?: number | null;
  maxval?: number | null;
  inputtip?: string | null;
  validlen?: number | null;
  exnames?: string | null;
  /** 共评值级分工：允许填写本值的评价人通道名称 */
  editors?: string[];
  options?: ConfirmOptionBlock[];
}

export interface ConfirmOptionBlock {
  label?: string | null;
  value?: string | null;
  score?: number | null;
}

export interface ConfirmRuleBlock {
  mapJson?: string | null;
  veto?: string | null;
  vetoJson?: string | null;
  /** 指标得分公式（占位符已转中文）；挂接覆盖优先，其次冻结指标库公式 */
  scoreFormula?: string | null;
  /** 挂接覆盖/指标库 */
  scoreFormulaSource?: string | null;
  /** 无公式时的默认计分说明 */
  defaultScoreText?: string | null;
  /** 动态行聚合方式及中文化自定义模板 */
  dynamicAggrText?: string | null;
}

/** yyyyMMdd → yyyy-MM-dd（截止日/期间展示） */
export function formatD8(d8?: string | null): string {
  if (!d8 || d8.length !== 8) {
    return '—';
  }
  return `${d8.slice(0, 4)}-${d8.slice(4, 6)}-${d8.slice(6, 8)}`;
}

/** yyyyMMddHHmmss → yyyy-MM-dd HH:mm（签字时间展示） */
export function formatD14(d14?: string | null): string {
  if (!d14 || d14.length !== 14) {
    return '—';
  }
  return `${d14.slice(0, 4)}-${d14.slice(4, 6)}-${d14.slice(6, 8)} ${d14.slice(8, 10)}:${d14.slice(10, 12)}`;
}
