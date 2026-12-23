/**目标标签（perf_ttag）TS 类型（PerfTtag 实体接口为 F2 详情回显预留）*/

/**实体 JSON（小驼峰字段，详情/编辑回显用） */
export interface PerfTtag {
  id: string;
  ctime: string;
  etime: string;
  cuserkey: string;
  euserkey: string;
  state: string;
  note: string;
  /**标签key（小写字母开头2~64位），全局唯一，创建后不可改 */
  tagkey: string;
  name: string;
  /**色板标识：BLUE/GREEN/PURPLE/CYAN/YELLOW/ORANGE/RED/GRAY，空=默认色 */
  color: string;
  sortcode: number;
}

/**DataResult 行（大写列名） */
export interface PerfTtagRow {
  ID: string;
  TAGKEY: string;
  NAME: string;
  COLOR: string;
  STATE: string;
  NOTE: string;
  SORTCODE: number;
  CTIME: string;
}
