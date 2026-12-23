package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PerfScopeJsonUtils 三维范围归一化（P4-F1）：
 * 对象四维/旧裸数组兼容/指定人维开关/全空归 null/提取。
 *
 * @author farm2-perf
 */
class PerfScopeJsonUtilsTest {

    @Test
    void nullAndBlankMeanAllHands() {
        assertNull(PerfScopeJsonUtils.normalizeScope(null, "考核范围", false));
        assertNull(PerfScopeJsonUtils.normalizeScope("  ", "考核范围", false));
        assertNull(PerfScopeJsonUtils.normalizeScope("{}", "考核范围", false));
        assertNull(PerfScopeJsonUtils.normalizeScope(
                "{\"posts\":[],\"orgs\":[],\"roles\":[]}", "考核范围", false));
    }

    @Test
    void legacyBareArrayGoesToPosts() {
        String out = PerfScopeJsonUtils.normalizeScope(
                "[{\"id\":\"p1\",\"name\":\"销售岗\"},{\"id\":\"p1\",\"name\":\"重复\"}]", "考核范围", false);
        JSONObject o = JSON.parseObject(out);
        assertEquals(1, o.getJSONArray("posts").size());
        assertEquals("销售岗", o.getJSONArray("posts").getJSONObject(0).getString("name"));
        assertTrue(o.getJSONArray("orgs") == null || o.getJSONArray("orgs").isEmpty());
    }

    @Test
    void threeDimensionsKeptAndDeduped() {
        String raw = "{\"posts\":[{\"id\":\"p1\",\"name\":\"岗1\"},{\"id\":\"p1\",\"name\":\"岗1x\"}],"
                + "\"orgs\":[{\"id\":\"o1\",\"name\":\"研发中心\"}],"
                + "\"roles\":[{\"id\":\"r1\",\"name\":\"部门经理\"},{\"id\":\"r2\",\"name\":\"HR\"}]}";
        String out = PerfScopeJsonUtils.normalizeScope(raw, "候选范围", true);
        JSONObject o = JSON.parseObject(out);
        assertEquals(1, o.getJSONArray("posts").size());
        assertEquals("p1", o.getJSONArray("posts").getJSONObject(0).getString("id"));
        assertEquals(1, o.getJSONArray("orgs").size());
        assertEquals(2, o.getJSONArray("roles").size());
    }

    @Test
    void usersDimensionGated() {
        String withUsers = "{\"users\":[\"zhang\",\"li\"]}";
        //360 组允许 users 维
        String out = PerfScopeJsonUtils.normalizeScope(withUsers, "候选范围", true);
        assertEquals(2, JSON.parseObject(out).getJSONArray("users").size());
        //POSTSCOPE 不允许
        assertThrows(RuntimeException.class,
                () -> PerfScopeJsonUtils.normalizeScope(withUsers, "考核范围", false));
    }

    @Test
    void usersDedupedAndValidated() {
        assertThrows(RuntimeException.class,
                () -> PerfScopeJsonUtils.normalizeScope("{\"users\":[\"\"]}", "候选范围", true));
        String out = PerfScopeJsonUtils.normalizeScope(
                "{\"users\":[\"zhang\",\"zhang\",\"li\"]}", "候选范围", true);
        assertEquals(2, JSON.parseObject(out).getJSONArray("users").size());
    }

    @Test
    void badShapesRejected() {
        assertThrows(RuntimeException.class,
                () -> PerfScopeJsonUtils.normalizeScope("not-json", "考核范围", false));
        assertThrows(RuntimeException.class,
                () -> PerfScopeJsonUtils.normalizeScope("{\"posts\":[{\"id\":\"p1\"}]}", "考核范围", false));
        assertThrows(RuntimeException.class,
                () -> PerfScopeJsonUtils.normalizeScope("{\"posts\":[{\"name\":\"无名id\"}]}", "考核范围", false));
    }

    @Test
    void extractReturnsFourParts() {
        String out = PerfScopeJsonUtils.normalizeScope(
                "{\"posts\":[{\"id\":\"p1\",\"name\":\"岗\"}],"
                        + "\"orgs\":[{\"id\":\"o1\",\"name\":\"机构\"}],"
                        + "\"roles\":[{\"id\":\"r1\",\"name\":\"角色\"}],"
                        + "\"users\":[\"u1\",\"u2\"]}", "候选范围", true);
        PerfScopeJsonUtils.ScopeParts parts = PerfScopeJsonUtils.extract(out);
        assertEquals(1, parts.posts().size());
        assertEquals("o1", parts.orgs().get(0));
        assertEquals("r1", parts.roles().get(0));
        assertEquals(2, parts.users().size());
    }

    @Test
    void extractNullIsFourEmptyLists() {
        PerfScopeJsonUtils.ScopeParts parts = PerfScopeJsonUtils.extract(null);
        assertTrue(parts.isEmpty());
    }
}
