package org.farm2.perf.archive;

import org.farm2.files.dao.ResourceFileRegisteDao;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ResourceFileRegiste;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.perf.archive.model.ArchiveManifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PerfArchiveAttachmentServiceTest {
    @TempDir
    Path tempDir;
    private final PerfArchiveJdbcStore store = mock(PerfArchiveJdbcStore.class);
    private final ResourceFileRegisteDao registeDao = mock(ResourceFileRegisteDao.class);
    private final ResourceFileServiceInter files = mock(ResourceFileServiceInter.class);
    private final PerfArchiveAttachmentService service = new PerfArchiveAttachmentService(store, registeDao, files);

    @Test
    void loadExportAndCancel_preservesMetadataAndBinary() throws Exception {
        Path binary = tempDir.resolve("evidence.txt");
        Files.writeString(binary, "附件原文");
        ResourceFileRegiste registration = new ResourceFileRegiste();
        registration.setId("R1"); registration.setType("PERF_SCORE"); registration.setAppid("S1");
        registration.setFileid("F1"); registration.setCtime("20261130120000");
        ResourceFile resource = new ResourceFile();
        resource.setId("F1"); resource.setState("1"); resource.setTitle("证据");
        resource.setFilesize(Files.size(binary));
        when(store.listDirectIds(anyString(), eq("C1"))).thenAnswer(call ->
                "PERF_SCORE".equals(call.getArgument(0)) ? List.of("S1") : List.of());
        when(registeDao.find(anyList())).thenReturn(List.of(registration));
        when(files.getResourceFileById("F1", false)).thenReturn(resource);
        when(files.getFile(resource)).thenReturn(binary.toFile());

        ArchiveAttachmentBundle bundle = service.load("C1");
        assertEquals(1, bundle.fileCount());
        assertEquals(Files.size(binary), bundle.totalBytes());

        Path archive = tempDir.resolve("archive.zip");
        try (ArchivePackageWriter writer = new ArchivePackageWriter(archive, manifest())) {
            service.export(bundle, writer);
            writer.finish();
        }
        assertEquals(3, new ArchivePackageVerifier().verify(archive).manifest().getEntries().size());
        service.cancelRegistrations(bundle);
        verify(files).cancel("F1", Farm2RegisteTypeEnum.PERF_SCORE, "S1");
    }

    @Test
    void load_missingBinaryFailsBeforeCleanup() {
        ResourceFileRegiste registration = new ResourceFileRegiste();
        registration.setType("PERF_SCORE"); registration.setAppid("S1"); registration.setFileid("F1");
        ResourceFile resource = new ResourceFile(); resource.setId("F1"); resource.setState("1");
        when(store.listDirectIds(anyString(), eq("C1"))).thenAnswer(call ->
                "PERF_SCORE".equals(call.getArgument(0)) ? List.of("S1") : List.of());
        when(registeDao.find(anyList())).thenReturn(List.of(registration));
        when(files.getResourceFileById("F1", false)).thenReturn(resource);
        when(files.getFile(resource)).thenReturn(tempDir.resolve("missing").toFile());
        assertThrows(IllegalStateException.class, () -> service.load("C1"));
    }

    private ArchiveManifest manifest() {
        ArchiveManifest manifest = new ArchiveManifest();
        manifest.setFormatVersion(1); manifest.setArchivePackId("P1"); manifest.setCycleId("C1");
        return manifest;
    }
}
