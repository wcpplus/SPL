package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealMapper;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * R3a 真库 IT 之②：排队位次 SQL（countPendingBefore）真机验证。
 *
 * <p>补网背景：本方法是普通 @Select 字符串（无 &lt;script&gt;），曾误用 XML 实体
 * &amp;lt; 导致真机 BadSqlGrammar（mock 单测 mock 掉 mapper、良构测试只验 script，
 * 两处网都兜不住普通字符串里的实体误用）。故用真库钉死语句本身：
 * 同 sheet 按 (CTIME,ID) 序计数、2/3 态已占通道不参与排队、跨 sheet 隔离、同秒按 ID 兜底。
 */
class PerfAppealQueueIT extends AbstractPerfIT {

    private int countPending(SqlSession session, String sheetId, String ctime, String id) {
        return session.getMapper(PerfAppealMapper.class).countPendingBefore(sheetId, ctime, id);
    }

    @Test
    void queuePositionFollowsCtimeOrderAndExcludesNonPendingAndOtherSheets() throws SQLException {
        String sheet = "ITR3A-SHEET-QUEUE";
        //固定 32 位 ID（ITR3A 前缀 5 + 27 位），同秒用例靠字典序确定性断言
        String id1 = "ITR3A00000000000000000000000001";
        String id2 = "ITR3A00000000000000000000000002";
        String id3 = "ITR3A00000000000000000000000003";
        String idSameSec = "ITR3A00000000000000000000000004";
        String idAssigned = "ITR3A00000000000000000000000005";

        insertOnSheet(id1, sheet, "20261123100000", PerfAppealConstants.ASTATE_PENDING, null);
        insertOnSheet(id2, sheet, "20261123110000", PerfAppealConstants.ASTATE_PENDING, null);
        insertOnSheet(id3, sheet, "20261123120000", PerfAppealConstants.ASTATE_PENDING, null);
        //同秒第四条：ID 字典序最大，(CTIME=,ID<=) 应把 12 点的 id3 与自身都计入
        insertOnSheet(idSameSec, sheet, "20261123120000", PerfAppealConstants.ASTATE_PENDING, null);
        //已分派 2 态（WORKGUARD=1）不参与待受理排队
        insertOnSheet(idAssigned, sheet, "20261123090000",
                PerfAppealConstants.ASTATE_ASSIGNED, PerfAppealConstants.WORKGUARD_ON);
        //另一张 sheet 的同刻单不得计入
        insertOnSheet("ITR3A00000000000000000000000006", "ITR3A-SHEET-OTHER",
                "20261123100000", PerfAppealConstants.ASTATE_PENDING, null);

        try (SqlSession session = openSession()) {
            //排队第 N 位 = countPendingBefore + 1（计数不含自身）
            assertEquals(0, countPending(session, sheet, "20261123100000", id1));
            assertEquals(1, countPending(session, sheet, "20261123110000", id2));
            assertEquals(2, countPending(session, sheet, "20261123120000", id3));
            //同秒按 ID 字典序：idSameSec 前面有 id1/id2/id3 三条，自身排除
            assertEquals(3, countPending(session, sheet, "20261123120000", idSameSec));
            //2 态已分派单不进待受理计数（ASTATE 谓词排除）
            assertEquals(0, countPending(session, sheet, "20261123090000", idAssigned));
            //跨 sheet 隔离：另一张表的单不计入本 sheet
            assertEquals(0, countPending(session, "ITR3A-SHEET-OTHER",
                    "20261123100000", "ITR3A00000000000000000000000006"));
            session.rollback();
        }
    }

    /** 指定 CTIME/状态/守卫的插桩（基类夹具 CTIME 写死，本用例需要可控时刻）。 */
    private void insertOnSheet(String id, String sheetId, String ctime,
                               String astate, String workguard) throws SQLException {
        String sql = "INSERT INTO PERF_APPEAL (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
                + "CYCLEID,SHEETID,OBJKEY,OBJNAME,REASON,SOURCE,ASTATE,RESOLVERKEY,DEADLINE,"
                + "DRAFTEDITREV,VERSIONID,WORKGUARD) VALUES (?,?,?,?,?,?,"
                + "?,?,?,?,?,?,?,?,?,0,'NONE',?)";
        try (var ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, ctime);
            ps.setString(3, ctime);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, "1");
            ps.setString(7, TEST_CYCLE);
            ps.setString(8, sheetId);
            ps.setString(9, LOGIN);
            ps.setString(10, "IT被测人");
            ps.setString(11, "IT 申诉理由");
            ps.setString(12, PerfAppealConstants.SOURCE_SELF);
            ps.setString(13, astate);
            ps.setString(14, "NONE");
            ps.setString(15, "20991231235959");
            ps.setString(16, workguard);
            ps.executeUpdate();
        }
    }
}
