package org.farm2.search.lucene.inter;

import org.farm2.search.lucene.document.FarmDocument;
import org.apache.lucene.document.Document;

import java.util.List;

/**
 * 索引创建服务
 */
/** @deprecated 请使用 org.farm2.search.api 检索引擎抽象层（SearchEngineManager/QueryClause/IndexDocument）。旧实现保留以兼容测试，两个版本后移除。 */
@Deprecated
public interface Farm2LuceneIndexInter {

    public void createIndex(List<FarmDocument> documents);

    public void deleteIndex(List<String> ids);

    public void mergeIndex();

    public void deleteIndex(List<String> ids, String field);
}
