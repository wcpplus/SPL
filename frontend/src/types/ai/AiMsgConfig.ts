//用户条件查询的封装
export interface AiMsgConfig {
  kmUsed: boolean; //是否引用知识库
  /**
   * 知识检索范围模式
   * - all：手动引用（kmParas 固定为 'none'，引用材料走 materials）
   * - searchView：使用指定检索视图（kmParas 为视图 ID）
   * - customize：自定义分类/标签（kmParas 为视图条件 JSON 字符串）
   */
  kmModel?: 'all' | 'searchView' | 'customize';
  /**
   * 知识检索参数：
   * - all 模式为 'none'
   * - searchView 模式为检索视图 ID
   * - customize 模式为 { types, tags } 的 JSON 字符串
   */
  kmParas?: string;
}
