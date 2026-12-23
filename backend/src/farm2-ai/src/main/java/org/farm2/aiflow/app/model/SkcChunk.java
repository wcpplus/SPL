package org.farm2.aiflow.app.model;

import lombok.Data;

/**
 * 用于RAG的一个知识分片
 */
@Data
public class SkcChunk {
    /*
    文档的层级路径或面包屑导航。
     */
    private String fullPath;
    /*
    经过优化处理后的正文内容。
     */
    private String content;

    private String flowid;//处理器ID

    private byte[] embedding;//语义向量

    private String embModel;
}
