package org.farm2.service.agent.know;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AgentToolRegistrar;
import org.farm2.service.impl.WebKnowAiContentService;
import org.farm2.service.impl.WebKnowTypeService;
import org.farm2.service.impl.WebPermissionService;
import org.farm2.service.impl.WebSearchService;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class KnowAgentToolProviderTest {

    @Test
    void 注册两个知识工具且schema合法() {
        KnowAgentToolProvider provider = new KnowAgentToolProvider(
                mock(WebSearchService.class),
                mock(SkcKnowServiceInter.class),
                mock(WebKnowTypeService.class),
                mock(WebPermissionService.class),
                mock(WebKnowAiContentService.class));

        List<AiAgentTool> tools = provider.tools();
        assertEquals(2, tools.size());
        Set<String> names = new HashSet<>();
        for (AiAgentTool tool : tools) {
            assertTrue(names.add(tool.name()), "工具名重复: " + tool.name());
            assertTrue(tool.description() != null && tool.description().length() > 20,
                    "描述过短: " + tool.name());
        }
        assertEquals(Set.of("know_fulltext_search", "know_detail_get"), names);

        // 真实 Registrar 会校验命名、唯一性和 JSON Schema 白名单。
        AgentToolRegistrar registrar = new AgentToolRegistrar(List.of(provider));
        assertEquals(2, registrar.getToolSpecifications().size());
    }
}
