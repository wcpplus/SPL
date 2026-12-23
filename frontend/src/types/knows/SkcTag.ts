import type { SkcTagCategory } from "@/views/back_console/skc_know/skctagcategory/utils/skctagcategory";

export interface SkcTag {
  id?: string;
  name?: string;
  /**
   * 含高亮 HTML 的标签名（仅搜索结果 chip 渲染场景使用，如 `<span class='lucene_index'>关键词</span>`）。
   * 不传或为空时回退到 `name` 纯文本，保证历史调用方零影响。
   * 弹窗内容始终只用 `name`，避免 XSS 与视觉杂讯。
   */
  nameHtml?: string;
  tagkey?: string;
  type?: string;
  /**
   * 标签分级：DOMAIN(领域)/ENTITY(实体)/SCENE(场景)/MANAGE(管理)；
   * 空表示未分级标签或自定义标签(type=3)。由后端 resolveTagLevel 判定，仅选标签/回显场景下发。
   */
  taglevel?: string;
  knowNum?: number;
  backup_type?: string; //type的备用类型，如果没有type就从backup_type取
  categorys?: Array<SkcTagCategory>;
  sortcode?: number;
  //
  num?:number;//自定义统计指标
  pct?:number;//自定义统计指标
}
