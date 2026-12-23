package org.farm2.search.lucene.inter;

import org.farm2.search.lucene.query.DocumentQuery;
import org.farm2.search.lucene.result.DocumentResult;
import org.apache.lucene.document.Document;
import org.farm2.tools.db.DataResult;

import java.util.List;

/** @deprecated 请使用 org.farm2.search.api 检索引擎抽象层（SearchEngineManager/QueryClause/IndexDocument）。旧实现保留以兼容测试，两个版本后移除。 */
@Deprecated
public interface Farm2LuceneSearchInter {

    public DocumentResult search(DocumentQuery query);

}
