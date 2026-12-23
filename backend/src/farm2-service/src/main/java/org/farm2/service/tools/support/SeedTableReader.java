package org.farm2.service.tools.support;

import org.farm2.service.tools.dao.SeedExportMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 种子导出通用读表器：跨表按 ID/等值/树结构取行（Map 行，列名为库表大写列）。
 */
@Component
public class SeedTableReader {

    private final SeedExportMapper mapper;

    public SeedTableReader(SeedExportMapper mapper) {
        this.mapper = mapper;
    }

    public Map<String, Object> byId(String table, String id) {
        return mapper.selectRowById(table, id);
    }

    /** 按 ID 逐行取（选择集都很小，避免 IN 拼参） */
    public List<Map<String, Object>> byIds(String table, Collection<String> ids) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (ids != null) {
            for (String id : ids) {
                Map<String, Object> row = byId(table, id);
                if (row != null) {
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    public List<Map<String, Object>> whereEq(String table, String column, Object value) {
        return mapper.selectRowsEq(table, column, String.valueOf(value));
    }

    public List<Map<String, Object>> all(String table) {
        return mapper.selectAll(table);
    }

    public List<Map<String, Object>> children(String table, String parentId) {
        return mapper.selectChildren(table, parentId);
    }

    /** TREECODE 前缀取子树（含自身，按 CTIME 序） */
    public List<Map<String, Object>> subtree(String table, String treecode) {
        return mapper.selectSubtree(table, treecode);
    }

    /** 沿 PARENTID 收集祖先链（含自身；根 PARENTID='NONE' 止） */
    public List<Map<String, Object>> ancestors(String table, String startId) {
        List<Map<String, Object>> chain = new ArrayList<>();
        String cursor = startId;
        int guard = 0;
        while (cursor != null && !"NONE".equals(cursor) && guard < 50) {
            Map<String, Object> row = byId(table, cursor);
            if (row == null) {
                break;
            }
            chain.add(row);
            Object parent = row.get("PARENTID");
            cursor = parent == null ? "NONE" : String.valueOf(parent);
            guard++;
        }
        return chain;
    }

    /** 表定义列序（SQL 生成按此输出，diff 稳定） */
    public List<String> columnNames(String table) {
        return mapper.columnNames(table);
    }
}
