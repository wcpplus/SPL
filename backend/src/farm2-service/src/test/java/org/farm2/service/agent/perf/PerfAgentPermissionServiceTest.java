package org.farm2.service.agent.perf;

import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 绩效 Agent 视野服务：147 管理档/主管/员工、fail-closed 与 directOnly 缓存隔离。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfAgentPermissionServiceTest {

    @Mock
    private ActionPermissionFace actionPermissionFace;
    @Mock
    private HrEmpManagerServiceInter managerService;

    @InjectMocks
    private PerfAgentPermissionService permissionService;

    private AiAgentToolContext ctx;

    @BeforeEach
    void setUp() {
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("mgr");
        ctx = new AiAgentToolContext(user, null);
    }

    @Test
    void noLogin_failClosed() {
        AiAgentToolContext anonymous = new AiAgentToolContext(null, null);
        PerfAgentPermissionService.PerfScope scope = permissionService.resolveCached(anonymous);
        assertNull(scope.loginname());
        assertFalse(scope.analysisAll());
        assertTrue(permissionService.subordinateKeys(anonymous, null, false).isEmpty());
    }

    @Test
    void analysisPermission_grantsAll_andIsCached() {
        when(actionPermissionFace.has("perfAnalysis.view")).thenReturn(true);
        PerfAgentPermissionService.PerfScope first = permissionService.resolveCached(ctx);
        PerfAgentPermissionService.PerfScope second = permissionService.resolveCached(ctx);
        assertTrue(first.analysisAll());
        assertEquals("mgr", first.loginname());
        assertEquals(first, second);
        verify(actionPermissionFace, times(1)).has("perfAnalysis.view");
    }

    @Test
    void permissionCheckThrows_fallsBackToNonAnalysis() {
        when(actionPermissionFace.has(anyString())).thenThrow(new RuntimeException("boom"));
        PerfAgentPermissionService.PerfScope scope = permissionService.resolveCached(ctx);
        assertFalse(scope.analysisAll());
        assertEquals("mgr", scope.loginname());
    }

    @Test
    void subordinateKeys_directAndAll_haveSeparateCache() {
        when(managerService.findSubChain("mgr", false)).thenReturn(Set.of("bob", "carl"));
        when(managerService.findSubChain("mgr", true)).thenReturn(Set.of("bob"));

        Set<String> all = permissionService.subordinateKeys(ctx, "mgr", false);
        Set<String> direct = permissionService.subordinateKeys(ctx, "mgr", true);
        Set<String> allAgain = permissionService.subordinateKeys(ctx, "mgr", false);

        assertEquals(Set.of("bob", "carl"), all);
        assertEquals(Set.of("bob"), direct);
        assertEquals(all, allAgain);
        verify(managerService, times(1)).findSubChain("mgr", false);
        verify(managerService, times(1)).findSubChain("mgr", true);
    }

    @Test
    void subordinateQueryFails_returnsEmpty_andMarksDegraded() {
        when(managerService.findSubChain(eq("mgr"), eq(false))).thenThrow(new RuntimeException("db"));
        assertTrue(permissionService.subordinateKeys(ctx, "mgr", false).isEmpty());
        assertTrue(permissionService.isSubordinateQueryDegraded(ctx));
    }
}
