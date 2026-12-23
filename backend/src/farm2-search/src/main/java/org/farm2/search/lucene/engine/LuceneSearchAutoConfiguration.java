package org.farm2.search.lucene.engine;

import org.farm2.auth.face.FarmParameter;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.search.api.SearchEngineManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Lucene 检索后端的 Spring 装配。
 *
 * <p>仅当 {@code farm2.search.engine=lucene}（或缺省）时生效；设为 {@code es} 时由
 * farm2-search 中 ES 后端的装配接管。索引目录仍沿用参数表：
 * <ul>
 *   <li>{@code farm2.config.lucene.index.dir}：主索引目录；</li>
 *   <li>{@code farm2.config.lucene.rag.dir}：RAG 索引目录。</li>
 * </ul>
 *
 * <p>注意：引擎选择放 application.properties（启动期固定，切引擎需重建索引+重启）；
 * 其余可调参数（boost、候选窗口等）走 FarmParameter 参数表。
 */
@Configuration
@ConditionalOnProperty(name = "farm2.search.engine", havingValue = "lucene", matchIfMissing = true)
public class LuceneSearchAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(LuceneSearchAutoConfiguration.class);

    public static final String PARAM_INDEX_DIR = "farm2.config.lucene.index.dir";
    public static final String PARAM_RAG_DIR = "farm2.config.lucene.rag.dir";

    @Bean
    public LuceneAnalyzerProvider luceneAnalyzerProvider() {
        return new LuceneAnalyzerProvider();
    }

    @Bean
    public SearchEngineManager searchEngineManager(LuceneAnalyzerProvider analyzerProvider,
                                                   FarmParameterInter params) {
        // 直接注入参数服务，避免在 @Bean 构造期走 Farm2BeanFactory 静态查找（此时上下文可能尚未就绪）
        String mainDir = params.getStringParameter(PARAM_INDEX_DIR);
        String ragDir = params.getStringParameter(PARAM_RAG_DIR);
        log.info("初始化 Lucene SearchEngineManager：main={}，rag={}", mainDir, ragDir);
        return new LuceneSearchEngineManager(analyzerProvider, mainDir, ragDir);
    }
}
