package org.farm2.service.agent;

import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.service.agent.HrAgentPermissionService.AgentHrScope;
import org.farm2.service.agent.HrAgentPermissionService.FilterResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link HrAgentPermissionService} 单测：三档视野过滤 / 哨兵边界 / fail-closed / 请求级缓存。
 */
@ExtendWith(MockitoExtension.class)
class HrAgentPermissionServiceTest {

    private static final int SENTINEL = HrAgentPermissionService.GRADE_NUM_UNKNOWN;

    @Mock
    private HrEmpPositionDao hrEmpPositionDao;
    @Mock
    private ActionPermissionFace actionPermissionFace;
    @InjectMocks
    private HrAgentPermissionService service;

    private static FarmUserContext user(String loginname) {
        FarmUserContext user = new FarmUserContext();
        user.setLoginname(loginname);
        return user;
    }

    /** 批量职等查询行（USERKEY/TREECODE/LEVELNUM/HASDUTY 四列口径） */
    private static Map<String, Object> row(String userkey, String treecode, Object levelnum, String hasDuty) {
        Map<String, Object> row = new HashMap<>();
        row.put("USERKEY", userkey);
        row.put("ORGID", "org_" + userkey);
        row.put("TREECODE", treecode);
        row.put("LEVELNUM", levelnum);
        row.put("HASDUTY", hasDuty);
        return row;
    }

    // ============================== resolveScope 三档归档 ==============================

    @Test
    void 无登录态failClosed() {
        AgentHrScope scope = service.resolveScope(null);
        assertFalse(scope.portalHr());
        assertFalse(scope.dutyHolder());
        assertNull(scope.loginname());
        assertEquals(SENTINEL, scope.levelnum());

        AgentHrScope blank = service.resolveScope(user("  "));
        assertNull(blank.loginname());
        // 无登录态连 PORTAL_HR 都不查
        verify(actionPermissionFace, never()).has(any());
    }

    @Test
    void portalHr直通不查任职() {
        when(actionPermissionFace.has("PORTAL_HR")).thenReturn(true);

        AgentHrScope scope = service.resolveScope(user("hr1"));

        assertTrue(scope.portalHr());
        assertEquals("hr1", scope.loginname());
        verify(hrEmpPositionDao, never()).findMainGradeInfos(any());
    }

    @Test
    void 无主岗归无职务档() {
        when(actionPermissionFace.has("PORTAL_HR")).thenReturn(false);
        when(hrEmpPositionDao.findMainGradeInfos(any())).thenReturn(List.of());

        AgentHrScope scope = service.resolveScope(user("u1"));

        assertFalse(scope.dutyHolder());
        assertEquals(SENTINEL, scope.levelnum());
    }

    @Test
    void 有职务且职等已维护归职务档() {
        when(actionPermissionFace.has("PORTAL_HR")).thenReturn(false);
        when(hrEmpPositionDao.findMainGradeInfos(any()))
                .thenReturn(List.of(row("u1", "T001", 5, "1")));

        AgentHrScope scope = service.resolveScope(user("u1"));

        assertTrue(scope.dutyHolder());
        assertEquals("T001", scope.orgTreecode());
        assertEquals(5, scope.levelnum());
    }

    @Test
    void 有职务但职等未维护视为无职务() {
        when(actionPermissionFace.has("PORTAL_HR")).thenReturn(false);
        when(hrEmpPositionDao.findMainGradeInfos(any()))
                .thenReturn(List.of(row("u1", "T001", null, "1")));

        AgentHrScope scope = service.resolveScope(user("u1"));

        assertFalse(scope.dutyHolder(), "调用方职等未维护=保守归无职务档");
        assertEquals(SENTINEL, scope.levelnum());
    }

    @Test
    void 高职级无职务专家归无职务档() {
        // 专家岗：职等很高但岗位无职务（HASDUTY=0）→ 仅本人
        when(actionPermissionFace.has("PORTAL_HR")).thenReturn(false);
        when(hrEmpPositionDao.findMainGradeInfos(any()))
                .thenReturn(List.of(row("u1", "T001", 9, "0")));

        AgentHrScope scope = service.resolveScope(user("u1"));

        assertFalse(scope.dutyHolder());
        assertEquals(9, scope.levelnum(), "职等保留供记录，但不因高职等放行");
    }

    // ============================== filterWithSuppressed 过滤 ==============================

    @Test
    void portalHr全量直通() {
        AgentHrScope scope = new AgentHrScope(true, false, "hr1", null, SENTINEL);

        FilterResult result = service.filterWithSuppressed(scope, List.of("a", "b", "c"));

        assertEquals(Set.of("a", "b", "c"), result.visibleUserkeys());
        assertEquals(0, result.suppressedCount());
        verify(hrEmpPositionDao, never()).findMainGradeInfos(any());
    }

    @Test
    void 职务档子树加职等天花板过滤() {
        // 调用方：T001 子树、职等 5
        AgentHrScope scope = new AgentHrScope(false, true, "me", "T001", 5);
        when(hrEmpPositionDao.findMainGradeInfos(any())).thenReturn(List.of(
                row("lower", "T001.01", 3, "0"),      // 子树内+职等低 ✓
                row("peer", "T001", 5, "1"),          // 同机构同职等 ✓（≤放行）
                row("higher", "T001.01", 7, "0"),     // 职等更高 ✗
                row("outsider", "T002", 1, "0"),      // 子树外 ✗
                row("unmaintained", "T001.01", null, "0"), // 职等未维护=哨兵 ✗
                row("orgDeleted", null, 1, "0")));    // 机构被删=TREECODE null ✗
        // noMain 不在返回行里 = 无主岗 ✗

        FilterResult result = service.filterWithSuppressed(scope,
                List.of("me", "lower", "peer", "higher", "outsider", "unmaintained", "orgDeleted", "noMain"));

        assertEquals(Set.of("me", "lower", "peer"), result.visibleUserkeys());
        assertEquals(5, result.suppressedCount());
    }

    @Test
    void 无职务档仅本人且不查批量() {
        AgentHrScope scope = new AgentHrScope(false, false, "me", null, SENTINEL);

        FilterResult result = service.filterWithSuppressed(scope, List.of("me", "other1", "other2"));

        assertEquals(Set.of("me"), result.visibleUserkeys());
        assertEquals(2, result.suppressedCount());
        verify(hrEmpPositionDao, never()).findMainGradeInfos(any());
    }

    @Test
    void 职务档机构被删failClosed仅本人() {
        // orgTreecode=null（主岗机构被物理删除）→ 子树空集，不查批量
        AgentHrScope scope = new AgentHrScope(false, true, "me", null, 5);

        FilterResult result = service.filterWithSuppressed(scope, List.of("me", "other"));

        assertEquals(Set.of("me"), result.visibleUserkeys());
        assertEquals(1, result.suppressedCount());
        verify(hrEmpPositionDao, never()).findMainGradeInfos(any());
    }

    @Test
    void 无登录态视野全挡() {
        AgentHrScope scope = new AgentHrScope(false, false, null, null, SENTINEL);

        FilterResult result = service.filterWithSuppressed(scope, List.of("a", "b"));

        assertTrue(result.visibleUserkeys().isEmpty());
        assertEquals(2, result.suppressedCount());
    }

    @Test
    void 空候选与空白项归一() {
        AgentHrScope scope = new AgentHrScope(true, false, "hr1", null, SENTINEL);
        assertEquals(0, service.filterWithSuppressed(scope, null).suppressedCount());
        assertEquals(0, service.filterWithSuppressed(scope, List.of()).suppressedCount());
        // 空白项不进候选（不参与 suppressed 计数）
        FilterResult result = service.filterWithSuppressed(scope,
                java.util.Arrays.asList("a", null, " ", "b"));
        assertEquals(Set.of("a", "b"), result.visibleUserkeys());
        assertEquals(0, result.suppressedCount());
    }

    // ============================== 请求级缓存 ==============================

    @Test
    void 同一context视野快照只解析一次() {
        when(actionPermissionFace.has("PORTAL_HR")).thenReturn(false);
        when(hrEmpPositionDao.findMainGradeInfos(any()))
                .thenReturn(List.of(row("u1", "T001", 5, "1")));
        AiAgentToolContext ctx = new AiAgentToolContext(user("u1"), null);

        AgentHrScope first = service.resolveScopeCached(ctx);
        AgentHrScope second = service.resolveScopeCached(ctx);

        assertSame(first, second);
        verify(hrEmpPositionDao, times(1)).findMainGradeInfos(any());
    }
}
