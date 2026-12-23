package org.farm2.search.lucene;

import org.farm2.search.lucene.impl.Farm2LuceneIndexImpl;
import org.farm2.search.lucene.impl.Farm2LuceneSearchImpl;
import org.farm2.search.lucene.inter.Farm2LuceneIndexInter;
import org.farm2.search.lucene.inter.Farm2LuceneSearchInter;
import org.farm2.search.lucene.utils.FarmLuceneUtils;

/** @deprecated 请使用 org.farm2.search.api 检索引擎抽象层（SearchEngineManager/QueryClause/IndexDocument）。旧实现保留以兼容测试，两个版本后移除。 */
@Deprecated
public class Farm2LuceneFace {

    public static Farm2LuceneIndexInter getIndexService() {
        return new Farm2LuceneIndexImpl(FarmLuceneUtils.getLuceneIndexFilePath());
    }

    public static Farm2LuceneIndexInter getIndexService(String path) {
        return new Farm2LuceneIndexImpl(path);
    }


    public static Farm2LuceneSearchInter getSearchService() {
        return new Farm2LuceneSearchImpl(FarmLuceneUtils.getLuceneIndexFilePath());
    }


    public static Farm2LuceneSearchInter getSearchService(String path) {
        return new Farm2LuceneSearchImpl(path);
    }
}
