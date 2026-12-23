package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.dao.PerfRrunMapper;
import org.farm2.perf.domain.PerfRrun;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R4c 结果事件派发状态机真库 IT：条件认领的多实例互斥、RSTATE 翻转、宽限候选边界。
 *
 * <p>只验真库独有的期望态 UPDATE 谓词与时间字符串比较（Service 三段事务/回执回写由 mock 单测覆盖，
 * 不起 Spring）。崩溃断点的数据库保证：提交后未派发留 0、认领后未回写留 1，巡检 SQL 必须能重新捞到。
 * 通过原生 MyBatis 加载生产 {@link PerfRrunMapper}，SQL 单一来源；夹具 ITR4A 前缀，@AfterEach 物理清理。
 */
class PerfRrunDispatchIT extends AbstractPerfIT {

    private static final String PREFIX = "ITR4A";
    private static final String TS = "20261125100000";

    @AfterEach
    void clean() throws SQLException {
        try (Statement st = rawConnection().createStatement()) {
            st.executeUpdate("DELETE FROM PERF_RRUN WHERE ID LIKE '" + PREFIX + "%' OR CYCLEID LIKE '" + PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_CYCLE WHERE ID LIKE '" + PREFIX + "%'");
        }
    }

    private String r4Id(String suffix) {
        String raw = UUID.randomUUID().toString().replace("-", "");
        return PREFIX + raw.substring(0, 27 - suffix.length()) + suffix;
    }

    /** 造一条指定 RSTATE/CTIME/CLAIMTIME 的 rrun（CLAIMTIME 传 null 即未认领）。 */
    private void seedRrun(String id, String rstate, String ctime, String claimTime) throws SQLException {
        String cycleId = r4Id("CYC");
        ensureCycle(cycleId);
        String sql = "INSERT INTO PERF_RRUN (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,RULEID,CYCLEID,SHEETID,"
                + "EXECKEY,ACTIONTYPE,RSTATE,ATTEMPTS,CLAIMTIME) VALUES (?,?,?,?,?,'1',?,?,?,?,?,?,0,?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, ctime);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, r4Id("RULE"));
            ps.setString(7, cycleId);
            ps.setString(8, r4Id("SHT"));
            ps.setString(9, "exec-" + id);
            ps.setString(10, "PERF_RESULT.HONOR");
            ps.setString(11, rstate);
            if (claimTime == null) {
                ps.setNull(12, java.sql.Types.VARCHAR);
            } else {
                ps.setString(12, claimTime);
            }
            ps.executeUpdate();
        }
    }

    private PerfRrun read(String id, SqlSession session) {
        return session.getMapper(PerfRrunMapper.class).findById("PERF_RRUN", id);
    }

    @Test
    void claimPending_zeroToOne_onlyOneWinsAndIncrementsAttempts() throws SQLException {
        String id = r4Id("CP1");
        seedRrun(id, "0", TS, null);
        try (SqlSession session = openSession()) {
            PerfRrunMapper mapper = session.getMapper(PerfRrunMapper.class);
            int first = mapper.claimPending(id, "20261125101500");
            int second = mapper.claimPending(id, "20261125101600"); //多实例并发：第二次期望态不匹配
            session.commit();
            assertEquals(1, first);
            assertEquals(0, second, "条件认领保证多实例只一个成功");
            PerfRrun r = read(id, session);
            assertEquals("1", r.getRstate());
            assertEquals(Integer.valueOf(1), r.getAttempts(), "认领一次 ATTEMPTS+1");
            assertEquals("20261125101500", r.getClaimtime());
        }
    }

    @Test
    void claimForRetry_threeToOne_rejectsNonManualState() throws SQLException {
        String manual = r4Id("CR1");
        String pending = r4Id("CR2");
        seedRrun(manual, "3", TS, TS);
        seedRrun(pending, "0", TS, null);
        try (SqlSession session = openSession()) {
            PerfRrunMapper mapper = session.getMapper(PerfRrunMapper.class);
            assertEquals(1, mapper.claimForRetry(manual, TS));
            assertEquals(0, mapper.claimForRetry(pending, TS), "仅待人工(3)可手工重试认领");
            session.commit();
            assertEquals("1", read(manual, session).getRstate());
            assertEquals("0", read(pending, session).getRstate());
        }
    }

    @Test
    void markEmitted_oneToTwo_writesEmitTimeAndClearsError() throws SQLException {
        String id = r4Id("ME1");
        seedRrun(id, "1", TS, TS);
        try (SqlSession session = openSession()) {
            PerfRrunMapper mapper = session.getMapper(PerfRrunMapper.class);
            mapper.markManual(id, TS, "上一次失败原因");
            mapper.claimForRetry(id, "20261125102000"); //3→1 重新发射
            int rows = mapper.markEmitted(id, "20261125102100");
            session.commit();
            assertEquals(1, rows);
            PerfRrun r = read(id, session);
            assertEquals("2", r.getRstate());
            assertEquals("20261125102100", r.getEmittime());
            assertNull(r.getLasterror(), "成功发射清空历史错误");
        }
    }

    @Test
    void markManual_setsThreeWithError() throws SQLException {
        String id = r4Id("MM1");
        seedRrun(id, "1", TS, TS);
        try (SqlSession session = openSession()) {
            session.getMapper(PerfRrunMapper.class).markManual(id, TS, "队列已满");
            session.commit();
            PerfRrun r = read(id, session);
            assertEquals("3", r.getRstate());
            assertEquals("队列已满", r.getLasterror());
        }
    }

    @Test
    void stalePending_usesStrictCutoffComparison() throws SQLException {
        String old = r4Id("SP1");
        String boundary = r4Id("SP2");
        seedRrun(old, "0", "20260101000000", null);
        seedRrun(boundary, "0", "20260101120000", null);
        try (SqlSession session = openSession()) {
            PerfRrunMapper mapper = session.getMapper(PerfRrunMapper.class);
            //cutoff 恰好等于 boundary 的 CTIME：严格小于，boundary 不捞，只捞更早的 old
            List<PerfRrun> rows = mapper.listStalePending("20260101120000", 50);
            List<String> ids = rows.stream().map(PerfRrun::getId).toList();
            assertTrue(ids.contains(old));
            assertFalse(ids.contains(boundary), "now==deadline 严格未超宽限，不捞（与发布闸 isExpired 同口径）");
        }
    }

    @Test
    void staleClaimed_findsOneStatePastGraceOnly() throws SQLException {
        String stuck = r4Id("SC1");
        seedRrun(stuck, "1", TS, "20260101000000"); //认领后长时间未回写=崩溃
        try (SqlSession session = openSession()) {
            List<PerfRrun> rows = session.getMapper(PerfRrunMapper.class)
                    .listStaleClaimed("20260102000000", 50);
            List<String> ids = rows.stream().map(PerfRrun::getId).toList();
            assertTrue(ids.contains(stuck), "认领后崩溃留 1 态，巡检须能重新捞到转人工");
        }
    }

    @Test
    void listPendingByCycle_returnsOnlyZeroState() throws SQLException {
        String cycleId = r4Id("CYCP");
        String p1 = r4Id("LP1");
        String p2 = r4Id("LP2");
        seedScopedRrun(p1, cycleId, "0");
        seedScopedRrun(p2, cycleId, "2"); //已发射不应出现
        try (SqlSession session = openSession()) {
            List<PerfRrun> rows = session.getMapper(PerfRrunMapper.class).listPendingByCycle(cycleId);
            List<String> ids = rows.stream().map(PerfRrun::getId).toList();
            assertTrue(ids.contains(p1));
            assertFalse(ids.contains(p2));
            assertEquals(1, rows.size());
        }
    }

    /** 指定 CYCLEID 的 rrun，用于按周期查询。 */
    private void seedScopedRrun(String id, String cycleId, String rstate) throws SQLException {
        ensureCycle(cycleId);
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
            ps.setString(8, r4Id("SHT"));
            ps.setString(9, "exec-" + id);
            ps.setString(10, "PERF_RESULT.HONOR");
            ps.setString(11, rstate);
            ps.executeUpdate();
        }
    }

    /** 结果事件必须依附真实周期；ARCHSTATE 使用数据库默认 0，匹配生产非归档行。 */
    private void ensureCycle(String cycleId) throws SQLException {
        try (PreparedStatement check = rawConnection().prepareStatement("SELECT COUNT(1) FROM PERF_CYCLE WHERE ID=?")) {
            check.setString(1, cycleId);
            try (var rs = check.executeQuery()) {
                rs.next();
                if (rs.getInt(1) > 0) return;
            }
        }
        try (PreparedStatement insert = rawConnection().prepareStatement(
                "INSERT INTO PERF_CYCLE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PROJECTID,NAME,"
                        + "BEGINDATE,ENDDATE,CSTATE,ACTIVEGUARD) VALUES (?,?,?,?,?,'1',?,?,?,?,'7',NULL)")) {
            insert.setString(1, cycleId);
            insert.setString(2, TS);
            insert.setString(3, TS);
            insert.setString(4, LOGIN);
            insert.setString(5, LOGIN);
            insert.setString(6, cycleId);
            insert.setString(7, "结果事件IT周期");
            insert.setString(8, "20260101");
            insert.setString(9, "20261231");
            insert.executeUpdate();
        }
    }
}
