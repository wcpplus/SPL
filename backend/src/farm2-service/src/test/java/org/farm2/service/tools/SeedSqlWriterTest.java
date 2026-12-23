package org.farm2.service.tools;

import org.farm2.service.tools.model.SeedVersionPurge;
import org.farm2.service.tools.support.SeedSqlWriter;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SeedSqlWriter 纯函数单测：字面量转义、守卫插入、版本配套、碰撞预检格式。
 */
class SeedSqlWriterTest {

    @Test
    void 字面量_空值数字与字符串() {
        assertEquals("NULL", SeedSqlWriter.literal(null));
        assertEquals("42", SeedSqlWriter.literal(42));
        assertEquals("'abc'", SeedSqlWriter.literal("abc"));
    }

    @Test
    void 字面量_单引号与反斜杠转义() {
        assertEquals("'it''s'", SeedSqlWriter.literal("it's"));
        assertEquals("'a\\\\b'", SeedSqlWriter.literal("a\\b"));
        // 换行原样保留（MySQL 字符串字面量允许）
        assertEquals("'x\ny'", SeedSqlWriter.literal("x\ny"));
    }

    @Test
    void 守卫插入_NOT_EXISTS格式与列序() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", "id1");
        row.put("NAME", "流程'A'");
        row.put("SORTCODE", 3);
        String sql = SeedSqlWriter.guardedInsert("flow_define", List.of("ID", "NAME", "SORTCODE"), row);
        assertTrue(sql.startsWith("INSERT INTO `flow_define` (`ID`,`NAME`,`SORTCODE`)"), sql);
        assertTrue(sql.contains("SELECT 'id1','流程''A''',3 FROM DUAL"), sql);
        assertTrue(sql.contains("WHERE NOT EXISTS (\n  SELECT 1 FROM `flow_define` WHERE `ID` = 'id1'\n);"), sql);
    }

    @Test
    void 按业务键守卫插入_同键跳过不覆盖() {
        //key 锚点配置表专用（flow_biztype.TYPEKEY）：守卫条件是业务键而非 ID——
        //目标库已有同键行（不论 ID 是否相同）即跳过，目标配置保留
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", "src-id-1");
        row.put("TYPEKEY", "transfer");
        row.put("NAME", "调岗审批");
        String sql = SeedSqlWriter.guardedInsertByKey("flow_biztype",
                List.of("ID", "TYPEKEY", "NAME"), row, "TYPEKEY");
        assertTrue(sql.startsWith("INSERT INTO `flow_biztype` (`ID`,`TYPEKEY`,`NAME`)"), sql);
        assertTrue(sql.contains("SELECT 'src-id-1','transfer','调岗审批' FROM DUAL"), sql);
        assertTrue(sql.contains(
                "WHERE NOT EXISTS (\n  SELECT 1 FROM `flow_biztype` WHERE `TYPEKEY` = 'transfer'\n);"), sql);
    }

    @Test
    void 版本配套_置历史可重复执行() {
        String sql = SeedSqlWriter.versionPurge(new SeedVersionPurge("form_version", "DEFINEID", "d1", "v2"));
        assertEquals("UPDATE `form_version` SET `STATE` = '9' WHERE `DEFINEID` = 'd1' AND `STATE` = '1' AND `ID` <> 'v2';", sql);
    }

    @Test
    void 碰撞预检_IN双清单() {
        String sql = SeedSqlWriter.collisionCheck("flow_define", "FLOWKEY",
                List.of("K1", "K2"), List.of("id1", "id2"));
        assertTrue(sql.contains("`FLOWKEY` IN ('K1','K2')"), sql);
        assertTrue(sql.contains("`ID` NOT IN ('id1','id2');"), sql);
    }
}
