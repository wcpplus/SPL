package org.farm2.perf.it;

import com.alibaba.fastjson2.JSON;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.files.dao.ResourceFileRegisteDao;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.perf.analysis.dao.PerfAnalysisMapper;
import org.farm2.perf.archive.ArchivePackageVerifier;
import org.farm2.perf.archive.PerfArchiveAttachmentService;
import org.farm2.perf.archive.PerfArchiveDirectoryResolver;
import org.farm2.perf.archive.PerfArchiveJdbcStore;
import org.farm2.perf.archive.PerfArchiveStatsService;
import org.farm2.perf.archive.dto.ArchivePreview;
import org.farm2.perf.archive.dto.ArchiveResult;
import org.farm2.perf.archive.service.impl.PerfCycleArchiveServiceImpl;
import org.farm2.perf.dao.PerfAuditDao;
import org.farm2.perf.dao.PerfAuditMapper;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.service.impl.PerfAuditServiceImpl;
import org.farm2.perf.utils.PerfSha256Utils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 周期归档真库全链：临时周期、真实 Mapper/事务/磁盘包；不启动 8180、不碰既有业务周期。 */
class PerfCycleArchiveIT extends AbstractPerfIT {
    private static final String PREFIX = "ITARC";
    private static final String TS = "20261130120000";

    @TempDir
    Path archiveRoot;
    private TransactionTemplate transaction;
    private PerfCycleArchiveServiceImpl service;
    private PerfAuditServiceImpl auditService;

    @BeforeEach
    void initRealService() throws SQLException {
        try (ResultSet rs = rawConnection().getMetaData().getColumns(
                rawConnection().getCatalog(), null, "perf_cycle", "ARCHSTATE")) {
            assertTrue(rs.next(), "缺少 ARCHSTATE：请先执行 versions/v0.1.1-v0.1.2.sql");
        }
        DataSource dataSource = sessionFactory().getConfiguration().getEnvironment().getDataSource();
        Configuration configuration = new Configuration(new Environment("archive-it",
                new SpringManagedTransactionFactory(), dataSource));
        configuration.addMapper(PerfCycleMapper.class);
        configuration.addMapper(PerfAuditMapper.class);
        configuration.addMapper(org.farm2.perf.dao.PerfSheetMapper.class);
        configuration.addMapper(org.farm2.perf.dao.PerfEtaskMapper.class);
        configuration.addMapper(org.farm2.perf.dao.PerfScoreMapper.class);
        configuration.addMapper(org.farm2.perf.dao.PerfAppealMapper.class);
        configuration.addMapper(org.farm2.perf.dao.PerfInterviewMapper.class);
        SqlSessionFactory factory = new SqlSessionFactoryBuilder().build(configuration);
        SqlSessionTemplate session = new SqlSessionTemplate(factory);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));

        PerfCycleDao cycleDao = new PerfCycleDao();
        ReflectionTestUtils.setField(cycleDao, "perfCycleMapper", session.getMapper(PerfCycleMapper.class));
        PerfAuditDao auditDao = new PerfAuditDao();
        ReflectionTestUtils.setField(auditDao, "perfAuditMapper", session.getMapper(PerfAuditMapper.class));
        auditService = new PerfAuditServiceImpl();
        ReflectionTestUtils.setField(auditService, "perfAuditDao", auditDao);
        org.farm2.perf.archive.PerfAuditCycleResolver resolver =
                new org.farm2.perf.archive.PerfAuditCycleResolver(
                        session.getMapper(org.farm2.perf.dao.PerfSheetMapper.class),
                        session.getMapper(org.farm2.perf.dao.PerfEtaskMapper.class),
                        session.getMapper(org.farm2.perf.dao.PerfScoreMapper.class),
                        session.getMapper(org.farm2.perf.dao.PerfAppealMapper.class),
                        session.getMapper(org.farm2.perf.dao.PerfInterviewMapper.class));
        ReflectionTestUtils.setField(auditService, "auditCycleResolver", resolver);

        PerfArchiveJdbcStore store = new PerfArchiveJdbcStore(dataSource);
        ResourceFileRegisteDao registeDao = mock(ResourceFileRegisteDao.class);
        when(registeDao.find(anyList())).thenReturn(List.of());
        PerfArchiveAttachmentService attachments = new PerfArchiveAttachmentService(
                store, registeDao, mock(ResourceFileServiceInter.class));
        FarmParameterInter parameters = mock(FarmParameterInter.class);
        when(parameters.getStringParameter(anyString())).thenReturn(archiveRoot.toString());
        PerfProjectDao projectDao = mock(PerfProjectDao.class);
        PerfProject project = new PerfProject();
        project.setName("归档IT项目");
        when(projectDao.findById(anyString())).thenReturn(project);
        service = new PerfCycleArchiveServiceImpl(cycleDao, projectDao,
                new PerfArchiveDirectoryResolver(parameters), store, attachments,
                new PerfArchiveStatsService(store), new ArchivePackageVerifier(), auditService);
    }

    @AfterEach
    void cleanArchiveFixtures() throws SQLException {
        try (Statement st = rawConnection().createStatement()) {
            st.executeUpdate("DELETE FROM PERF_AUDIT WHERE OBJID LIKE '" + PREFIX + "%' OR CYCLEID LIKE '" + PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_RSNAPSHOT_CHUNK WHERE ID LIKE '" + PREFIX + "%' "
                    + "OR OWNERID LIKE '" + PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_APPEAL_LOG WHERE ID LIKE '" + PREFIX + "%'");
            for (String table : List.of("PERF_SCORE", "PERF_CHECKIN", "PERF_KEYEVENT", "PERF_DYNITEM",
                    "PERF_ETASK", "PERF_RESOLVE_FAIL", "PERF_RATER_LIST", "PERF_CYCLE_WINDOW",
                    "PERF_RECALC_RETRY", "PERF_SHARED_SCORE", "PERF_PUBLIC", "PERF_RRUN",
                    "PERF_INTERVIEW", "PERF_APPEAL", "PERF_RVERSION_ITEM", "PERF_RVERSION")) {
                st.executeUpdate("DELETE FROM " + table + " WHERE CYCLEID LIKE '" + PREFIX + "%'");
            }
            st.executeUpdate("DELETE FROM PERF_SHEET WHERE CYCLEID LIKE '" + PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_CYCLE WHERE ID LIKE '" + PREFIX + "%'");
        }
    }

    @Test
    void archive_fullChain_keepsStatisticsAndMakesOriginalRowsOfflineOnly() throws Exception {
        String cycleId = arc("C1");
        String projectId = arc("PRJ");
        String sheetId = arc("S1");
        String versionId = arc("V1");
        String scoreId = arc("SC");
        seedPublishedResult(cycleId, projectId, sheetId, versionId, scoreId);
        transaction.executeWithoutResult(ignored -> {
            auditService.append("CYCLE", cycleId, "START", Map.of(), Map.of("seed", true), "IT周期审计");
            auditService.append("SHEET", sheetId, "EDIT", Map.of(), Map.of("seed", true), "IT人员审计");
        });
        String analysisBefore = analysisSnapshot(cycleId, projectId);
        ArchivePreview preview = service.preview(cycleId);
        assertTrue(preview.isCanArchive(), preview.getBlockers().toString());
        assertTrue(preview.getTotalCleanRows() > 0);
        assertFalse(JSON.toJSONString(preview).contains(archiveRoot.toString()));

        ArchiveResult result = transaction.execute(status -> service.archive(cycleId));
        assertNotEquals(null, result);
        assertEquals(64, result.getPackageHash().length());
        assertFalse(JSON.toJSONString(result).contains(archiveRoot.toString()));
        assertEquals(analysisBefore, analysisSnapshot(cycleId, projectId), "归档前后分析主档必须一致");
        assertArchivedRow(cycleId, result);
        assertOnlineCleanup(cycleId);
        assertPackageContents(result, scoreId);
        assertThrows(RuntimeException.class, () -> service.preview(cycleId), "已归档不能重复预览/归档");
    }

    @Test
    void deletedSheetAudit_keepsCycleOwnershipAndEntersArchivePackage() throws Exception {
        String cycleId = arc("C3");
        String projectId = arc("PRJ3");
        String removedSheet = arc("S3D");
        seedPublishedResult(cycleId, projectId, arc("S3K"), arc("V3"), arc("SC3"));
        insert("INSERT INTO PERF_SHEET (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                        + "CYCLEID,OBJKEY,OBJNAME,ORGID,ORGNAME,POSTID,POSTNAME,SSTATE,EXEMPTTYPE) "
                        + "VALUES (?,?,?,?,?,?,?,'1',?,?,?,?,?,?,'2','0','0')",
                List.of(removedSheet, TS, TS, LOGIN, LOGIN, "IT人", "IT人", cycleId, removedSheet,
                        "待移除", "ORG-A", "机构A", "POST-A"));
        transaction.executeWithoutResult(ignored ->
                auditService.append("SHEET", removedSheet, "DELETE",
                        Map.of("objkey", removedSheet), null, "移除后对象删除审计"));
        rawConnection().createStatement().executeUpdate("DELETE FROM PERF_SHEET WHERE ID='" + removedSheet + "'");
        assertEquals(cycleId, scalar("SELECT CYCLEID FROM PERF_AUDIT WHERE OBJID=?", removedSheet));

        ArchiveResult result = transaction.execute(status -> service.archive(cycleId));
        assertEquals(0, Integer.parseInt(scalar(
                "SELECT COUNT(1) FROM PERF_AUDIT WHERE CYCLEID=? AND ACTION<>'ARCHIVE'", cycleId)));
        try (ZipFile zip = new ZipFile(archiveRoot.resolve("perf-cycle-" + cycleId + ".zip").toFile())) {
            String audit = new String(zip.getInputStream(zip.getEntry("audit/PERF_AUDIT.jsonl")).readAllBytes(),
                    StandardCharsets.UTF_8);
            assertTrue(audit.contains(removedSheet));
            assertTrue(audit.contains("移除后对象删除审计"));
        }
        assertEquals("ARCHIVE", scalar("SELECT ACTION FROM PERF_AUDIT WHERE CYCLEID=?", cycleId));
    }

    @Test
    void preview_inFlightEventBlocksWithoutCreatingPackage() throws Exception {
        String cycleId = arc("C2");
        String projectId = arc("PR2");
        String sheetId = arc("S2");
        String versionId = arc("V2");
        seedPublishedResult(cycleId, projectId, sheetId, versionId, arc("SC2"));
        insert("INSERT INTO PERF_RRUN (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,RULEID,CYCLEID,SHEETID,"
                        + "EXECKEY,ACTIONTYPE,RSTATE,ATTEMPTS) VALUES (?,?,?,?,?,'1',?,?,?,?,?,'0',0)",
                List.of(arc("RN0"), TS, TS, LOGIN, LOGIN, arc("RL0"), cycleId, sheetId,
                        "EXEC-PENDING-" + cycleId, "PERF_RESULT.HONOR"));
        ArchivePreview preview = service.preview(cycleId);
        assertFalse(preview.isCanArchive());
        assertTrue(preview.getBlockers().get(0).contains("结果事件"));
        assertThrows(RuntimeException.class, () -> transaction.execute(status -> service.archive(cycleId)));
        assertEquals("0", scalar("SELECT ARCHSTATE FROM PERF_CYCLE WHERE ID=?", cycleId));
        try (var files = Files.list(archiveRoot)) {
            assertEquals(0, files.count());
        }
    }

    private String analysisSnapshot(String cycleId, String projectId) {
        try (SqlSession session = openSession()) {
            PerfAnalysisMapper mapper = session.getMapper(PerfAnalysisMapper.class);
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("cycles", mapper.aggregatePublishedCycles(projectId));
            snapshot.put("distribution", mapper.aggregateDistribution(cycleId));
            snapshot.put("people", mapper.queryDistributionPeople(cycleId, null, null, 20, 0));
            snapshot.put("adjustments", mapper.aggregateAdjustmentFacts(cycleId));
            return PerfSha256Utils.canonicalJson(snapshot);
        }
    }

    private void assertArchivedRow(String cycleId, ArchiveResult result) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement("SELECT ARCHSTATE,ARCHPACKPATH,"
                + "ARCHHASH,ARCHSUMMARYJSON FROM PERF_CYCLE WHERE ID=?")) {
            ps.setString(1, cycleId);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals("1", rs.getString(1));
                assertEquals(result.getPackageHash(), rs.getString(3));
                assertTrue(Files.isRegularFile(Path.of(rs.getString(2))));
                assertTrue(rs.getString(4).contains("recordCounts"));
            }
        }
        assertTrue(scalar("SELECT ARCHSTATJSON FROM PERF_SHEET WHERE CYCLEID=?", cycleId).contains("evaluation"));
        assertEquals(1, Integer.parseInt(scalar("SELECT COUNT(1) FROM PERF_CYCLE WHERE ID=?", cycleId)));
        assertEquals(1, count("PERF_SHEET", cycleId));
        assertEquals(1, count("PERF_RVERSION", cycleId));
        assertEquals(1, count("PERF_RVERSION_ITEM", cycleId));
        assertEquals(1, Integer.parseInt(scalar("SELECT COUNT(1) FROM PERF_AUDIT WHERE OBJID=?", cycleId)),
                "历史审计离盘后只保留一条归档摘要");
        assertEquals("ARCHIVE", scalar("SELECT ACTION FROM PERF_AUDIT WHERE OBJID=?", cycleId));
    }

    private void assertOnlineCleanup(String cycleId) throws SQLException {
        for (String table : List.of("PERF_ETASK", "PERF_SCORE", "PERF_DYNITEM", "PERF_CHECKIN",
                "PERF_KEYEVENT", "PERF_RESOLVE_FAIL", "PERF_RATER_LIST", "PERF_CYCLE_WINDOW",
                "PERF_SHARED_SCORE", "PERF_PUBLIC", "PERF_APPEAL", "PERF_RRUN", "PERF_INTERVIEW")) {
            assertEquals(0, count(table, cycleId), table);
        }
        assertEquals(0, Integer.parseInt(scalar("SELECT COUNT(1) FROM PERF_RSNAPSHOT_CHUNK C "
                + "JOIN PERF_RVERSION V ON V.ID=C.OWNERID AND C.OWNERKIND='VERSION' WHERE V.CYCLEID=?", cycleId)));
        assertEquals(0, Integer.parseInt(scalar("SELECT COUNT(1) FROM PERF_APPEAL_LOG L "
                + "LEFT JOIN PERF_APPEAL A ON A.ID=L.APPEALID WHERE L.ID LIKE '" + PREFIX + "%'", null)));
    }

    private void assertPackageContents(ArchiveResult result, String scoreId) throws Exception {
        Path file = archiveRoot.resolve("perf-cycle-" + result.getCycleId() + ".zip");
        assertTrue(Files.isRegularFile(file));
        assertEquals(result.getPackageHash(), new ArchivePackageVerifier().verify(file).packageHash());
        try (ZipFile zip = new ZipFile(file.toFile())) {
            String scores = new String(zip.getInputStream(zip.getEntry("tables/PERF_SCORE.jsonl")).readAllBytes(),
                    StandardCharsets.UTF_8);
            assertTrue(scores.contains(scoreId));
            String audit = new String(zip.getInputStream(zip.getEntry("audit/PERF_AUDIT.jsonl")).readAllBytes(),
                    StandardCharsets.UTF_8);
            assertTrue(audit.contains("START"));
            assertTrue(audit.contains("EDIT"));
            String interview = new String(zip.getInputStream(zip.getEntry("tables/PERF_INTERVIEW.jsonl"))
                    .readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(interview.contains("点评面谈正文"));
            String stats = new String(zip.getInputStream(zip.getEntry("context/statistics.jsonl")).readAllBytes(),
                    StandardCharsets.UTF_8);
            assertTrue(stats.contains("evaluation"));
        }
    }

    private void seedPublishedResult(String cycleId, String projectId, String sheetId,
                                     String versionId, String scoreId) throws SQLException {
        String gradeJson = "{\"grades\":[{\"key\":\"A\",\"name\":\"优秀\",\"sort\":1}]}";
        String conf = JSON.toJSONString(Map.of("project", Map.of("name", "归档IT", "noGrade", false,
                "gradeJson", gradeJson)));
        insert("INSERT INTO PERF_CYCLE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PROJECTID,NAME,"
                        + "BEGINDATE,ENDDATE,CSTATE,PUBLISHTIME,ACTIVEGUARD,CONFJSON) "
                        + "VALUES (?,?,?,?,?,'1',?,?,?,?,'7',?,NULL,?)",
                List.of(cycleId, TS, TS, LOGIN, LOGIN, projectId, "归档IT周期", "20260101", "20261231",
                        TS, conf));
        String result = "{\"resigned\":false,\"resultVersionId\":\"" + versionId + "\","
                + "\"output\":{\"segmentKey\":\"ORG-A\",\"grade\":{\"rosterSize\":1}}}";
        insert("INSERT INTO PERF_SHEET (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                        + "CYCLEID,OBJKEY,OBJNAME,ORGID,ORGNAME,POSTID,POSTNAME,SSTATE,TOTALSCORE,GRADE,RANKNO,"
                        + "RESULTJSON,EXEMPTTYPE) VALUES (?,?,?,?,?,?,?,'1',?,?,?,?,?,?,?, '7',80,'A',1,?,'0')",
                List.of(sheetId, TS, TS, LOGIN, LOGIN, "IT人", "IT人", cycleId, sheetId, "归档人员",
                        "ORG-A", "机构A", "POST-A", "岗位A", result));
        insert("INSERT INTO PERF_RVERSION (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                        + "SOURCE,VERSIONNO,RESULTREV,CONFHASH,EXTHASH,SNAPJSON) "
                        + "VALUES (?,?,?,?,?,'1',?,?,'0',1,1,'C','E','{\"AFTERRESULT\":{}}')",
                List.of(versionId, TS, TS, LOGIN, LOGIN, cycleId, sheetId));
        insert("INSERT INTO PERF_RVERSION_ITEM (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,VERSIONID,CYCLEID,"
                        + "SHEETID,OBJNAME,IMPACTTYPE,AFTERGRADE,AFTERSCORE,AFTERRANK,AFTEREVIDENCE) "
                        + "VALUES (?,?,?,?,?,'1',?,?,?,?,'1','A',80,1,?)",
                List.of(arc("RI"), TS, TS, LOGIN, LOGIN, versionId, cycleId, sheetId, "归档人员",
                        "{\"segmentKey\":\"ORG-A\",\"grade\":{\"rosterSize\":1}}"));
        insertChunk(arc("CK"), versionId, "VERSION", versionId, 1);

        insert("INSERT INTO PERF_SCORE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,CYCLEID,"
                        + "SHEETID,GROUPID,UNITID,INDKEY,RATERKEY,SCORE,SUBMITTED) "
                        + "VALUES (?,?,?,?,?,?,?,'1',?,?,?,?,?,'NONE',80,'1')",
                List.of(scoreId, TS, TS, LOGIN, LOGIN, "IT人", "IT人", cycleId, sheetId, "G1", "U1", "I1"));
        insert("INSERT INTO PERF_ETASK (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,CYCLEID,"
                        + "SHEETID,GROUPID,UNITID,RATERKEY,RATERNAME,TSTATE,SUBMITTIME) "
                        + "VALUES (?,?,?,?,?,?,?,'1',?,?,?,?,?,?,'2',?)",
                List.of(arc("ET"), TS, TS, LOGIN, LOGIN, "评价人", "评价人", cycleId, sheetId, "G1", "U1",
                        LOGIN, "评价人", TS));
        insert("INSERT INTO PERF_CHECKIN (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,CONTENT,"
                        + "PROGRESS,RISKFLAG) VALUES (?,?,?,?,?,'1',?,?,'过程正文',80,'0')",
                List.of(arc("CI"), TS, TS, LOGIN, LOGIN, cycleId, sheetId));
        insert("INSERT INTO PERF_KEYEVENT (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                        + "EVENTDATE,POLARITY,CONTENT,EVENTLEVEL) VALUES (?,?,?,?,?,'1',?,?,'20261110','1','事件',2)",
                List.of(arc("KE"), TS, TS, LOGIN, LOGIN, cycleId, sheetId));
        insert("INSERT INTO PERF_DYNITEM (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,GROUPID,"
                        + "INDKEY,SORTCODE,ROWSTATE) VALUES (?,?,?,?,?,'1',?,?,?,?,'10','2')",
                List.of(arc("DI"), TS, TS, LOGIN, LOGIN, cycleId, sheetId, "G1", "I1"));
        insert("INSERT INTO PERF_RESOLVE_FAIL (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                        + "GROUPID,UNITID,EVALTYPE,FAILTYPE,FSTATE) VALUES (?,?,?,?,?,'1',?,?,?,?,?,?,'3')",
                List.of(arc("RF"), TS, TS, LOGIN, LOGIN, cycleId, sheetId, "G1", "U1", "1", "1"));
        insert("INSERT INTO PERF_RATER_LIST (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                        + "RATERGROUPID,CANDIDATEKEY,CANDNAME,LSTATE) VALUES (?,?,?,?,?,'1',?,?,?,?,?,'2')",
                List.of(arc("RL"), TS, TS, LOGIN, LOGIN, cycleId, sheetId, "RG1", LOGIN, "候选人"));
        insert("INSERT INTO PERF_CYCLE_WINDOW (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,UNITID,"
                        + "GROUPID,WINBEGIN,WINEND,WSTATE) VALUES (?,?,?,?,?,'1',?,?,?,?,?,'3')",
                List.of(arc("CW"), TS, TS, LOGIN, LOGIN, cycleId, "U1", "G1", "20260101000000", "20261231235959"));
        insert("INSERT INTO PERF_SHARED_SCORE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
                        + "CYCLEID,SHEETID,GROUPID,INDKEY,FROZEN) VALUES (?,?,?,?,?,?,?,'1',?,?,?,?,'1')",
                List.of(arc("SS"), TS, TS, LOGIN, LOGIN, "IT人", "IT人", cycleId, sheetId, "G1", "I1"));
        insert("INSERT INTO PERF_PUBLIC (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,OBJKEY,"
                        + "OBJNAME,ORGID) VALUES (?,?,?,?,?,'1',?,?,?,?,'ORG-A')",
                List.of(arc("PB"), TS, TS, LOGIN, LOGIN, cycleId, sheetId, sheetId, "归档人员"));
        String appealId = arc("AP");
        insert("INSERT INTO PERF_APPEAL (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,OBJKEY,"
                        + "OBJNAME,REASON,SOURCE,CONTACTWAY,ASTATE,RESOLVERKEY,DEADLINE,FINISHTIME,VERSIONID) "
                        + "VALUES (?,?,?,?,?,'1',?,?,?,?,'申诉理由','1','SELF','4','NONE','20991231235959',?,?)",
                List.of(appealId, TS, TS, LOGIN, LOGIN, cycleId, sheetId, sheetId, "归档人员", TS, versionId));
        insert("INSERT INTO PERF_APPEAL_LOG (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,APPEALID,ACTION,"
                        + "FROMKEY,TOKEY,CONTENT) VALUES (?,?,?,?,?,'1',?,'FINISH','3','4','处理正文')",
                List.of(arc("AL"), TS, TS, LOGIN, LOGIN, appealId));
        insertChunk(arc("CA"), appealId, "APPEAL", appealId, 1);
        insert("INSERT INTO PERF_RRUN (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,RULEID,CYCLEID,SHEETID,"
                        + "EXECKEY,ACTIONTYPE,RSTATE,ATTEMPTS) VALUES (?,?,?,?,?,'1',?,?,?,?,?,'2',1)",
                List.of(arc("RN"), TS, TS, LOGIN, LOGIN, arc("RR"), cycleId, sheetId,
                        "EXEC-" + cycleId, "PERF_RESULT.HONOR"));
        insert("INSERT INTO PERF_INTERVIEW (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
                        + "RATERCONTENT,CONTENTREV,RATERSIGN,FINISHTIME) "
                        + "VALUES (?,?,?,?,?,'1',?,?,'点评面谈正文',0,'1',?)",
                List.of(arc("IV"), TS, TS, LOGIN, LOGIN, cycleId, sheetId, TS));
    }

    private int count(String table, String cycleId) throws SQLException {
        return Integer.parseInt(scalar("SELECT COUNT(1) FROM " + table + " WHERE CYCLEID=?", cycleId));
    }

    private String scalar(String sql, String parameter) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            if (parameter != null) ps.setString(1, parameter);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getString(1);
            }
        }
    }

    private void insert(String sql, List<String> args) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            assertEquals(countPlaceholders(sql), args.size(), sql);
            for (int i = 0; i < args.size(); i++) ps.setString(i + 1, args.get(i));
            ps.executeUpdate();
        }
    }

    private int countPlaceholders(String sql) {
        return (int) sql.chars().filter(c -> c == '?').count();
    }

    private String arc(String suffix) {
        String raw = UUID.randomUUID().toString().replace("-", "");
        return PREFIX + raw.substring(0, 27 - suffix.length()) + suffix;
    }
}
