package org.farm2.perf.archive;

import java.util.List;

/** 一条由归档目录静态构造的查询；SQL 不接受外部表名或条件文本。 */
public record ArchiveQuery(String tableName, String entryName, String selectSql, String orderBy,
                           List<Object> parameters, boolean cleanOnline) {
    public ArchiveQuery {
        parameters = List.copyOf(parameters);
    }

    public String streamingSql() {
        return selectSql + (orderBy == null || orderBy.isBlank() ? "" : " ORDER BY " + orderBy);
    }

    public String countSql() {
        return "SELECT COUNT(1) FROM (" + selectSql + ") Q";
    }
}
