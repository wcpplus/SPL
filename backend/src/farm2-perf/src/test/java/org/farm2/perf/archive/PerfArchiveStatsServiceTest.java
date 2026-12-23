package org.farm2.perf.archive;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PerfArchiveStatsServiceTest {
    private final PerfArchiveJdbcStore store = mock(PerfArchiveJdbcStore.class);
    private final PerfArchiveStatsService service = new PerfArchiveStatsService(store);

    @Test
    void build_createsEveryPersonAndAggregatesOnlyLightweightFacts() {
        when(store.listDirectIds("PERF_SHEET", "C1")).thenReturn(List.of("S1", "S2"));
        when(store.count(any())).thenReturn(0L);
        when(store.queryMaps(anyString(), anyList())).thenAnswer(call -> {
            String sql = call.getArgument(0);
            if (sql.startsWith("SELECT SHEETID") && sql.contains("FROM PERF_ETASK")) {
                return List.of(row("S1", "total", 4L, "submitted", 3L, "pending", 0L));
            }
            if (sql.contains("FROM PERF_CHECKIN")) {
                return List.of(row("S1", "total", 2L, "averageProgress", new BigDecimal("65.50")));
            }
            if (sql.contains("FROM PERF_INTERVIEW")) {
                return List.of(row("S1", "total", 1L, "finished", 1L));
            }
            return new ArrayList<>();
        });

        ArchiveStats stats = service.build("C1");
        assertEquals(2, stats.cycleSummary().get("personCount"));
        assertEquals(2, stats.personSummaries().size());
        Map<String, Object> evaluation = (Map<String, Object>) stats.personSummaries().get("S1").get("evaluation");
        assertEquals(4L, evaluation.get("total"));
        assertEquals(3L, evaluation.get("submitted"));
        assertTrue(!evaluation.containsKey("SHEETID"));
        assertTrue(stats.personSummaries().get("S2").isEmpty());
        Map<String, Object> counts = (Map<String, Object>) stats.cycleSummary().get("recordCounts");
        assertEquals(PerfArchiveCatalog.DIRECT_TABLES.size(), counts.size());
    }

    @Test
    void build_rejectsOrphanStatisticInsteadOfSilentlyDroppingIt() {
        when(store.listDirectIds("PERF_SHEET", "C1")).thenReturn(List.of("S1"));
        when(store.queryMaps(anyString(), anyList())).thenAnswer(call -> {
            String sql = call.getArgument(0);
            if (sql.contains("FROM PERF_SCORE")) {
                return List.of(row("ORPHAN", "total", 1L));
            }
            return new ArrayList<>();
        });
        assertThrows(IllegalStateException.class, () -> service.build("C1"));
    }

    private Map<String, Object> row(String sheetId, Object... values) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("SHEETID", sheetId);
        for (int i = 0; i < values.length; i += 2) {
            row.put(values[i].toString(), values[i + 1]);
        }
        return row;
    }
}
