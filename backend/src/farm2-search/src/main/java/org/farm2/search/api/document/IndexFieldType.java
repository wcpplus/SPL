package org.farm2.search.api.document;

/**
 * 索引字段类型。
 * <p>
 * 抽象层不直接依赖 Lucene/ES 的字段类，用这四种类型表达落地方式：
 * <ul>
 *   <li>{@link #KEYWORD}：不分词、精确匹配。单值用 String，多值用 {@code List<String>}。
 *       对应 Lucene StringField、ES keyword。typeIds/tagKeys/model/id 等必须用此类型。</li>
 *   <li>{@link #TEXT}：分词、全文检索。值为 String。对应 Lucene TextField、ES text。</li>
 *   <li>{@link #VECTOR}：浮点向量。值为 float[]。对应 Lucene KnnFloatVectorField、ES dense_vector。</li>
 *   <li>{@link #STORED_ONLY}：只存储不索引（仅用于回显，不可检索/过滤）。值为 String。</li>
 * </ul>
 */
public enum IndexFieldType {
    KEYWORD,
    TEXT,
    VECTOR,
    STORED_ONLY
}
