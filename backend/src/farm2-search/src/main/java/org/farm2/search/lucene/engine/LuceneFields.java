package org.farm2.search.lucene.engine;

import org.apache.lucene.document.Document;
import org.apache.lucene.index.IndexableField;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lucene Document 字段提取工具。
 *
 * <p>多值字段（如多值 KEYWORD typeIds/tagKeys）在 {@link Document} 中是同名多个 field，
 * {@code doc.get(name)} 只返回第一个值。本工具把同名多值合并为 {@code List<String>}，
 * 单值保持 {@code String}，供 {@code DocFilter} 与结果 Map 使用。
 */
final class LuceneFields {

    private LuceneFields() {
    }

    static Map<String, Object> toMap(Document doc) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (IndexableField f : doc.getFields()) {
            String name = f.name();
            // 只取有字符串值的字段；向量/numeric 无法以字符串回显，跳过（其值无意义）
            String v = doc.get(name);
            if (v == null) {
                continue;
            }
            String[] values = doc.getValues(name);
            if (values.length <= 1) {
                map.put(name, v);
            } else {
                List<String> list = new ArrayList<>(values.length);
                for (String s : values) {
                    list.add(s);
                }
                map.put(name, list);
            }
        }
        return map;
    }
}
