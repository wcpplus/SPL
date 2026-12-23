package org.farm2.search.api.document;

import java.util.List;

/**
 * 一个索引字段的取值与落地类型。
 * <p>
 * 请用 {@link #keyword(String)}、{@link #keyword(List)}、{@link #text(String)}、
 * {@link #vector(float[])}、{@link #stored(String)} 构造，不要直接 new。
 * <ul>
 *   <li>KEYWORD：value 为 String 或 {@code List<String>}（多值，如 typeIds/tagKeys）。</li>
 *   <li>TEXT：value 为 String。</li>
 *   <li>VECTOR：value 为 float[]。</li>
 *   <li>STORED_ONLY：value 为 String。</li>
 * </ul>
 *
 * @param type  字段落地类型
 * @param value 字段值（类型见上述约定）
 */
public record FieldValue(IndexFieldType type, Object value) {

    public static FieldValue keyword(String value) {
        return new FieldValue(IndexFieldType.KEYWORD, value);
    }

    /** 多值精确字段（如 typeIds/tagKeys），每个元素独立索引。 */
    public static FieldValue keyword(List<String> values) {
        return new FieldValue(IndexFieldType.KEYWORD, values);
    }

    public static FieldValue text(String value) {
        return new FieldValue(IndexFieldType.TEXT, value);
    }

    public static FieldValue vector(float[] vector) {
        return new FieldValue(IndexFieldType.VECTOR, vector);
    }

    public static FieldValue stored(String value) {
        return new FieldValue(IndexFieldType.STORED_ONLY, value);
    }
}
