package org.farm2.flow.engine;

import org.farm2.auth.dao.UserRoleDao;
import org.farm2.flow.face.FlowAssigneeFace;
import org.farm2.luser.dao.LocalUserDao;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

/**
 * FlowAssigneeResolver 六规则测试（Mockito）：去空/去重/启用过滤、HR 缺席兜底。
 */
@ExtendWith(MockitoExtension.class)
class FlowAssigneeResolverTest {

    @Mock
    private LocalUserDao localUserDao;
    @Mock
    private UserRoleDao userRoleDao;
    @Mock
    private FlowAssigneeFace assigneeFace;

    /** 启用过滤 mock：候选中出现在 enabled 集合里的才算数 */
    private void mockEnabled(Set<String> enabled) {
        when(localUserDao.findEnabledLoginnames(anySet()))
                .thenAnswer(inv -> {
                    Set<String> input = inv.getArgument(0);
                    Set<String> out = new java.util.HashSet<>(input);
                    out.retainAll(enabled);
                    return out;
                });
    }

    @Test
    void userRuleFiltersBlankNoneDisabledAndDedups() {
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("u1", "u2"));
        List<String> result = resolver.resolve(FlowAssigneeRule.USER,
                List.of("u1", "u1", " ", "NONE", "u2", "u3"), null, "starter", null, null);
        assertEquals(List.of("u1", "u2"), result);
    }

    @Test
    void roleRuleResolvesMembersAndFiltersAvailability() {
        when(userRoleDao.findUserkeysByRoleIds(Set.of("r1")))
                .thenReturn(List.of("m1", "m2"));
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("m1"));
        List<String> result = resolver.resolve(FlowAssigneeRule.ROLE,
                List.of("r1"), null, "starter", null, null);
        assertEquals(List.of("m1"), result);
    }

    @Test
    void starterRuleReturnsStarterWhenEnabled() {
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("s001"));
        assertEquals(List.of("s001"),
                resolver.resolve(FlowAssigneeRule.STARTER, null, null, "s001", null, null));

        //发起人账号不可用（理论上发起时一定可用，防御长周期场景）→ 空
        mockEnabled(Set.of());
        assertEquals(List.of(),
                resolver.resolve(FlowAssigneeRule.STARTER, null, null, "s001", null, null));
    }

    @Test
    void positionRuleResolvesHoldersAndFiltersAvailability() {
        //多岗位在任者合并：h2 账号不可用被剔；结果保序
        when(assigneeFace.getPositionHolders(Set.of("p1", "p2")))
                .thenReturn(List.of("h1", "h2"));
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("h1"));
        List<String> result = resolver.resolve(FlowAssigneeRule.POSITION,
                List.of("p1", "p2"), null, "starter", null, null);
        assertEquals(List.of("h1"), result);
    }

    @Test
    void positionRuleEmptyConfigOrVacantReturnsEmpty() {
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        //一个岗位都没配 → 空（不触达 face）
        assertEquals(List.of(),
                resolver.resolve(FlowAssigneeRule.POSITION, List.of(), null, "s001", null, null));
        //配了但岗位全部空挂：face 返回空集合 → 空
        when(assigneeFace.getPositionHolders(Set.of("p1"))).thenReturn(List.of());
        assertEquals(List.of(),
                resolver.resolve(FlowAssigneeRule.POSITION, List.of("p1"), null, "s001", null, null));
    }

    @Test
    void positionRuleWithoutHrModuleReturnsEmpty() {
        FlowAssigneeResolver noHr = new FlowAssigneeResolver(
                localUserDao, userRoleDao, null);
        assertEquals(List.of(),
                noHr.resolve(FlowAssigneeRule.POSITION, List.of("p1"), null, "s001", null, null));
    }

    @Test
    void positionTraceRecordsRuleLine() {
        when(assigneeFace.getPositionHolders(Set.of("p1")))
                .thenReturn(List.of("h1", "h9"));
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("h1"));

        FlowAssigneeResolver.ResolvedAssignees resolved = resolver.resolveWithTrace(
                FlowAssigneeRule.POSITION, List.of("p1"), null, "s001", null, null);
        assertEquals(List.of("h1"), resolved.assignees());
        assertTrue(resolved.trace().get(1).contains("1 个岗位当前在任 2 人"));
    }

    @Test
    void managerRuleUsesFace() {
        when(assigneeFace.getDirectManager("s001")).thenReturn("boss");
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("boss"));
        assertEquals(List.of("boss"),
                resolver.resolve(FlowAssigneeRule.MANAGER, null, null, "s001", null, null));
    }

    @Test
    void dutyUporgRuleUsesFaceWithDutyid() {
        when(assigneeFace.getDutyUporg("s001", "duty1")).thenReturn("ceo");
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("ceo"));
        assertEquals(List.of("ceo"),
                resolver.resolve(FlowAssigneeRule.DUTY_UPORG, null, "duty1", "s001", null, null));
    }

    @Test
    void managerWithAnchorResolvesRelativeToAnchor() {
        //基准人=被调岗员工 emp1：解析其上级（不是发起人 starter 的上级）
        when(assigneeFace.getDirectManager("emp1")).thenReturn("emp1_boss");
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("emp1_boss"));
        assertEquals(List.of("emp1_boss"),
                resolver.resolve(FlowAssigneeRule.MANAGER, null, null,
                        "starter", "emp1", null));
    }

    @Test
    void dutyUporgBlankAnchorFallsBackToStarter() {
        //基准人为空（trim 后空白）→ 回退发起人 s001
        when(assigneeFace.getDutyUporg("s001", "duty1")).thenReturn("ceo");
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("ceo"));
        assertEquals(List.of("ceo"),
                resolver.resolve(FlowAssigneeRule.DUTY_UPORG, null, "duty1",
                        "s001", "  ", null));
    }

    @Test
    void managerWithoutHrModuleReturnsEmpty() {
        FlowAssigneeResolver noHr = new FlowAssigneeResolver(
                localUserDao, userRoleDao, null);
        assertEquals(List.of(),
                noHr.resolve(FlowAssigneeRule.MANAGER, null, null, "s001", null, null));
        assertEquals(List.of(),
                noHr.resolve(FlowAssigneeRule.DUTY_UPORG, null, "duty1", "s001", null, null));
    }

    @Test
    void noCandidatesAtAllReturnsEmpty() {
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        assertEquals(List.of(),
                resolver.resolve(FlowAssigneeRule.USER, List.of(), null, "s001", null, null));
        //MANAGER 且 face 返回 null（无汇报线）
        when(assigneeFace.getDirectManager("s001")).thenReturn(null);
        assertEquals(List.of(),
                resolver.resolve(FlowAssigneeRule.MANAGER, null, null, "s001", null, null));
    }

    //-------------------------------------------------------------------
    //推导路径轨迹（resolveWithTrace：结果与 resolve() 同源，trace 逐步记录）

    @Test
    void traceRecordsAnchorRuleCandidatesAndAvailability() {
        //锚点回退→角色命中→候选汇总→可用性过滤，四步轨迹行序即解析顺序
        when(userRoleDao.findUserkeysByRoleIds(Set.of("r1"))).thenReturn(List.of("m1", "m2", "m9"));
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("m1", "m2"));

        FlowAssigneeResolver.ResolvedAssignees resolved = resolver.resolveWithTrace(
                FlowAssigneeRule.ROLE, List.of("r1"), null, "s001", "  ", null);

        assertEquals(List.of("m1", "m2"), resolved.assignees());
        assertEquals(4, resolved.trace().size());
        assertTrue(resolved.trace().get(0).contains("回退发起人=s001"));//空白基准回退
        assertTrue(resolved.trace().get(1).contains("1 个角色命中 3 名成员"));
        assertTrue(resolved.trace().get(2).contains("候选 3 人"));
        assertTrue(resolved.trace().get(3).contains("剔除 1 名不可用账号"));//m9 被剔
    }

    @Test
    void traceUsesFaceExplanationsWhenProvided() {
        //MANAGER：face 提供台账事实解说则透传（手工/自动线、备注）；未提供回退通用文案
        when(assigneeFace.getDirectManager("s001")).thenReturn("admin");
        when(assigneeFace.getDirectManagerTrace("s001"))
                .thenReturn("汇报线[手工指定]：s001→admin（备注：M4.2联调设置上级）");
        when(assigneeFace.getDutyUporgTrace("s001", "duty1"))
                .thenReturn("机构链重演：研发部（职务[总监]未命中）→ 公司（命中 职务[总监]=admin）");
        FlowAssigneeResolver resolver = new FlowAssigneeResolver(
                localUserDao, userRoleDao, assigneeFace);
        mockEnabled(Set.of("admin"));

        FlowAssigneeResolver.ResolvedAssignees manager = resolver.resolveWithTrace(
                FlowAssigneeRule.MANAGER, null, null, "s001", null, null);
        assertEquals(List.of("admin"), manager.assignees());
        assertTrue(manager.trace().get(1).contains("汇报线[手工指定]"));

        FlowAssigneeResolver.ResolvedAssignees duty = resolver.resolveWithTrace(
                FlowAssigneeRule.DUTY_UPORG, null, "duty1", "s001", null, null);
        assertTrue(duty.trace().get(1).contains("机构链重演"));

        //face 未实现 trace（default null）→ 回退通用文案，结果不受影响
        when(assigneeFace.getDirectManagerTrace("s001")).thenReturn(null);
        FlowAssigneeResolver.ResolvedAssignees fallback = resolver.resolveWithTrace(
                FlowAssigneeRule.MANAGER, null, null, "s001", null, null);
        assertEquals(List.of("admin"), fallback.assignees());
        assertTrue(fallback.trace().get(1).contains("当前有效汇报线"));
    }

    @Test
    void traceRecordsEmptyResultWithoutHrModule() {
        //HR 缺席：轨迹如实记录"无法解析"且结果为空
        FlowAssigneeResolver noHr = new FlowAssigneeResolver(
                localUserDao, userRoleDao, null);
        FlowAssigneeResolver.ResolvedAssignees resolved = noHr.resolveWithTrace(
                FlowAssigneeRule.MANAGER, null, null, "s001", null, null);
        assertEquals(List.of(), resolved.assignees());
        assertTrue(resolved.trace().get(1).contains("HR 模块缺席"));
        assertTrue(resolved.trace().get(2).contains("未解析出任何候选人"));
    }
}
