package org.farm2.perf.it;

import org.apache.ibatis.exceptions.PersistenceException;
import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.dao.PerfRsnapshotChunkMapper;
import org.farm2.perf.domain.PerfAppeal;
import org.farm2.perf.domain.PerfRsnapshotChunk;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R3b 真库 IT：分派/改派/作废条件 UPDATE 与 uk_perf_appeal_work 兜底（施工方案 §4.1 对撞项）。
 *
 * <p>验证 mock 测不到的库级语义：①同 sheet 双分派撞唯一索引；②撤回后分派 0 行；
 * ③改派旧属主谓词；④作废两路径的草稿清场与 DRAFTEDITREV 递增；⑤快照块属主转移与作用域 GC。
 */
class PerfAppealAssignIT extends AbstractPerfIT {

    @Test
    void assignTwiceOnSameSheetHitsUniqueWorkguard() throws SQLException {
        String first = itId("AS01");
        String second = itId("AS02");
        insertAppeal(first, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN);
        insertAppeal(second, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN);
        try (SqlSession session = openSession()) {
            PerfAppealMapper mapper = session.getMapper(PerfAppealMapper.class);
            assertEquals(1, mapper.assignPending(first, "h1", "处理人甲", "20261124100000", LOGIN));
            session.commit();

            //同 sheet 第二条 1 态单再占 WORKGUARD：uk(SHEETID,WORKGUARD) 多 NULL 共存后的唯一互斥点。
            //原生 MyBatis 无 Spring 异常翻译，撞键包成 PersistenceException（生产 Dao 边界翻 DuplicateKeyException，
            //服务层友好提示由单测 mock 覆盖），这里沿因果链断言 MySQL 1062 重复键。
            PersistenceException err = assertThrows(PersistenceException.class,
                    () -> mapper.assignPending(second, "h2", "处理人乙", "20261124100100", LOGIN));
            assertTrue(hasDuplicateEntryCause(err), "应撞 uk_perf_appeal_work 唯一键，实际：" + err.getMessage());
            session.rollback();
        }
    }

    @Test
    void assignAfterWithdrawReturnsZeroRows() throws SQLException {
        String id = itId("AS03");
        insertAppeal(id, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN);
        try (SqlSession session = openSession()) {
            PerfAppealMapper mapper = session.getMapper(PerfAppealMapper.class);
            assertEquals(1, mapper.withdrawSelf(id, LOGIN, "20261124100000", LOGIN));
            //撤回（ASTATE=5）后迟到的分派请求必须 0 行，不能把终止单复活成 2 态
            assertEquals(0, mapper.assignPending(id, "h1", "处理人甲", "20261124100100", LOGIN));
            session.rollback();
        }
    }

    @Test
    void reassignHonorsOldResolverPredicate() throws SQLException {
        String id = itId("AS04");
        insertAppeal(id, PerfAppealConstants.ASTATE_ASSIGNED,
                PerfAppealConstants.SOURCE_SELF, PerfAppealConstants.WORKGUARD_ON, LOGIN);
        try (SqlSession session = openSession()) {
            PerfAppealMapper mapper = session.getMapper(PerfAppealMapper.class);
            //旧属主不匹配：0 行，防迟到请求把第三人的工单改派
            assertEquals(0, mapper.reassignWritable(id, "intruder", "h9", "处理人壬",
                    "20261124100000", LOGIN));
            assertEquals(1, mapper.reassignWritable(id, "NONE", "h1", "处理人甲",
                    "20261124100100", LOGIN));
            //属主已换成 h1，再用旧值 NONE 改派 0 行
            assertEquals(0, mapper.reassignWritable(id, "NONE", "h2", "处理人乙",
                    "20261124100200", LOGIN));
            assertEquals(1, mapper.reassignWritable(id, "h1", "h2", "处理人乙",
                    "20261124100300", LOGIN));
            PerfAppeal after = mapper.findById("PERF_APPEAL", id);
            assertEquals("h2", after.getResolverkey());
            assertEquals("处理人乙", after.getResolvername());
            assertEquals(PerfAppealConstants.WORKGUARD_ON, after.getWorkguard(), "改派不释放修改通道");
            session.rollback();
        }
    }

    @Test
    void cancelPendingAndCancelWritableFollowDifferentPaths() throws SQLException {
        String pendingId = itId("AS05");
        insertAppeal(pendingId, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN);
        String handlingId = itId("AS06");
        //2/3 态单带草稿编辑版本 2，作废后必须 +1 且 WORKGUARD 释放
        insertAppeal(handlingId, PerfAppealConstants.ASTATE_HANDLING,
                PerfAppealConstants.SOURCE_SELF, PerfAppealConstants.WORKGUARD_ON, LOGIN, 2);
        try (SqlSession session = openSession()) {
            PerfAppealMapper mapper = session.getMapper(PerfAppealMapper.class);
            assertEquals(1, mapper.cancelPending(pendingId, PerfAppealConstants.CANCEL_SOURCE_DESK,
                    "无需受理", "20261124100000", LOGIN));
            PerfAppeal pendingAfter = mapper.findById("PERF_APPEAL", pendingId);
            assertEquals(PerfAppealConstants.ASTATE_TERMINATED, pendingAfter.getAstate());
            assertEquals(PerfAppealConstants.CANCEL_SOURCE_DESK, pendingAfter.getCancelsource());
            assertEquals("无需受理", pendingAfter.getCancelreason());
            //1 态简路径不动 DRAFTEDITREV（默认 0）
            assertEquals(0, pendingAfter.getDrafteditrev());
            //双击幂等：终态不再匹配 1 态谓词
            assertEquals(0, mapper.cancelPending(pendingId, PerfAppealConstants.CANCEL_SOURCE_DESK,
                    "再来一次", "20261124100100", LOGIN));

            assertEquals(1, mapper.cancelWritable(handlingId, PerfAppealConstants.CANCEL_SOURCE_DESK,
                    "员工撤诉", "20261124100200", LOGIN));
            PerfAppeal handlingAfter = mapper.findById("PERF_APPEAL", handlingId);
            assertEquals(PerfAppealConstants.ASTATE_TERMINATED, handlingAfter.getAstate());
            assertNull(handlingAfter.getWorkguard(), "作废释放修改通道，排队单可补占");
            assertNull(handlingAfter.getDraftmetajson());
            assertNull(handlingAfter.getDrafttime());
            assertEquals(3, handlingAfter.getDrafteditrev(), "2/3 态作废 DRAFTEDITREV 必须 +1");
            assertNull(handlingAfter.getFinishtime(), "终止不得写办结时间");
            assertEquals(PerfAppealConstants.NONE, handlingAfter.getVersionid(), "终止不产生版本");
            session.rollback();
        }
    }

    @Test
    void draftChunkTransfersToLogThenScopedDeleteRespectsOwner() throws SQLException {
        String appealId = itId("AS07");
        insertAppeal(appealId, PerfAppealConstants.ASTATE_HANDLING,
                PerfAppealConstants.SOURCE_SELF, PerfAppealConstants.WORKGUARD_ON, LOGIN);
        String snapId = itId("SN01");
        String chunkId = itId("CK01");
        String logId = itId("LG01");
        insertChunk(chunkId, snapId, PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appealId, 1);
        try (SqlSession session = openSession()) {
            PerfRsnapshotChunkMapper chunkMapper = session.getMapper(PerfRsnapshotChunkMapper.class);
            //块属主转移带旧属主谓词：属主已是 LOG 时再转返 0
            assertEquals(1, chunkMapper.reassignOwnerBySnapId(snapId,
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appealId,
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, logId, "20261124100000"));
            assertEquals(0, chunkMapper.reassignOwnerBySnapId(snapId,
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appealId,
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, logId, "20261124100100"));
            List<PerfRsnapshotChunk> moved = chunkMapper.listBySnapId(snapId);
            assertEquals(1, moved.size());
            assertEquals(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, moved.get(0).getOwnerkind());
            assertEquals(logId, moved.get(0).getOwnerid());

            //作用域 GC：旧属主（APPEAL+工单）删不动已转日志的块
            assertEquals(0, chunkMapper.deleteBySnapIdScoped(snapId,
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appealId));
            assertNotNull(chunkMapper.listBySnapId(snapId).stream().findFirst().orElse(null));
            //新属主可删（模拟日志留档清理路径）
            assertEquals(1, chunkMapper.deleteBySnapIdScoped(snapId,
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, logId));
            session.rollback();
        }
    }

    /** 沿 MyBatis 包装因果链找 MySQL 1062 重复键（Duplicate entry）。 */
    private static boolean hasDuplicateEntryCause(Throwable throwable) {
        Throwable cur = throwable;
        while (cur != null) {
            String message = cur.getMessage();
            if (message != null && (message.contains("Duplicate entry") || message.contains("1062"))) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }
}
