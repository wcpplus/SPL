package org.farm2.perf.it;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R3a 首批真库 IT 之①：uk_perf_appeal_work(SHEETID,WORKGUARD) 的多 NULL 共存语义。
 *
 * <p>这是 InnoDB 独有行为、mock/H2 无法证明的关键设计：同考核表多条 1 态排队单
 * （WORKGUARD=NULL）必须共存，而同时仅允许一条 WORKGUARD='1' 进 2/3 修改通道；
 * 守卫互斥按 SHEETID 隔离，不同考核表互不影响。
 */
class PerfAppealWorkGuardIT extends AbstractPerfIT {

    @Test
    void multipleNullGuardsCoexistButOnlyOneActiveGuardPerSheet() throws SQLException {
        String sheet = "ITR3A-SHEET-WG";
        //三条排队单（ASTATE=1，WORKGUARD=NULL）：全部插入成功，证明多 NULL 不互斥
        for (int i = 1; i <= 3; i++) {
            String id = itId("WG0" + i);
            insertAppealOnSheet(id, sheet, "1", "1", null, LOGIN);
            assertEquals(1, countAppeals(id));
        }

        //第一条占守卫的单成功
        String firstGuard = itId("WG10");
        insertAppealOnSheet(firstGuard, sheet, "2", "1", "1", LOGIN);

        //同 sheet 第二条守卫单必须被 uk 拒绝
        String secondGuard = itId("WG11");
        SQLException error = assertThrows(SQLException.class,
                () -> insertAppealOnSheet(secondGuard, sheet, "2", "1", "1", LOGIN));
        assertTrue(error.getMessage().contains("uk_perf_appeal_work")
                        || error.getErrorCode() == 1062,
                "应撞 uk_perf_appeal_work，实际：" + error.getMessage());
        assertEquals(0, countAppeals(secondGuard), "撞键回滚后不得留行");

        //不同 sheet 的守卫单不受影响
        String otherSheetGuard = itId("WG12");
        insertAppealOnSheet(otherSheetGuard, "ITR3A-SHEET-OTHER", "2", "1", "1", LOGIN);
        assertEquals(1, countAppeals(otherSheetGuard));
    }

    /** 夹具插桩：允许指定 sheetId，其余列走基类默认口径。 */
    private void insertAppealOnSheet(String id, String sheetId, String astate,
                                     String source, String workguard, String objkey) throws SQLException {
        String sql = "INSERT INTO PERF_APPEAL (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
                + "CYCLEID,SHEETID,OBJKEY,OBJNAME,REASON,SOURCE,ASTATE,RESOLVERKEY,DEADLINE,"
                + "DRAFTEDITREV,VERSIONID,WORKGUARD) VALUES (?,?,?,?,?,?,"
                + "?,?,?,?,?,?,?,?,?,0,'NONE',?)";
        try (var ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, "20261123100000");
            ps.setString(3, "20261123100000");
            ps.setString(4, objkey);
            ps.setString(5, objkey);
            ps.setString(6, "1");
            ps.setString(7, TEST_CYCLE);
            ps.setString(8, sheetId);
            ps.setString(9, objkey);
            ps.setString(10, "IT被测人");
            ps.setString(11, "IT 申诉理由");
            ps.setString(12, source);
            ps.setString(13, astate);
            ps.setString(14, "NONE");
            ps.setString(15, "20991231235959");
            ps.setString(16, workguard);
            ps.executeUpdate();
        }
    }
}
