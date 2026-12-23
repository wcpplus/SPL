package org.farm2.search.api.document;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 写入引擎的一条文档：主键 id + 命名字段。
 * <p>
 * 替代旧的 {@code FarmDocument.addString/addText/addVector}。多值精确字段（typeIds/tagKeys）
 * 用 {@code List<String>}，从根本上避免"逗号拼接串被分词"的缺陷。
 * <p>
 * 用 {@link #builder(String)} 构造：
 * <pre>{@code
 * IndexDocument doc = IndexDocument.builder(id)
 *     .keyword("model", "KNOW_DOC")
 *     .keyword("typeIds", List.of("t1","t2"))
 *     .text("title", "标题")
 *     .vector("embedding_vector", vec)
 *     .build();
 * }</pre>
 */
public final class IndexDocument {

    private final String id;
    private final Map<String, FieldValue> fields;

    private IndexDocument(String id, Map<String, FieldValue> fields) {
        this.id = id;
        this.fields = Map.copyOf(fields);
    }

    public String id() {
        return id;
    }

    public Map<String, FieldValue> fields() {
        return fields;
    }

    public FieldValue field(String name) {
        return fields.get(name);
    }

    public static Builder builder(String id) {
        return new Builder(id);
    }

    /** 文档构建器。同一字段重复设置以最后一次为准。 */
    public static final class Builder {
        private final String id;
        private final Map<String, FieldValue> fields = new LinkedHashMap<>();

        private Builder(String id) {
            this.id = id;
        }

        public Builder keyword(String name, String value) {
            fields.put(name, FieldValue.keyword(value));
            return this;
        }

        public Builder keyword(String name, List<String> values) {
            fields.put(name, FieldValue.keyword(values));
            return this;
        }

        public Builder text(String name, String value) {
            fields.put(name, FieldValue.text(value));
            return this;
        }

        public Builder vector(String name, float[] value) {
            fields.put(name, FieldValue.vector(value));
            return this;
        }

        public Builder stored(String name, String value) {
            fields.put(name, FieldValue.stored(value));
            return this;
        }

        public Builder field(String name, FieldValue value) {
            fields.put(name, value);
            return this;
        }

        public IndexDocument build() {
            return new IndexDocument(id, fields);
        }
    }
}
