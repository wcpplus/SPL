package org.farm2.service.tools.support;

import org.farm2.service.tools.model.SeedVersionPurge;

import java.util.List;
import java.util.Map;

/**
 * 种子 SQL 生成器：NOT EXISTS 守卫 INSERT（v0.4.1 先例同款，可重复执行）、
 * 版本配套置历史 UPDATE、MySQL 字面量转义。
 * 纯函数无状态，便于单测钉住格式。
 */
public final class SeedSqlWriter {

    private SeedSqlWriter() {
    }

    /**
     * 守卫插入：INSERT INTO t (cols) SELECT vals FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM t WHERE ID=?);
     * 只装缺失、不覆盖目标库既有行。
     */
    public static String guardedInsert(String table, List<String> columns, Map<String, Object> row) {
        StringBuilder sql = new StringBuilder(256);
        sql.append("INSERT INTO `").append(table).append("` (");
        appendCols(sql, columns);
        sql.append(")\nSELECT ");
        appendValues(sql, columns, row);
        sql.append(" FROM DUAL WHERE NOT EXISTS (\n")
                .append("  SELECT 1 FROM `").append(table).append("` WHERE `ID` = ")
                .append(literal(row.get("ID"))).append("\n);");
        return sql.toString();
    }

    /**
     * 按业务键守卫插入（key 锚点配置表专用，如 flow_biztype.TYPEKEY）：
     * 目标库已有同键行（不论 ID 是否相同）则跳过——引用按键解析即已满足，
     * 目标库既有配置保留不覆盖（拍板口径：同标识不同 ID 以目标库为准，不报错）。
     */
    public static String guardedInsertByKey(String table, List<String> columns,
                                            Map<String, Object> row, String keyColumn) {
        StringBuilder sql = new StringBuilder(256);
        sql.append("INSERT INTO `").append(table).append("` (");
        appendCols(sql, columns);
        sql.append(")\nSELECT ");
        appendValues(sql, columns, row);
        sql.append(" FROM DUAL WHERE NOT EXISTS (\n")
                .append("  SELECT 1 FROM `").append(table).append("` WHERE `").append(keyColumn)
                .append("` = ").append(literal(rowValue(row, keyColumn))).append("\n);");
        return sql.toString();
    }

    /** 版本配套（拍板②）：同定义下其他"当前发布"行置历史，先于新版 INSERT 执行 */
    public static String versionPurge(SeedVersionPurge purge) {
        return "UPDATE `" + purge.getTable() + "` SET `STATE` = '9' WHERE `"
                + purge.getDefineColumn() + "` = " + literal(purge.getDefineId())
                + " AND `STATE` = '1' AND `ID` <> " + literal(purge.getKeepId()) + ";";
    }

    /** 唯一键碰撞预检（锚点列：FLOWKEY/FORMKEY/KEYID 等；应返回 0 行，有行=目标库同 KEY 不同 ID） */
    public static String collisionCheck(String table, String keyColumn, List<String> keys, List<String> ids) {
        if (keys.isEmpty()) {
            return "";
        }
        StringBuilder sql = new StringBuilder(256);
        sql.append("SELECT '").append(table).append('.').append(keyColumn)
                .append("' AS COLLISION, `ID`, `").append(keyColumn).append("` FROM `").append(table)
                .append("` WHERE `").append(keyColumn).append("` IN (");
        for (int i = 0; i < keys.size(); i++) {
            sql.append(i == 0 ? "" : ",").append(literal(keys.get(i)));
        }
        sql.append(") AND `ID` NOT IN (");
        for (int i = 0; i < ids.size(); i++) {
            sql.append(i == 0 ? "" : ",").append(literal(ids.get(i)));
        }
        sql.append(");");
        return sql.toString();
    }

    /** MySQL 字面量：null→NULL；Number→原样；其余加引号并转义（反斜杠、单引号） */
    public static String literal(Object value) {
        if (value == null) {
            return "NULL";
        }
        if (value instanceof Number) {
            return String.valueOf(value);
        }
        String text = String.valueOf(value);
        StringBuilder out = new StringBuilder(text.length() + 8);
        out.append('\'');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == '\'') {
                out.append("''");
            } else {
                out.append(c);
            }
        }
        out.append('\'');
        return out.toString();
    }

    private static void appendCols(StringBuilder sql, List<String> columns) {
        for (int i = 0; i < columns.size(); i++) {
            sql.append(i == 0 ? "" : ",").append('`').append(columns.get(i)).append('`');
        }
    }

    private static void appendValues(StringBuilder sql, List<String> columns, Map<String, Object> row) {
        for (int i = 0; i < columns.size(); i++) {
            sql.append(i == 0 ? "" : ",").append(literal(rowValue(row, columns.get(i))));
        }
    }

    /** 行 map 键大小写容错（列名统一大写取） */
    private static Object rowValue(Map<String, Object> row, String column) {
        Object value = row.get(column);
        if (value == null) {
            value = row.get(column.toUpperCase());
        }
        return value;
    }
}
