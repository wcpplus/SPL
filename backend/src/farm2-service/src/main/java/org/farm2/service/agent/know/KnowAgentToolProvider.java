package org.farm2.service.agent.know;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolProvider;
import org.farm2.service.impl.WebKnowAiContentService;
import org.farm2.service.impl.WebKnowTypeService;
import org.farm2.service.impl.WebPermissionService;
import org.farm2.service.impl.WebSearchService;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 知识域 Agent 工具提供方（farm2-service 注册，farm2-ai 经 SPI 自动收集）。
 *
 * <p>2 个工具：全文检索（知识主文档 + 有权限的附件，返回 knowId）与知识详情
 * （正文 + 有权限的附件解析文本）。语义切片检索仍由 farm2-ai 的 know_rag_search 承担，三者互补。
 */
@Component
public class KnowAgentToolProvider implements AiAgentToolProvider {

    private final WebSearchService webSearchService;
    private final SkcKnowServiceInter skcKnowService;
    private final WebKnowTypeService webKnowTypeService;
    private final WebPermissionService webPermissionService;
    private final WebKnowAiContentService knowAiContentService;

    public KnowAgentToolProvider(WebSearchService webSearchService,
                                 SkcKnowServiceInter skcKnowService,
                                 WebKnowTypeService webKnowTypeService,
                                 WebPermissionService webPermissionService,
                                 WebKnowAiContentService knowAiContentService) {
        this.webSearchService = webSearchService;
        this.skcKnowService = skcKnowService;
        this.webKnowTypeService = webKnowTypeService;
        this.webPermissionService = webPermissionService;
        this.knowAiContentService = knowAiContentService;
    }

    @Override
    public List<AiAgentTool> tools() {
        return List.of(
                new KnowFullTextSearchTool(webSearchService, skcKnowService,
                        webKnowTypeService, webPermissionService),
                new KnowDetailTool(skcKnowService, webKnowTypeService,
                        webPermissionService, knowAiContentService));
    }
}
