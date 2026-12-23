package org.farm2.search.api.query;

import java.util.List;

/**
 * 短语匹配：要求词项按顺序相邻出现。用于"精确"检索模式。
 * 对应 Lucene PhraseQuery / QueryParser 双引号短语、ES match_phrase。
 *
 * @param fields 参与匹配的字段（多字段时各字段短语 SHOULD 组合）
 * @param phrase 短语文本
 * @param slop   词项间允许的位置间隔（0 表示严格相邻）
 */
public record PhraseClause(List<String> fields, String phrase, int slop) implements QueryClause {

    public PhraseClause(List<String> fields, String phrase) {
        this(fields, phrase, 0);
    }
}
