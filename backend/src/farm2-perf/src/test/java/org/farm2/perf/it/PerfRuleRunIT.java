package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.dao.PerfRuleHistoryMapper;
import org.farm2.perf.dao.PerfRrunMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R4b 结果规则真库 IT：只验真库独有的 LEFT JOIN 骨架语义、publishedParticipant 谓词、
 * 行构造器排序键与 uk 幂等（纯函数判定边界由 PerfRuleHistoryEvaluatorTest 覆盖，不起 Spring）。
 *
 * <p>通过原生 MyBatis 加载生产 {@link PerfRuleHistoryMapper}/{@link PerfRrunMapper}，SQL 单一来源。
 * 夹具独立 ITR4A 前缀，@AfterEach 物理清理 rrun/sheet/cycle，零残留。
 * 依赖 versions/v0.0.8-v0.0.9.sql 已执行（基类建表探针保证）。
 */
class PerfRuleRunIT extends AbstractPerfIT {

    private static final String PREFIX = "ITR4A";
    private static final String TS = "20261125100000";
    private static final String PROJECT = "ITR4A-PROJ";

    @AfterEach
    void cleanR4bFixtures() throws SQLException {
        try (Statement st = rawConnection().createStatement()) {
            st.executeUpdate("DELETE FROM PERF_RRUN WHERE ID LIKE '" + PREFIX + "%' OR CYCLEID LIKE '" + PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_SHEET WHERE CYCLEID LIKE '" + PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_CYCLE WHERE ID LIKE '" + PREFIX + "%'");
        }
    }

    private String r4Id(String suffix) {
        String raw = UUID.randomUUID().toString().replace("-", "");
        return PREFIX + raw.substring(0, 27 - suffix.length()) + suffix;
    }

    /** 已发布历史周期（CSTATE=7），带排序键三段。 */
    private void seedPublishedCycle(String id, String endDate, String publishTime) throws SQLException {
        String sql = "INSERT INTO PERF_CYCLE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PROJECTID,NAME,"
                + "BEGINDATE,ENDDATE,CSTATE,PUBLISHTIME,ACTIVEGUARD) "
                + "VALUES (?,?,?,?,?,'1',?,?,?,?,'7',?,NULL)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, PROJECT);
            ps.setString(7, "IT周期-" + id);
            ps.setString(8, "20250101");
            ps.setString(9, endDate);
            ps.setString(10, publishTime);
            ps.executeUpdate();
        }
    }

    /** 当前周期（用于排序键基准，可不进 CSTATE=7 历史）。 */
    private void seedCurrentCycle(String id, String endDate, String publishTime) throws SQLException {
        String sql = "INSERT INTO PERF_CYCLE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PROJECTID,NAME,"
                + "BEGINDATE,ENDDATE,CSTATE,PUBLISHTIME,ACTIVEGUARD) "
                + "VALUES (?,?,?,?,?,'1',?,?,?,?,'6',?,NULL)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, PROJECT);
            ps.setString(7, "IT当前-" + id);
            ps.setString(8, "20260101");
            ps.setString(9, endDate);
            ps.setString(10, publishTime);
            ps.executeUpdate();
        }
    }

    private void seedSheet(String id, String cycleId, String objkey, String sstate,
                           String exemptType, String grade, String resultJson) throws SQLException {
        String sql = "INSERT INTO PERF_SHEET (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                + "CYCLEID,OBJKEY,OBJNAME,SSTATE,EXEMPTTYPE,GRADE,RESULTJSON) "
                + "VALUES (?,?,?,?,?,?,?,'1',?,?,?,?,?,?,?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, "IT人");
            ps.setString(7, "IT人");
            ps.setString(8, cycleId);
            ps.setString(9, objkey);
            ps.setString(10, "IT人");
            ps.setString(11, sstate);
            ps.setString(12, exemptType);
            ps.setString(13, grade);
            ps.setString(14, resultJson);
            ps.executeUpdate();
        }
    }

    private void seedRrun(String id, String cycleId, String sheetId, String execKey, String rstate)
            throws SQLException {
        String sql = "INSERT INTO PERF_RRUN (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,RULEID,CYCLEID,SHEETID,"
                + "EXECKEY,ACTIONTYPE,RSTATE,ATTEMPTS) VALUES (?,?,?,?,?,'1',?,?,?,?,?,?,0)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, r4Id("RULE"));
            ps.setString(7, cycleId);
            ps.setString(8, sheetId);
            ps.setString(9, execKey);
            ps.setString(10, "PERF_RESULT.HONOR");
            ps.setString(11, rstate);
            ps.executeUpdate();
        }
    }

    @Test
    void historyRows_keepsGapCycleWithNullParticipation() throws SQLException {
        //时序：hc1（u1 得 A 参与，早）→ hc2（u1 无有效参与=空档，晚）→ cur 当前
        String hc1 = r4Id("H1");
        String hc2 = r4Id("H2");
        String cur = r4Id("CUR");
        seedPublishedCycle(hc1, "20250930", "20251005120000");
        seedPublishedCycle(hc2, "20251231", "20260105120000");
        seedCurrentCycle(cur, "20260331", "20260405120000");
        //hc1 有有效参与；hc2 故意不造 u1 的 sheet → LEFT JOIN 后该周期参与列 NULL 但骨架行仍在
        seedSheet(r4Id("SH1"), hc1, "u1", "7", "0", "A", "{\"resigned\":false}");

        try (SqlSession session = openSession()) {
            List<Map<String, Object>> rows = session.getMapper(PerfRuleHistoryMapper.class)
                    .listHistoryRows(PROJECT, "20260331", "20260405120000", cur);

            //两个历史周期骨架都必须返回（空档不隐身），这是断连续计数正确的前提
            assertEquals(2, rows.size(), "LEFT JOIN 必须保留无参与的空档周期");
            Map<String, Object> gapRow = rows.stream()
                    .filter(r -> hc2.equals(str(r, "CYCLEID"))).findFirst().orElseThrow();
            assertNullParticipation(gapRow);
            Map<String, Object> hitRow = rows.stream()
                    .filter(r -> hc1.equals(str(r, "CYCLEID"))).findFirst().orElseThrow();
            assertEquals("u1", str(hitRow, "OBJKEY"));
            assertEquals("A", str(hitRow, "GRADE"));
        }
    }

    @Test
    void historyRows_excludesLaterCyclesByCompositeSortKey() throws SQLException {
        String earlier = r4Id("HE");
        String later = r4Id("HL");
        String cur = r4Id("CUR2");
        seedPublishedCycle(earlier, "20250930", "20251005120000");
        //ENDDATE 比当前周期晚的已发布周期：行构造器严格小于，必须被排除
        seedPublishedCycle(later, "20261231", "20270105120000");
        seedCurrentCycle(cur, "20260331", "20260405120000");

        try (SqlSession session = openSession()) {
            List<Map<String, Object>> rows = session.getMapper(PerfRuleHistoryMapper.class)
                    .listHistoryRows(PROJECT, "20260331", "20260405120000", cur);
            List<String> ids = rows.stream().map(r -> str(r, "CYCLEID")).toList();
            assertTrue(ids.contains(earlier));
            assertFalse(ids.contains(later), "更晚的已发布周期不得进入历史序列（补发不追溯）");
        }
    }

    @Test
    void historyRows_participantPredicate_coversResignedExemptAndSstate8() throws SQLException {
        String cycleId = r4Id("HP");
        String cur = r4Id("CUR3");
        seedPublishedCycle(cycleId, "20250930", "20251005120000");
        seedCurrentCycle(cur, "20260331", "20260405120000");
        //四种 sheet：正常在职 7、正常离职 resigned=true、特殊处理 9、点评面谈完成 8
        seedSheet(r4Id("SA"), cycleId, "normal", "7", "0", "A", "{\"resigned\":false}");
        seedSheet(r4Id("SB"), cycleId, "resigned", "7", "0", "A", "{\"resigned\":true}");
        seedSheet(r4Id("SC"), cycleId, "exempt", "9", "1", null, null);
        seedSheet(r4Id("SD"), cycleId, "finished", "8", "0", "B", "{\"resigned\":false}");

        try (SqlSession session = openSession()) {
            List<Map<String, Object>> rows = session.getMapper(PerfRuleHistoryMapper.class)
                    .listHistoryRows(PROJECT, "20260331", "20260405120000", cur);
            List<String> objkeys = rows.stream().map(r -> str(r, "OBJKEY")).toList();
            assertTrue(objkeys.contains("normal"), "正常在职 SSTATE=7 算参与");
            assertTrue(objkeys.contains("exempt"), "特殊处理 SSTATE=9 算参与");
            assertTrue(objkeys.contains("finished"), "点评面谈完成 SSTATE=8 算参与");
            assertFalse(objkeys.contains("resigned"), "resigned=true 不算历史参与");
        }
    }

    @Test
    void rrun_uniqueExecKey_rejectsDuplicate() throws SQLException {
        String cycleId = r4Id("RC");
        String sheetId = r4Id("RS");
        String execKey = "rule-x:" + cycleId + ":" + sheetId;
        seedRrun(r4Id("R1"), cycleId, sheetId, execKey, "0");
        //同 EXECKEY 第二条撞 uk_perf_rrun_exec（MySQL 1062）
        SQLException ex = assertThrows(SQLException.class,
                () -> seedRrun(r4Id("R2"), cycleId, sheetId, execKey, "0"));
        assertTrue(ex.getMessage().contains("1062") || ex.getMessage().contains("Duplicate"),
                "应报唯一键冲突，实际: " + ex.getMessage());
    }

    @Test
    void rrun_deleteByCycleId_clearsAllRows() throws SQLException {
        String cycleId = r4Id("RD");
        String sheetId = r4Id("RDS");
        seedRrun(r4Id("D1"), cycleId, sheetId, "rule-a:" + cycleId + ":" + sheetId, "0");
        seedRrun(r4Id("D2"), cycleId, sheetId, "rule-b:" + cycleId + ":" + sheetId, "2");

        try (SqlSession session = openSession()) {
            int deleted = session.getMapper(PerfRrunMapper.class).deleteByCycleId(cycleId);
            session.commit();
            assertEquals(2, deleted);
        }
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "SELECT COUNT(1) FROM PERF_RRUN WHERE CYCLEID=?")) {
            ps.setString(1, cycleId);
            try (var rs = ps.executeQuery()) {
                rs.next();
                assertEquals(0, rs.getInt(1), "级联删除后零残留");
            }
        }
    }

    private static void assertNullParticipation(Map<String, Object> row) {
        assertEquals(null, row.get("OBJKEY"), "空档周期参与列必须为 NULL");
        assertEquals(null, row.get("GRADE"));
        assertEquals(null, row.get("SSTATE"));
    }

    private static String str(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? null : v.toString();
    }
}
