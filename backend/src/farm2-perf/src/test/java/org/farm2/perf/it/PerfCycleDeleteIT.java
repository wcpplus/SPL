package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.archive.PerfArchiveCatalog;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealLogMapper;
import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.dao.PerfAuditMapper;
import org.farm2.perf.dao.PerfCheckinMapper;
import org.farm2.perf.dao.PerfCleanupVerifyMapper;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfPublicMapper;
import org.farm2.perf.dao.PerfRaterListMapper;
import org.farm2.perf.dao.PerfRecalcRetryMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfRsnapshotChunkMapper;
import org.farm2.perf.dao.PerfRversionItemMapper;
import org.farm2.perf.dao.PerfRversionMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R3d 刀2 真库 IT：删周期两场景零残留（详设 §9.10 验收口径）。
 *
 * <p>①校准后强停删除：校准版本（多块 VERSION 快照）＋待人工 RSTATUS=2 与活跃 RSTATUS=1 重算行；
 * ②公示有申诉后强停删除：混态申诉（1/2/3/5）＋APPEAL/LOG 双属主多块快照＋公示名单/共评行/申诉办结版本。
 * 两场景都造 P4 八张基础表代表行，删除走生产 Mapper（真实上线 SQL），复查走生产终检
 * {@link PerfCleanupVerifyMapper} 与 chunk 属主查询，隐蔽残留（多块快照/待人工历史）必须同为零。
 * 服务层删除编排（顺序/门面调用）由 mock 单测守护，本类只钉真库零残留。
 */
class PerfCycleDeleteIT extends AbstractPerfIT {

    private static final String TS = "20261125100000";
    private String currentCycleId;

    @AfterEach
    void cleanCycleScopedTables() throws SQLException {
        if (currentCycleId == null) {
            return;
        }
        //appeal/appeal_log/chunk 由基类按 ITR3A 前缀清；这里清按 CYCLEID 的 17 张表与周期主表
        try (Statement st = rawConnection().createStatement()) {
            for (String table : List.of("PERF_SCORE", "PERF_CHECKIN", "PERF_KEYEVENT", "PERF_DYNITEM",
                    "PERF_ETASK", "PERF_RESOLVE_FAIL", "PERF_RATER_LIST", "PERF_CYCLE_WINDOW",
                    "PERF_RVERSION_ITEM", "PERF_RVERSION", "PERF_RECALC_RETRY", "PERF_APPEAL",
                    "PERF_PUBLIC", "PERF_SHARED_SCORE", "PERF_RRUN", "PERF_INTERVIEW", "PERF_SHEET")) {
                st.executeUpdate("DELETE FROM " + table + " WHERE CYCLEID='" + currentCycleId + "'");
            }
            st.executeUpdate("DELETE FROM PERF_CYCLE WHERE ID='" + currentCycleId + "'");
            //审计含 CYCLEID 为空的反查/全局行，按 ID 前缀＋CYCLEID 双口径清
            st.executeUpdate("DELETE FROM PERF_AUDIT WHERE ID LIKE '" + ID_PREFIX + "%' "
                    + "OR CYCLEID='" + currentCycleId + "'");
        }
    }

    /*--------------------------------- 场景①：校准后强停删除 ---------------------------------*/

    @Test
    void calibrationStoppedCycle_deletesAllToZero() throws SQLException {
        String cycleId = itId("DC1");
        currentCycleId = cycleId;
        String sheetId = itId("DS1");
        seedCycle(cycleId, "8");
        seedCommonTables(cycleId, sheetId);
        List<String> auditIds = seedAuditFixtures(cycleId, sheetId);

        //两个校准版本，每个挂 2 块 VERSION 快照（验多块不残留）＋版本明细
        List<String> versionIds = new ArrayList<>();
        for (int i = 1; i <= 2; i++) {
            String vid = itId("RV" + i);
            versionIds.add(vid);
            seedVersion(cycleId, sheetId, vid, "1", i);
            seedVersionItem(cycleId, sheetId, vid, itId("RI" + i));
            insertChunk(itId("CK" + i + "a"), "snap-v" + i + "-a", "VERSION", vid, 1);
            insertChunk(itId("CK" + i + "b"), "snap-v" + i + "-b", "VERSION", vid, 2);
        }
        //活跃重试行（RSTATUS=1，带 ACTIVEGUARD）＋待人工历史行（RSTATUS=2，ACTIVEGUARD=NULL）
        seedRecalc(cycleId, sheetId, itId("RR1"), "1", sheetId);
        seedRecalc(cycleId, sheetId, itId("RR2"), "2", null);

        try (SqlSession session = openSession()) {
            cascadeDeleteViaProductionMappers(session, cycleId, versionIds, List.of(), List.of());
            assertZeroResidue(session, cycleId, versionIds, List.of());
            session.commit();
        }
        assertCycleGone(cycleId);
        //审计五型：直配/空值反查/OBJID 直配三型清零，他周期/全局目标两型一行不碰
        assertAuditPresent(auditIds.get(0), false);
        assertAuditPresent(auditIds.get(1), false);
        assertAuditPresent(auditIds.get(2), false);
        assertAuditPresent(auditIds.get(3), true);
        assertAuditPresent(auditIds.get(4), true);
    }

    /*--------------------------------- 场景②：公示有申诉后强停删除 ---------------------------------*/

    @Test
    void publicityAppealStoppedCycle_deletesAllToZero() throws SQLException {
        String cycleId = itId("DC2");
        currentCycleId = cycleId;
        String sheetId = itId("DS2");
        seedCycle(cycleId, "8");
        seedCommonTables(cycleId, sheetId);
        List<String> auditIds = seedAuditFixtures(cycleId, sheetId);

        //公示名单＋共评行
        seedPublic(cycleId, sheetId, itId("PB1"));
        seedShared(cycleId, sheetId, itId("SS1"));

        //一个申诉办结版本（SOURCE=2）＋VERSION 块
        List<String> versionIds = new ArrayList<>();
        String vid = itId("RV9");
        versionIds.add(vid);
        seedVersion(cycleId, sheetId, vid, "2", 1);
        seedVersionItem(cycleId, sheetId, vid, itId("RI9"));
        insertChunk(itId("CK9a"), "snap-v9-a", "VERSION", vid, 1);

        //混态申诉：1 待受理/2 待处理/3 处理中/5 已终止，每单一条日志；2/3 态带 APPEAL 草稿块，日志带 LOG 块
        List<String> appealIds = new ArrayList<>();
        List<String> logOwnerIds = new ArrayList<>();
        String[] astates = {PerfAppealConstants.ASTATE_PENDING, PerfAppealConstants.ASTATE_ASSIGNED,
                PerfAppealConstants.ASTATE_HANDLING, PerfAppealConstants.ASTATE_TERMINATED};
        for (int i = 0; i < astates.length; i++) {
            String aid = itId("AP" + i);
            appealIds.add(aid);
            seedAppeal(cycleId, sheetId, aid, astates[i], PerfAppealConstants.SOURCE_SELF);
            String logId = itId("AL" + i);
            logOwnerIds.add(logId);
            seedAppealLog(aid, logId, PerfAppealConstants.LOG_CANCEL);
            if (PerfAppealConstants.WRITABLE_ASTATES.contains(astates[i])) {
                insertChunk(itId("CA" + i), "snap-a" + i, "APPEAL", aid, 1);
            }
            insertChunk(itId("CL" + i), "snap-l" + i, "LOG", logId, 1);
        }
        //待人工重算历史行（最易漏的隐蔽残留）
        seedRecalc(cycleId, sheetId, itId("RR9"), "2", null);

        //R4b 结果规则执行记录（含已发射 2/待人工 3 两态），验终检 17 表零残留
        seedRrun(cycleId, sheetId, itId("RN1"), "2");
        seedRrun(cycleId, sheetId, itId("RN2"), "3");
        //R4F 简化版：分别造确认中与已完成记录，核销级联删除零残留
        seedInterview(cycleId, itId("DIS0"), itId("DIV0"), null);
        seedInterview(cycleId, itId("DIS1"), itId("DIV1"), TS);

        List<String> appealAndLogOwners = new ArrayList<>();
        appealAndLogOwners.addAll(appealIds);
        appealAndLogOwners.addAll(logOwnerIds);

        //第六型：空 CYCLEID＋OBJID=本周期申诉日志 id，走 WithLogs 申诉兜底支应删
        String auditAppealLog = itId("AU6");
        seedAudit(auditAppealLog, null, "APPEAL", logOwnerIds.get(0), "APPEAL_LOG");

        try (SqlSession session = openSession()) {
            cascadeDeleteViaProductionMappers(session, cycleId, versionIds, appealIds, logOwnerIds);
            assertZeroResidue(session, cycleId, versionIds, appealAndLogOwners);
            session.commit();
        }
        assertCycleGone(cycleId);
        assertAuditPresent(auditIds.get(0), false);
        assertAuditPresent(auditIds.get(1), false);
        assertAuditPresent(auditIds.get(2), false);
        assertAuditPresent(auditIds.get(3), true);
        assertAuditPresent(auditIds.get(4), true);
        assertAuditPresent(auditAppealLog, false);
    }

    /*--------------------------------- 删除序列（严格照 PerfCycleServiceImpl.deleteCycle 顺序） ---------------------------------*/

    private void cascadeDeleteViaProductionMappers(SqlSession session, String cycleId,
                                                   List<String> versionIds,
                                                   List<String> appealIds, List<String> logIds) {
        //生产 deleteCycle 状态闸后第一步：审计级联先于全部对象表删除（空 CYCLEID 反查靠对象行还在）
        session.getMapper(PerfAuditMapper.class).deleteCycleScoped(cycleId,
                PerfArchiveCatalog.mybatisAuditPredicateWithLogs());
        session.getMapper(PerfSharedScoreMapper.class).deleteByCycleId(cycleId);
        session.getMapper(PerfScoreMapper.class).deleteByCycleId(cycleId);
        session.getMapper(PerfCheckinMapper.class).deleteByCycleId(cycleId);
        session.getMapper(PerfKeyeventMapper.class).deleteByCycleId(cycleId);
        session.getMapper(PerfDynitemMapper.class).deleteByCycleId(cycleId);
        session.getMapper(PerfEtaskMapper.class).deleteByCycleId(cycleId);
        session.getMapper(PerfResolveFailMapper.class).deleteByCycleId(cycleId);
        session.getMapper(PerfRaterListMapper.class).deleteByCycleId(cycleId);
        session.getMapper(PerfCycleWindowMapper.class).deleteByCycleId(cycleId);

        //结果版本门面：VERSION 属主块→版本明细→版本
        PerfRsnapshotChunkMapper chunkMapper = session.getMapper(PerfRsnapshotChunkMapper.class);
        for (String vid : versionIds) {
            chunkMapper.deleteByOwner("VERSION", vid);
        }
        session.getMapper(PerfRversionItemMapper.class).deleteByCycle(cycleId);
        session.getMapper(PerfRversionMapper.class).deleteByCycle(cycleId);
        //物理删除连待人工历史也清零（deleteAllByCycle，区别于强停的 deleteActiveByCycle）
        session.getMapper(PerfRecalcRetryMapper.class).deleteAllByCycle(cycleId);

        //申诉门面：APPEAL/LOG 属主块→日志→工单
        for (String aid : appealIds) {
            chunkMapper.deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, aid);
        }
        for (String lid : logIds) {
            chunkMapper.deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, lid);
        }
        PerfAppealLogMapper appealLogMapper = session.getMapper(PerfAppealLogMapper.class);
        for (String aid : appealIds) {
            appealLogMapper.deleteByAppeal(aid);
        }
        session.getMapper(PerfAppealMapper.class).deleteByCycleId(cycleId);

        session.getMapper(PerfPublicMapper.class).deleteByCycleId(cycleId);
        //R4b：执行记录与点评面谈记录先于花名册清空（终检 17 表）
        session.getMapper(org.farm2.perf.dao.PerfRrunMapper.class).deleteByCycleId(cycleId);
        session.getMapper(org.farm2.perf.dao.PerfInterviewMapper.class).deleteByCycleId(cycleId);
        session.getMapper(PerfSheetMapper.class).deleteByCycleId(cycleId);
        //生产终检：17 张按 CYCLEID 表必须全 0（在删主表前）
        assertVerifyMapperAllZero(session, cycleId);
        session.getMapper(PerfCycleMapper.class).deleteById("PERF_CYCLE", cycleId);
    }

    private void assertVerifyMapperAllZero(SqlSession session, String cycleId) {
        List<Map<String, Object>> rows = session.getMapper(PerfCleanupVerifyMapper.class)
                .listResidueCounts(cycleId);
        List<String> dirty = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object n = row.containsKey("N") ? row.get("N") : row.get("n");
            Object t = row.containsKey("T") ? row.get("T") : row.get("t");
            if (n instanceof Number num && num.longValue() > 0) {
                dirty.add(t + "=" + num);
            }
        }
        assertTrue(dirty.isEmpty(), "删周期后子表残留：" + dirty);
    }

    private void assertZeroResidue(SqlSession session, String cycleId,
                                   List<String> versionIds, List<String> appealAndLogOwners) {
        assertVerifyMapperAllZero(session, cycleId);
        PerfRsnapshotChunkMapper chunkMapper = session.getMapper(PerfRsnapshotChunkMapper.class);
        if (!versionIds.isEmpty()) {
            assertTrue(chunkMapper.findOwnerIdsByKindsAndOwners(Set.of("VERSION"), versionIds).isEmpty(),
                    "VERSION 属主快照块残留");
        }
        if (!appealAndLogOwners.isEmpty()) {
            assertTrue(chunkMapper.findOwnerIdsByKindsAndOwners(
                    Set.of(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL,
                            PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG),
                    appealAndLogOwners).isEmpty(), "APPEAL/LOG 属主快照块残留");
        }
    }

    private void assertCycleGone(String cycleId) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "SELECT COUNT(1) FROM PERF_CYCLE WHERE ID=?")) {
            ps.setString(1, cycleId);
            try (var rs = ps.executeQuery()) {
                rs.next();
                assertEquals(0, rs.getInt(1));
            }
        }
    }

    /*--------------------------------- 造数 helper（只填 NOT NULL 无默认列） ---------------------------------*/

    /**
     * 审计五型夹具（返回各自行 id，顺序即断言顺序）：
     * ①CYCLEID 直配行 ②空 CYCLEID＋OBJID=本周期 sheet（17 表反查兜底）
     * ③空 CYCLEID＋OBJID=周期 id（谓词 OBJID 直配支）④他周期行（CYCLEID 不匹配）
     * ⑤空 CYCLEID 全局目标行（17 表无 TARGET，反查落空）
     */
    private List<String> seedAuditFixtures(String cycleId, String sheetId) throws SQLException {
        String auditDirect = itId("AU1");
        String auditNullBack = itId("AU2");
        String auditObjCycle = itId("AU3");
        String auditOtherCycle = itId("AU4");
        String auditGlobal = itId("AU5");
        seedAudit(auditDirect, cycleId, "ETASK", itId("ET"), "TASK_SUBMIT");
        seedAudit(auditNullBack, null, "SCORE", sheetId, "SHARED_SCORE_EDIT");
        seedAudit(auditObjCycle, null, "CYCLE", cycleId, "WINDOW_RESCHEDULE");
        String otherCycleId = itId("OC1");
        seedAudit(auditOtherCycle, otherCycleId, "CYCLE", otherCycleId, "START");
        seedAudit(auditGlobal, null, "TARGET", itId("TGT1"), "EDIT");
        return List.of(auditDirect, auditNullBack, auditObjCycle, auditOtherCycle, auditGlobal);
    }

    /** 造一条审计行（只填 NOT NULL 无默认列；cycleId 传 null 模拟升级前 CYCLEID 为空的老记录）。 */
    private void seedAudit(String id, String cycleId, String objtype, String objid, String action)
            throws SQLException {
        String sql = "INSERT INTO PERF_AUDIT (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CUSERNAME,"
                + "OBJTYPE,OBJID,ACTION,OPERKEY,OPERNAME,OPTIME,CYCLEID) "
                + "VALUES (?,?,?,?,?, '1','IT测试人',?,?,?,?, 'IT测试人','" + TS + "',"
                + (cycleId == null ? "NULL" : "?") + ")";
        List<String> args = new ArrayList<>(List.of(
                id, TS, TS, LOGIN, LOGIN, objtype, objid, action, LOGIN));
        if (cycleId != null) {
            args.add(cycleId);
        }
        insert(sql, args);
    }

    private void assertAuditPresent(String id, boolean expected) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "SELECT COUNT(1) FROM PERF_AUDIT WHERE ID=?")) {
            ps.setString(1, id);
            try (var rs = ps.executeQuery()) {
                rs.next();
                assertEquals(expected ? 1 : 0, rs.getInt(1));
            }
        }
    }

    private void seedCycle(String id, String cstate) throws SQLException {
        String sql = "INSERT INTO PERF_CYCLE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
                + "PROJECTID,NAME,BEGINDATE,ENDDATE,CSTATE,ACTIVEGUARD) "
                + "VALUES (?,?,?,?,?, '1', ?, ?, ?, ?, ?, NULL)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, id);
            ps.setString(7, "IT删周期-" + id);
            ps.setString(8, "20261101");
            ps.setString(9, "20261130");
            ps.setString(10, cstate);
            ps.executeUpdate();
        }
    }

    private void seedCommonTables(String cycleId, String sheetId) throws SQLException {
        insert("INSERT INTO PERF_SHEET (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                + "CYCLEID,OBJKEY,OBJNAME) VALUES (?,?,?,?,?,?,?,'1',?,?,?)",
                List.of(sheetId, TS, TS, LOGIN, LOGIN, "IT被测人", "IT被测人",
                        cycleId, sheetId, "IT被测人"));

        insert("INSERT INTO PERF_SCORE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                + "CYCLEID,SHEETID,GROUPID,UNITID,INDKEY,RATERKEY) VALUES (?,?,?,?,?,?,?,'1',?,?,?,?,?,?)",
                List.of(itId("SC"), TS, TS, LOGIN, LOGIN, "IT人", "IT人", cycleId, sheetId, "g1", "u1", "i1", LOGIN));
        insert("INSERT INTO PERF_CHECKIN (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,CONTENT) "
                + "VALUES (?,?,?,?,?,'1',?,?,?)",
                List.of(itId("CI"), TS, TS, LOGIN, LOGIN, cycleId, sheetId, "IT打卡内容"));
        insert("INSERT INTO PERF_KEYEVENT (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                + "EVENTDATE,POLARITY,CONTENT) VALUES (?,?,?,?,?,'1',?,?,'20261110','1',?)",
                List.of(itId("KE"), TS, TS, LOGIN, LOGIN, cycleId, sheetId, "IT关键事件"));
        insert("INSERT INTO PERF_DYNITEM (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                + "GROUPID,INDKEY,SORTCODE) VALUES (?,?,?,?,?,'1',?,?,?,?,'10')",
                List.of(itId("DI"), TS, TS, LOGIN, LOGIN, cycleId, sheetId, "g1", "i-dyn"));
        insert("INSERT INTO PERF_ETASK (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                + "CYCLEID,SHEETID,GROUPID,UNITID,RATERKEY,RATERNAME) VALUES (?,?,?,?,?,?,?,'1',?,?,?,?,?,?)",
                List.of(itId("ET"), TS, TS, LOGIN, LOGIN, "评价人", "评价人", cycleId, sheetId, "g1", "u1", LOGIN, "评价人"));
        insert("INSERT INTO PERF_RESOLVE_FAIL (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                + "GROUPID,UNITID,EVALTYPE,FAILTYPE) VALUES (?,?,?,?,?,'1',?,?,?,?,?,?)",
                List.of(itId("RF"), TS, TS, LOGIN, LOGIN, cycleId, sheetId, "g1", "u1", "1", "1"));
        insert("INSERT INTO PERF_RATER_LIST (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                + "RATERGROUPID,CANDIDATEKEY,CANDNAME) VALUES (?,?,?,?,?,'1',?,?,?,?,?)",
                List.of(itId("RL"), TS, TS, LOGIN, LOGIN, cycleId, sheetId, "rg1", LOGIN, "候选人"));
        insert("INSERT INTO PERF_CYCLE_WINDOW (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,"
                + "UNITID,GROUPID,WINBEGIN,WINEND) VALUES (?,?,?,?,?,'1',?,?,?,?,?)",
                List.of(itId("CW"), TS, TS, LOGIN, LOGIN, cycleId, "u1", "g1", "20261101000000", "20261130235959"));
    }

    private void seedVersion(String cycleId, String sheetId, String vid, String source, int versionNo)
            throws SQLException {
        insert("INSERT INTO PERF_RVERSION (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                + "SOURCE,VERSIONNO,RESULTREV,CONFHASH,EXTHASH) VALUES (?,?,?,?,?,'1',?,?,?,?, '1', ?,?)",
                List.of(vid, TS, TS, LOGIN, LOGIN, cycleId, sheetId, source,
                        String.valueOf(versionNo), "hash-conf", "hash-ext"));
    }

    private void seedVersionItem(String cycleId, String sheetId, String vid, String itemId) throws SQLException {
        insert("INSERT INTO PERF_RVERSION_ITEM (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,VERSIONID,"
                + "CYCLEID,SHEETID,OBJNAME,IMPACTTYPE) VALUES (?,?,?,?,?,'1',?,?,?,?,'1')",
                List.of(itemId, TS, TS, LOGIN, LOGIN, vid, cycleId, sheetId, "IT被测人"));
    }

    private void seedRecalc(String cycleId, String sheetId, String id, String rstatus, String activeGuard)
            throws SQLException {
        String sql = "INSERT INTO PERF_RECALC_RETRY (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,SHEETID,"
                + "CYCLEID,NEXTRETRYTIME,RSTATUS,ACTIVEGUARD) VALUES (?,?,?,?,?,'1',?,?,?,?,"
                + (activeGuard == null ? "NULL" : "?") + ")";
        List<String> args = new ArrayList<>(List.of(id, TS, TS, LOGIN, LOGIN, sheetId, cycleId, TS, rstatus));
        if (activeGuard != null) {
            args.add(activeGuard);
        }
        insert(sql, args);
    }

    private void seedAppeal(String cycleId, String sheetId, String id, String astate, String source)
            throws SQLException {
        insert("INSERT INTO PERF_APPEAL (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,OBJKEY,"
                + "OBJNAME,REASON,SOURCE,CONTACTWAY,ASTATE,RESOLVERKEY,DEADLINE) "
                + "VALUES (?,?,?,?,?,'1',?,?,?,?,'IT申诉理由',?,'SELF',?, 'NONE','20991231235959')",
                List.of(id, TS, TS, LOGIN, LOGIN, cycleId, sheetId, LOGIN, "IT被测人", source, astate));
    }

    private void seedAppealLog(String appealId, String logId, String action) throws SQLException {
        insert("INSERT INTO PERF_APPEAL_LOG (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,APPEALID,ACTION,"
                + "FROMKEY,TOKEY) VALUES (?,?,?,?,?,'1',?,?,'NONE','NONE')",
                List.of(logId, TS, TS, LOGIN, LOGIN, appealId, action));
    }

    private void seedPublic(String cycleId, String sheetId, String id) throws SQLException {
        insert("INSERT INTO PERF_PUBLIC (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,OBJKEY,"
                + "OBJNAME,ORGID) VALUES (?,?,?,?,?,'1',?,?,?,?,'NONE')",
                List.of(id, TS, TS, LOGIN, LOGIN, cycleId, sheetId, LOGIN, "IT被测人"));
    }

    private void seedShared(String cycleId, String sheetId, String id) throws SQLException {
        insert("INSERT INTO PERF_SHARED_SCORE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                + "CYCLEID,SHEETID,GROUPID,INDKEY) VALUES (?,?,?,?,?,?,?,'1',?,?,?,?)",
                List.of(id, TS, TS, LOGIN, LOGIN, "IT人", "IT人", cycleId, sheetId, "g1", "i-shared"));
    }

    /** R4b 结果规则执行记录（rstate 2 已发射/3 待人工等），验删周期 17 表零残留。 */
    private void seedRrun(String cycleId, String sheetId, String id, String rstate) throws SQLException {
        insert("INSERT INTO PERF_RRUN (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,RULEID,CYCLEID,SHEETID,"
                + "EXECKEY,ACTIONTYPE,RSTATE,ATTEMPTS) VALUES (?,?,?,?,?,'1',?,?,?,?,?,?,0)",
                List.of(id, TS, TS, LOGIN, LOGIN, itId("RULE"), cycleId, sheetId,
                        "EXEC-" + id, "PERF_RESULT.HONOR", rstate));
    }

    /** P6-8 单方版点评面谈记录；finishTime=null 走不带完成时间列的 INSERT。 */
    private void seedInterview(String cycleId, String sheetId, String id, String finishTime)
            throws SQLException {
        if (finishTime == null) {
            insert("INSERT INTO PERF_INTERVIEW (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                            + "CONTENTREV,RATERSIGN) "
                            + "VALUES (?,?,?,?,?,'1',?,?,0,'0')",
                    List.of(id, TS, TS, LOGIN, LOGIN, cycleId, sheetId));
        } else {
            insert("INSERT INTO PERF_INTERVIEW (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                            + "CONTENTREV,RATERSIGN,FINISHTIME) "
                            + "VALUES (?,?,?,?,?,'1',?,?,0,'1',?)",
                    List.of(id, TS, TS, LOGIN, LOGIN, cycleId, sheetId, finishTime));
        }
    }

    /** 通用可变参数插入：SQL 内 ? 数必须与 args 等长。 */
    private void insert(String sql, List<String> args) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            for (int i = 0; i < args.size(); i++) {
                ps.setString(i + 1, args.get(i));
            }
            ps.executeUpdate();
        }
    }
}
