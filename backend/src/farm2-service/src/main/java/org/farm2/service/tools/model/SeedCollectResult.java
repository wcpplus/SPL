package org.farm2.service.tools.model;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 单个导出器（或级联收集）的产物：按表分组的行 + 外部引用声明 + 版本配套 + 导出器级警示。
 * 表内行按 ID 去重（LinkedHashMap 保持收集序）。
 */
@Data
public class SeedCollectResult {
    /** 表名 -> (行ID -> 行) */
    private final Map<String, LinkedHashMap<String, Map<String, Object>>> tables = new LinkedHashMap<>();
    private final List<SeedRef> refs = new ArrayList<>();
    private final List<SeedVersionPurge> purges = new ArrayList<>();
    private final List<SeedWarning> warnings = new ArrayList<>();

    public void addRow(String table, Map<String, Object> row) {
        if (row == null) {
            return;
        }
        Object id = row.get("ID");
        if (id == null) {
            return;
        }
        tables.computeIfAbsent(table, k -> new LinkedHashMap<>()).putIfAbsent(String.valueOf(id), row);
    }

    public void addRows(String table, List<Map<String, Object>> rows) {
        if (rows != null) {
            rows.forEach(row -> addRow(table, row));
        }
    }

    public void merge(SeedCollectResult other) {
        if (other == null) {
            return;
        }
        other.tables.forEach((table, rows) -> rows.values().forEach(row -> addRow(table, row)));
        refs.addAll(other.refs);
        purges.addAll(other.purges);
        warnings.addAll(other.warnings);
    }

    public int totalRows() {
        return tables.values().stream().mapToInt(Map::size).sum();
    }

    /** 指定表的行 ID 集（满足性分析用） */
    public Set<String> rowIdsOf(String table) {
        LinkedHashMap<String, Map<String, Object>> rows = tables.get(table);
        return rows == null ? Set.of() : new LinkedHashSet<>(rows.keySet());
    }
}
