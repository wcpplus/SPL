package org.farm2.search.lucene.inter;

import org.apache.lucene.document.Document;

/**
 * 全文检索内容过滤器接口
 */
/** @deprecated 请使用 org.farm2.search.api 检索引擎抽象层（SearchEngineManager/QueryClause/IndexDocument）。旧实现保留以兼容测试，两个版本后移除。 */
@Deprecated
public interface Farm2LuceneFilterInter {
    public boolean handle(Document doc);
}
