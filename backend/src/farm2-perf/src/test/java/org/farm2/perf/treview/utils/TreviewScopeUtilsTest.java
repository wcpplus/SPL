package org.farm2.perf.treview.utils;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 圈人条件工具单测（P6-1）：四维解析、归一化去重、汇报线开关、非法 JSON 兜底。
 */
class TreviewScopeUtilsTest {

    private String fullJson() {
        return """
                {
                  "orgs": [{"id":"o1","name":"总部"},{"id":"o2","name":"分院"}],
                  "posts": [{"id":"p1","name":"经理"}],
                  "managers": [{"managerKey":"boss1","managerName":"张总","directOnly":true},
                               {"managerKey":"boss2","managerName":"李总","directOnly":false}],
                  "users": ["u1","u2","u1"]
                }
                """;
    }

    @Test
    void extract_fourDimensionsAndDedupUsers() {
        TreviewScopeUtils.ScopeParts parts = TreviewScopeUtils.extract(fullJson());
        assertEquals(List.of("o1", "o2"), parts.orgIds());
        assertEquals(List.of("p1"), parts.postIds());
        assertEquals(2, parts.managers().size());
        assertEquals("boss1", parts.managers().get(0).getManagerKey());
        assertTrue(parts.managers().get(0).isDirectOnly());
        assertFalse(parts.managers().get(1).isDirectOnly());
        // users 保留入参（含重复），去重在归一化阶段
        assertEquals(List.of("u1", "u2", "u1"), parts.users());
        assertFalse(parts.isEmpty());
    }

    @Test
    void normalize_dedupUsersAndKeepsOrder() {
        String normalized = TreviewScopeUtils.normalize(fullJson());
        TreviewScopeUtils.ScopeParts parts = TreviewScopeUtils.extract(normalized);
        assertEquals(List.of("u1", "u2"), parts.users());
        // 机构去重
        String dupOrg = """
                {"orgs":[{"id":"o1","name":"总部"},{"id":"o1","name":"总部"}]}""";
        assertEquals(1, TreviewScopeUtils.extract(TreviewScopeUtils.normalize(dupOrg)).orgIds().size());
    }

    @Test
    void normalize_blankOrEmpty_returnsNull() {
        assertNull(TreviewScopeUtils.normalize(null));
        assertNull(TreviewScopeUtils.normalize("   "));
        assertNull(TreviewScopeUtils.normalize("{}"));
    }

    @Test
    void extract_blank_returnsAllEmptyParts() {
        TreviewScopeUtils.ScopeParts parts = TreviewScopeUtils.extract(null);
        assertTrue(parts.isEmpty());
        assertTrue(parts.orgIds().isEmpty());
        assertTrue(parts.managers().isEmpty());
    }

    @Test
    void normalize_missingIdOrName_rejected() {
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                TreviewScopeUtils.normalize("""
                        {"orgs":[{"id":"","name":"无名"}]}"""));
        assertTrue(ex.getMessage().contains("id/name"));
    }

    @Test
    void normalize_managerWithoutKey_rejected() {
        assertThrows(RuntimeException.class, () ->
                TreviewScopeUtils.normalize("""
                        {"managers":[{"managerName":"无主管"}]}"""));
    }

    @Test
    void normalize_illegalJson_throws() {
        assertThrows(RuntimeException.class, () -> TreviewScopeUtils.normalize("{bad"));
    }

    @Test
    void normalize_roundTripPreservesManagerDirectOnly() {
        String normalized = TreviewScopeUtils.normalize(fullJson());
        TreviewScopeUtils.ScopeParts parts = TreviewScopeUtils.extract(normalized);
        assertTrue(parts.managers().get(0).isDirectOnly());
        assertFalse(parts.managers().get(1).isDirectOnly());
        assertEquals("张总", parts.managers().get(0).getManagerName());
    }
}
