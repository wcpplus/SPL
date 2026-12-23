package org.farm2.perf.engine;

import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F7-S2 共评票规范化：gitemId 反查、悬空剔除、4 型组门禁、值形状透传。
 */
class SharedTicketNormalizerTest {

    private Scheme.Group sharedGroup(String id, String key) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey(key);
        g.setGrouptype("4");
        g.setParentId("g_root");
        return g;
    }

    private Scheme.Gitem gitem(String id, String groupId, String indkey) {
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId(id);
        gi.setGroupId(groupId);
        gi.setIndkey(indkey);
        gi.setIndname(indkey);
        gi.setDynamicadd("0");
        return gi;
    }

    private RawTicket.RawItem rawItem(String gitemId, String indkey, RawTicket.RawRow... rows) {
        RawTicket.RawItem it = new RawTicket.RawItem();
        it.setGitemId(gitemId);
        it.setIndkey(indkey);
        it.setRows(List.of(rows));
        return it;
    }

    private RawTicket.RawRow row(String dynId, Map<String, Object> values) {
        RawTicket.RawRow r = new RawTicket.RawRow();
        r.setDynId(dynId);
        r.setValues(values);
        return r;
    }

    /**混合类型值 Map（BigDecimal/String 同图时 Map.of 推断失败，显式 LinkedHashMap）*/
    private Map<String, Object> vals(Object... kv) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private Scheme schemeWith(Scheme.Group... groups) {
        Scheme s = new Scheme();
        s.setGroups(List.of(groups));
        s.setUnits(List.of());
        s.setGitems(List.of(
                gitem("gi1", "g_shared", "i_a"),
                gitem("gi2", "g_shared", "i_b")));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        s.ensureIndexes();
        return s;
    }

    @Test
    void normalizesWithExplicitGitemIdAndPassesValuesThrough() {
        Scheme s = schemeWith(sharedGroup("g_shared", "g_shared"));
        RawTicket rt = new RawTicket();
        rt.setGroupId("g_shared");
        rt.setUnitId("NONE");
        rt.setRaterKey("SHARED");
        rt.setItems(List.of(rawItem("gi1", "i_a",
                row("NONE", vals("qty", new BigDecimal("10"), "grade", "a")))));

        List<Vote> votes = new SharedTicketNormalizer(s).normalize(List.of(rt));

        assertEquals(1, votes.size());
        Vote v = votes.get(0);
        assertEquals("g_shared", v.getGroupId());
        assertEquals("NONE", v.getUnitId());
        assertEquals("SHARED", v.getRaterKey());
        assertEquals(1, v.getItems().size());
        Vote.ItemVote iv = v.getItems().get(0);
        assertEquals("gi1", iv.getGitemId());
        assertEquals("i_a", iv.getIndkey());
        assertEquals(0, new BigDecimal("10")
                .compareTo((BigDecimal) iv.getRows().get(0).getValues().get("qty")));
        assertEquals("a", iv.getRows().get(0).getValues().get("grade"));
    }

    @Test
    void resolvesGitemIdFromIndkeyWhenAbsent() {
        //正式侧 perf_shared_score 业务键只有 INDKEY：RawItem 不带 gitemId 也能反查挂接
        Scheme s = schemeWith(sharedGroup("g_shared", "g_shared"));
        RawTicket rt = new RawTicket();
        rt.setGroupId("g_shared");
        rt.setItems(List.of(rawItem(null, "i_b",
                row(null, vals("value", new BigDecimal("8"))))));

        List<Vote> votes = new SharedTicketNormalizer(s).normalize(List.of(rt));

        assertEquals(1, votes.size());
        Vote.ItemVote iv = votes.get(0).getItems().get(0);
        assertEquals("gi2", iv.getGitemId());
        //dynId 空白归一 NONE
        assertEquals("NONE", iv.getRows().get(0).getDynId());
    }

    @Test
    void dropsOrphanItemsAndForeignGroupTickets() {
        Scheme.Group shared = sharedGroup("g_shared", "g_shared");
        Scheme.Group eval = new Scheme.Group();
        eval.setId("g_eval");
        eval.setGrpkey("g_eval");
        eval.setGrouptype("2");
        eval.setParentId("g_root");
        Scheme s = schemeWith(shared, eval);

        //悬空挂接（快照中已删）：剔除但票保留
        RawTicket orphan = new RawTicket();
        orphan.setGroupId("g_shared");
        orphan.setItems(List.of(rawItem("gi_gone", "i_x",
                row("NONE", vals("v", new BigDecimal("1"))))));
        //环评组票：共评适配器拒收
        RawTicket foreign = new RawTicket();
        foreign.setGroupId("g_eval");
        foreign.setItems(List.of(rawItem("gi1", "i_a",
                row("NONE", vals("v", new BigDecimal("1"))))));

        List<Vote> votes = new SharedTicketNormalizer(s).normalize(List.of(orphan, foreign));

        assertEquals(1, votes.size());
        assertEquals("g_shared", votes.get(0).getGroupId());
        assertTrue(votes.get(0).getItems().isEmpty());
    }

    @Test
    void emptyAndNullInputsYieldEmptyList() {
        Scheme s = schemeWith(sharedGroup("g_shared", "g_shared"));
        SharedTicketNormalizer n = new SharedTicketNormalizer(s);
        assertTrue(n.normalize(null).isEmpty());
        assertTrue(n.normalize(List.of()).isEmpty());
        //null scheme 防御
        assertTrue(new SharedTicketNormalizer(null).normalize(List.of()).isEmpty());
    }

    @Test
    void defaultsUnitAndRaterWhenBlank() {
        Scheme s = schemeWith(sharedGroup("g_shared", "g_shared"));
        RawTicket rt = new RawTicket();
        rt.setGroupId("g_shared");
        rt.setItems(List.of(rawItem("gi1", "i_a")));

        List<Vote> votes = new SharedTicketNormalizer(s).normalize(List.of(rt));

        assertEquals(SharedTicketNormalizer.SHARED_UNIT_ID, votes.get(0).getUnitId());
        assertEquals(SharedTicketNormalizer.SHARED_RATER_KEY, votes.get(0).getRaterKey());
        //无行 RawItem 规范化后 rows 为空列表而非 null，后续 fold 容忍
        assertEquals(0, votes.get(0).getItems().get(0).getRows().size());
    }
}
