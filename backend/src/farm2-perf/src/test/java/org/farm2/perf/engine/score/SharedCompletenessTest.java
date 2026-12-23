package org.farm2.perf.engine.score;

import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F7-S2 N20 共评完整性闸：必需槽判定、宇宙排除、动态行口径、空白即缺。
 */
class SharedCompletenessTest {

    private Scheme.ValueDef value(String key, String type, boolean assist) {
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey(key);
        v.setName(key + "名");
        v.setValuetype(type);
        v.setAssist(assist);
        return v;
    }

    private Scheme.Gitem gitem(String id, String indkey, String dynamic, Scheme.ValueDef... values) {
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId(id);
        gi.setGroupId("g_shared");
        gi.setIndkey(indkey);
        gi.setIndname(indkey);
        gi.setDynamicadd(dynamic);
        gi.setValues(List.of(values));
        return gi;
    }

    private Scheme schemeWith(Scheme.Gitem... gitems) {
        Scheme s = new Scheme();
        Scheme.Group g = new Scheme.Group();
        g.setId("g_shared");
        g.setGrpkey("g_shared");
        g.setGrouptype("4");
        g.setParentId("g_root");
        s.setGroups(List.of(g));
        s.setUnits(List.of());
        s.setGitems(List.of(gitems));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        s.ensureIndexes();
        return s;
    }

    private Vote vote(Vote.ItemVote... items) {
        Vote v = new Vote();
        v.setGroupId("g_shared");
        v.setUnitId("NONE");
        v.setItems(List.of(items));
        return v;
    }

    private Vote.ItemVote item(String gitemId, Vote.RowValue... rows) {
        Vote.ItemVote iv = new Vote.ItemVote();
        iv.setGitemId(gitemId);
        iv.setRows(List.of(rows));
        return iv;
    }

    /**值 Map（统一显式 LinkedHashMap，规避 Map.of 混合类型推断与泛型协变问题）*/
    private Map<String, Object> vals(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private Vote.RowValue row(String dynId, Map<String, Object> values) {
        Vote.RowValue r = new Vote.RowValue();
        r.setDynId(dynId);
        r.setValues(values);
        return r;
    }

    @Test
    void allStaticRequiredSlotsFilledIsComplete() {
        Scheme s = schemeWith(
                gitem("gi1", "i_a", "0", value("qty", "3", false)),
                gitem("gi2", "i_b", "0", value("grade", "11", false)));
        Vote v = vote(
                item("gi1", row("NONE", vals("qty", new BigDecimal("10")))),
                item("gi2", row("NONE", vals("grade", "a"))));

        SharedCompleteness.Result r = SharedCompleteness.check(
                s.getGroups().get(0), s, v, null);
        assertTrue(r.complete());
        assertTrue(r.missing().isEmpty());
    }

    @Test
    void missingStaticSlotReportedWithNoneDynId() {
        Scheme s = schemeWith(gitem("gi1", "i_a", "0",
                value("qty", "3", false), value("evidence", "1", false)));
        //文本槽缺失不卡；数字槽缺失点名
        Vote v = vote(item("gi1", row("NONE", vals("evidence", "说明文字"))));

        SharedCompleteness.Result r = SharedCompleteness.check(
                s.getGroups().get(0), s, v, null);
        assertFalse(r.complete());
        assertEquals(1, r.missing().size());
        SharedCompleteness.Missing m = r.missing().get(0);
        assertEquals("gi1", m.gitemId());
        assertEquals("qty", m.valuekey());
        assertEquals("NONE", m.dynId());
    }

    @Test
    void noVoteMeansAllRequiredMissing() {
        Scheme s = schemeWith(gitem("gi1", "i_a", "0", value("qty", "3", false)));
        SharedCompleteness.Result r = SharedCompleteness.check(
                s.getGroups().get(0), s, null, null);
        assertFalse(r.complete());
        assertEquals(1, r.missing().size());
    }

    @Test
    void assistAndNonScorableSlotsNeverRequired() {
        Scheme s = schemeWith(gitem("gi1", "i_a", "0",
                value("num", "3", false),
                value("assist_num", "3", true),
                value("text", "1", false),
                value("date", "4", false),
                value("file", "7", false)));
        //只填计分值，其余全缺
        Vote v = vote(item("gi1", row("NONE", vals("num", new BigDecimal("1")))));
        SharedCompleteness.Result r = SharedCompleteness.check(
                s.getGroups().get(0), s, v, null);
        assertTrue(r.complete(), "佐证/文本/日期/附件均不应成为必需槽，实际缺失=" + r.missing());
    }

    @Test
    void universeExcludesSlotAndEmptySetSkipsGitem() {
        Scheme s = schemeWith(
                gitem("gi1", "i_a", "0", value("qty", "3", false)),
                gitem("gi2", "i_b", "0", value("price", "3", false)));
        //gi1 的 qty 不在任何通道可写宇宙内 → 不判；gi2 全通道不可写（空集）→ 整挂接不评
        Map<String, Set<String>> universe = Map.of(
                "gi1", Set.of("other_slot"),
                "gi2", Set.of());
        SharedCompleteness.Result r = SharedCompleteness.check(
                s.getGroups().get(0), s, null, universe);
        assertTrue(r.complete(), "宇宙排除后应无必需槽，实际=" + r.missing());
    }

    @Test
    void dynamicRowsOnlyJudgeExistingRows() {
        Scheme s = schemeWith(gitem("gi1", "i_a", "1", value("qty", "3", false)));
        //零行：动态指标不卡
        Vote noRows = vote(item("gi1"));
        assertTrue(SharedCompleteness.check(s.getGroups().get(0), s, noRows, null).complete());

        //已有两行：第二行缺槽，点名带动态行 ID
        Vote partial = vote(item("gi1",
                row("d1", vals("qty", new BigDecimal("1"))),
                row("d2", vals())));
        SharedCompleteness.Result r = SharedCompleteness.check(
                s.getGroups().get(0), s, partial, null);
        assertFalse(r.complete());
        assertEquals(1, r.missing().size());
        assertEquals("d2", r.missing().get(0).dynId());
    }

    @Test
    void blankStringCountsAsMissing() {
        Scheme s = schemeWith(gitem("gi1", "i_a", "0",
                value("num", "3", false), value("grade", "11", false)));
        Vote v = vote(item("gi1", row("NONE",
                vals("num", new BigDecimal("1"), "grade", "  "))));
        SharedCompleteness.Result r = SharedCompleteness.check(
                s.getGroups().get(0), s, v, null);
        assertFalse(r.complete());
        assertEquals("grade", r.missing().get(0).valuekey());
    }
}
