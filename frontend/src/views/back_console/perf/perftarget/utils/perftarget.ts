/**战略目标（perf_target）TS 类型*/

/**实体 JSON（小驼峰字段，详情/编辑回显用） */
export interface PerfTarget {
  id: string;
  ctime: string;
  etime: string;
  cuserkey: string;
  euserkey: string;
  state: string;
  note: string;
  parentid: string;
  treecode: string;
  sortcode: number;
  name: string;
  /**层级：1企业、2部门、3岗位、4个人 */
  tgtlevel: string;
  orgid: string;
  postid: string;
  ownerkey: string;
  /**节奏：1月、2季、3半年、4年、5不限 */
  cycletype: string;
  begindate: string;
  enddate: string;
  /**可见范围：1全员公开、2按数据权限 */
  visrange: string;
  /**标签（perf_ttag.TAGKEY 逗号串） */
  tags: string;
  content: string;
  version: number;
}

/**DataResult 行（大写列名；BINDNAME=绑定对象名称回填，hasChildren=树表格展开箭头） */
export interface PerfTargetRow {
  ID: string;
  PARENTID: string;
  TREECODE: string;
  NAME: string;
  TGTLEVEL: string;
  ORGID: string;
  POSTID: string;
  OWNERKEY: string;
  CYCLETYPE: string;
  BEGINDATE: string;
  ENDDATE: string;
  VISRANGE: string;
  TAGS: string;
  STATE: string;
  NOTE: string;
  VERSION: number;
  SORTCODE: number;
  BINDNAME?: string;
  hasChildren?: boolean;
  /**直属绑定指标数（R15/F6a.2 徽标，不累计子孙） */
  INDICATORCOUNT?: number;
  children?: PerfTargetRow[];
}

/**目标地图/选择器数据行（/map） */
export interface PerfTargetMapRow {
  ID: string;
  PARENTID: string;
  NAME: string;
  TGTLEVEL: string;
  /**标签标识逗号串（选择窗口节点彩色标签用） */
  TAGS?: string;
  STATE: string;
  SORTCODE: number;
  /**直属绑定指标数（R15/F6a.2 地图节点徽标） */
  INDICATORCOUNT?: number;
}

/**审计日志行（perf_audit） */
export interface PerfAuditRow {
  ID: string;
  ACTION: string;
  OPERNAME: string;
  OPTIME: string;
  REASON: string;
  BEFOREVAL: string;
  AFTERVAL: string;
}
