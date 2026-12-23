package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PerfExtractionBlockGuardTest {
    @Mock PerfScoreMapper scoreMapper;
    @Mock PerfSheetMapper sheetMapper;
    @Mock PerfResolveFailMapper resolveFailMapper;

    @Test
    void missingBlockTicketIsReportedButExistingTicketPasses() {
        PerfExtractionBlockGuard guard = new PerfExtractionBlockGuard(scoreMapper, sheetMapper, resolveFailMapper);
        ConfSnapshot snapshot = snapshot();
        PerfSheet sheet = sheet();
        when(sheetMapper.listByCycle("c1")).thenReturn(List.of(sheet));
        when(scoreMapper.listSystemTicketsByCycle("c1")).thenReturn(List.of());
        when(resolveFailMapper.listExtractSkipSheetKeys("c1")).thenReturn(List.of());

        assertEquals(1, guard.findBlockers(snapshot, "c1").size());

        PerfScore ticket = new PerfScore();
        ticket.setSheetid("s1");
        ticket.setUnitid("u7");
        ticket.setIndkey("score");
        when(scoreMapper.listSystemTicketsByCycle("c1")).thenReturn(List.of(ticket));
        assertTrue(guard.findBlockers(snapshot, "c1").isEmpty());
    }

    @Test
    void skipLedgerIsAllowedRatherThanReportedAsBlock() {
        PerfExtractionBlockGuard guard = new PerfExtractionBlockGuard(scoreMapper, sheetMapper, resolveFailMapper);
        when(sheetMapper.listByCycle("c1")).thenReturn(List.of(sheet()));
        when(scoreMapper.listSystemTicketsByCycle("c1")).thenReturn(List.of());
        when(resolveFailMapper.listExtractSkipSheetKeys("c1")).thenReturn(List.of(
                Map.of("SID", "s1", "UID", "u7")));

        assertTrue(guard.findBlockers(snapshot(), "c1").isEmpty());
    }

    @Test
    void onePersonSkipDoesNotHideAnotherPersonBlock() {
        PerfExtractionBlockGuard guard = new PerfExtractionBlockGuard(scoreMapper, sheetMapper, resolveFailMapper);
        PerfSheet second = sheet();
        second.setId("s2");
        second.setObjname("李四");
        when(sheetMapper.listByCycle("c1")).thenReturn(List.of(sheet(), second));
        when(scoreMapper.listSystemTicketsByCycle("c1")).thenReturn(List.of());
        when(resolveFailMapper.listExtractSkipSheetKeys("c1")).thenReturn(List.of(
                Map.of("SID", "s1", "UID", "u7")));

        List<String> blockers = guard.findBlockers(snapshot(), "c1");

        assertEquals(1, blockers.size());
        assertTrue(blockers.get(0).contains("李四"));
    }

    private static ConfSnapshot snapshot() {
        ConfSnapshot snapshot = new ConfSnapshot();
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u7");
        unit.setGroupId("g1");
        unit.setName("系统提取");
        unit.setEvaltype("7");
        unit.setEvalref("{\"name\":\"ERP\",\"items\":{\"gi1\":{\"values\":{"
                + "\"score\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}}}}");
        Scheme.Gitem item = new Scheme.Gitem();
        item.setId("gi1");
        item.setIndkey("score");
        snapshot.setUnits(List.of(unit));
        snapshot.setGitems(List.of(item));
        return snapshot;
    }

    private static PerfSheet sheet() {
        PerfSheet sheet = new PerfSheet();
        sheet.setId("s1");
        sheet.setObjname("张三");
        sheet.setSstate("5");
        return sheet;
    }
}
