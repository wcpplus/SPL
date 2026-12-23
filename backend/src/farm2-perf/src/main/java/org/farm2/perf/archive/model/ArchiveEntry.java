package org.farm2.perf.archive.model;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 离线归档包中的一个文件条目；rowCount 仅表/上下文 JSONL 条目有值。 */
@Data
public class ArchiveEntry {
    private String name;
    private Long rowCount;
    private long byteSize;
    private String sha256;
    private List<String> columns = new ArrayList<>();
    /** 有序主键 SHA-256；表/审计条目必填，防止同数量异主键被误判为一致 */
    private String primaryKeyHash;
    /** 数据库列类型名，如 VARCHAR/DECIMAL/MEDIUMTEXT */
    private Map<String, String> columnTypes = new LinkedHashMap<>();
    /** JDBC 类型码，与 java.sql.Types 对齐 */
    private Map<String, Integer> columnJdbcTypes = new LinkedHashMap<>();
    /** 特殊编码；二进制列写 BASE64 */
    private Map<String, String> columnEncodings = new LinkedHashMap<>();

    public ArchiveEntry() {
    }

    public ArchiveEntry(String name, Long rowCount, long byteSize, String sha256, List<String> columns) {
        this.name = name;
        this.rowCount = rowCount;
        this.byteSize = byteSize;
        this.sha256 = sha256;
        this.columns = columns == null ? new ArrayList<>() : new ArrayList<>(columns);
    }
}
