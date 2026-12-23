/**
 * 存储切片索引信息
 */
export interface SkcChunkIndexDoc {
  /**
   * 主键 ID
   */
  id?: string;

  /**
   * 应用 ID
   * 对应: doc.addString(DocumentTitleEnum.appId.name(), info.getAppid());
   */
  appId?: string;

  /**
   * 文件 ID
   * 对应: doc.addString(DocumentTitleEnum.fileId.name(), info.getFileid());
   */
  fileId?: string;

  /**
   * 切片文本内容
   * 对应: doc.addText(DocumentTitleEnum.text.name(), info.getChunktext());
   */
  text?: string;

  /**
   * 应用/文档标题
   * 对应: doc.addString(DocumentTitleEnum.title.name(), info.getApptitle());
   */
  title?: string;

  /**
   * 应用模型类型 (例如: FQA, KNOW)
   * 对应: doc.addString(DocumentTitleEnum.model.name(), info.getAppmodel());
   */
  model?: string;

  /**
   * 分类 ID 集合 (逗号分隔字符串)
   * 来源: FQA模式下的 fqa.getTypes() 或 KNOW模式下的 types
   * 对应: doc.addString(DocumentTitleEnum.typeIds.name(), ...);
   */
  typeIds?: string;

  /**
   * 分类名称集合 (逗号分隔字符串)
   * 来源: FQA模式下的 fqa.getTypes() 或 KNOW模式下的 types
   * 对应: doc.addString(DocumentTitleEnum.typeTitles.name(), ...);
   */
  typeTitles?: string;

  /**
   * 标签 Key 集合 (逗号分隔字符串)
   * 来源: FQA模式下的 fqa.getTags() 或 KNOW模式下的 tags
   * 对应: doc.addString(DocumentTitleEnum.tagKeys.name(), ...);
   */
  tagKeys?: string;

  /**
   * 标签名称/标题集合 (逗号分隔字符串)
   * 来源: FQA模式下的 fqa.getTags() 或 KNOW模式下的 tags
   * 对应: doc.addString(DocumentTitleEnum.tagTitles.name(), ...);
   */
  tagTitles?: string;
  etime?: string;
}
