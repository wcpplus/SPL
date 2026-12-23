package org.farm2.search.api.query;

/**
 * 向量近邻查询（kNN）。字段须为 VECTOR。
 * 对应 Lucene KnnFloatVectorQuery、ES knn search。
 * <p>
 * 相似度度量由索引侧固定（Lucene EUCLIDEAN / ES l2_norm，二者对齐），不在此暴露。
 *
 * @param field          向量字段名
 * @param vector         查询向量
 * @param k              返回近邻数
 * @param numCandidates  候选池大小（ES knn 的 num_candidates；Lucene 侧 k 即候选数，可忽略或取 max）
 */
public record VectorClause(String field,
                           float[] vector,
                           int k,
                           Integer numCandidates) implements QueryClause {

    public VectorClause(String field, float[] vector, int k) {
        this(field, vector, k, null);
    }
}
