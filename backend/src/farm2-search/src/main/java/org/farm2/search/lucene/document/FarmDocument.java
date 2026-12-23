package org.farm2.search.lucene.document;

import org.apache.lucene.document.*;
import org.apache.lucene.index.VectorSimilarityFunction;

/**
 * 封装索引数据
 */
/** @deprecated 请使用 org.farm2.search.api 检索引擎抽象层（SearchEngineManager/QueryClause/IndexDocument）。旧实现保留以兼容测试，两个版本后移除。 */
@Deprecated
public class FarmDocument {
    private Document doc = new Document();

    public static FarmDocument getInstance(String id) {
        FarmDocument fdoc = new FarmDocument();
        fdoc.doc.add(new StringField("id", id, Field.Store.YES));
        return fdoc;
    }

    /**
     * 不分词
     *
     * @param key
     * @param value
     * @return
     */

    public FarmDocument addString(String key, String value) {
        if (value != null) {
            doc.add(new StringField(key, value, Field.Store.YES));
        }
        return this;
    }

    /**
     * 分词
     *
     * @param key
     * @param value
     * @return
     */
    public FarmDocument addText(String key, String value) {
        if (value != null) {
            doc.add(new TextField(key, value, Field.Store.YES));
        }
        return this;
    }

    public FarmDocument addVector(String key, float[] embedding) {
        if (embedding != null) {
            doc.add(new KnnFloatVectorField(key, embedding, VectorSimilarityFunction.EUCLIDEAN));
        }
        return this;
    }

    public Document toDocument() {
        return doc;
    }


}
