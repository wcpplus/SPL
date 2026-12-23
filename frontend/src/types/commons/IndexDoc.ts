import type { SkcTag } from "../knows/SkcTag";

//用户全文检索文档的封装
export interface IndexDoc {
  /// ---------
  fileId?: string; //附件id
  id?: string; //id
  questionId?: string; //问答id
  knowId?: string; //知识id
  model?: string; //被索引对象类型
  text?: string; //正文
  title?: string; //标题
  //-------
  tagTitles?: string; //标签名称（逗号分隔字符串）
  // 标签 key：检索引擎多值 KEYWORD 返回 string[]，部分 DB 路径可能仍返回逗号分隔字符串
  tagKeys?: string | string[];
  tags?: Array<SkcTag>; //标签对象

  //------
  // 分类 ids：检索引擎多值 KEYWORD 返回 string[]（直接分类 id 在前、祖先 id 在后），
  // 部分 DB 路径可能仍返回逗号分隔字符串；消费方用 farmKnowViewUtils.splitTags 兼容两种形式
  typeIds?: string | string[];
  typeTitles?: string; //分类路径s，逗号分隔
  //------
  userKey?: string; //作者编号
  userName?: string; //作者姓名
  etime?: string; //修改时间
  imgs?: string; //预览图片ids
  fileIcons?: string; //附件扩展文件ids，通过扩展文件可以展示预览图
  num?: number; //数量（标签中的知识数量）
}
