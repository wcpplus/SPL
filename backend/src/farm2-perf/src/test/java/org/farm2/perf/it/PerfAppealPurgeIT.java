package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealLogMapper;
import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.dao.PerfRsnapshotChunkMapper;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * R3b 物理删除级联真库 IT（点码 133 perfAppeal.purge 的数据层语句）。
 *
 * <p>不起 Spring，直接验证生产 Mapper 的删除路径：工单物理删（SuperMapper.deleteById）、
 * 日志级联删（deleteByAppeal）、快照块按 APPEAL/LOG 双属主清理。
 * 服务层状态硬校（仅 1/5 态）由 mock 单测覆盖；本 IT 只验真库 SQL 语义与零残留。
 */
class PerfAppealPurgeIT extends AbstractPerfIT {

    @Test
    void purgeDeletesAppealLogsAndBothOwnerKindsOfChunks() throws SQLException {
        String appealId = itId("PG01");
        String logId = itId("LG01");
        String snapAppeal = itId("SNA1");
        String snapLog = itId("SNL1");
        insertAppeal(appealId, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN);
        insertLog(logId, appealId);
        insertChunk(itId("CKA1"), snapAppeal,
                PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appealId, 1);
        insertChunk(itId("CKL1"), snapLog,
                PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, logId, 1);
        try (SqlSession session = openSession()) {
            PerfAppealMapper appealMapper = session.getMapper(PerfAppealMapper.class);
            PerfAppealLogMapper logMapper = session.getMapper(PerfAppealLogMapper.class);
            PerfRsnapshotChunkMapper chunkMapper = session.getMapper(PerfRsnapshotChunkMapper.class);

            assertEquals(1, chunkMapper.deleteByOwner(
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appealId));
            assertEquals(1, chunkMapper.deleteByOwner(
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, logId));
            assertEquals(1, logMapper.deleteByAppeal(appealId));
            appealMapper.deleteById("PERF_APPEAL", appealId);
            session.commit();

            assertNull(appealMapper.findById("PERF_APPEAL", appealId));
            assertEquals(0, logMapper.listByAppeal(appealId).size());
            assertEquals(0, chunkMapper.listBySnapId(snapAppeal).size());
            assertEquals(0, chunkMapper.listBySnapId(snapLog).size());
            session.rollback();
        }
    }

    /** 最小日志行（物理删级联目标）。 */
    private void insertLog(String id, String appealId) throws SQLException {
        String sql = "INSERT INTO PERF_APPEAL_LOG (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
                + "APPEALID,ACTION,FROMKEY,TOKEY) VALUES (?,?,?,?,?,'1',?,?,'NONE','NONE')";
        try (java.sql.PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, "20261124100000");
            ps.setString(3, "20261124100000");
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, appealId);
            ps.setString(7, PerfAppealConstants.LOG_CREATE);
            ps.executeUpdate();
        }
    }
}
