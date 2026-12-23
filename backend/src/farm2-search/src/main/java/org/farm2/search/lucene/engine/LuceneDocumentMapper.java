package org.farm2.search.lucene.engine;

import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.KnnFloatVectorField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.VectorSimilarityFunction;
import org.farm2.search.api.document.FieldValue;
import org.farm2.search.api.document.IndexDocument;
import org.farm2.search.api.document.IndexFieldType;

import java.util.List;

/**
 * 把抽象层 {@link IndexDocument} 映射为 Lucene {@link Document}。
 *
 * <p>字段落地规则（与 ES mapping 对齐）：
 * <ul>
 *   <li>KEYWORD 单值 → {@link StringField}（Store.YES）；多值 → 每个值一个同名字段，支持 terms 精确过滤。
 *       修复旧实现 typeIds/tagKeys 用 TextField 被 IK 分词的缺陷。</li>
 *   <li>TEXT → {@link TextField}（Store.YES），由索引分析器（ik_max_word）切分。</li>
 *   <li>VECTOR → {@link KnnFloatVectorField}，相似度固定 {@link VectorSimilarityFunction#EUCLIDEAN}，
 *       与 ES {@code l2_norm} 对齐。</li>
 *   <li>STORED_ONLY → {@link StoredField}（只回显不可检索）。</li>
 * </ul>
 *
 * <p>主键 {@code id} 始终以 StringField 存储（由调用方通过 {@code .keyword("id", id)} 写入）。
 */
final class LuceneDocumentMapper {

    private LuceneDocumentMapper() {
    }

    static Document toLucene(IndexDocument source) {
        Document doc = new Document();
        for (var entry : source.fields().entrySet()) {
            String name = entry.getKey();
            FieldValue fv = entry.getValue();
            addField(doc, name, fv);
        }
        return doc;
    }

    @SuppressWarnings("unchecked")
    private static void addField(Document doc, String name, FieldValue fv) {
        if (fv == null || fv.value() == null) {
            return;
        }
        if (fv.type() == IndexFieldType.KEYWORD) {
            if (fv.value() instanceof List<?> list) {
                // 多值精确字段：每个值一个独立 StringField，Lucene terms 查询可命中任一
                for (Object v : list) {
                    if (v != null) {
                        doc.add(new StringField(name, v.toString(), Field.Store.YES));
                    }
                }
            } else {
                doc.add(new StringField(name, fv.value().toString(), Field.Store.YES));
            }
        } else if (fv.type() == IndexFieldType.TEXT) {
            doc.add(new TextField(name, fv.value().toString(), Field.Store.YES));
        } else if (fv.type() == IndexFieldType.VECTOR) {
            float[] vec = (float[]) fv.value();
            doc.add(new KnnFloatVectorField(name, vec, VectorSimilarityFunction.EUCLIDEAN));
        } else if (fv.type() == IndexFieldType.STORED_ONLY) {
            doc.add(new org.apache.lucene.document.StoredField(name, fv.value().toString()));
        }
    }
}
