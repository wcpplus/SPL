package org.farm2.search.api.request;

/**
 * 混合检索 RRF（Reciprocal Rank Fusion）参数 + 公式。
 *
 * <p>将 RRF 配置与公式下沉到同一 record，让两套搜索后端（Lucene / ES）共享同一权威源，
 * 避免"切引擎时 weight 被静默忽略"的隐性 bug。文本路权重恒为 1.0（参照点），
 * 调 {@code vectorWeight}（如 1.5~2.0）让向量侧话语权更大。
 *
 * <p>调权重的常见原因：评测发现 BM25 命中文档常常"主题相关但语义偏离"，
 * 而向量路命中的"语义匹配"被压在后面。提高 vectorWeight 让向量侧话语权更大。</p>
 *
 * @param rankConstant    RRF 常数 K（默认 60）
 * @param rankWindowSize  排名窗口/候选数（默认 500）
 * @param vectorWeight    向量 kNN 路相对权重（默认 1.0，等权；>1 让向量侧话语权更大）
 */
public record RrfOptions(int rankConstant, int rankWindowSize, float vectorWeight) {

    public static final int DEFAULT_K = 60;
    public static final int DEFAULT_WINDOW = 500;
    public static final float DEFAULT_VECTOR_WEIGHT = 1.0f;

    public static RrfOptions defaults() {
        return new RrfOptions(DEFAULT_K, DEFAULT_WINDOW, DEFAULT_VECTOR_WEIGHT);
    }

    /**
     * 单文档 RRF 融合分。任一路缺失（rank = {@link Integer#MAX_VALUE}）不计分。
     * 文本路权重恒为 1.0（公式参照点），向量路走 {@code vectorWeight}。
     */
    public double score(int textRank, int vectorRank) {
        double s = 0.0;
        if (textRank != Integer.MAX_VALUE) {
            s += 1.0 / (rankConstant + textRank);
        }
        if (vectorRank != Integer.MAX_VALUE) {
            s += vectorWeight / (rankConstant + vectorRank);
        }
        return s;
    }
}
