package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.domain.PerfAppeal;
import org.farm2.perf.domain.PerfCycle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R3d 真库 IT：强停 lock-first 与 STOP 渠道终止 SQL 的库级语义（施工方案 §6.1 第 1 条）。
 *
 * <p>验证 mock 测不到的东西：①cancelPending/cancelWritable 在 CANCELSOURCE=STOP 下的列级收口
 * （草稿三列/WORKGUARD/EDITREV/RESOLVERKEY/救济后缀/双击幂等/4 态谓词不匹配）；
 * ②申诉行 FOR UPDATE 两会话对撞真实阻塞（强停 vs 办结互斥点）；
 * ③周期行 FOR UPDATE 两会话对撞（双停/创建 vs 强停的互斥根基），锁等待沿因果链断言 1205。
 * 完整服务编排（cancelOne 三渠道/事件/审计）在 mock 单测覆盖，本类只钉生产 SQL 与真锁。
 */
class PerfAppealStopCancelIT extends AbstractPerfIT {

    private static final String NOW = "20261125100000";
    private static final String STOP_REASON = "组织调整本期考核终止";

    /** 本类自建的周期夹具前缀（基类清理不含 PERF_CYCLE，本类自行收尾）。 */
    @AfterEach
    void cleanCycleFixtures() throws SQLException {
        try (Statement st = rawConnection().createStatement()) {
            st.executeUpdate("DELETE FROM PERF_CYCLE WHERE ID LIKE '" + ID_PREFIX + "%'");
        }
    }

    private void seedDraftAndGuard(String id) throws SQLException {
        String sql = "UPDATE PERF_APPEAL SET RESOLVERKEY=?, RESOLVERNAME='处理人甲', "
                + "WORKGUARD='1', DRAFTMETAJSON=?, DRAFTREV=3, DRAFTTIME='20261125090000' WHERE ID=?";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, LOGIN);
            ps.setString(2, "{\"schemaVersion\":1}");
            ps.setString(3, id);
            ps.executeUpdate();
        }
    }

    private String expectedCancelReason() {
        return STOP_REASON + PerfAppealConstants.STOP_RELIEF_SUFFIX;
    }

    @Test
    void stopCancelSql_closesColumnsAndKeepsResolverAndIdempotent() throws SQLException {
        String pendingId = itId("ST01");
        insertAppeal(pendingId, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN);
        String handlingId = itId("ST02");
        insertAppeal(handlingId, PerfAppealConstants.ASTATE_HANDLING,
                PerfAppealConstants.SOURCE_SELF, PerfAppealConstants.WORKGUARD_ON, LOGIN, 2);
        seedDraftAndGuard(handlingId);
        String finishedId = itId("ST03");
        insertAppeal(finishedId, PerfAppealConstants.ASTATE_FINISHED,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN, 1);

        try (SqlSession session = openSession()) {
            PerfAppealMapper mapper = session.getMapper(PerfAppealMapper.class);

            //1 态简路径：STOP 来源＋救济后缀，不碰 EDITREV/WORKGUARD
            assertEquals(1, mapper.cancelPending(pendingId, PerfAppealConstants.CANCEL_SOURCE_STOP,
                    expectedCancelReason(), NOW, LOGIN));
            PerfAppeal pendingAfter = mapper.findById("PERF_APPEAL", pendingId);
            assertEquals(PerfAppealConstants.ASTATE_TERMINATED, pendingAfter.getAstate());
            assertEquals(PerfAppealConstants.CANCEL_SOURCE_STOP, pendingAfter.getCancelsource());
            assertEquals(NOW, pendingAfter.getCanceltime());
            assertEquals(expectedCancelReason(), pendingAfter.getCancelreason());
            assertEquals(0, pendingAfter.getDrafteditrev(), "1 态简路径不动 DRAFTEDITREV");
            assertNull(pendingAfter.getWorkguard());
            assertNull(pendingAfter.getFinishtime(), "终止不得写办结时间");
            assertEquals(PerfAppealConstants.NONE, pendingAfter.getVersionid(), "终止不产生版本");
            //双击幂等：终态不再匹配 1 态谓词
            assertEquals(0, mapper.cancelPending(pendingId, PerfAppealConstants.CANCEL_SOURCE_STOP,
                    "再来一次", NOW, LOGIN));

            //2/3 态：草稿三列清空、WORKGUARD 释放、EDITREV+1、处理人保留
            assertEquals(1, mapper.cancelWritable(handlingId, PerfAppealConstants.CANCEL_SOURCE_STOP,
                    expectedCancelReason(), NOW, LOGIN));
            PerfAppeal handlingAfter = mapper.findById("PERF_APPEAL", handlingId);
            assertEquals(PerfAppealConstants.ASTATE_TERMINATED, handlingAfter.getAstate());
            assertEquals(PerfAppealConstants.CANCEL_SOURCE_STOP, handlingAfter.getCancelsource());
            assertEquals(expectedCancelReason(), handlingAfter.getCancelreason());
            assertNull(handlingAfter.getDraftmetajson(), "草稿三列必须清空（块已转 CANCEL 日志留档）");
            assertNull(handlingAfter.getDraftrev());
            assertNull(handlingAfter.getDrafttime());
            assertNull(handlingAfter.getWorkguard(), "修改通道必须释放，排队单可补占");
            assertEquals(3, handlingAfter.getDrafteditrev(), "DRAFTEDITREV 只增不复用");
            assertEquals(LOGIN, handlingAfter.getResolverkey(), "处理人保留作历史责任人");
            assertNull(handlingAfter.getFinishtime());

            //4 已办结：两条终止 SQL 谓词均不匹配，工单纹丝不动
            assertEquals(0, mapper.cancelPending(finishedId, PerfAppealConstants.CANCEL_SOURCE_STOP,
                    expectedCancelReason(), NOW, LOGIN));
            assertEquals(0, mapper.cancelWritable(finishedId, PerfAppealConstants.CANCEL_SOURCE_STOP,
                    expectedCancelReason(), NOW, LOGIN));
            PerfAppeal finishedAfter = mapper.findById("PERF_APPEAL", finishedId);
            assertEquals(PerfAppealConstants.ASTATE_FINISHED, finishedAfter.getAstate());
            assertNull(finishedAfter.getCancelsource());
            session.rollback();
        }
    }

    @Test
    void appealLockById_blocksSecondSessionUntilFirstReleases() throws SQLException {
        String id = itId("ST04");
        insertAppeal(id, PerfAppealConstants.ASTATE_HANDLING,
                PerfAppealConstants.SOURCE_SELF, PerfAppealConstants.WORKGUARD_ON, LOGIN, 1);

        //会话 A 持工单 X 锁不提交（模拟办结/作废进行中）
        SqlSession sessionA = openSession();
        try {
            PerfAppealMapper mapperA = sessionA.getMapper(PerfAppealMapper.class);
            PerfAppeal locked = mapperA.lockById(id);
            assertNotNull(locked);

            //会话 B 短超时后抢同一行锁：必须真实等待并 1205 超时，证明 FOR UPDATE 生效
            SqlSession sessionB = openSession();
            try {
                setLockWaitTimeout(sessionB, 2);
                PerfAppealMapper mapperB = sessionB.getMapper(PerfAppealMapper.class);
                Throwable ex = assertThrows(Exception.class, () -> mapperB.lockById(id));
                Throwable root = rootCause(ex);
                assertTrue(root.getMessage().contains("Lock wait timeout exceeded"),
                        "应命中锁等待超时，实际：" + root.getMessage());
            } finally {
                setLockWaitTimeout(sessionB, 50);
                sessionB.rollback();
            }
        } finally {
            sessionA.rollback();
            sessionA.close();
        }

        //A 释放后新会话立即拿锁，佐证 B 等的就是该行锁而非语句本身报错
        try (SqlSession sessionC = openSession()) {
            assertNotNull(sessionC.getMapper(PerfAppealMapper.class).lockById(id));
            sessionC.rollback();
        }
    }

    @Test
    void cycleLockById_blocksSecondStopUntilFirstReleases() throws SQLException {
        String cycleId = itId("STCY");
        insertCycleFixture(cycleId, "6");

        //会话 A 持周期 X 锁（强停 lock-first 第一步）
        SqlSession sessionA = openSession();
        try {
            PerfCycleMapper cycleMapperA = sessionA.getMapper(PerfCycleMapper.class);
            PerfCycle locked = cycleMapperA.lockById(cycleId);
            assertNotNull(locked);
            assertEquals("6", locked.getCstate());

            //会话 B 双停：周期锁等待超时，证明两个强停在同一行上串行化
            SqlSession sessionB = openSession();
            try {
                setLockWaitTimeout(sessionB, 2);
                PerfCycleMapper cycleMapperB = sessionB.getMapper(PerfCycleMapper.class);
                Throwable ex = assertThrows(Exception.class, () -> cycleMapperB.lockById(cycleId));
                Throwable root = rootCause(ex);
                assertTrue(root.getMessage().contains("Lock wait timeout exceeded"),
                        "应命中锁等待超时，实际：" + root.getMessage());
            } finally {
                setLockWaitTimeout(sessionB, 50);
                sessionB.rollback();
            }
        } finally {
            sessionA.rollback();
            sessionA.close();
        }

        //释放后 stopCycle 期望态 UPDATE 可正常命中（CSTATE 6 在可停集合内）
        try (SqlSession sessionC = openSession()) {
            assertEquals(1, sessionC.getMapper(PerfCycleMapper.class)
                    .stopCycle(cycleId, NOW, LOGIN));
            PerfCycle after = sessionC.getMapper(PerfCycleMapper.class)
                    .findById("PERF_CYCLE", cycleId);
            assertEquals("8", after.getCstate());
            assertNull(after.getActiveguard(), "强停必须释放 ACTIVEGUARD");
            sessionC.rollback();
        }
    }

    /** 会话级锁等待超时（秒），用完必须还原，连接池复用会继承该变量。 */
    private void setLockWaitTimeout(SqlSession session, int seconds) throws SQLException {
        try (Statement st = session.getConnection().createStatement()) {
            st.execute("SET innodb_lock_wait_timeout=" + seconds);
        }
    }

    private void insertCycleFixture(String id, String cstate) throws SQLException {
        String sql = "INSERT INTO PERF_CYCLE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
                + "PROJECTID,NAME,BEGINDATE,ENDDATE,CSTATE,ACTIVEGUARD) "
                + "VALUES (?,?,?,?,?, '1', ?, ?, ?, ?, ?, NULL)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, "20261125090000");
            ps.setString(3, "20261125090000");
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, id); //PROJECTID 取夹具唯一值避唯一键
            ps.setString(7, "IT强停周期-" + id);
            ps.setString(8, "20261101");
            ps.setString(9, "20261130");
            ps.setString(10, cstate);
            ps.executeUpdate();
        }
    }

    private static Throwable rootCause(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur;
    }
}
