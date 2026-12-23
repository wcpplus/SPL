package org.farm2.perf.it;

import com.alibaba.fastjson2.JSON;
import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.analysis.dao.PerfAnalysisMapper;
import org.farm2.perf.analysis.dto.PerfAnalysisQueryRows;
import org.farm2.perf.service.impl.GradeTreeParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** P6-3 第 1 刀真库验证：只执行生产 Mapper；专用 ITP63 前缀，测后物理清理。 */
class PerfAnalysisIT extends AbstractPerfIT {
    private static final String PREFIX = "ITP63";
    private static final String PROJECT = "ITP63-PROJECT";
    private static final String TS = "20261129120000";

    @AfterEach
    void cleanFixtures() throws SQLException {
        try (Statement st = rawConnection().createStatement()) {
            st.executeUpdate("DELETE FROM PERF_RVERSION_ITEM WHERE CYCLEID LIKE 'ITP63%'");
            st.executeUpdate("DELETE FROM PERF_RVERSION WHERE CYCLEID LIKE 'ITP63%'");
            st.executeUpdate("DELETE FROM PERF_SHEET WHERE CYCLEID LIKE 'ITP63%'");
            st.executeUpdate("DELETE FROM PERF_CYCLE WHERE ID LIKE 'ITP63%'");
        }
    }

    @Test
    void cycleAggregates_coverParticipantStatesAndKeepPublishedSequence() throws SQLException {
        String previous = p63Id("PREV");
        String current = p63Id("CUR");
        String unpublished = p63Id("DRAFT");
        seedCycle(previous, "20251231", "20260105120000", "7");
        seedCycle(current, "20261231", "20270105120000", "7");
        seedCycle(unpublished, "20271231", null, "6");
        seedSheet(p63Id("S7"), current, "正常7", "7", "0", "A",
                new BigDecimal("80"), "ORG-A", "历史机构A", "{\"resigned\":false}");
        seedSheet(p63Id("S8"), current, "正常8", "8", "0", "B",
                new BigDecimal("90"), "ORG-A", "历史机构A", "{\"resigned\":false}");
        seedSheet(p63Id("S9"), current, "特殊9", "9", "1", null,
                null, "ORG-B", "历史机构B", null);
        seedSheet(p63Id("SR"), current, "冻结离职", "7", "0", "A",
                new BigDecimal("100"), "ORG-A", "历史机构A", "{\"resigned\":true}");
        seedSheet(p63Id("SP"), current, "未完成", "5", "0", "A",
                new BigDecimal("70"), "ORG-A", "历史机构A", "{\"resigned\":false}");

        try (SqlSession session = openSession()) {
            List<PerfAnalysisQueryRows.CycleAggregate> rows = session.getMapper(PerfAnalysisMapper.class)
                    .aggregatePublishedCycles(PROJECT);
            assertEquals(2, rows.size(), "未发布周期不得进入历史骨架");
            assertEquals(previous, rows.get(0).getCycleId());
            PerfAnalysisQueryRows.CycleAggregate row = rows.get(1);
            assertEquals(current, row.getCycleId());
            assertEquals(3, row.getParticipantCount(), "正常7/8+特殊9，排除冻结离职和未完成");
            assertEquals(2, row.getGradedCount());
            assertEquals(2, row.getScoreCount());
            assertEquals(1, row.getSpecialCount());
            assertEquals(0, new BigDecimal("170").compareTo(row.getScoreSum()));
            assertEquals("false", row.getNoGradeFlag());
            assertEquals(3, GradeTreeParser.parse(row.getGradeJson()).getGrades().size(),
                    "窄快照提取必须解开内层 gradeJson，而不是返回编码后的字符串");
            assertEquals(0, rows.get(0).getParticipantCount(), "无参与人的已发布空周期仍须保留");
            assertEquals(2, session.getMapper(PerfAnalysisMapper.class)
                    .aggregatePublishedGradeCounts(PROJECT).stream()
                    .mapToLong(PerfAnalysisQueryRows.CycleGradeCount::getCount).sum());
            assertEquals(3, session.getMapper(PerfAnalysisMapper.class).countTrendPeople(current));
            var people = session.getMapper(PerfAnalysisMapper.class).queryTrendPeople(current, 20, 0);
            assertEquals(3, people.size());
            assertTrue(people.stream().anyMatch(person -> "特殊9".equals(person.getName()) && "1".equals(person.getExemptType())));
            assertTrue(people.stream().noneMatch(person -> "冻结离职".equals(person.getName())
                    || "未完成".equals(person.getName())));
        }
    }

    @Test
    void distributionAndPersonPage_useEvidenceSegmentsAndTwoEvidencePaths() throws SQLException {
        String cycle = p63Id("DIST");
        seedCycle(cycle, "20261231", "20270105120000", "7");
        seedSheet(p63Id("DA"), cycle, "甲", "7", "0", "A", new BigDecimal("88.25"),
                "ORG-HIST", "历史直属机构",
                "{\"resigned\":false,\"output\":{\"segmentKey\":\"ORG-HIST\",\"grade\":{\"rosterSize\":7}}}");
        seedSheet(p63Id("DB"), cycle, "乙", "8", "0", "B", new BigDecimal("76"),
                "NONE", null,
                "{\"resigned\":false,\"output\":{\"segmentKey\":\"POST-HIST\"}}");
        seedSheet(p63Id("DS"), cycle, "特殊", "9", "2", null, null,
                "ORG-HIST", "历史直属机构", null);

        try (SqlSession session = openSession()) {
            PerfAnalysisMapper mapper = session.getMapper(PerfAnalysisMapper.class);
            List<PerfAnalysisQueryRows.DistributionAggregate> distribution =
                    mapper.aggregateDistribution(cycle);
            assertEquals(2, distribution.stream().mapToLong(PerfAnalysisQueryRows.DistributionAggregate::getParticipantCount).sum(),
                    "特殊处理不进入分组计算矩阵");
            assertTrue(distribution.stream().anyMatch(row -> "POST-HIST".equals(row.getSegmentKey())
                    && row.getParticipantCount() == 1));
            assertEquals(2, mapper.countFormalStatus(cycle).getNormalCount());
            assertEquals(1, mapper.countFormalStatus(cycle).getSpecialCount());
            assertEquals(1, mapper.countDistributionPeople(cycle, "ORG-HIST", List.of("A")));
            PerfAnalysisQueryRows.PersonRow person = mapper.queryDistributionPeople(
                    cycle, "ORG-HIST", List.of("A"), 20, 0).get(0);
            assertEquals("历史直属机构", person.getOrgName());
            assertEquals("历史岗位", person.getPostName());
            assertEquals("ORG-HIST", person.getSegmentKey());
            assertEquals(7, person.getRosterSize());
            PerfAnalysisQueryRows.PersonRow missingRoster = mapper.queryDistributionPeople(
                    cycle, "POST-HIST", List.of("B"), 20, 0).get(0);
            assertEquals("NONE", missingRoster.getOrgId());
            assertNull(missingRoster.getRosterSize(), "缺证据分母必须保留 null");
        }
    }

    @Test
    void adjustmentFacts_shareBaselineLastCalibrationAndActualFinal() throws SQLException {
        String cycle = p63Id("MOVE");
        String sheetA = p63Id("SA");
        String sheetB = p63Id("SB");
        String sheetC = p63Id("SC");
        String sheetD = p63Id("SD");
        seedCycle(cycle, "20261231", "20270105120000", "7");
        for (String sheet : List.of(sheetA, sheetB, sheetC, sheetD)) {
            seedSheet(sheet, cycle, sheet, "7", "0", "A", new BigDecimal("80"),
                    "ORG-A", "机构A", "{\"resigned\":false}");
        }
        String v0a = p63Id("V0A");
        String v0b = p63Id("V0B");
        String v0c = p63Id("V0C");
        String v0d = p63Id("V0D");
        seedVersion(v0a, cycle, sheetA, "0", 1, 1);
        seedVersion(v0b, cycle, sheetB, "0", 1, 1);
        seedVersion(v0c, cycle, sheetC, "0", 1, 1);
        seedVersion(v0d, cycle, sheetD, "0", 1, 1);
        // 基线 BEFOREGRADE 故意写错值，生产 SQL 只能取 AFTERGRADE。
        String baselineItemA = p63Id("I0A");
        String lastCalibrationItemA = p63Id("I4A");
        seedItem(baselineItemA, cycle, v0a, sheetA, "1", "B", "WRONG-BEFORE");
        seedItem(p63Id("I0B"), cycle, v0b, sheetB, "1", "A", "WRONG-BEFORE");
        seedItem(p63Id("I0C"), cycle, v0c, sheetC, "1", "A", "WRONG-BEFORE");
        seedItem(p63Id("I0D"), cycle, v0d, sheetD, "1", "A", "WRONG-BEFORE");

        String firstCalibration = p63Id("V2");
        String lastCalibration = p63Id("V4");
        String appeal = p63Id("V5");
        seedVersion(firstCalibration, cycle, sheetA, "1", 3, 2);
        // 最后校准主对象 VERSIONNO=2 小于首次主对象的 3，但 RESULTREV=4 更大；甲是被别人带动的联动人。
        seedVersion(lastCalibration, cycle, sheetB, "1", 2, 4);
        seedVersion(appeal, cycle, sheetA, "2", 4, 5);
        seedItem(p63Id("I2A"), cycle, firstCalibration, sheetA, "1", "A", "B");
        seedItem(p63Id("I2B"), cycle, firstCalibration, sheetB, "2", "B", "A");
        seedItem(lastCalibrationItemA, cycle, lastCalibration, sheetA, "2", "S", "A");
        seedItem(p63Id("I4B"), cycle, lastCalibration, sheetB, "1", "A", "B");
        // 丁最后校准为真实 null，不能因 COALESCE 回退成基线 A；丙从未校准，仍 A→A。
        seedItem(p63Id("I4D"), cycle, lastCalibration, sheetD, "2", null, "A");
        seedItem(p63Id("I5A"), cycle, appeal, sheetA, "1", "APPEAL", "S");
        updateItemDetails(baselineItemA, new BigDecimal("70"), 4,
                "{\"segmentKey\":\"ORG-B\",\"grade\":{\"rosterSize\":10}}");
        updateItemDetails(lastCalibrationItemA, new BigDecimal("80"), 3,
                "{\"segmentKey\":\"ORG-C\",\"grade\":{\"rosterSize\":9}}");
        updateSheetResult(sheetA, "APPEAL", new BigDecimal("90"), 1,
                "{\"resigned\":false,\"resultVersionId\":\"" + appeal + "\","
                        + "\"output\":{\"segmentKey\":\"ORG-F\",\"grade\":{\"rosterSize\":8}}}");
        updateSheetResult(sheetD, null, new BigDecimal("80"), 2, "{\"resigned\":false}");

        try (SqlSession session = openSession()) {
            PerfAnalysisMapper mapper = session.getMapper(PerfAnalysisMapper.class);
            List<PerfAnalysisQueryRows.AdjustmentFact> rows = mapper.aggregateAdjustmentFacts(cycle);
            Map<String, Long> actual = rows.stream().collect(Collectors.toMap(
                    row -> String.valueOf(row.getBaselineGrade()) + "->" + String.valueOf(row.getCalibrationGrade())
                            + "->" + String.valueOf(row.getFinalGrade()),
                    PerfAnalysisQueryRows.AdjustmentFact::getCount));
            assertEquals(4, rows.stream().mapToLong(PerfAnalysisQueryRows.AdjustmentFact::getCount).sum());
            assertEquals(1L, actual.get("B->S->APPEAL"),
                    "同一事实行同时保留基线、最大 RESULTREV 联动校准和最终申诉结果");
            assertEquals(2L, actual.get("A->A->A"), "乙回到基线、丙无校准，最终均未变化");
            assertEquals(1L, actual.get("A->null->null"), "最后校准真实无档必须保留到最终结果");
            assertFalse(actual.keySet().stream().anyMatch(key -> key.contains("WRONG-BEFORE")),
                    "基线 BEFOREGRADE 不得冒充基线结果");
            assertEquals(4, mapper.countAdjustmentPeople(cycle, "FULL", null));
            assertEquals(4, mapper.countAdjustmentPeople(cycle, "CALIBRATION", null));
            assertEquals(4, mapper.countAdjustmentPeople(cycle, "APPEAL", null));
            assertEquals(1, mapper.countAdjustmentPeople(cycle, "CALIBRATION", List.of(
                    new PerfAnalysisQueryRows.GradePair("B", "S", false, false))));
            assertEquals(1, mapper.countAdjustmentPeople(cycle, "APPEAL", List.of(
                    new PerfAnalysisQueryRows.GradePair("S", "APPEAL", false, false))));
            assertEquals(1, mapper.countAdjustmentPeople(cycle, "CALIBRATION", List.of(
                    new PerfAnalysisQueryRows.GradePair("A", null, false, true))));
            assertEquals(1, mapper.countAdjustmentPeople(cycle, "APPEAL", List.of(
                    new PerfAnalysisQueryRows.GradePair(null, null, true, true))),
                    "空等次→空等次必须使用独立布尔标记，不与真实 NONE 等次混淆");

            List<PerfAnalysisQueryRows.GradePair> pairs = List.of(
                    new PerfAnalysisQueryRows.GradePair("B", "APPEAL", false, false));
            assertEquals(1, mapper.countAdjustmentPeople(cycle, "FULL", pairs));
            PerfAnalysisQueryRows.PersonRow person = mapper.queryAdjustmentPeople(
                    cycle, "FULL", pairs, 20, 0).get(0);
            assertEquals("B", person.getBaselineGrade());
            assertEquals(4, person.getBaselineRankNo());
            assertEquals(10, person.getBaselineRosterSize());
            assertEquals("ORG-B", person.getBaselineSegmentKey());
            assertEquals("S", person.getCalibrationGrade());
            assertEquals(3, person.getCalibrationRankNo());
            assertEquals(9, person.getCalibrationRosterSize());
            assertEquals("ORG-C", person.getCalibrationSegmentKey());
            assertEquals("APPEAL", person.getGrade());
            assertEquals(1, person.getRankNo());
            assertEquals(8, person.getRosterSize());
            assertEquals("ORG-F", person.getSegmentKey());
            assertEquals(2, person.getCalibrationImpactType());
            assertEquals(1, person.getAppealImpactType(), "当前结果版本锚点识别最后申诉主对象");
        }
    }

    private String p63Id(String suffix) {
        String raw = UUID.randomUUID().toString().replace("-", "");
        return PREFIX + raw.substring(0, 27 - suffix.length()) + suffix;
    }

    private void seedCycle(String id, String endDate, String publishTime, String cstate) throws SQLException {
        String gradeJson = "{\"distScope\":\"2\",\"segmentOrgs\":[{\"id\":\"ORG-A\",\"name\":\"机构A\"}],"
                + "\"grades\":[{\"key\":\"B\",\"name\":\"良好\",\"sort\":2},{\"key\":\"A\",\"name\":\"优秀\",\"sort\":1},"
                + "{\"key\":\"NONE\",\"name\":\"自定义NONE档\",\"sort\":3}]}";
        String confJson = JSON.toJSONString(Map.of("project", Map.of(
                "name", "IT项目", "noGrade", false, "gradeJson", gradeJson)));
        String sql = "INSERT INTO PERF_CYCLE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PROJECTID,NAME,"
                + "BEGINDATE,ENDDATE,CSTATE,PUBLISHTIME,ACTIVEGUARD,CONFJSON) VALUES (?,?,?,?,?,'1',?,?,?,?,'" + cstate + "',?,NULL,?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, PROJECT);
            ps.setString(7, "P6-3 IT " + id.substring(id.length() - 6));
            ps.setString(8, "20260101");
            ps.setString(9, endDate);
            ps.setString(10, publishTime);
            ps.setString(11, confJson);
            ps.executeUpdate();
        }
    }

    private void seedSheet(String id, String cycleId, String name, String sstate, String exemptType,
                           String grade, BigDecimal score, String orgId, String orgName, String resultJson)
            throws SQLException {
        String sql = "INSERT INTO PERF_SHEET (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                + "CYCLEID,OBJKEY,OBJNAME,ORGID,ORGNAME,POSTID,POSTNAME,SSTATE,TOTALSCORE,GRADE,RANKNO,RESULTJSON,EXEMPTTYPE) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, "IT人");
            ps.setString(7, "IT人");
            ps.setString(8, "1");
            ps.setString(9, cycleId);
            ps.setString(10, id);
            ps.setString(11, name);
            ps.setString(12, orgId);
            ps.setString(13, orgName);
            ps.setString(14, "POST-HIST");
            ps.setString(15, "历史岗位");
            ps.setString(16, sstate);
            ps.setBigDecimal(17, score);
            ps.setString(18, grade);
            ps.setInt(19, 2);
            ps.setString(20, resultJson);
            ps.setString(21, exemptType);
            ps.executeUpdate();
        }
    }

    private void updateItemDetails(String itemId, BigDecimal score, int rankNo, String evidence) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "UPDATE PERF_RVERSION_ITEM SET AFTERSCORE=?,AFTERRANK=?,AFTEREVIDENCE=? WHERE ID=?")) {
            ps.setBigDecimal(1, score);
            ps.setInt(2, rankNo);
            ps.setString(3, evidence);
            ps.setString(4, itemId);
            ps.executeUpdate();
        }
    }

    private void updateSheetResult(String sheetId, String grade, BigDecimal score, int rankNo,
                                   String resultJson) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "UPDATE PERF_SHEET SET GRADE=?,TOTALSCORE=?,RANKNO=?,RESULTJSON=? WHERE ID=?")) {
            ps.setString(1, grade);
            ps.setBigDecimal(2, score);
            ps.setInt(3, rankNo);
            ps.setString(4, resultJson);
            ps.setString(5, sheetId);
            ps.executeUpdate();
        }
    }

    private void seedVersion(String id, String cycleId, String sheetId, String source,
                             int versionNo, int resultRev) throws SQLException {
        String sql = "INSERT INTO PERF_RVERSION (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,SOURCE,VERSIONNO,RESULTREV,CONFHASH,EXTHASH) "
                + "VALUES (?,?,?,?,?,'1',?,?,?,?,?,'IT-CONF-HASH','IT-EXT-HASH')";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, cycleId);
            ps.setString(7, sheetId);
            ps.setString(8, source);
            ps.setInt(9, versionNo);
            ps.setInt(10, resultRev);
            ps.executeUpdate();
        }
    }

    private void seedItem(String id, String cycleId, String versionId, String sheetId,
                          String impactType, String afterGrade, String beforeGrade) throws SQLException {
        String sql = "INSERT INTO PERF_RVERSION_ITEM (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
                + "VERSIONID,CYCLEID,SHEETID,OBJNAME,IMPACTTYPE,BEFOREGRADE,AFTERGRADE) "
                + "VALUES (?,?,?,?,?,'1',?,?,?,?,?,?,?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, versionId);
            ps.setString(7, cycleId);
            ps.setString(8, sheetId);
            ps.setString(9, sheetId);
            ps.setString(10, impactType);
            ps.setString(11, beforeGrade);
            ps.setString(12, afterGrade);
            ps.executeUpdate();
        }
    }
}
