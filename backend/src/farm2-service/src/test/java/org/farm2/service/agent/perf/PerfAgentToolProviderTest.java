package org.farm2.service.agent.perf;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AgentToolRegistrar;
import org.farm2.perf.analysis.service.PerfAnalysisServiceInter;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfPortalStatsServiceInter;
import org.farm2.perf.service.PerfResultServiceInter;
import org.farm2.perf.service.PerfSheetServiceInter;
import org.farm2.perf.service.impl.ConfSnapshotParser;
import org.farm2.perf.service.impl.PerfInterviewAiMaterialBuilder;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.portal.service.PortalMeService;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Provider 注册：9 工具、perf_ 前缀、全局唯一，并经真实 Registrar 校验 schema 白名单。
 */
class PerfAgentToolProviderTest {

    @Test
    void registersNineValidTools_withUniqueNames() {
        PerfAgentToolProvider provider = new PerfAgentToolProvider(
                mock(PerfResultServiceInter.class),
                mock(PerfInterviewAiMaterialBuilder.class),
                mock(PortalMeService.class),
                mock(PerfAgentPermissionService.class),
                mock(PerfCycleDao.class),
                mock(PerfSheetServiceInter.class),
                mock(PerfPortalStatsServiceInter.class),
                mock(PerfCycleServiceInter.class),
                mock(ConfSnapshotParser.class),
                mock(PerfAnalysisServiceInter.class),
                mock(FarmUserServiceInter.class));

        List<AiAgentTool> tools = provider.tools();
        assertEquals(9, tools.size());
        Set<String> names = new HashSet<>();
        for (AiAgentTool tool : tools) {
            assertTrue(tool.name().startsWith("perf_"), tool.name());
            assertTrue(names.add(tool.name()), "重复工具名: " + tool.name());
            assertTrue(tool.description() != null && tool.description().length() > 20,
                    "描述过短: " + tool.name());
        }
        // 与现有 HR 14 + know_rag_search 不撞名
        Set<String> existing = Set.of(
                "hr_active_headcount", "hr_lifecycle_distribution", "hr_monthly_changes",
                "hr_series_structure", "hr_profile_distribution", "org_tree_query",
                "hr_contract_expiring", "hr_contract_query", "hr_birthday_upcoming",
                "hr_roster_query", "hr_emp_profile_get", "hr_emp_profile_query",
                "hr_profile_fields_list", "current_user_info", "know_rag_search");
        for (String name : names) {
            assertFalseExisting(existing.contains(name), name);
        }

        // 真实 Registrar 构造即执行命名/唯一性/schema 转换校验，非法会抛 IllegalStateException
        AgentToolRegistrar registrar = new AgentToolRegistrar(List.of(provider));
        assertEquals(9, registrar.getToolSpecifications().size());
    }

    private static void assertFalseExisting(boolean condition, String name) {
        assertTrue(!condition, "与存量工具重名: " + name);
    }
}
