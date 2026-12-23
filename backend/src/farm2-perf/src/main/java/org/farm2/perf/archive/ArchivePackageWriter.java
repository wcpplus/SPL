package org.farm2.perf.archive;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONWriter;
import org.farm2.perf.archive.model.ArchiveEntry;
import org.farm2.perf.archive.model.ArchiveManifest;
import org.farm2.perf.archive.model.ArchiveWriteResult;
import org.farm2.perf.utils.PerfSha256Utils;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 单周期 ZIP 流式写入器。业务表逐行写 JSONL，附件直接写字节流；
 * manifest.json 最后写入，包含所有其他条目的行数、字节数和 SHA-256。
 */
public final class ArchivePackageWriter implements AutoCloseable {
    private final Path path;
    private final ArchiveManifest manifest;
    private final ZipOutputStream zip;
    private final Set<String> entryNames = new HashSet<>();
    private EntryWriter activeEntry;
    private boolean closed;
    private boolean finished;

    public ArchivePackageWriter(Path path, ArchiveManifest manifest) throws IOException {
        if (path == null || manifest == null) {
            throw new IllegalArgumentException("归档文件和清单不能为空");
        }
        if (manifest.getCycleId() == null || manifest.getCycleId().isBlank()
                || manifest.getArchivePackId() == null || manifest.getArchivePackId().isBlank()) {
            throw new IllegalArgumentException("归档清单缺少周期或包标识");
        }
        this.path = path;
        this.manifest = manifest;
        this.manifest.setEntries(new ArrayList<>());
        Path parent = path.toAbsolutePath().normalize().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        this.zip = new ZipOutputStream(Files.newOutputStream(path));
    }

    /** 打开一个逐行 JSON 条目；同一时刻只能有一个活动条目。 */
    public EntryWriter openJsonLines(String name) throws IOException {
        ensureWritable();
        if (activeEntry != null) {
            throw new IllegalStateException("存在尚未完成的归档条目：" + activeEntry.name);
        }
        String safeName = registerEntry(name);
        zip.putNextEntry(new ZipEntry(safeName));
        activeEntry = new EntryWriter(safeName);
        return activeEntry;
    }

    /** 写入附件等二进制条目；rowCount 为 null，不参与 JSONL 行数校验。 */
    public ArchiveEntry writeBytes(String name, InputStream input) throws IOException {
        ensureWritable();
        if (activeEntry != null) {
            throw new IllegalStateException("存在尚未完成的归档条目：" + activeEntry.name);
        }
        if (input == null) {
            throw new IllegalArgumentException("归档附件输入流不能为空");
        }
        String safeName = registerEntry(name);
        zip.putNextEntry(new ZipEntry(safeName));
        CountingDigestOutputStream out = new CountingDigestOutputStream(zip);
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) >= 0) {
            if (read > 0) {
                out.write(buffer, 0, read);
            }
        }
        zip.closeEntry();
        ArchiveEntry entry = out.toEntry(safeName, null, List.of());
        manifest.getEntries().add(entry);
        return entry;
    }

    /** 写完清单并关闭压缩包；返回结果仍需经 ArchivePackageVerifier 独立复读。 */
    public ArchiveWriteResult finish() throws IOException {
        ensureWritable();
        if (activeEntry != null) {
            throw new IllegalStateException("存在尚未完成的归档条目：" + activeEntry.name);
        }
        byte[] raw = PerfSha256Utils.canonicalJson(manifest).getBytes(StandardCharsets.UTF_8);
        zip.putNextEntry(new ZipEntry("manifest.json"));
        zip.write(raw);
        zip.closeEntry();
        finished = true;
        close();
        return new ArchiveWriteResult(path, manifest);
    }

    private String registerEntry(String name) {
        String safeName = ArchiveDigestUtils.safeEntryName(name);
        if (!entryNames.add(safeName)) {
            throw new IllegalArgumentException("归档条目重复：" + safeName);
        }
        return safeName;
    }

    private void ensureWritable() {
        if (closed || finished) {
            throw new IllegalStateException("归档包已经关闭");
        }
    }

    @Override
    public void close() throws IOException {
        if (!closed) {
            closed = true;
            zip.close();
        }
    }

    /** 单个 JSONL 条目；关闭条目不会关闭整个 ZIP。 */
    public final class EntryWriter implements AutoCloseable {
        private final String name;
        private final CountingDigestOutputStream output;
        private final OutputStreamWriter writer;
        private final Set<String> columnSet = new LinkedHashSet<>();
        private long rowCount;
        private boolean entryClosed;
        private ArchiveEntry entry;
        private final boolean trackPrimaryKeys;
        private final MessageDigest primaryKeyDigest = ArchiveDigestUtils.newDigest();
        private final Map<String, String> columnTypes = new java.util.LinkedHashMap<>();
        private final Map<String, Integer> columnJdbcTypes = new java.util.LinkedHashMap<>();
        private final Map<String, String> columnEncodings = new java.util.LinkedHashMap<>();

        private EntryWriter(String name) {
            this.name = name;
            this.entry = new ArchiveEntry();
            this.entry.setName(name);
            this.entry.setColumnEncodings(columnEncodings);
            this.trackPrimaryKeys = PerfArchiveCatalog.hasIdPrimaryKey(tableName(name));
            this.output = new CountingDigestOutputStream(zip);
            this.writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
        }

        private String tableName(String entryName) {
            String file = entryName.substring(entryName.lastIndexOf('/') + 1);
            return file.replace(".jsonl", "");
        }

        /** 即使零行也写入完整列定义，保证离线数据可解释。 */
        public EntryWriter columns(Collection<String> columns) {
            if (rowCount > 0) {
                throw new IllegalStateException("已有数据行后不能修改列定义");
            }
            columnSet.clear();
            if (columns != null) {
                columnSet.addAll(columns);
            }
            return this;
        }

        public EntryWriter columnTypes(Map<String, String> databaseTypes, Map<String, Integer> jdbcTypes) {
            columnTypes.putAll(databaseTypes);
            columnJdbcTypes.putAll(jdbcTypes);
            return this;
        }

        public EntryWriter columnEncoding(String column, String encoding) {
            columnEncodings.put(column, encoding);
            return this;
        }

        public void writeRow(Map<String, Object> row) throws IOException {
            if (entryClosed || row == null) {
                throw new IllegalStateException("归档条目已关闭或数据行为空");
            }
            if (columnSet.isEmpty()) {
                columns(row.keySet());
            }
            if (!row.keySet().equals(columnSet)) {
                throw new IllegalArgumentException("归档条目列集合发生变化：" + name);
            }
            writer.write(JSON.toJSONString(row, JSONWriter.Feature.SortMapEntriesByKeys,
                    JSONWriter.Feature.WriteMapNullValue));
            writer.write('\n');
            rowCount++;
            if (trackPrimaryKeys) {
                Object id = row.entrySet().stream().filter(e -> "ID".equalsIgnoreCase(e.getKey()))
                        .map(Map.Entry::getValue).findFirst().orElse(null);
                if (id == null) {
                    throw new IllegalArgumentException("归档表数据缺少主键 ID：" + name);
                }
                primaryKeyDigest.update(id.toString().getBytes(StandardCharsets.UTF_8));
                primaryKeyDigest.update((byte) '\n');
            }
        }

        /** 关闭后返回写入清单的条目，供数据库导出处核对行数。 */
        public ArchiveEntry entry() {
            if (!entryClosed) {
                throw new IllegalStateException("归档条目尚未关闭");
            }
            return entry;
        }

        @Override
        public void close() throws IOException {
            if (entryClosed) {
                return;
            }
            writer.flush();
            zip.closeEntry();
            entry = output.toEntry(name, rowCount, List.copyOf(columnSet));
            entry.setColumnTypes(columnTypes);
            entry.setColumnJdbcTypes(columnJdbcTypes);
            entry.setColumnEncodings(columnEncodings);
            if (trackPrimaryKeys) {
                entry.setPrimaryKeyHash(ArchiveDigestUtils.hex(primaryKeyDigest.digest()));
            }
            manifest.getEntries().add(entry);
            entryClosed = true;
            activeEntry = null;
        }
    }

    private static final class CountingDigestOutputStream extends OutputStream {
        private final OutputStream delegate;
        private final MessageDigest digest = ArchiveDigestUtils.newDigest();
        private long byteSize;

        private CountingDigestOutputStream(OutputStream delegate) {
            this.delegate = delegate;
        }

        @Override
        public void write(int b) throws IOException {
            delegate.write(b);
            digest.update((byte) b);
            byteSize++;
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            delegate.write(bytes, offset, length);
            digest.update(bytes, offset, length);
            byteSize += length;
        }

        private ArchiveEntry toEntry(String name, Long rowCount, List<String> columns) {
            return new ArchiveEntry(name, rowCount, byteSize,
                    ArchiveDigestUtils.hex(digest.digest()), columns);
        }
    }
}
