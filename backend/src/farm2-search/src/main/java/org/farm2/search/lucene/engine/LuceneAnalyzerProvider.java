package org.farm2.search.lucene.engine;

import org.apache.lucene.analysis.Analyzer;
import org.springframework.stereotype.Component;
import org.wltea.analyzer.lucene.IKAnalyzer;

/**
 * Lucene 分析器单例。
 *
 * <p>旧实现每次查询/写入都 {@code new IKAnalyzer(false)}，存在两个问题：
 * <ol>
 *   <li>索引与查询都用 {@code useSmart=false}（ik_max_word 细粒度），查询时切出过细导致噪音；</li>
 *   <li>Analyzer 反复创建，词典反复加载。</li>
 * </ol>
 *
 * <p>本类统一持有两个单例：
 * <ul>
 *   <li>{@link #getIndexAnalyzer()}：{@code new IKAnalyzer(false)} = ik_max_word，<b>索引时</b>细粒度切分，提升召回；</li>
 *   <li>{@link #getQueryAnalyzer()}：{@code new IKAnalyzer(true)} = ik_smart，<b>查询时</b>粗粒度切分，减少噪音。</li>
 * </ul>
 * 该分工与 ES 侧 {@code "analyzer":"ik_max_word","search_analyzer":"ik_smart"} 对齐。
 *
 * <p>注意：IKAnalyzer 构造参数是 {@code useSmart}，经字节码核实——
 * {@code true} 走智能切分（词少），{@code false} 走最大切分（词细），勿写反。
 */
@Component
public class LuceneAnalyzerProvider {

    private final Analyzer indexAnalyzer = new IKAnalyzer(false);
    private final Analyzer queryAnalyzer = new IKAnalyzer(true);

    /** 索引时分析器（ik_max_word，细粒度）。 */
    public Analyzer getIndexAnalyzer() {
        return indexAnalyzer;
    }

    /** 查询时分析器（ik_smart，智能粗粒度）。 */
    public Analyzer getQueryAnalyzer() {
        return queryAnalyzer;
    }
}
