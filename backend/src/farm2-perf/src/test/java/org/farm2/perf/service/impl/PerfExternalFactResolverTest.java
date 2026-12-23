package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PerfExternalFactResolverTest {

    @Mock
    private PerfSheetMapper sheetMapper;

    private PerfExternalFactResolver resolver;
    private PerfCycle cycle;
    private Scheme scheme;

    @BeforeEach
    void setUp() {
        resolver = new PerfExternalFactResolver(sheetMapper);
        cycle = new PerfCycle();
        cycle.setId("current");
        cycle.setProjectid("p1");
        cycle.setCstate("4");
        cycle.setBegindate("20260101");
        cycle.setEnddate("20261231");

        Scheme.RefLine ref = new Scheme.RefLine();
        ref.setGroupId("rg");
        ref.setProkey("quarter");
        ref.setRefProjectId("p2");
        ref.setInstaggr("last");
        ref.setMissingpolicy("block");
        Scheme.ParamDef param = new Scheme.ParamDef();
        param.setKey("history");
        param.setRefProjectId("p1");
        param.setInstaggr("avg");
        param.setMissingpolicy("zero");
        scheme = new Scheme();
        scheme.setRefs(List.of(ref));
        scheme.setParamDefs(List.of(param));
    }

    @Test
    void resolveFresh_usesWindowForExternalAndHistoryForSelfAndKeepsEvidence() {
        when(sheetMapper.listPublishedScores("p2", "current", "user001",
                "20260101", "20261231", false)).thenReturn(List.of(
                row("q2", "二季度", "20260630", 70), row("q3", "三季度", "20260930", 80)));
        when(sheetMapper.listPublishedScores("p1", "current", "user001",
                "20260101", "20261231", true)).thenReturn(List.of(
                row("old1", "2024年度", "20241231", 80), row("old2", "2025年度", "20251231", 90)));

        PerfResultExternalFacts facts = resolver.resolveFresh(cycle, scheme, List.of(sheet("user001")));
        PerfResultExternalFacts.PersonFacts person = facts.getPersons().get("user001");

        assertEquals(2, person.getRefs().get(0).getInstances().size());
        assertEquals("q3", person.getRefs().get(0).getInstances().get(1).getCycleId());
        assertEquals(0, new BigDecimal("80")
                .compareTo(person.getRefs().get(0).getAggregatedValue()));
        assertEquals(0, new BigDecimal("85").compareTo(person.getParams().get(0).getValue()));
        assertEquals("old2", person.getParams().get(0).getInstances().get(1).getCycleId());
        assertEquals("2025年度", person.getParams().get(0).getInstances().get(1).getCycleName());
        verify(sheetMapper).listPublishedScores("p2", "current", "user001",
                "20260101", "20261231", false);
        verify(sheetMapper).listPublishedScores("p1", "current", "user001",
                "20260101", "20261231", true);
    }

    @Test
    void resolveFresh_marksMissingWithoutInventingZero() {
        PerfResultExternalFacts facts = resolver.resolveFresh(cycle, scheme, List.of(sheet("nobody")));
        PerfResultExternalFacts.PersonFacts person = facts.getPersons().get("nobody");

        assertTrue(person.getRefs().get(0).isMissing());
        assertNull(person.getRefs().get(0).getAggregatedValue());
        assertTrue(person.getParams().get(0).isMissing());
        assertNull(person.getParams().get(0).getValue());
        assertEquals("zero", person.getParams().get(0).getMissingPolicy());
    }

    @Test
    void blockedDetails_onlyIncludesBlockMissingFacts() {
        scheme.getParamDefs().get(0).setMissingpolicy("block");
        PerfResultExternalFacts facts = resolver.resolveFresh(cycle, scheme, List.of(sheet("nobody")));

        List<String> details = resolver.blockedDetails(facts);

        assertEquals(2, details.size());
        assertTrue(details.get(0).contains("引用组"));
        assertTrue(details.get(1).contains("引用参数"));
    }

    @Test
    void resolveForRuntime_afterBaselineReadsFrozenJsonWithoutQueryingHistory() {
        PerfResultExternalFacts frozen = resolver.resolveFresh(cycle, scheme, List.of(sheet("user001")));
        String json = resolver.toJson(frozen);
        cycle.setCstate("5");
        cycle.setResultextjson(json);
        clearInvocations(sheetMapper);

        PerfResultExternalFacts restored = resolver.resolveForRuntime(cycle, scheme, List.of(sheet("user001")));

        assertTrue(restored.getPersons().get("user001").getRefs().get(0).isMissing());
        assertEquals(resolver.hash(frozen), resolver.hash(restored));
        verifyNoInteractions(sheetMapper);
    }

    @Test
    void hash_ignoresPersonMapOrderButKeepsInstanceOrder() {
        PerfResultExternalFacts a = resolver.resolveFresh(cycle, scheme,
                List.of(sheet("user001"), sheet("user002")));
        PerfResultExternalFacts b = resolver.parse(resolver.toJson(a));
        Map<String, PerfResultExternalFacts.PersonFacts> reversed = new LinkedHashMap<>();
        reversed.put("user002", b.getPersons().remove("user002"));
        reversed.put("user001", b.getPersons().remove("user001"));
        b.getPersons().putAll(reversed);

        assertEquals(resolver.hash(a), resolver.hash(b));
    }

    private static PerfSheet sheet(String objkey) {
        PerfSheet sheet = new PerfSheet();
        sheet.setObjkey(objkey);
        sheet.setState("1");
        return sheet;
    }

    private static Map<String, Object> row(String id, String name, String endDate, int score) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("CYCLEID", id);
        row.put("CYCLENAME", name);
        row.put("ENDDATE", endDate);
        row.put("PUBLISHTIME", endDate + "120000");
        row.put("TOTALSCORE", new BigDecimal(score));
        return row;
    }
}
