package org.farm2.perf.archive;

import org.farm2.perf.archive.model.ArchiveEntry;
import org.farm2.perf.archive.model.ArchiveManifest;
import org.farm2.perf.archive.model.ArchiveVerificationResult;
import org.farm2.perf.archive.model.ArchiveWriteResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArchivePackageWriterTest {
    @TempDir
    Path tempDir;

    private final ArchivePackageVerifier verifier = new ArchivePackageVerifier();

    @Test
    void writeAndVerify_streamsUnicodeNullEmptyAndAttachment() throws IOException {
        Path file = tempDir.resolve("cycle.zip");
        ArchiveManifest manifest = manifest("C1");
        ArchiveWriteResult written;
        try (ArchivePackageWriter writer = new ArchivePackageWriter(file, manifest)) {
            try (ArchivePackageWriter.EntryWriter entry = writer.openJsonLines("tables/PERF_SHEET.jsonl")) {
                entry.columns(List.of("ID", "NAME", "NOTE")).columnTypes(
                        Map.of("ID", "VARCHAR", "NAME", "VARCHAR", "NOTE", "VARCHAR"),
                        Map.of("ID", java.sql.Types.VARCHAR, "NAME", java.sql.Types.VARCHAR,
                                "NOTE", java.sql.Types.VARCHAR));
                entry.writeRow(row("1", "令狐冲", null));
                entry.writeRow(row("2", "黄蓉😀", "校准\n保留"));
            }
            try (ArchivePackageWriter.EntryWriter ignored = writer.openJsonLines("tables/PERF_SCORE.jsonl")) {
                ignored.columns(List.of("ID", "SCORE")).columnTypes(
                        Map.of("ID", "VARCHAR", "SCORE", "DECIMAL"),
                        Map.of("ID", java.sql.Types.VARCHAR, "SCORE", java.sql.Types.DECIMAL));
            }
            writer.writeBytes("context/note.txt",
                    new ByteArrayInputStream("完整留档".getBytes(StandardCharsets.UTF_8)));
            written = writer.finish();
        }
        assertFalse(Files.exists(file.resolveSibling("manifest.json")));

        ArchiveVerificationResult verified = verifier.verify(file);
        assertEquals("C1", verified.manifest().getCycleId());
        assertEquals(64, verified.packageHash().length());
        assertEquals(3, verified.manifest().getEntries().size());
        ArchiveEntry sheets = written.manifest().getEntries().get(0);
        assertEquals(2, sheets.getRowCount());
        assertEquals(List.of("ID", "NAME", "NOTE"), sheets.getColumns());
        assertEquals(0, written.manifest().getEntries().get(1).getRowCount());
    }

    @Test
    void verify_rejectsChangedContent() throws IOException {
        Path file = tempDir.resolve("tamper.zip");
        writeSingleTablePackage(file, "C2");
        replaceEntry(file, "tables/PERF_SHEET.jsonl", "{\"ID\":\"changed\"}\n");
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> verifier.verify(file));
        assertTrue(error.getMessage().contains("摘要") || error.getMessage().contains("行数"));
    }

    @Test
    void writer_rejectsUnsafeDuplicateAndChangedColumns() throws Exception {
        Path file = tempDir.resolve("safe.zip");
        try (ArchivePackageWriter writer = new ArchivePackageWriter(file, manifest("C3"))) {
            assertThrows(IllegalArgumentException.class, () -> writer.openJsonLines("../escape.jsonl"));
            try (ArchivePackageWriter.EntryWriter entry = writer.openJsonLines("tables/A.jsonl")) {
                entry.columns(List.of("ID", "NAME")).columnTypes(
                        Map.of("ID", "VARCHAR", "NAME", "VARCHAR"),
                        Map.of("ID", java.sql.Types.VARCHAR, "NAME", java.sql.Types.VARCHAR));
                Map<String, Object> bad = new LinkedHashMap<>();
                bad.put("ID", "1");
                assertThrows(IllegalArgumentException.class, () -> entry.writeRow(bad));
            }
            writer.writeBytes("files/a.txt", new ByteArrayInputStream(new byte[]{1}));
            assertThrows(IllegalArgumentException.class, () -> writer.writeBytes("files/a.txt",
                    new ByteArrayInputStream(new byte[]{2})));
            writer.finish();
        }
    }

    @Test
    void verify_rejectsMissingManifest() throws IOException {
        Path file = tempDir.resolve("empty.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("tables/A.jsonl"));
            zip.write("{}\n".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertThrows(IllegalStateException.class, () -> verifier.verify(file));
    }

    private void writeSingleTablePackage(Path file, String cycleId) throws IOException {
        try (ArchivePackageWriter writer = new ArchivePackageWriter(file, manifest(cycleId))) {
            try (ArchivePackageWriter.EntryWriter entry = writer.openJsonLines("tables/PERF_SHEET.jsonl")) {
                entry.columns(List.of("ID")).columnTypes(
                        Map.of("ID", "VARCHAR"), Map.of("ID", java.sql.Types.VARCHAR));
                entry.writeRow(new LinkedHashMap<>(Map.of("ID", "1")));
            }
            writer.finish();
        }
    }

    private ArchiveManifest manifest(String cycleId) {
        ArchiveManifest manifest = new ArchiveManifest();
        manifest.setFormatVersion(1);
        manifest.setArchivePackId("PACK-" + cycleId);
        manifest.setCycleId(cycleId);
        manifest.setCycleName("测试周期");
        manifest.setCreatedAt("20261130120000");
        manifest.setCreatedBy("sysadmin");
        return manifest;
    }

    private Map<String, Object> row(String id, String name, Object note) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", id);
        row.put("NAME", name);
        row.put("NOTE", note);
        return row;
    }

    private void replaceEntry(Path source, String target, String replacement) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(source.toFile())) {
            Enumeration<? extends ZipEntry> all = zip.entries();
            while (all.hasMoreElements()) {
                ZipEntry entry = all.nextElement();
                entries.put(entry.getName(), zip.getInputStream(entry).readAllBytes());
            }
        }
        entries.put(target, replacement.getBytes(StandardCharsets.UTF_8));
        Path rewritten = source.resolveSibling("rewritten.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(rewritten))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        Files.move(rewritten, source, StandardCopyOption.REPLACE_EXISTING);
    }
}
