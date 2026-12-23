package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.domain.PerfAppeal;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * R3c 真库 IT：办结条件 UPDATE 的库级语义（施工方案 §5.2 第 6 条对撞项）。
 *
 * <p>验证 mock 测不到的东西：①五谓词同句（本人＋2/3 态＋EDITREV）1/0 行分流；
 * ②办结后 ASTATE=4、WORKGUARD/草稿三列 SET NULL、FINISHTIME/RESULT/VERSIONID 落值、EDITREV+1、
 * 处理人保留（历史责任人）、CANCEL 列不动；③终态/1 态谓词不匹配；④双击幂等与 ABA。
 * 完整服务编排（内核重算/全场闸/事件）在 mock 单测覆盖，本类只钉生产 SQL 本身。
 */
class PerfAppealFinishIT extends AbstractPerfIT {

    private static final String NOW = "20261124170000";
    private static final String VERSION_ID = "ITR3A-VER-0000000000000000000001";
    private static final String OPINION = "经核查调整环评得分，重新定档";

    private void seedDraftAndGuard(String id) throws SQLException {
        //基类夹具 RESOLVERKEY 写死 NONE，办结谓词要求属主=登录人；同时铺草稿三列与处理人姓名
        String sql = "UPDATE PERF_APPEAL SET RESOLVERKEY=?, RESOLVERNAME='处理人甲', "
                + "WORKGUARD='1', DRAFTMETAJSON=?, DRAFTREV=3, DRAFTTIME='20261124150000' WHERE ID=?";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, LOGIN);
            ps.setString(2, "{\"schemaVersion\":1}");
            ps.setString(3, id);
            ps.executeUpdate();
        }
    }

    @Test
    void finishAppealClosesAllHandlingColumnsAndBumpsEditRev() throws SQLException {
        String id = itId("FN01");
        insertAppeal(id, PerfAppealConstants.ASTATE_HANDLING,
                PerfAppealConstants.SOURCE_SELF, PerfAppealConstants.WORKGUARD_ON, LOGIN, 2);
        seedDraftAndGuard(id);
        try (SqlSession session = openSession()) {
            PerfAppealMapper mapper = session.getMapper(PerfAppealMapper.class);

            //行锁当前读（锁序第三级），同会话立即拿到本单
            PerfAppeal locked = mapper.lockById(id);
            assertNotNull(locked);
            assertEquals(LOGIN, locked.getResolverkey());

            assertEquals(1, mapper.finishAppeal(id, LOGIN, 2, OPINION, VERSION_ID, NOW, LOGIN));
            PerfAppeal after = mapper.findById("PERF_APPEAL", id);
            assertEquals(PerfAppealConstants.ASTATE_FINISHED, after.getAstate());
            assertEquals(LOGIN, after.getResolverkey(), "处理人保留作历史责任人，不清 RESOLVERKEY");
            assertEquals("处理人甲", after.getResolvername());
            assertNull(after.getWorkguard(), "修改通道必须释放，排队单可补占");
            assertNull(after.getDraftmetajson(), "草稿三列必须清空（块已转 FINISH 日志留档）");
            assertNull(after.getDraftrev());
            assertNull(after.getDrafttime());
            assertEquals(NOW, after.getFinishtime());
            assertEquals(OPINION, after.getResult());
            assertEquals(VERSION_ID, after.getVersionid());
            assertEquals(3, after.getDrafteditrev(), "DRAFTEDITREV 只增不复用");
            assertNull(after.getCanceltime(), "办结不碰终止列");
            assertNull(after.getCancelsource());

            //双击幂等：已是 4 态，谓词不再匹配
            assertEquals(0, mapper.finishAppeal(id, LOGIN, 3, OPINION, VERSION_ID, NOW, LOGIN));
            session.rollback();
        }
        //ABA/他人对撞放新事务；FN02 不占 WORKGUARD（finishAppeal 谓词不看守卫，且 FN01 经 rawConnection
        //自动提交仍占 uk_perf_appeal_work，同 sheet 不能再插守卫单），只转正属主满足 RESOLVERKEY 谓词
        String aba = itId("FN02");
        insertAppeal(aba, PerfAppealConstants.ASTATE_ASSIGNED,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN, 1);
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "UPDATE PERF_APPEAL SET RESOLVERKEY=? WHERE ID=?")) {
            ps.setString(1, LOGIN);
            ps.setString(2, aba);
            ps.executeUpdate();
        }
        try (SqlSession session2 = openSession()) {
            PerfAppealMapper mapper2 = session2.getMapper(PerfAppealMapper.class);
            //ABA：旧编辑版本 0 行
            assertEquals(0, mapper2.finishAppeal(aba, LOGIN, 0, OPINION, VERSION_ID, NOW, LOGIN));
            //他人 0 行
            assertEquals(0, mapper2.finishAppeal(aba, "intruder", 1, OPINION, VERSION_ID, NOW, LOGIN));
            session2.rollback();
        }
    }

    @Test
    void finishAppealRejectsTerminalAndPendingStates() throws SQLException {
        String finished = itId("FN03");
        String terminated = itId("FN04");
        String pending = itId("FN05");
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
            assertEquals(0, mapper.finishAppeal(finished, LOGIN, 1, OPINION, VERSION_ID, NOW, LOGIN));
            assertEquals(0, mapper.finishAppeal(terminated, LOGIN, 1, OPINION, VERSION_ID, NOW, LOGIN));
            assertEquals(0, mapper.finishAppeal(pending, PerfAppealConstants.NONE, 0,
                    OPINION, VERSION_ID, NOW, LOGIN));
            session.rollback();
        }
    }
}
