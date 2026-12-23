package org.farm2.perf.service;

import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.domain.OrgTreeCode;
import org.farm2.perf.service.impl.PerfScopeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * 范围解析器矩阵（P4-F1-3，详设测试矩阵：三维并集/旧数组/角色停用/无主岗）。
 * SQL 层账号闸由 Mapper 承担（真机验证），单测聚焦分批/并集/交集/去重逻辑。
 */
@ExtendWith(MockitoExtension.class)
class PerfScopeResolverTest {

    @Mock
    private PerfScopeMapper scopeMapper;

    @InjectMocks
    private PerfScopeResolver resolver;

    /** 在任主岗全集（交集闸数据源） */
    private static final List<String> ALL_MAIN = List.of("u1", "u2", "u3");

    @BeforeEach
    void stub() {
        //默认桩：岗位/角色/指定人原样回传入 id（账号闸在 SQL，单测不重复）；统一 lenient
        lenient().when(scopeMapper.findUsersByPositionIds(anyCollection()))
                .thenAnswer(inv -> new ArrayList<>((Collection<String>) inv.getArgument(0)));
        lenient().when(scopeMapper.findUsersByRoleKeys(anyCollection()))
                .thenAnswer(inv -> new ArrayList<>((Collection<String>) inv.getArgument(0)));
        lenient().when(scopeMapper.filterEnabledLoginnames(anyCollection()))
                .thenAnswer(inv -> new ArrayList<>((Collection<String>) inv.getArgument(0)));
        lenient().when(scopeMapper.findMainUsersByOrgTreeCodes(anyCollection()))
                .thenAnswer(inv -> new ArrayList<>((Collection<String>) inv.getArgument(0)));
        lenient().when(scopeMapper.findOrgTreeCodes(anyCollection())).thenAnswer(inv -> {
            List<OrgTreeCode> out = new ArrayList<>();
            for (Object id : (Collection<?>) inv.getArgument(0)) {
                OrgTreeCode o = new OrgTreeCode();
                o.setId((String) id);
                o.setTreecode("TC_" + id);
            }
            return out;
        });
        //机构维：treecode 原样回传便于断言（模拟"该子树下的人=treecode 列表"）
        lenient().when(scopeMapper.findAllCurrentMainUsers()).thenReturn(ALL_MAIN);
    }

    @Test
    void projectScope_threeDimensionsUnionThenIntersect() {
        //岗位上在任者=u1；机构子树=u2；角色成员=u2（与机构重复）+u4（已离职/无主岗）
        lenient().when(scopeMapper.findUsersByPositionIds(anyCollection())).thenReturn(List.of("u1"));
        lenient().when(scopeMapper.findMainUsersByOrgTreeCodes(anyCollection()))
                .thenReturn(List.of("u2"));
        lenient().when(scopeMapper.findUsersByRoleKeys(anyCollection()))
                .thenReturn(List.of("u2", "u4"));
        String json = """
                {"posts":[{"id":"p1","name":"岗"}],"orgs":[{"id":"o1","name":"部"}],
                 "roles":[{"id":"ROLE-HR","name":"人力"}]}""";
        Set<String> users = resolver.resolveProjectScope(json);
        //并集 {u1,u2,u4} ∩ 在任主岗 {u1,u2,u3} = {u1,u2}
        assertEquals(Set.of("u1", "u2"), users);
    }

    @Test
    void projectScope_legacyBareArrayCompatible() {
        //P2 旧裸数组=posts 维；岗位查询回 u1（在任）/u9（无主岗）
        lenient().when(scopeMapper.findUsersByPositionIds(anyCollection()))
                .thenReturn(List.of("u1", "u9"));
        Set<String> users = resolver.resolveProjectScope("[{\"id\":\"u1\",\"name\":\"张三\"}]");
        assertEquals(Set.of("u1"), users);
    }

    @Test
    void projectScope_emptyMeansAllCurrentMainUsers() {
        assertEquals(Set.copyOf(ALL_MAIN), resolver.resolveProjectScope(null));
        assertEquals(Set.copyOf(ALL_MAIN), resolver.resolveProjectScope("{}"));
        assertEquals(Set.copyOf(ALL_MAIN), resolver.resolveProjectScope("[]"));
    }

    @Test
    void raterScope_usersAllowedAndNoMainPostIntersection() {
        //360 组：users 维保留；不与在任主岗交集——兼岗/账号启用即可作评价人
        lenient().when(scopeMapper.filterEnabledLoginnames(anyCollection()))
                .thenReturn(List.of("u1", "u9"));
        Set<String> users = resolver.resolveRaterScope("{\"users\":[\"u1\",\"u9\"]}");
        assertEquals(Set.of("u1", "u9"), users);
        assertTrue(users.contains("u9"));
    }

    @Test
    void raterScope_fourDimensionsUnionDedup() {
        lenient().when(scopeMapper.findUsersByPositionIds(anyCollection())).thenReturn(List.of("u1"));
        lenient().when(scopeMapper.findMainUsersByOrgTreeCodes(anyCollection()))
                .thenReturn(List.of("u2"));
        lenient().when(scopeMapper.findUsersByRoleKeys(anyCollection())).thenReturn(List.of("u2"));
        Set<String> users = resolver.resolveRaterScope("""
                {"posts":[{"id":"p1","name":"x"}],"orgs":[{"id":"o1","name":"x"}],
                 "roles":[{"id":"u2","name":"x"}],"users":["u2","u3"]}""");
        //u1+u2（机构）+u2（角色，重复）+u2/u3（指定人，其中 u2 重复）→ {u1,u2,u3}
        assertEquals(Set.of("u1", "u2", "u3"), users);
    }

    @Test
    void projectScope_rejectsUsersDimension() {
        //POSTSCOPE 不接受 users 维：归一化保存期硬拒（360 组才允许指定人）
        assertThrows(RuntimeException.class,
                () -> resolver.resolveProjectScope("{\"users\":[\"u1\"]}"));
    }

    @Test
    void enabledOnlyFiltersThroughAccountGate() {
        Set<String> users = resolver.enabledOnly(List.of("u1", "u2"));
        assertEquals(Set.of("u1", "u2"), users);
        assertFalse(users.isEmpty());
    }

    @Test
    void batchesOver500() {
        //501 个岗位拆 2 批：桩记录调用批次大小
        List<Integer> batchSizes = new ArrayList<>();
        lenient().when(scopeMapper.findUsersByPositionIds(anyCollection())).thenAnswer(inv -> {
            List<?> arg = inv.getArgument(0);
            batchSizes.add(arg.size());
            return new ArrayList<String>((Collection<String>) arg);
        });
        StringBuilder sb = new StringBuilder("{\"posts\":[");
        for (int i = 0; i < 501; i++) {
            if (i > 0) { sb.append(','); }
            sb.append("{\"id\":\"p").append(i).append("\",\"name\":\"x\"}");
        }
        sb.append("]}");
        Set<String> users = resolver.resolveRaterScope(sb.toString());
        assertEquals(501, users.size());
        assertEquals(List.of(500, 1), batchSizes);
    }
}
