package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.domain.PerfAppeal;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * R3c 真库 IT：退回受理条件 UPDATE 的库级语义（施工方案 §5.3 对撞项）。
 *
 * <p>验证 mock 测不到的东西：①四谓词同句（本人＋2/3 态＋EDITREV）1/0 行分流；
 * ②退回后 ASTATE=1、RESOLVERKEY=NONE、RESOLVERNAME/WORKGUARD/草稿三列全部 SET NULL、EDITREV+1；
 * ③终态/1 态谓词不匹配；④双击幂等。
 */
class PerfAppealReturnIT extends AbstractPerfIT {

    private static final String NOW = "20261124160000";

    private void seedDraftColumns(String id) throws SQLException {
        //基类夹具 RESOLVERKEY 写死 NONE，退回谓词要求属主=登录人，先转正属主并铺草稿列
        String sql = "UPDATE PERF_APPEAL SET RESOLVERKEY=?, DRAFTMETAJSON=?, DRAFTREV=3, "
                + "DRAFTTIME=?, RESOLVERNAME='处理人甲' WHERE ID=?";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, LOGIN);
            ps.setString(2, "{\"schemaVersion\":1}");
            ps.setString(3, "20261124150000");
            ps.setString(4, id);
            ps.executeUpdate();
        }
    }

    @Test
    void returnToPendingClearsChannelAndDraftAndBumpsEditRev() throws SQLException {
        String id = itId("RT01");
        insertAppeal(id, PerfAppealConstants.ASTATE_HANDLING,
                PerfAppealConstants.SOURCE_SELF, PerfAppealConstants.WORKGUARD_ON, LOGIN, 2);
        seedDraftColumns(id);
        try (SqlSession session = openSession()) {
            PerfAppealMapper mapper = session.getMapper(PerfAppealMapper.class);

            assertEquals(1, mapper.returnToPending(id, LOGIN, 2, NOW, LOGIN));
            PerfAppeal after = mapper.findById("PERF_APPEAL", id);
            assertEquals(PerfAppealConstants.ASTATE_PENDING, after.getAstate());
            assertEquals(PerfAppealConstants.NONE, after.getResolverkey());
            assertNull(after.getResolvername(), "处理人姓名必须清空");
            assertNull(after.getWorkguard(), "修改通道必须释放，排队单可补占");
            assertNull(after.getDraftmetajson());
            assertNull(after.getDraftrev());
            assertNull(after.getDrafttime());
            assertEquals(3, after.getDrafteditrev(), "DRAFTEDITREV 只增不复用");
            assertNull(after.getFinishtime(), "退回不是办结，FINISHTIME 保持空");
            assertEquals(PerfAppealConstants.NONE, after.getVersionid(), "退回不产生版本");

            //双击幂等：已是 1 态且 RESOLVERKEY=NONE，谓词不再匹配
            assertEquals(0, mapper.returnToPending(id, LOGIN, 3, NOW, LOGIN));
            //ABA：旧编辑版本 0 行
            assertEquals(0, mapper.returnToPending(id, LOGIN, 2, NOW, LOGIN));
            //他人 0 行
            assertEquals(0, mapper.returnToPending(id, "intruder", 3, NOW, "intruder"));
            session.rollback();
        }
    }

    @Test
    void returnToPendingRejectsTerminalAndPendingStates() throws SQLException {
        String finished = itId("RT02");
        String terminated = itId("RT03");
        String pending = itId("RT04");
        insertAppeal(finished, PerfAppealConstants.ASTATE_FINISHED,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN, 1);
        insertAppeal(terminated, PerfAppealConstants.ASTATE_TERMINATED,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN, 1);
        insertAppeal(pending, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.SOURCE_SELF, null, PerfAppealConstants.NONE, 0);
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "UPDATE PERF_APPEAL SET RESOLVERKEY=? WHERE ID IN (?,?)")) {
            ps.setString(1, LOGIN);
            ps.setString(2, finished);
            ps.setString(3, terminated);
            ps.executeUpdate();
        }
        try (SqlSession session = openSession()) {
            PerfAppealMapper mapper = session.getMapper(PerfAppealMapper.class);
            assertEquals(0, mapper.returnToPending(finished, LOGIN, 1, NOW, LOGIN));
            assertEquals(0, mapper.returnToPending(terminated, LOGIN, 1, NOW, LOGIN));
            assertEquals(0, mapper.returnToPending(pending, PerfAppealConstants.NONE, 0, NOW, LOGIN));
            session.rollback();
        }
    }
}
