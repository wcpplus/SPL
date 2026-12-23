package org.farm2.search.es;

import org.farm2.search.api.document.FieldValue;
import org.farm2.search.api.document.IndexDocument;
import org.farm2.search.api.document.IndexFieldType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把抽象层 {@link IndexDocument} 映射为 ES {@code _source} Map。
 *
 * <p>字段落地规则与 {@code org.farm2.search.lucene.engine.LuceneDocumentMapper} 及 es-mapping 对齐：
 * <ul>
 *   <li>KEYWORD 单值 → String；多值 {@code List<String>} → JSON 数组（typeIds/tagKeys）。</li>
 *   <li>TEXT → String，由 mapping 的 ik_max_word 在写入时分词。</li>
 *   <li>VECTOR → {@code List<Float>}（ES dense_vector 以 JSON 浮点数组写入）；为节省存储与回显体积，
 *       向量也可只索引不回显，但当前与 Lucene 一致——Lucene KnnFloatVectorField 不存储字符串值，
 *       故 ES _source 里向量虽然会返回，业务不会读取；保留它不影响检索。</li>
 *   <li>STORED_ONLY → String，mapping 中 {@code index:false}，仅回显。</li>
 * </ul>
 *
 * <p>主键 {@code id} 由调用方通过 {@code .keyword("id", id)} 写入 source，同时作为 ES {@code _id}
 * （由 {@link EsIndexEngine} 用 {@code doc.id()} 设置），实现 upsert 语义。
 */
final class EsDocumentMapper {

    private EsDocumentMapper() {
    }

    static Map<String, Object> toSource(IndexDocument source) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (var entry : source.fields().entrySet()) {
            FieldValue fv = entry.getValue();
            if (fv == null || fv.value() == null) {
                continue;
            }
            Object mapped = mapValue(fv);
            if (mapped != null) {
                map.put(entry.getKey(), mapped);
            }
        }
        return map;
    }

    private static Object mapValue(FieldValue fv) {
        if (fv.type() == IndexFieldType.KEYWORD) {
            if (fv.value() instanceof List<?> list) {
                List<String> out = new ArrayList<>(list.size());
                for (Object v : list) {
                    if (v != null) {
                        out.add(v.toString());
                    }
                }
                return out;
            }
            return fv.value().toString();
        }
        if (fv.type() == IndexFieldType.TEXT || fv.type() == IndexFieldType.STORED_ONLY) {
            return fv.value().toString();
        }
        if (fv.type() == IndexFieldType.VECTOR) {
            float[] vec = (float[]) fv.value();
            List<Float> out = new ArrayList<>(vec.length);
            for (float v : vec) {
                out.add(v);
            }
            return out;
        }
        return null;
    }
}
