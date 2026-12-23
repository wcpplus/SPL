package org.farm2.perf.archive;

import com.alibaba.fastjson2.JSON;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.perf.archive.dto.ArchivePreview;
import org.farm2.perf.archive.dto.ArchiveResult;
import org.farm2.perf.archive.model.ArchiveManifest;
import org.farm2.perf.archive.service.impl.PerfCycleArchiveServiceImpl;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PerfCycleArchiveServiceImplTest {
    @TempDir
    Path tempDir;

    private final PerfCycleDao cycleDao = mock(PerfCycleDao.class);
    private final PerfProjectDao projectDao = mock(PerfProjectDao.class);
    private final PerfArchiveJdbcStore store = mock(PerfArchiveJdbcStore.class);
    private final PerfArchiveAttachmentService attachments = mock(PerfArchiveAttachmentService.class);
    private final PerfAuditServiceInter audit = mock(PerfAuditServiceInter.class);
    private final FarmParameterInter parameters = mock(FarmParameterInter.class);
    private final PerfArchiveDirectoryResolver directory = new PerfArchiveDirectoryResolver(parameters);

    @Test
    void preview_returnsCountsAndBlockersWithoutServerPath() {
        when(cycleDao.findById("C1")).thenReturn(cycle("C1"));
        PerfProject project = new PerfProject();
        project.setName("年度考核");
        when(projectDao.findById("P1")).thenReturn(project);
        when(parameters.getStringParameter(anyString())).thenReturn(tempDir.toString());
        when(store.count(any())).thenReturn(2L);
        when(attachments.load("C1")).thenReturn(emptyAttachments());
        PerfArchiveStatsService stats = new PerfArchiveStatsService(store);
        PerfCycleArchiveServiceImpl service = service(stats, new ArchivePackageVerifier());

        ArchivePreview preview = service.preview("C1");
        assertEquals("年度考核", preview.getProjectName());
        assertEquals(42, preview.getTotalExportRows());
        assertEquals(34, preview.getTotalCleanRows());
        assertEquals(2, preview.getBlockers().size());
        assertFalse(preview.isCanArchive());
        assertFalse(JSON.toJSONString(preview).contains(tempDir.toString()));
    }

    @Test
    void archive_exportsVerifiesThenCancelsCleansAndMarks() throws Exception {
        when(cycleDao.lockById("C1")).thenReturn(cycle("C1"));
        when(parameters.getStringParameter(anyString())).thenReturn(tempDir.toString());
        when(store.count(any())).thenReturn(0L);
        when(store.listDirectIds("PERF_SHEET", "C1")).thenReturn(List.of());
        when(attachments.load("C1")).thenReturn(emptyAttachments());
        when(store.export(any(), any())).thenAnswer(call -> {
            ArchiveQuery query = call.getArgument(0);
            ArchivePackageWriter writer = call.getArgument(1);
            ArchivePackageWriter.EntryWriter entry = writer.openJsonLines(query.entryName());
            entry.columns(List.of("ID"))
                    .columnTypes(Map.of("ID", "VARCHAR"), Map.of("ID", java.sql.Types.VARCHAR));
            entry.close();
            return entry.entry();
        });
        PerfArchiveStatsService stats = new PerfArchiveStatsService(store);
        PerfCycleArchiveServiceImpl service = service(stats, new ArchivePackageVerifier());

        ArchiveResult result = service.archive("C1");
        assertEquals("C1", result.getCycleId());
        assertEquals(64, result.getPackageHash().length());
        assertTrue(Files.isRegularFile(tempDir.resolve("perf-cycle-C1.zip")));
        assertFalse(JSON.toJSONString(result).contains(tempDir.toString()));

        var order = inOrder(store, attachments, audit);
        order.verify(store).clearVersionSnapshotReferences("C1");
        order.verify(attachments).cancelRegistrations(any());
        order.verify(store).deleteArchivedRows(eq("C1"), any(ArchiveManifest.class));
        order.verify(store).markArchived(eq("C1"), anyString(), eq("SYSTEM"), eq(1),
                anyString(), anyString(), eq(result.getPackageHash()), anyString());
        order.verify(audit).append(eq("CYCLE"), eq("C1"), eq("ARCHIVE"), anyMap(), anyMap(), anyString());
    }

    @Test
    void archive_verificationFailureNeverCleansDatabase() throws Exception {
        when(cycleDao.lockById("C1")).thenReturn(cycle("C1"));
        when(parameters.getStringParameter(anyString())).thenReturn(tempDir.toString());
        when(store.count(any())).thenReturn(0L);
        when(store.listDirectIds("PERF_SHEET", "C1")).thenReturn(List.of());
        when(attachments.load("C1")).thenReturn(emptyAttachments());
        when(store.export(any(), any())).thenAnswer(call -> {
            ArchiveQuery query = call.getArgument(0);
            ArchivePackageWriter writer = call.getArgument(1);
            ArchivePackageWriter.EntryWriter entry = writer.openJsonLines(query.entryName());
            entry.columns(List.of("ID"))
                    .columnTypes(Map.of("ID", "VARCHAR"), Map.of("ID", java.sql.Types.VARCHAR));
            entry.close();
            return entry.entry();
        });
        ArchivePackageVerifier verifier = mock(ArchivePackageVerifier.class);
        when(verifier.verify(any())).thenThrow(new IllegalStateException("归档包不存在：" + tempDir));
        PerfCycleArchiveServiceImpl service = service(new PerfArchiveStatsService(store), verifier);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.archive("C1"));
        assertFalse(error.getMessage().contains(tempDir.toString()), "异常响应不得泄露服务器路径");
        verify(store, never()).deleteArchivedRows(anyString(), any());
        verify(store, never()).markArchived(anyString(), anyString(), anyString(),
                eq(1), anyString(), anyString(), anyString(), anyString());
        verify(attachments, never()).cancelRegistrations(any());
        try (var files = Files.list(tempDir)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void archive_inFlightDispatchBlocksBeforeFileWork() {
        when(cycleDao.lockById("C1")).thenReturn(cycle("C1"));
        when(store.count(any())).thenAnswer(call -> {
            ArchiveQuery query = call.getArgument(0);
            return query.selectSql().contains("RSTATE IN") ? 1L : 0L;
        });
        PerfCycleArchiveServiceImpl service = service(mock(PerfArchiveStatsService.class),
                new ArchivePackageVerifier());
        assertThrows(IllegalStateException.class, () -> service.archive("C1"));
        verifyNoInteractions(attachments);
        verify(parameters, never()).getStringParameter(anyString());
    }

    private PerfCycleArchiveServiceImpl service(PerfArchiveStatsService stats,
                                                 ArchivePackageVerifier verifier) {
        return new PerfCycleArchiveServiceImpl(cycleDao, projectDao, directory, store, attachments,
                stats, verifier, audit);
    }

    private PerfCycle cycle(String id) {
        PerfCycle cycle = new PerfCycle();
        cycle.setId(id);
        cycle.setName("2026年度考核");
        cycle.setProjectid("P1");
        cycle.setState("1");
        cycle.setCstate("7");
        cycle.setArchstate("0");
        return cycle;
    }

    private ArchiveAttachmentBundle emptyAttachments() {
        return new ArchiveAttachmentBundle(List.of(), List.of(), Map.of(), 0);
    }
}
