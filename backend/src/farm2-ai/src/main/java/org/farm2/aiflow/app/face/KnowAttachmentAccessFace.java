package org.farm2.aiflow.app.face;

/**
 * 知识附件访问权限（依赖倒置接口，由 farm2-service 的权限服务实现）。
 *
 * <p>知识阅读 VIEW 与附件预览 FILE_VIEW / 附件下载 FILE_DOWNLOAD 是分开授权的。
 * Agent 检索、详情等工具在回灌附件名或附件解析文本前，除知识阅读权限外还必须通过本接口校验。
 * farm2-ai 不直接依赖知识/权限模块；找不到实现或返回 false 时，调用方应按"不可读附件"处理。
 */
public interface KnowAttachmentAccessFace {

    /**
     * 当前用户是否可读取该知识的附件内容（有附件预览或附件下载权限之一即可）。
     *
     * @param knowId 知识ID
     * @return true=可读取附件；false=无权限/知识不存在/无法判定（调用方按失败关闭处理）
     */
    boolean canReadAttachments(String knowId);
}
