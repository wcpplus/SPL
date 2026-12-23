package org.farm2.perf.service;

import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.engine.model.CalcTrace;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.impl.TdataTryAssembly;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F7-S2 试算装配件对共评组（4）的适配：叶子清单、权重诊断豁免、NONE 留痕归属、漂移告警。
 */
class TdataTryAssemblySharedTest {

    private final TdataTryAssembly assembly = new TdataTryAssembly();

    private Scheme scheme() {
        Scheme s = new Scheme();
        Scheme.Group root = new Scheme.Group();
        root.setId("gr");
        root.setGrpkey("g001");
        root.setGrouptype("1");
        root.setParentId("NONE");
        root.setTreecode("gr");
        Scheme.Group g4 = new Scheme.Group();
        g4.setId("g4");
        g4.setGrpkey("g4");
        g4.setName("同事共评");
        g4.setGrouptype("4");
        g4.setParentId("gr");
        g4.setTreecode("grg4");
        Scheme.Gitem i4 = new Scheme.Gitem();
        i4.setId("i4");
        i4.setGroupId("g4");
        i4.setIndkey("i_shared");
        i4.setIndname("协作");
        i4.setWeight(new BigDecimal("100"));
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey("qty");
        v.setValuetype("3");
        i4.setValues(List.of(v));
        s.setGroups(new ArrayList<>(List.of(root, g4)));
        s.setUnits(List.of());
        s.setGitems(new ArrayList<>(List.of(i4)));
        s.setRefs(new ArrayList<>());
        s.setParamDefs(new ArrayList<>());
        s.ensureIndexes();
        return s;
    }

    @Test
    void leavesOfIncludesSharedGroup() {
        List<Scheme.Group> leaves = assembly.leavesOf(scheme(), Set.of("gr", "g4"));
        assertEquals(1, leaves.size());
        assertEquals("4", leaves.get(0).getGrouptype());
    }

    @Test
    void sharedGroupItemScoresDoNotTriggerWeightMissingHint() {
        Scheme s = scheme();
        EngineOutput out = new EngineOutput();
        out.setWarnings(new ArrayList<>());
        out.setVetoFlags(new ArrayList<>());
        out.setItemScores(new ArrayList<>());
        out.setTicketScores(new ArrayList<>());
        EngineOutput.ItemScoreDetail d = new EngineOutput.ItemScoreDetail();
        d.setGroupId("g4");
        d.setGitemId("i4");
        d.setUnitId("NONE");
        d.setScore(new BigDecimal("90"));
        out.getItemScores().add(d);
        out.setGroupTotals(Map.of());
        out.setUnitScores(Map.of());

        Map<String, Object> pm = assembly.personResult(s, Set.of("g4"), "u1", out, List.of());

        @SuppressWarnings("unchecked")
        List<EngineOutput.Warning> warnings = (List<EngineOutput.Warning>) pm.get("warnings");
        assertTrue(warnings.stream().noneMatch(w -> "WEIGHT_MISSING".equals(w.getCode())),
                "共评组无样本票分是设计使然，不应误报权重缺失");
        //项分明细按组挂载成功
        @SuppressWarnings("unchecked")
        List<EngineOutput.ItemScoreDetail> items =
                (List<EngineOutput.ItemScoreDetail>) pm.get("itemScores");
        assertEquals(1, items.size());
    }

    @Test
    void noneUnitTracesKeptByGroupOwnership() {
        Scheme s = scheme();
        EngineOutput out = new EngineOutput();
        out.setWarnings(new ArrayList<>());
        out.setVetoFlags(new ArrayList<>());
        out.setItemScores(new ArrayList<>());
        out.setTicketScores(new ArrayList<>());
        out.setGroupTotals(Map.of());
        out.setUnitScores(Map.of());
        CalcTrace owned = new CalcTrace();
        owned.setStage("item");
        owned.setUnitId("NONE");
        owned.setGroupId("g4");
        owned.setGitemId("i4");
        CalcTrace other = new CalcTrace();
        other.setStage("ticket");
        other.setUnitId("NONE");
        other.setGroupId("g_other");
        out.setTraces(new ArrayList<>(List.of(owned, other)));

        Map<String, Object> pm = assembly.personResult(s, Set.of("g4"), "u1", out, List.of());

        @SuppressWarnings("unchecked")
        List<CalcTrace> traces = (List<CalcTrace>) pm.get("traces");
        assertEquals(1, traces.size());
        assertEquals("i4", traces.get(0).getGitemId());
    }

    @Test
    void driftFlagsDeletedGitemAndValueKeyInSharedTickets() {
        Scheme s = scheme();
        String dataJson = "{\"sharedTickets\":[{\"objkey\":\"u1\",\"groupId\":\"g4\",\"items\":["
                + "{\"gitemId\":\"i_gone\",\"rows\":[{\"values\":{\"x\":1}}]},"
                + "{\"gitemId\":\"i4\",\"rows\":[{\"values\":{\"qty\":90,\"gone_key\":\"a\"}}]}]}]}";
        PerfTdataGroup row = new PerfTdataGroup();
        row.setGroupid("g4");
        row.setDatajson(dataJson);

        List<EngineOutput.Warning> warnings =
                assembly.driftWarnings(s, Map.of(), List.of(row));

        String joined = warnings.stream().map(EngineOutput.Warning::getMessage).toList().toString();
        assertTrue(joined.contains("已删除的挂接指标"), "实际:" + joined);
        assertTrue(joined.contains("已删除的值项"), "实际:" + joined);
        //合法值不漂移
        assertFalse(joined.contains("qty"));
    }
}
