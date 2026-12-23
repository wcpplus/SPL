/**
 * SkcChunk: 文档分块数据模型
 * 对应 Java class: SkcChunk
 *
 * 注意：原 search_aliases / keywords / summary 三个 LLM 元数据字段已于 2026-08-08 删除
 * （LLMEnhancedChunker 已彻底移除，详见 ADR-0015），此处同步删除。
 */
export interface SkcChunk {
  /**
   * 文档的层级路径或面包屑导航
   * 例: "人力资源 > 考勤管理 > 请假制度"
   */
  fullPath: string;

  /**
   * 经过优化处理后的正文内容
   */
  content: string;
}
