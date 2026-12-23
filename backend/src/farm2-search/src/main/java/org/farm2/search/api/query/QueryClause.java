package org.farm2.search.api.query;

/**
 * 查询子句的统一抽象。
 * <p>
 * 这是对旧 {@code DocumentRule} 七个实现的重写，且不绑定任何具体检索库：
 * Lucene/ES 各自的 Translator 把它翻译成自身的 Query。用 sealed 限定实现族，
 * 编译器可检查 Translator 是否覆盖全部子句类型。
 * <p>
 * 子句族：
 * <ul>
 *   <li>{@link TermClause}：单值精确匹配（term）。</li>
 *   <li>{@link TermsClause}：多值精确匹配，IN 语义（terms）。</li>
 *   <li>{@link MultiMatchClause}：多字段全文匹配（multi_match），带字段权重与 OR/AND。</li>
 *   <li>{@link PhraseClause}：短语匹配（match_phrase）。</li>
 *   <li>{@link RangeClause}：字符串/词项范围（range），含边界开关。</li>
 *   <li>{@link VectorClause}：kNN 向量近邻。</li>
 *   <li>{@link BoolClause}：布尔组合，递归。</li>
 * </ul>
 */
public sealed interface QueryClause
        permits TermClause, TermsClause, MultiMatchClause, PhraseClause,
        RangeClause, VectorClause, BoolClause {
}
