package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R4a 正式发布真库 IT：只验真库独有的窄 CAS 谓词、批量态迁移、扫描候选边界与并发幂等
 * （服务四闸编排/完整性点名由 {@code PerfPublishServiceTest} mock 覆盖，本类不起 Spring）。
 *
 * <p>通过原生 MyBatis 加载生产 {@link PerfCycleMapper}/{@link PerfSheetMapper}，SQL 单一来源。
 * 夹具独立 ITR4A 前缀，{@code @AfterEach} 物理清理 PERF_SHEET/PERF_CYCLE，零残留。
 * 依赖 versions/v0.0.8-v0.0.9.sql 已执行（本类只用老表 perf_cycle/perf_sheet，新表探针在 R4b）。
 */
class PerfPublishIT extends AbstractPerfIT {

    private static final String PREFIX = "ITR4A";
    private static final String TS = "20261125100000";
    private static final String PAST = "20200101000000";
    private static final String FUTURE = "20991231235959";

    @AfterEach
    void cleanR4aFixtures() throws SQLException {
        try (Statement st = rawConnection().createStatement()) {
            st.executeUpdate("DELETE FROM PERF_SHEET WHERE CYCLEID LIKE '" + PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_CYCLE WHERE ID LIKE '" + PREFIX + "%'");
        }
    }

    /** 32 位定长 ID，ITR4A 前缀与 R3 夹具区分。 */
    private String r4Id(String suffix) {
        String raw = UUID.randomUUID().toString().replace("-", "");
        return PREFIX + raw.substring(0, 27 - suffix.length()) + suffix;
    }

    private void seedCycle(String id, String cstate, String publishEnd, String appealEnd,
                           String activeGuard, String projectId, String endDate) throws SQLException {
        String sql = "INSERT INTO PERF_CYCLE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PROJECTID,NAME,"
                + "BEGINDATE,ENDDATE,CSTATE,PUBLISHEND,APPEALEND,ACTIVEGUARD) "
                + "VALUES (?,?,?,?,?,'1',?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, projectId);
            ps.setString(7, "IT发布-" + id);
            ps.setString(8, "20261101");
            ps.setString(9, endDate);
            ps.setString(10, cstate);
            ps.setString(11, publishEnd);
            ps.setString(12, appealEnd);
            if (activeGuard == null) {
                ps.setNull(13, java.sql.Types.VARCHAR);
            } else {
                ps.setString(13, activeGuard);
            }
            ps.executeUpdate();
        }
    }

    private void seedSheet(String id, String cycleId, String sstate, String exemptType) throws SQLException {
        String sql = "INSERT INTO PERF_SHEET (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                + "CYCLEID,OBJKEY,OBJNAME,SSTATE,EXEMPTTYPE) VALUES (?,?,?,?,?,?,?,'1',?,?,?,?,?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, "IT被测人");
            ps.setString(7, "IT被测人");
            ps.setString(8, cycleId);
            ps.setString(9, id);
            ps.setString(10, "IT被测人");
            ps.setString(11, sstate);
            ps.setString(12, exemptType);
            ps.executeUpdate();
        }
    }

    private PerfCycle readCycle(String id) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "SELECT CSTATE,PUBLISHTIME,ACTIVEGUARD FROM PERF_CYCLE WHERE ID=?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next(), "周期应存在");
                PerfCycle c = new PerfCycle();
                c.setCstate(rs.getString("CSTATE"));
                c.setPublishtime(rs.getString("PUBLISHTIME"));
                c.setActiveguard(rs.getString("ACTIVEGUARD"));
                return c;
            }
        }
    }

    private String readSheetState(String id) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "SELECT SSTATE FROM PERF_SHEET WHERE ID=?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                return rs.getString("SSTATE");
            }
        }
    }

    @Test
    void publishCycle_transitionsSixToSevenAndClearsGuard() throws SQLException {
        String cycleId = r4Id("PC1");
        seedCycle(cycleId, "6", PAST, PAST, "1", "proj-pc1", "20261130");

        try (SqlSession session = openSession()) {
            int rows = session.getMapper(PerfCycleMapper.class).publishCycle(cycleId, TS, LOGIN);
            session.commit();
            assertEquals(1, rows, "6 态周期窄 CAS 应返 1");
        }
        PerfCycle after = readCycle(cycleId);
        assertEquals("7", after.getCstate());
        assertEquals(TS, after.getPublishtime(), "PUBLISHTIME 同事务写入");
        assertNull(after.getActiveguard(), "ACTIVEGUARD 必须专用 SET NULL 清掉");
    }

    @Test
    void publishCycle_casZeroWhenNotInPublicity() throws SQLException {
        String cycleId = r4Id("PC2");
        seedCycle(cycleId, "5", PAST, PAST, "1", "proj-pc2", "20261130");

        try (SqlSession session = openSession()) {
            int rows = session.getMapper(PerfCycleMapper.class).publishCycle(cycleId, TS, LOGIN);
            session.commit();
            assertEquals(0, rows, "非 6 态周期 CAS 必须 0 行，不允许跳过公示直接发布");
        }
        assertEquals("5", readCycle(cycleId).getCstate());
    }

    @Test
    void publishCycle_concurrentDoubleSubmitOnlyOneWins() throws SQLException {
        //手动与扫描器/双实例并发对撞：同周期连续两次 CAS，只第一次生效（X 锁+期望态谓词幂等）
        String cycleId = r4Id("PC3");
        seedCycle(cycleId, "6", PAST, PAST, null, "proj-pc3", "20261130");

        try (SqlSession session = openSession()) {
            PerfCycleMapper mapper = session.getMapper(PerfCycleMapper.class);
            int first = mapper.publishCycle(cycleId, TS, LOGIN);
            int second = mapper.publishCycle(cycleId, TS, LOGIN);
            session.commit();
            assertEquals(1, first);
            assertEquals(0, second, "第二次因 CSTATE 已为 7 谓词不匹配，返 0 不重复发布");
        }
        assertEquals("7", readCycle(cycleId).getCstate());
    }

    @Test
    void publishSheets_movesNormalAndKeepsExempt() throws SQLException {
        String cycleId = r4Id("PC4");
        seedCycle(cycleId, "6", PAST, PAST, null, "proj-pc4", "20261130");
        String normal = r4Id("SH1");
        String exempt = r4Id("SH2");
        seedSheet(normal, cycleId, "6", "0");
        seedSheet(exempt, cycleId, "9", "1"); //特殊处理恒 9 态

        try (SqlSession session = openSession()) {
            int migrated = session.getMapper(PerfSheetMapper.class).publishSheets(cycleId, TS, LOGIN);
            session.commit();
            assertEquals(1, migrated, "仅普通 6 态表迁移，特殊处理 9 态被谓词排除");
        }
        assertEquals("7", readSheetState(normal));
        assertEquals("9", readSheetState(exempt), "特殊处理身份不抹，保持 9");
    }

    @Test
    void publishSheets_zeroRowsLegalWhenAllExempt() throws SQLException {
        String cycleId = r4Id("PC5");
        seedCycle(cycleId, "6", PAST, PAST, null, "proj-pc5", "20261130");
        seedSheet(r4Id("SH3"), cycleId, "9", "2");

        try (SqlSession session = openSession()) {
            int migrated = session.getMapper(PerfSheetMapper.class).publishSheets(cycleId, TS, LOGIN);
            session.commit();
            assertEquals(0, migrated, "全场皆特殊处理时 0 行合法，不构成失败");
        }
    }

    @Test
    void listPublishDueCycles_requiresBothDeadlinesStrictlyBeforeNow() throws SQLException {
        String due = r4Id("PD1");
        String appealOpen = r4Id("PD2");
        String equalBoundary = r4Id("PD3");
        //双期限均过去 → 候选
        seedCycle(due, "6", PAST, PAST, null, "proj-pd", "20261130");
        //申诉受理未到期 → 不捞
        seedCycle(appealOpen, "6", PAST, FUTURE, null, "proj-pd", "20261130");
        //期限恰好等于 now → 严格大于才到期，相等不捞（避免截止瞬间既受理又发布）
        seedCycle(equalBoundary, "6", TS, TS, null, "proj-pd", "20261130");

        try (SqlSession session = openSession()) {
            List<PerfCycle> candidates = session.getMapper(PerfCycleMapper.class)
                    .listPublishDueCycles(TS);
            List<String> ids = candidates.stream().map(PerfCycle::getId).toList();
            assertTrue(ids.contains(due), "双期限均过去的周期必须被捞");
            assertFalse(ids.contains(appealOpen), "申诉未到期不捞");
            assertFalse(ids.contains(equalBoundary), "now==deadline 严格未到期，不捞");
        }
    }

    @Test
    void countLaterPublished_detectsBackfillByLaterEndDate() throws SQLException {
        String projectId = "proj-backfill";
        //同项目一个 ENDDATE 更晚的已发布周期
        String later = r4Id("PL1");
        seedCycle(later, "7", PAST, PAST, null, projectId, "20261231");
        //当前要补发的旧周期
        String current = r4Id("PL2");
        seedCycle(current, "6", PAST, PAST, null, projectId, "20260630");

        try (SqlSession session = openSession()) {
            PerfCycleMapper mapper = session.getMapper(PerfCycleMapper.class);
            assertTrue(mapper.countLaterPublished(projectId, "20260630", current) > 0,
                    "存在更晚 ENDDATE 的已发布周期→补发标志 true");
            assertEquals(0, mapper.countLaterPublished(projectId, "20261231", later),
                    "自己就是最晚周期，无更晚者→0");
        }
    }
}
