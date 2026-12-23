package org.farm2.perf.archive;

import org.farm2.perf.archive.model.ArchiveEntry;
import org.farm2.perf.archive.model.ArchiveManifest;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 归档专用 JDBC 流式读写；连接通过 Spring 事务管理，导出与清库不使用额外独立连接。 */
@Component
public class PerfArchiveJdbcStore {
    private final DataSource dataSource;

    public PerfArchiveJdbcStore(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** 同一查询同时服务预览计数和正式导出；MySQL 流式结果集关闭后才执行下一条。 */
    public ArchiveEntry export(ArchiveQuery query, ArchivePackageWriter writer) throws SQLException, java.io.IOException {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try (PreparedStatement statement = connection.prepareStatement(query.streamingSql(),
                        ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            statement.setFetchSize(Integer.MIN_VALUE);
            bind(statement, query.parameters());
            try (ResultSet resultSet = statement.executeQuery()) {
                ResultSetMetaData meta = resultSet.getMetaData();
                List<String> columns = new ArrayList<>();
                Map<String, String> databaseTypes = new LinkedHashMap<>();
                Map<String, Integer> jdbcTypes = new LinkedHashMap<>();
                Map<String, String> encodings = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    String column = meta.getColumnLabel(i);
                    columns.add(column);
                    databaseTypes.put(column, meta.getColumnTypeName(i));
                    jdbcTypes.put(column, meta.getColumnType(i));
                }
                try (ArchivePackageWriter.EntryWriter entry = writer.openJsonLines(query.entryName())) {
                    entry.columns(columns).columnTypes(databaseTypes, jdbcTypes);
                    while (resultSet.next()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        for (int i = 1; i <= columns.size(); i++) {
                            String column = columns.get(i - 1);
                            Object value = resultSet.getObject(i);
                            if (value instanceof byte[] bytes) {
                                value = Base64.getEncoder().encodeToString(bytes);
                                encodings.put(column, "BASE64");
                                entry.columnEncoding(column, "BASE64");
                            }
                            row.put(column, value);
                        }
                        entry.writeRow(row);
                    }
                    entry.close();
                    return entry.entry();
                }
            }
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }

    public long count(ArchiveQuery query) {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try (PreparedStatement statement = connection.prepareStatement(query.countSql())) {
            bind(statement, query.parameters());
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getLong(1);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("读取归档数量失败：" + query.tableName(), e);
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }

    /** 附件/摘要使用的主键集合；只允许直接周期目录表，按 ID 固定序。 */
    public List<String> listDirectIds(String table, String cycleId) {
        PerfArchiveCatalog.direct(table, cycleId); //固定表白名单校验
        List<Map<String, Object>> rows = queryMaps("SELECT ID FROM " + table + " WHERE CYCLEID=? ORDER BY ID",
                List.of(cycleId));
        return rows.stream().map(row -> String.valueOf(row.get("ID"))).toList();
    }

    /** 小型聚合查询专用；禁止用于整表导出，整表走 export 流式通道。 */
    public List<Map<String, Object>> queryMaps(String sql, List<Object> parameters) {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet resultSet = statement.executeQuery()) {
                ResultSetMetaData meta = resultSet.getMetaData();
                List<Map<String, Object>> rows = new ArrayList<>();
                while (resultSet.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= meta.getColumnCount(); i++) {
                        row.put(meta.getColumnLabel(i), resultSet.getObject(i));
                    }
                    rows.add(row);
                }
                return rows;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("读取归档统计数据失败", e);
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }

    /** 导出后清库：实际删除数必须与归档包逐表行数完全一致，否则抛错回滚。 */
    public void deleteArchivedRows(String cycleId, ArchiveManifest manifest) {
        Map<String, Long> expected = new LinkedHashMap<>();
        for (ArchiveEntry entry : manifest.getEntries()) {
            if (entry.getRowCount() != null) {
                expected.put(entry.getName(), entry.getRowCount());
            }
        }
        deleteAndCheck("DELETE A FROM PERF_AUDIT A WHERE " + PerfArchiveCatalog.auditPredicateWithLogs(),
                PerfArchiveCatalog.auditParametersWithLogs(cycleId),
                expected.get("audit/PERF_AUDIT.jsonl"), "PERF_AUDIT");
        assertZero("SELECT A.ID FROM PERF_AUDIT A WHERE " + PerfArchiveCatalog.auditPredicateWithLogs(),
                PerfArchiveCatalog.auditParametersWithLogs(cycleId), "PERF_AUDIT");
        deleteAndCheck("DELETE C FROM PERF_RSNAPSHOT_CHUNK C WHERE " + PerfArchiveCatalog.chunkPredicate(),
                PerfArchiveCatalog.chunkParameters(cycleId),
                expected.get(PerfArchiveCatalog.entry("PERF_RSNAPSHOT_CHUNK")), "PERF_RSNAPSHOT_CHUNK");
        assertZero("SELECT C.ID FROM PERF_RSNAPSHOT_CHUNK C WHERE " + PerfArchiveCatalog.chunkPredicate(),
                PerfArchiveCatalog.chunkParameters(cycleId), "PERF_RSNAPSHOT_CHUNK");
        deleteAndCheck("DELETE L FROM PERF_APPEAL_LOG L JOIN PERF_APPEAL A ON A.ID=L.APPEALID "
                        + "WHERE A.CYCLEID=?", List.of(cycleId),
                expected.get(PerfArchiveCatalog.entry("PERF_APPEAL_LOG")), "PERF_APPEAL_LOG");
        assertZero("SELECT L.ID FROM PERF_APPEAL_LOG L JOIN PERF_APPEAL A ON A.ID=L.APPEALID "
                + "WHERE A.CYCLEID=?", List.of(cycleId), "PERF_APPEAL_LOG");
        for (String table : PerfArchiveCatalog.CLEAN_DIRECT_TABLES) {
            deleteAndCheck("DELETE FROM " + table + " WHERE CYCLEID=?", List.of(cycleId),
                    expected.get(PerfArchiveCatalog.entry(table)), table);
            if (countResidue(table, cycleId) != 0) {
                throw new IllegalStateException("归档后在线数据仍有残留：" + table);
            }
        }
        assertRetainedPrimaryKeyHashes(manifest, cycleId);
    }

    /** 四张在线保留表与包内同表主键摘要逐表核对，防止同数量异主键。 */
    private void assertRetainedPrimaryKeyHashes(ArchiveManifest manifest, String cycleId) {
        for (ArchiveEntry entry : manifest.getEntries()) {
            if (entry.getPrimaryKeyHash() == null || !entry.getName().startsWith("tables/")) {
                continue;
            }
            String table = entry.getName().replace("tables/", "").replace(".jsonl", "");
            if (!PerfArchiveCatalog.ONLINE_KEEP_DIRECT.contains(table)) {
                continue;
            }
            String actualHash = orderedIdHash("SELECT ID FROM " + table + " WHERE CYCLEID=? ORDER BY ID",
                    List.of(cycleId));
            if (!entry.getPrimaryKeyHash().equals(actualHash)) {
                throw new IllegalStateException("在线保留表主键与归档包不一致：" + table);
            }
        }
    }

    private String orderedIdHash(String sql, List<Object> parameters) {
        try (java.sql.Connection connection = dataSource.getConnection();
             java.sql.PreparedStatement statement = connection.prepareStatement(sql,
                     java.sql.ResultSet.TYPE_FORWARD_ONLY, java.sql.ResultSet.CONCUR_READ_ONLY)) {
            statement.setFetchSize(Integer.MIN_VALUE);
            bind(statement, parameters);
            java.security.MessageDigest digest = ArchiveDigestUtils.newDigest();
            try (java.sql.ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    digest.update(resultSet.getString(1).getBytes(StandardCharsets.UTF_8));
                    digest.update((byte) '\n');
                }
            }
            return ArchiveDigestUtils.hex(digest.digest());
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("读取主键摘要失败", e);
        }
    }

    /** 在线保留版本，但删除已经离盘的快照定位，避免留下指向空块的假地址。 */
    public void clearVersionSnapshotReferences(String cycleId) {
        execute("UPDATE PERF_RVERSION SET SNAPJSON=NULL WHERE CYCLEID=?", List.of(cycleId));
        long remaining = count(new ArchiveQuery("PERF_RVERSION", "unused",
                "SELECT ID FROM PERF_RVERSION WHERE CYCLEID=? AND SNAPJSON IS NOT NULL", null,
                List.of(cycleId), false));
        if (remaining != 0) {
            throw new IllegalStateException("结果版本在线快照定位未清净");
        }
    }

    public void updateSheetArchiveStat(String cycleId, String sheetId, String summaryJson) {
        int updated = execute("UPDATE PERF_SHEET SET ARCHSTATJSON=? WHERE ID=? AND CYCLEID=?",
                List.of(summaryJson, sheetId, cycleId));
        if (updated != 1) {
            throw new IllegalStateException("人员归档摘要写入失败：" + sheetId);
        }
    }

    /** 归档完成窄更新：CSTATE 保持 7，仅允许已发布非归档行。 */
    public void markArchived(String cycleId, String now, String operator, int archiveRev,
                             String packId, String packPath, String packageHash, String cycleSummaryJson) {
        int updated = execute("UPDATE PERF_CYCLE SET ARCHSTATE='1',ARCHTIME=?,ARCHUSERKEY=?,ARCHREV=?,"
                        + "ARCHPACKID=?,ARCHPACKPATH=?,ARCHHASH=?,ARCHSUMMARYJSON=?,ETIME=?,EUSERKEY=? "
                        + "WHERE ID=? AND STATE='1' AND CSTATE='7' AND ARCHSTATE='0'",
                List.of(now, operator, archiveRev, packId, packPath, packageHash, cycleSummaryJson,
                        now, operator, cycleId));
        if (updated != 1) {
            throw new IllegalStateException("周期状态已变化，归档已回滚");
        }
    }

    public long countResidue(String table, String cycleId) {
        if (!PerfArchiveCatalog.CLEAN_DIRECT_TABLES.contains(table)) {
            throw new IllegalArgumentException("非在线清理表：" + table);
        }
        return count(new ArchiveQuery(table, "unused", "SELECT ID FROM " + table + " WHERE CYCLEID=?",
                null, List.of(cycleId), true));
    }

    private void assertZero(String sql, List<Object> parameters, String table) {
        long remaining = count(new ArchiveQuery(table, "unused", sql, null, parameters, true));
        if (remaining != 0) {
            throw new IllegalStateException("归档后间接关联数据仍有残留：" + table);
        }
    }

    private void deleteAndCheck(String sql, List<Object> parameters, Long expected, String table) {
        if (expected == null) {
            throw new IllegalStateException("归档清单缺少待清理表：" + table);
        }
        int actual = execute(sql, parameters);
        if (actual != expected) {
            throw new IllegalStateException("归档清理行数与包内不一致：" + table
                    + "，包内=" + expected + "，实际=" + actual);
        }
    }

    private int execute(String sql, List<Object> parameters) {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("归档数据库写入失败", e);
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }

    private void bind(PreparedStatement statement, List<Object> parameters) throws SQLException {
        for (int i = 0; i < parameters.size(); i++) {
            statement.setObject(i + 1, parameters.get(i));
        }
    }
}
