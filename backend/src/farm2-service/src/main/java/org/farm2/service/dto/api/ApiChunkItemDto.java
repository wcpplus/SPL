package org.farm2.service.dto.api;

import lombok.Data;

/**
 * 接口：向量切片(chunk)检索结果项（不含任何人员相关信息）
 *
 * @author cbtg自动生成
 */
@Data
public class ApiChunkItemDto {
    /**
     * 切片id（{@code AiflowChunkInfo.id}）
     */
    private String id;

    /**
     * 检索类型，对应索引文档 model 字段：KNOW / FQA / TAG / TYPE
     */
    private String model;

    /**
     * 切片所属业务对象id（KNOW 时为知识id，FQA 时为问答id 等）
     */
    private String appId;

    /**
     * 切片所属附件id（仅当切片来自附件文本时非空）
     */
    private String fileId;

    /**
     * 业务对象标题（知识标题 / 问答标题 / 课程名 等）
     */
    private String title;

    /**
     * 切片文本内容（命中后可能含 {@code <span class='lucene_index'>...</span>} 高亮，已剥离）
     */
    private String text;

    /**
     * 标签名称（多个以英文逗号分隔）
     */
    private String tagTitles;

    /**
     * 分类名称（多个以英文逗号分隔）
     */
    private String typeTitles;

    /**
     * 业务对象更新/创建时间，格式 yyyyMMddHHmmss
     */
    private String etime;
}
