package org.farm2.llm.enums;

/**
 * 参考资料类型
 */
public enum AiMaterialModel {
    /**
     * 文本资料(创作主体)
     */
    TEXT,
    /**
     * 引用知识(会在模型对话时添加的引用内容中)(在阅读知识时的原文也通过该方式存储)【长度不做限制】
     */
    QUOTE_KNOW,
    /**
     * JSON
     */
    JSON,
    /**
     * 知识ID（限定知识检索范围用，不加载知识内容）
     */
    KNOWID,
    /**
     * 知识内容引用：前端只传知识ID，由后台校验阅读权限后组装知识正文+附件解析文本，
     * 作为提问背景信息（BG_INFO_FROM_USER）提供给模型
     */
    KNOWCONTENT,
    /**
     * 附件ID
     */
    FILEID,
}
