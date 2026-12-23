package org.farm2.perf.it;

import com.alibaba.fastjson2.JSON;
import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.dao.PerfRrunDao;
import org.farm2.perf.dao.PerfRrunMapper;
import org.farm2.perf.dao.PerfRuleHistoryMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.service.impl.ConfSnapshotParser;
import org.farm2.perf.service.impl.PerfRuleRunService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R4b 百人发布基准（详设 §13.2/方案 §6.1.6）：100 人规模下，一次发布同事务的
 * 历史骨架查询 + 逐人求值 + perf_rrun 落库端到端耗时，给 R4c 派发是否需要异步化提供数据。
 *
 * <p>不起 Spring：手工 new Service 并把原生 MyBatis Mapper 反射注入 Dao（SuperMapper 方法在原生
 * SqlSession 下可用，PerfCycleDeleteIT 已验证）；纯函数求值无 IO，主要成本是 history 单查询与逐条 insert。
 * 阈值刻意宽松防 CI 抖动，真实价值在打印的实测毫秒数与 rrun 落库条数正确性。
 */
class PerfRuleRunBenchmarkIT extends AbstractPerfIT {

    private static final String PREFIX = "ITR4A";
    private static final String TS = "20261125100000";
    private static final String PROJECT = "ITR4A-BENCH";
    private static final int PEOPLE = 100;
    /** 端到端宽松上限（ms）：1 次 history 查询 + 100 次查键 + 100 次 insert，CI 机械盘留足余量 */
    private static final long BUDGET_MS = 15_000L;

    private String currentCycleId;

    @AfterEach
    void clean() throws SQLException {
        try (Statement st = rawConnection().createStatement()) {
            st.executeUpdate("DELETE FROM PERF_RRUN WHERE ID LIKE '" + PREFIX + "%' OR CYCLEID LIKE '" + PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_SHEET WHERE CYCLEID LIKE '" + PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_CYCLE WHERE ID LIKE '" + PREFIX + "%'");
        }
    }

    private String r4Id(String suffix) {
        String raw = UUID.randomUUID().toString().replace("-", "");
        return PREFIX + raw.substring(0, 27 - suffix.length()) + suffix;
    }

    @Test
    void hundredPeople_publishRuleRunsWithinBudget() throws SQLException {
        currentCycleId = r4Id("BENCH-CUR");
        String historyCycleId = r4Id("BENCH-HIS");
        String confJson = buildConfJson();
        seedCycle(historyCycleId, "7", "20251231", "20260105120000", null);
        seedCycle(currentCycleId, "6", "20260331", "20260405120000", confJson);
        //历史周期 100 人全部有效参与且得 A；当前周期 100 人发布后 SSTATE=7 得 A
        batchSeedSheets(historyCycleId, "7");
        batchSeedSheets(currentCycleId, "7");

        long start = System.currentTimeMillis();
        int created;
        try (SqlSession session = openSession()) {
            PerfRuleRunService service = assembleService(session);
            PerfCycle current = session.getMapper(org.farm2.perf.dao.PerfCycleMapper.class)
                    .findById("PERF_CYCLE", currentCycleId);
            created = service.generateForCycle(current);
            session.commit();
        }
        long elapsed = System.currentTimeMillis() - start;

        //当次规则 grade=A，100 人全部命中 → 100 条待发射 rrun
        assertEquals(PEOPLE, created, "百人当次规则应全部命中并落库");
        assertEquals(PEOPLE, countRrun(currentCycleId), "rrun 物理落库条数");
        assertTrue(elapsed < BUDGET_MS,
                "百人发布求值+落库耗时 " + elapsed + "ms 超预算 " + BUDGET_MS + "ms，R4c 需评估异步化");
        //留痕：failsafe 输出可见实测值
        System.out.println("[R4b 百人基准] people=" + PEOPLE + " rrun=" + created
                + " 端到端耗时=" + elapsed + "ms（预算 " + BUDGET_MS + "ms）");
    }

    private PerfRuleRunService assembleService(SqlSession session) {
        PerfRrunMapper rrunMapper = session.getMapper(PerfRrunMapper.class);
        PerfSheetMapper sheetMapper = session.getMapper(PerfSheetMapper.class);
        PerfRuleHistoryMapper historyMapper = session.getMapper(PerfRuleHistoryMapper.class);

        PerfRrunDao rrunDao = new PerfRrunDao();
        ReflectionTestUtils.setField(rrunDao, "perfRrunMapper", rrunMapper);
        PerfSheetDao sheetDao = new PerfSheetDao();
        ReflectionTestUtils.setField(sheetDao, "perfSheetMapper", sheetMapper);
        return new PerfRuleRunService(historyMapper, rrunDao, sheetDao, new ConfSnapshotParser());
    }

    private String buildConfJson() {
        ConfSnapshot snapshot = new ConfSnapshot();
        snapshot.setVersion(4);
        ConfSnapshot.Project project = new ConfSnapshot.Project();
        project.setId(PROJECT);
        project.setNoGrade(false);
        snapshot.setProject(project);
        ConfSnapshot.ResultRule rule = new ConfSnapshot.ResultRule();
        rule.setId("bench-rule");
        rule.setGrade("A");
        rule.setTriggerType("1");
        rule.setTrigNum(null);
        rule.setActionType("PERF_RESULT.HONOR");
        rule.setSortCode(1);
        snapshot.setRrules(List.of(rule));
        return JSON.toJSONString(snapshot);
    }

    private void seedCycle(String id, String cstate, String endDate, String publishTime, String confJson)
            throws SQLException {
        String sql = "INSERT INTO PERF_CYCLE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PROJECTID,NAME,"
                + "BEGINDATE,ENDDATE,CSTATE,PUBLISHTIME,CONFJSON,ACTIVEGUARD) "
                + "VALUES (?,?,?,?,?,'1',?,?,?,?,?,?,?,NULL)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, PROJECT);
            ps.setString(7, "IT基准-" + id);
            ps.setString(8, "20250101");
            ps.setString(9, endDate);
            ps.setString(10, cstate);
            ps.setString(11, publishTime);
            ps.setString(12, confJson);
            ps.executeUpdate();
        }
    }

    private void batchSeedSheets(String cycleId, String sstate) throws SQLException {
        String sql = "INSERT INTO PERF_SHEET (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                + "CYCLEID,OBJKEY,OBJNAME,SSTATE,EXEMPTTYPE,GRADE,RESULTJSON) "
                + "VALUES (?,?,?,?,?,?,?,'1',?,?,?,?,'0','A',?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            for (int i = 0; i < PEOPLE; i++) {
                String objkey = String.format("bench-%s-%03d", cycleId.substring(cycleId.length() - 6), i);
                ps.setString(1, r4Id("BS" + i));
                ps.setString(2, TS);
                ps.setString(3, TS);
                ps.setString(4, LOGIN);
                ps.setString(5, LOGIN);
                ps.setString(6, "IT人");
                ps.setString(7, "IT人");
                ps.setString(8, cycleId);
                ps.setString(9, objkey);
                ps.setString(10, "IT人" + i);
                ps.setString(11, sstate);
                ps.setString(12, "{\"resigned\":false,\"expectedResult\":true}");
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private int countRrun(String cycleId) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "SELECT COUNT(1) FROM PERF_RRUN WHERE CYCLEID=?")) {
            ps.setString(1, cycleId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}
