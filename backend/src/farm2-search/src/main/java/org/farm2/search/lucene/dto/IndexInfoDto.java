package org.farm2.search.lucene.dto;

import lombok.Data;

/**
 * 索引信息（引擎无关，前后端传输用）。
 *
 * <p>由 {@code WebLuceneController} 将检索抽象层的
 * {@link org.farm2.search.api.response.IndexInfo} 转换而来，供「索引管理」页展示。
 */
@Data
public class IndexInfoDto {
    /** 逻辑索引描述（Lucene 目录路径 / ES 物理索引名）。 */
    private String path;
    /** 文档数。 */
    private long size;
    /** 显示标题。 */
    private String title;
    /** 物理索引是否存在（Lucene 目录已建 / ES index exists）。 */
    private boolean exists;
    /** 索引占用字节数；未知为 -1。 */
    private long sizeBytes;
    /** 已标记删除但尚未段合并回收的文档数；未知为 -1。 */
    private long deletedDocs;
    /** 当前段数量；未知为 -1。 */
    private long segmentCount;
}
