package org.farm2.search.api.response;

/**
 * 索引运行时信息。
 *
 * @param exists       索引是否存在
 * @param docCount     文档数（精确或近似，由实现保证）
 * @param sizeBytes    索引占用字节数（-1 表示未知）
 * @param description  实现相关的描述（Lucene 目录路径 / ES 索引名）
 * @param deletedDocs  已标记删除但尚未被段合并回收的文档数（-1 表示未知）；运维可据此判断是否需要 forceMerge
 * @param segmentCount 当前段数量（-1 表示未知）；段过多提示需要合并
 */
public record IndexInfo(boolean exists, long docCount, long sizeBytes, String description,
                        long deletedDocs, long segmentCount) {
}
