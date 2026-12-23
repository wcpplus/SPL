package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.domain.PerfAppeal;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * R3a 首批真库 IT 之③（创建 vs 强停对撞的创建/撤回侧）：本人撤回条件 UPDATE 四谓词真库验证。
 *
 * <p>{@link PerfAppealMapper#withdrawSelf} 的 SQL 经原生 MyBatis 加载生产接口执行，
 * 验证 1 态+SOURCE=1+本人三谓词同时满足才翻转 ASTATE=5/CANCELSOURCE=SELF，
 * 任一不满足返 0 行——这是撤回与强停/作废并发时的最后一道库级防线。
 * 强停半（lock-first 扫描）随 R3d 同批补齐。
 */
class PerfAppealWithdrawIT extends AbstractPerfIT {

    private int withdraw(SqlSession session, String id, String login) {
        return session.getMapper(PerfAppealMapper.class)
                .withdrawSelf(id, login, "20261123110000", login);
    }

    @Test
    void withdrawSelfFlipsOnlyMatchingRowAndIsIdempotent() throws SQLException {
        //主用例：本人 1 态自提单，条件更新成功并落终止三列
        String mine = itId("WD01");
        insertAppeal(mine, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.SOURCE_SELF, null, LOGIN);
        try (SqlSession session = openSession()) {
            assertEquals(1, withdraw(session, mine, LOGIN));
            session.commit();

            PerfAppeal after = session.getMapper(PerfAppealMapper.class).findById("PERF_APPEAL", mine);
            assertEquals(PerfAppealConstants.ASTATE_TERMINATED, after.getAstate());
            assertEquals(PerfAppealConstants.CANCEL_SOURCE_SELF, after.getCancelsource());
            assertEquals("20261123110000", after.getCanceltime());
            assertNull(after.getWorkguard());
            assertNull(after.getFinishtime(), "终止不得写办结时间");
            assertEquals(PerfAppealConstants.NONE, after.getVersionid(), "终止不得产生版本");

            //双击幂等：终态不再匹配谓词，返 0
            assertEquals(0, withdraw(session, mine, LOGIN));
            session.rollback();
        }

        //代登记单（SOURCE=2）本人不可撤
        String proxy = itId("WD02");
        insertAppeal(proxy, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.SOURCE_PROXY, null, LOGIN);
        try (SqlSession session = openSession()) {
            assertEquals(0, withdraw(session, proxy, LOGIN));
            session.rollback();
        }

        //非本人不可撤
        String others = itId("WD03");
        insertAppeal(others, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.SOURCE_SELF, null, "someone-else");
        try (SqlSession session = openSession()) {
            assertEquals(0, withdraw(session, others, LOGIN));
            session.rollback();
        }

        //已分派 2 态不可撤
        String assigned = itId("WD04");
        insertAppeal(assigned, PerfAppealConstants.ASTATE_ASSIGNED,
                PerfAppealConstants.SOURCE_SELF, PerfAppealConstants.WORKGUARD_ON, LOGIN);
        try (SqlSession session = openSession()) {
            assertEquals(0, withdraw(session, assigned, LOGIN));
            session.rollback();
        }
    }
}
