package org.farm2.perf.archive;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PerfArchiveCatalogTest {
    @Test
    void catalog_coversExactly46PerfTablesWithoutOverlap() {
        Set<String> all = new HashSet<>();
        all.add("PERF_CYCLE");
        all.addAll(PerfArchiveCatalog.DIRECT_TABLES);
        all.add("PERF_APPEAL_LOG");
        all.add("PERF_RSNAPSHOT_CHUNK");
        all.add("PERF_AUDIT");
        all.addAll(PerfArchiveCatalog.GLOBAL_UNTOUCHED_TABLES);
        assertEquals(46, all.size());
        assertEquals(17, PerfArchiveCatalog.DIRECT_TABLES.size());
        assertEquals(14, PerfArchiveCatalog.CLEAN_DIRECT_TABLES.size());
        assertEquals(25, PerfArchiveCatalog.GLOBAL_UNTOUCHED_TABLES.size());
        Set<String> disjoint = new HashSet<>(PerfArchiveCatalog.DIRECT_TABLES);
        disjoint.retainAll(PerfArchiveCatalog.GLOBAL_UNTOUCHED_TABLES);
        assertTrue(disjoint.isEmpty());
    }

    @Test
    void queries_share21ShapesAndEveryPlaceholderHasParameter() {
        List<ArchiveQuery> queries = PerfArchiveCatalog.queries("CYCLE1");
        assertEquals(21, queries.size());
        for (ArchiveQuery query : queries) {
            long placeholders = query.selectSql().chars().filter(c -> c == '?').count();
            assertEquals(query.parameters().size(), placeholders, query.tableName());
            assertEquals(query.parameters().size(),
                    query.countSql().chars().filter(c -> c == '?').count(), query.tableName());
        }
        ArchiveQuery audit = queries.get(queries.size() - 1);
        for (String table : PerfArchiveCatalog.DIRECT_TABLES) {
            assertTrue(audit.selectSql().contains("FROM " + table + " WHERE CYCLEID=?"), table);
        }
        assertTrue(audit.selectSql().contains("PERF_APPEAL_LOG"));
    }

    @Test
    void directRejectsUnknownTableAndKeepsCleanupMatrix() {
        assertThrowsUnknown("PERF_PROJECT");
        assertTrue(PerfArchiveCatalog.direct("PERF_SCORE", "C1").cleanOnline());
        assertTrue(!PerfArchiveCatalog.direct("PERF_SHEET", "C1").cleanOnline());
    }

    private void assertThrowsUnknown(String table) {
        try {
            PerfArchiveCatalog.direct(table, "C1");
        } catch (IllegalArgumentException e) {
            return;
        }
        throw new AssertionError("应拒绝非目录表：" + table);
    }
}
