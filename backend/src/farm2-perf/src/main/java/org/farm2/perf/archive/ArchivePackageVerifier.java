package org.farm2.perf.archive;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.archive.model.ArchiveEntry;
import org.farm2.perf.archive.model.ArchiveManifest;
import org.farm2.perf.archive.model.ArchiveVerificationResult;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 独立复读归档包：校验清单、条目哈希、JSONL 可解析性、列集合和行数。 */
@Component
public class ArchivePackageVerifier {
    private static final int MAX_MANIFEST_BYTES = 16 * 1024 * 1024;

    public ArchiveVerificationResult verify(Path path) throws IOException {
        if (path == null || !Files.isRegularFile(path)) {
            throw new IllegalStateException("归档包不存在，请检查归档目录和文件状态");
        }
        try (ZipFile zip = new ZipFile(path.toFile())) {
            ArchiveManifest manifest = readManifest(zip);
            Set<String> expectedEntries = new HashSet<>();
            for (ArchiveEntry entry : manifest.getEntries()) {
                String name = ArchiveDigestUtils.safeEntryName(entry.getName());
                if (!expectedEntries.add(name)) {
                    throw new IllegalStateException("归档清单存在重复条目：" + name);
                }
                verifyEntry(zip, entry);
                if (entry.getRowCount() != null) {
                    verifyJsonLines(zip, entry);
                }
            }
            Set<String> actualEntries = new HashSet<>();
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (!"manifest.json".equals(name) && !actualEntries.add(name)) {
                    throw new IllegalStateException("归档包存在重复条目：" + name);
                }
            }
            if (!actualEntries.equals(expectedEntries)) {
                throw new IllegalStateException("归档包文件集合与清单不一致");
            }
            return new ArchiveVerificationResult(path, manifest, ArchiveDigestUtils.hash(path));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("归档包校验失败：" + e.getMessage(), e);
        }
    }

    private ArchiveManifest readManifest(ZipFile zip) throws IOException {
        ZipEntry entry = zip.getEntry("manifest.json");
        if (entry == null) {
            throw new IllegalStateException("归档包缺少 manifest.json");
        }
        byte[] raw;
        try (InputStream in = zip.getInputStream(entry)) {
            raw = in.readNBytes(MAX_MANIFEST_BYTES + 1);
        }
        ArchiveManifest manifest = JSON.parseObject(raw, ArchiveManifest.class);
        if (manifest == null || manifest.getFormatVersion() <= 0
                || manifest.getCycleId() == null || manifest.getCycleId().isBlank()
                || manifest.getArchivePackId() == null || manifest.getArchivePackId().isBlank()
                || manifest.getEntries() == null) {
            throw new IllegalStateException("归档清单结构不完整");
        }
        return manifest;
    }

    private void verifyEntry(ZipFile zip, ArchiveEntry expected) throws IOException {
        ZipEntry entry = zip.getEntry(expected.getName());
        if (entry == null || entry.isDirectory()) {
            throw new IllegalStateException("归档包缺少条目：" + expected.getName());
        }
        MessageDigest digest = ArchiveDigestUtils.newDigest();
        long bytes = 0;
        long rows = 0;
        try (InputStream in = zip.getInputStream(entry)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                digest.update(buffer, 0, read);
                bytes += read;
                if (expected.getRowCount() != null) {
                    for (int i = 0; i < read; i++) {
                        if (buffer[i] == (byte) '\n') {
                            rows++;
                        }
                    }
                }
            }
        }
        if (bytes != expected.getByteSize()
                || !ArchiveDigestUtils.hex(digest.digest()).equals(expected.getSha256())) {
            throw new IllegalStateException("归档条目大小或摘要不一致：" + expected.getName());
        }
        if (expected.getRowCount() != null && rows != expected.getRowCount()) {
            throw new IllegalStateException("归档条目行数不一致：" + expected.getName());
        }
    }

    private void verifyJsonLines(ZipFile zip, ArchiveEntry expected) throws IOException {
        Set<String> columns = new HashSet<>(expected.getColumns());
        MessageDigest idDigest = ArchiveDigestUtils.newDigest();
        long rows = 0;
        ZipEntry entry = zip.getEntry(expected.getName());
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                zip.getInputStream(entry), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    throw new IllegalStateException("归档条目存在空行：" + expected.getName());
                }
                LinkedHashMap<String, Object> row = JSON.parseObject(line, LinkedHashMap.class);
                if (row == null || !row.keySet().equals(columns)) {
                    throw new IllegalStateException("归档条目列集合不一致：" + expected.getName());
                }
                rows++;
                if (expected.getPrimaryKeyHash() != null) {
                    Object id = row.get("ID");
                    if (id == null) {
                        throw new IllegalStateException("归档条目缺少主键：" + expected.getName());
                    }
                    idDigest.update(id.toString().getBytes(StandardCharsets.UTF_8));
                    idDigest.update((byte) '\n');
                }
            }
        }
        if (rows != expected.getRowCount()) {
            throw new IllegalStateException("归档条目复读行数不一致：" + expected.getName());
        }
        if (expected.getColumnTypes() == null || !expected.getColumnTypes().keySet().equals(columns)
                || expected.getColumnJdbcTypes() == null
                || !expected.getColumnJdbcTypes().keySet().equals(columns)) {
            throw new IllegalStateException("归档条目列类型不完整：" + expected.getName());
        }
        if (expected.getColumnEncodings() == null) {
            throw new IllegalStateException("归档条目编码清单缺失：" + expected.getName());
        }
        if (expected.getPrimaryKeyHash() != null
                && !expected.getPrimaryKeyHash().equals(ArchiveDigestUtils.hex(idDigest.digest()))) {
            throw new IllegalStateException("归档条目主键摘要不一致：" + expected.getName());
        }
    }
}
