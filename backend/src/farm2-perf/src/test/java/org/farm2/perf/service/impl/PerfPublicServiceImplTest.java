package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfPublicMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfPublic;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.publicity.PerfPublicPageView;
import org.farm2.perf.dto.publicity.PerfPublicRowView;
import org.farm2.perf.dto.publicity.PerfPublicSaveResult;
import org.farm2.perf.dto.publicity.PerfPublicSearchQuery;
import org.farm2.perf.dto.publicity.PerfPublicSearchRecord;
import org.farm2.perf.dto.publicity.PerfPublicStartView;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfCalibrationServiceInter;
import org.farm2.perf.utils.PerfPublicityDeadlineTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.core.context.SecurityContextHolder;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 公示域服务单测（P5-R2a 开始公示 + R2b 名单管理/公开查询，详设 §13.1「公示」「双期限」行）。
 * 考核表三类落点的 SQL 过滤、JOIN 实时取 GRADE 等真库行为由 SQL WHERE/JOIN 承担，
 * mock 单测钉服务层编排与白名单，真库效果进用户真机清单（同索引级死锁教训）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfPublicServiceImplTest {

    @Mock PerfCycleDao cycleDao;
    @Mock PerfSheetMapper sheetMapper;
    @Mock PerfPublicMapper publicMapper;
    @Mock ConfSnapshotParser snapshotParser;
    @Mock PerfCalibrationServiceInter calibrationService;
    @Mock PerfAuditServiceInter auditService;
    @Mock PublicityTransitionService publicityTransition;

    private PerfPublicServiceImpl service;
    private PerfCycle cycle;

    @BeforeEach
    void setUp() {
        service = new PerfPublicServiceImpl(cycleDao, sheetMapper, publicMapper,
                snapshotParser, calibrationService, auditService, publicityTransition);
        cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setState("1");
        cycle.setCstate("5");
        cycle.setCalibtime("20261122100000");
        cycle.setConfjson("{\"version\":4}");
        when(cycleDao.lockById("c1")).thenReturn(cycle);
        when(cycleDao.findById("c1")).thenReturn(cycle);
        when(snapshotParser.parse(cycle)).thenReturn(snapshot(false, 5, 10, GRADE_JSON));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    /*================================= R2a 开始公示（委托状态机组件，2 例） =================================*/

    @Test
    void start_runsHardGateThenDelegatesAndReturnsView() {
        PerfPublicStartView delegated = new PerfPublicStartView();
        delegated.setCycleId("c1");
        delegated.setCstate("6");
        when(publicityTransition.start("c1")).thenReturn(delegated);

        PerfPublicStartView view = service.start("c1");

        //手动入口必须先跑全场完整性硬闸，再委托状态机推进
        verify(calibrationService).assertResultComplete("c1");
        verify(publicityTransition).start("c1");
        org.junit.jupiter.api.Assertions.assertSame(delegated, view);
    }

    @Test
    void start_hardGateFailureSkipsTransition() {
        org.mockito.Mockito.doThrow(new RuntimeException("结果完整性检查未通过：张三：未进入最终等次"))
                .when(calibrationService).assertResultComplete("c1");

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.start("c1"));
        assertTrue(error.getMessage().contains("张三"));
        verify(publicityTransition, never()).start(anyString());
    }


    /*================================= R2b 全量保存 =================================*/

    @Test
    void save_state5_insertsServerSnapshotsAndAudits() {
        cycle.setCstate("5");
        PerfSheet zhang = sheet("s1", "zhangsan", "张三", " ", null, "A", "0", "5");
        PerfSheet li = sheet("s2", "lisi", "李四", "o2", "研发二组", "B", "0", "5");
        when(sheetMapper.listByCycle("c1")).thenReturn(List.of(zhang, li));
        when(publicMapper.listByCycle("c1")).thenReturn(List.of());

        PerfPublicSaveResult result = service.save("c1", List.of("s1", "s2", "s1"));

        assertEquals(2, result.getAdded());
        assertEquals(0, result.getRemoved());
        assertEquals(2, result.getTotal());
        ArgumentCaptor<List<PerfPublic>> cap = ArgumentCaptor.forClass(List.class);
        verify(publicMapper).batchInsert(cap.capture());
        List<PerfPublic> inserted = cap.getValue();
        assertEquals(2, inserted.size());
        PerfPublic row = inserted.get(0);
        assertEquals("c1", row.getCycleid());
        assertEquals("s1", row.getSheetid());
        assertEquals("zhangsan", row.getObjkey());
        assertEquals("张三", row.getObjname());
        assertEquals("NONE", row.getOrgid()); //空白机构落 NONE 哨兵
        assertNull(row.getOrgname());
        assertEquals("1", row.getState());
        verify(publicMapper, never()).deleteByCycleAndSheetIds(anyString(), anyList());
        verify(auditService).append(eq("PUBLIC"), eq("s1"), eq("PUBLIC_ADD"),
                org.mockito.ArgumentMatchers.isNull(), any(), org.mockito.ArgumentMatchers.isNull());
        verify(auditService).append(eq("PUBLIC"), eq("s2"), eq("PUBLIC_ADD"),
                org.mockito.ArgumentMatchers.isNull(), any(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void save_state6BeforeEnd_diffInsertAndPhysicalDeleteWithAudits() {
        preparePublicityCycle("6", FUTURE);
        when(sheetMapper.listByCycle("c1")).thenReturn(List.of(
                sheet("s1", "zhangsan", "张三", "o1", "研发部", "A", "0", "6"),
                sheet("s2", "lisi", "李四", "o2", "研发二组", "B", "0", "6")));
        when(publicMapper.listByCycle("c1")).thenReturn(List.of(
                publicRow("p1", "s1", "张三", "研发部")));

        //全量保存只留 s2：s1 物理删除，s2 新入选
        PerfPublicSaveResult result = service.save("c1", List.of("s2"));

        assertEquals(1, result.getAdded());
        assertEquals(1, result.getRemoved());
        assertEquals(1, result.getTotal());
        verify(publicMapper).deleteByCycleAndSheetIds("c1", List.of("s1"));
        verify(publicMapper).batchInsert(anyList());
        verify(auditService).append(eq("PUBLIC"), eq("s1"), eq("PUBLIC_REMOVE"), any(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull());
        verify(auditService).append(eq("PUBLIC"), eq("s2"), eq("PUBLIC_ADD"),
                org.mockito.ArgumentMatchers.isNull(), any(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void save_state6AfterEnd_rejectedNoWrites() {
        preparePublicityCycle("6", PAST);

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.save("c1", List.of("s1")));
        assertTrue(error.getMessage().contains("已冻结"));
        verify(publicMapper, never()).batchInsert(anyList());
        verify(publicMapper, never()).deleteByCycleAndSheetIds(anyString(), anyList());
        verifyNoAudit();
    }

    @Test
    void save_state7And8_rejected() {
        preparePublicityCycle("7", FUTURE);
        RuntimeException published = assertThrows(RuntimeException.class,
                () -> service.save("c1", List.of("s1")));
        assertTrue(published.getMessage().contains("已发布"));

        preparePublicityCycle("8", FUTURE);
        RuntimeException stopped = assertThrows(RuntimeException.class,
                () -> service.save("c1", List.of("s1")));
        assertTrue(stopped.getMessage().contains("已停止"));
        verify(publicMapper, never()).batchInsert(anyList());
        verify(publicMapper, never()).deleteByCycleAndSheetIds(anyString(), anyList());
        verifyNoAudit();
    }

    @Test
    void save_earlyStates_rejected() {
        cycle.setCstate("3");
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.save("c1", List.of("s1")));
        assertTrue(error.getMessage().contains("不允许预选"));
        verify(publicMapper, never()).batchInsert(anyList());
    }

    @Test
    void save_unknownSheetIdRejected() {
        cycle.setCstate("5");
        when(sheetMapper.listByCycle("c1")).thenReturn(List.of(
                sheet("s1", "zhangsan", "张三", "o1", "研发部", "A", "0", "5")));
        when(publicMapper.listByCycle("c1")).thenReturn(List.of());

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.save("c1", List.of("s1", "s9")));
        assertTrue(error.getMessage().contains("不属于当前周期"));
        verify(publicMapper, never()).batchInsert(anyList());
        verify(publicMapper, never()).deleteByCycleAndSheetIds(anyString(), anyList());
        verifyNoAudit();
    }

    @Test
    void save_emptyListClearsAllWithRemoveAudits() {
        cycle.setCstate("5");
        when(sheetMapper.listByCycle("c1")).thenReturn(List.of());
        when(publicMapper.listByCycle("c1")).thenReturn(List.of(
                publicRow("p1", "s1", "张三", "研发部"),
                publicRow("p2", "s2", "李四", "研发二组")));

        PerfPublicSaveResult result = service.save("c1", List.of());

        assertEquals(0, result.getAdded());
        assertEquals(2, result.getRemoved());
        assertEquals(0, result.getTotal());
        verify(publicMapper).deleteByCycleAndSheetIds("c1", List.of("s1", "s2"));
        verify(publicMapper, never()).batchInsert(anyList());
        verify(auditService).append(eq("PUBLIC"), eq("s1"), eq("PUBLIC_REMOVE"), any(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull());
        verify(auditService).append(eq("PUBLIC"), eq("s2"), eq("PUBLIC_REMOVE"), any(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void save_nullBodyRejected() {
        cycle.setCstate("5");
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.save("c1", null));
        assertTrue(error.getMessage().contains("sheetIds"));
        verify(publicMapper, never()).batchInsert(anyList());
    }

    @Test
    void save_noChangeShortCircuitsWithoutWritesOrAudit() {
        cycle.setCstate("5");
        when(sheetMapper.listByCycle("c1")).thenReturn(List.of(
                sheet("s1", "zhangsan", "张三", "o1", "研发部", "A", "0", "5")));
        when(publicMapper.listByCycle("c1")).thenReturn(List.of(
                publicRow("p1", "s1", "张三", "研发部")));

        PerfPublicSaveResult result = service.save("c1", List.of("s1"));

        assertEquals(0, result.getAdded());
        assertEquals(0, result.getRemoved());
        assertEquals(1, result.getTotal());
        verify(publicMapper, never()).batchInsert(anyList());
        verify(publicMapper, never()).deleteByCycleAndSheetIds(anyString(), anyList());
        verifyNoAudit();
    }

    @Test
    void save_takesCycleLockForRecheck() {
        cycle.setCstate("5");
        when(sheetMapper.listByCycle("c1")).thenReturn(List.of());
        when(publicMapper.listByCycle("c1")).thenReturn(List.of());

        service.save("c1", List.of());

        //必须锁周期行重查状态，不能用页面打开时的旧状态写入（详设 §6.2）
        verify(cycleDao).lockById("c1");
        verify(cycleDao, never()).findById(anyString());
    }

    /*================================= 绩效公示独立菜单：跨周期查询 =================================*/

    @Test
    void search_blankLoginRejectedBeforeQuery() {
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.search(new PerfPublicSearchQuery()));

        assertTrue(error.getMessage().contains("登录状态"));
        verify(publicMapper, never()).searchPublicRows(any(), anyString());
    }

    @Test
    void search_emptyAccessibleRowsReturnsEmptyPageWithoutSnapshotLookup() {
        loginAs("outsider");
        PerfPublicSearchQuery query = new PerfPublicSearchQuery();
        when(publicMapper.countPublicRows(query, "outsider")).thenReturn(0);

        PerfPublicPageView result = service.search(query);

        assertEquals(0, result.getTotalSize());
        assertEquals(0, result.getTotalPage());
        assertTrue(result.getData().isEmpty());
        verify(cycleDao, never()).findSnapshotsByIds(anyList());
        verify(publicMapper, never()).searchPublicPage(any(), anyString(), anyInt(), anyInt());
        verify(publicMapper, never()).searchPublicRows(any(), anyString());
    }

    @Test
    void search_crossCycleRowsTranslateOwnSnapshotsAndKeepSixFieldWhitelist() {
        preparePublicityCycle("6", FUTURE);
        loginAs("zhangsan");
        PerfCycle c2 = searchCycle("c2", "二季度考核");
        when(snapshotParser.parse(c2)).thenReturn(snapshot(true, 5, 10, NO_GRADE_JSON));
        when(cycleDao.findSnapshotsByIds(List.of("c1", "c2"))).thenReturn(List.of(cycle, c2));
        PerfPublicSearchQuery query = new PerfPublicSearchQuery();
        query.setPagesize(2);
        when(publicMapper.countPublicRows(query, "zhangsan")).thenReturn(3);
        when(publicMapper.searchPublicPage(query, "zhangsan", 2, 0)).thenReturn(List.of(
                searchRecord("c1", "一季度考核", "张三", "研发部", "A", "20261123101500", FUTURE),
                searchRecord("c2", "二季度考核", "李四", "研发二组", null, "20261122101500", FUTURE)));

        PerfPublicPageView result = service.search(query);

        assertEquals(3, result.getTotalSize());
        assertEquals(2, result.getTotalPage());
        assertEquals(2, result.getData().size());
        assertEquals("优秀", result.getData().get(0).getGrade());
        assertEquals("不定档", result.getData().get(1).getGrade());
        assertEquals("二季度考核", result.getData().get(1).getCycleName());
        //白名单字段集合用反射钉死（null 字段不被 fastjson 序列化，反射才数得全 7 个）
        Set<String> declared = Arrays.stream(PerfPublicRowView.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet());
        assertEquals(Set.of("cycleName", "objname", "orgname", "grade", "totalScore",
                "publishBegin", "publishEnd"), declared);
        for (PerfPublicRowView row : result.getData()) {
            JSONObject json = JSON.parseObject(JSON.toJSONString(row));
            //内部列永不进对外 JSON
            assertFalse(json.containsKey("objkey"));
            assertFalse(json.containsKey("cycleid"));
            assertFalse(json.containsKey("confjson"));
        }
        //回归钉：等次翻译必须走带 CONFJSON 的专用查询，不能退回 ID/NAME 两列轻量富化。
        verify(cycleDao).findSnapshotsByIds(List.of("c1", "c2"));
        verify(cycleDao, never()).findByIds(anyList());
        verify(publicMapper).searchPublicPage(query, "zhangsan", 2, 0);
        verify(publicMapper, never()).searchPublicRows(any(), anyString());
    }

    @Test
    void search_noGradeProjectsExposeScoreButGradedProjectsKeepScoreHidden() {
        preparePublicityCycle("6", FUTURE);
        loginAs("zhangsan");
        PerfCycle c2 = searchCycle("c2", "不定档考核");
        when(snapshotParser.parse(c2)).thenReturn(snapshot(true, 5, 10, NO_GRADE_JSON));
        when(cycleDao.findSnapshotsByIds(List.of("c1", "c2"))).thenReturn(List.of(cycle, c2));
        PerfPublicSearchQuery query = new PerfPublicSearchQuery();
        query.setPagesize(3);
        when(publicMapper.countPublicRows(query, "zhangsan")).thenReturn(3);
        when(publicMapper.searchPublicPage(query, "zhangsan", 3, 0)).thenReturn(List.of(
                //定档项目即使库内有总分，对外行也必须藏掉精确分数
                searchRecord("c1", "一季度考核", "张三", "研发部", "A",
                        new BigDecimal("95.2000"), "20261123101500", FUTURE),
                //不定档项目有总分：回填分数补足信息量
                searchRecord("c2", "不定档考核", "李四", "研发二组", null,
                        new BigDecimal("92.5000"), "20261122101500", FUTURE),
                //不定档但无总分（特殊处理/纯记录）：分数为 null，前端显“—”
                searchRecord("c2", "不定档考核", "王五", "行政组", null,
                        null, "20261122101500", FUTURE)));

        PerfPublicPageView result = service.search(query);
        List<PerfPublicRowView> rows = result.getData();

        //定档：等次正常翻译，总分恒 null
        assertNull(rows.get(0).getTotalScore(), "定档项目对外不得暴露精确分数");
        assertEquals("优秀", rows.get(0).getGrade());
        //不定档有分：总分回填，等次列仍保留“不定档”兜底
        assertEquals(0, new BigDecimal("92.5000").compareTo(rows.get(1).getTotalScore()));
        assertEquals("不定档", rows.get(1).getGrade());
        //不定档无分：总分 null
        assertNull(rows.get(2).getTotalScore());
        assertEquals("不定档", rows.get(2).getGrade());
    }

    @Test
    void search_gradeDisplayNameFiltersBeforePagination() {
        preparePublicityCycle("6", FUTURE);
        loginAs("zhangsan");
        when(cycleDao.findSnapshotsByIds(List.of("c1"))).thenReturn(List.of(cycle));
        PerfPublicSearchQuery query = new PerfPublicSearchQuery();
        query.setGrade("优秀");
        query.setPagesize(1);
        when(publicMapper.searchPublicRows(query, "zhangsan")).thenReturn(List.of(
                searchRecord("c1", "一季度考核", "张三", "研发部", "A", "20261123101500", FUTURE),
                searchRecord("c1", "一季度考核", "李四", "研发部", "B", "20261123101500", FUTURE),
                searchRecord("c1", "一季度考核", "王五", "研发部", "A", "20261123101500", FUTURE)));

        PerfPublicPageView firstPage = service.search(query);
        assertEquals(2, firstPage.getTotalSize());
        assertEquals(2, firstPage.getTotalPage());
        assertEquals("张三", firstPage.getData().get(0).getObjname());

        query.setPage(2);
        PerfPublicPageView secondPage = service.search(query);
        assertEquals(1, secondPage.getData().size());
        assertEquals("王五", secondPage.getData().get(0).getObjname());
    }

    @Test
    void search_blankGradeStaysNullAndUnknownKeyFallsBackToRaw() {
        preparePublicityCycle("6", FUTURE);
        loginAs("zhangsan");
        when(cycleDao.findSnapshotsByIds(List.of("c1"))).thenReturn(List.of(cycle));
        PerfPublicSearchQuery query = new PerfPublicSearchQuery();
        when(publicMapper.countPublicRows(query, "zhangsan")).thenReturn(2);
        when(publicMapper.searchPublicPage(query, "zhangsan", 10, 0)).thenReturn(List.of(
                searchRecord("c1", "一季度考核", "特殊人", "研发部", null, "20261123101500", FUTURE),
                searchRecord("c1", "一季度考核", "异常档", "研发部", "X", "20261123101500", FUTURE)));

        PerfPublicPageView result = service.search(query);

        assertNull(result.getData().get(0).getGrade());
        assertEquals("X", result.getData().get(1).getGrade());
    }

    @Test
    void search_invalidDatesRejectedBeforeQuery() {
        loginAs("zhangsan");
        PerfPublicSearchQuery query = new PerfPublicSearchQuery();
        query.setPublishDateFrom("20261124");
        query.setPublishDateTo("20261123");
        RuntimeException reversed = assertThrows(RuntimeException.class, () -> service.search(query));
        assertTrue(reversed.getMessage().contains("不能晚于"));

        query.setPublishDateFrom("20260230");
        query.setPublishDateTo(null);
        RuntimeException invalid = assertThrows(RuntimeException.class, () -> service.search(query));
        assertTrue(invalid.getMessage().contains("yyyyMMdd"));
        verify(publicMapper, never()).searchPublicRows(any(), anyString());
    }

    @Test
    void search_pageSizeIsClampedToTwoHundred() {
        preparePublicityCycle("6", FUTURE);
        loginAs("zhangsan");
        when(cycleDao.findSnapshotsByIds(List.of("c1"))).thenReturn(List.of(cycle));
        PerfPublicSearchQuery query = new PerfPublicSearchQuery();
        query.setPagesize(999);
        when(publicMapper.countPublicRows(query, "zhangsan")).thenReturn(1);
        when(publicMapper.searchPublicPage(query, "zhangsan", 200, 0)).thenReturn(List.of(
                searchRecord("c1", "一季度考核", "张三", "研发部", "A", "20261123101500", FUTURE)));

        PerfPublicPageView result = service.search(query);

        assertEquals(200, result.getPageSize());
        assertEquals(1, result.getPage());
    }

    /*--------------------------------- 夹具与辅助 ---------------------------------*/

    private static final String FUTURE = "99991231235959";
    private static final String PAST = "20000101000000";
    private static final String GRADE_JSON = "{\"grades\":["
            + "{\"key\":\"A\",\"name\":\"优秀\",\"color\":null,\"sort\":1},"
            + "{\"key\":\"B\",\"name\":\"合格\",\"color\":null,\"sort\":2}],"
            + "\"distScope\":\"1\",\"gradeTree\":[]}";
    private static final String NO_GRADE_JSON = "{\"grades\":[],\"distScope\":null,\"gradeTree\":[]}";

    private void preparePublicityCycle(String cstate, String publishEnd) {
        cycle.setCstate(cstate);
        cycle.setPublishbegin("20261123101500");
        cycle.setPublishend(publishEnd);
        cycle.setAppealend(publishEnd);
    }

    private void loginAs(String login) {
        FarmUserContext user = new FarmUserContext();
        user.setLoginname(login);
        user.setName(login);
        FarmUserContextLoader.put(user);
    }

    private static PerfSheet sheet(String id, String login, String name, String orgId,
                                   String orgName, String grade, String exempt, String sstate) {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(id);
        sheet.setState("1");
        sheet.setCycleid("c1");
        sheet.setObjkey(login);
        sheet.setObjname(name);
        sheet.setOrgid(orgId);
        sheet.setOrgname(orgName);
        sheet.setGrade(grade);
        sheet.setExempttype(exempt);
        sheet.setSstate(sstate);
        return sheet;
    }

    private static PerfPublic publicRow(String id, String sheetId, String objname, String orgname) {
        PerfPublic row = new PerfPublic();
        row.setId(id);
        row.setState("1");
        row.setCycleid("c1");
        row.setSheetid(sheetId);
        row.setObjkey("login-" + sheetId);
        row.setObjname(objname);
        row.setOrgid("o-" + sheetId);
        row.setOrgname(orgname);
        return row;
    }

    private static PerfCycle searchCycle(String id, String name) {
        PerfCycle cycle = new PerfCycle();
        cycle.setId(id);
        cycle.setName(name);
        cycle.setState("1");
        cycle.setCstate("6");
        cycle.setConfjson("{\"version\":4}");
        return cycle;
    }

    private static PerfPublicSearchRecord searchRecord(String cycleId, String cycleName, String objname,
                                                       String orgname, String grade, String begin, String end) {
        return searchRecord(cycleId, cycleName, objname, orgname, grade, null, begin, end);
    }

    private static PerfPublicSearchRecord searchRecord(String cycleId, String cycleName, String objname,
                                                       String orgname, String grade, BigDecimal totalScore,
                                                       String begin, String end) {
        PerfPublicSearchRecord record = new PerfPublicSearchRecord();
        record.setCycleid(cycleId);
        record.setCyclename(cycleName);
        record.setObjname(objname);
        record.setOrgname(orgname);
        record.setGrade(grade);
        record.setTotalScore(totalScore);
        record.setPublishbegin(begin);
        record.setPublishend(end);
        return record;
    }

    private void verifyNoAudit() {
        verify(auditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    private static ConfSnapshot snapshot(Integer publishDays, Integer appealDays) {
        return snapshot(false, publishDays, appealDays, GRADE_JSON);
    }

    private static ConfSnapshot snapshot(boolean noGrade, Integer publishDays, Integer appealDays,
                                         String gradeJson) {
        ConfSnapshot snapshot = new ConfSnapshot();
        snapshot.setVersion(4);
        ConfSnapshot.Project project = new ConfSnapshot.Project();
        project.setNoGrade(noGrade);
        project.setGradeJson(gradeJson);
        project.setPublishDays(publishDays);
        project.setAppealDays(appealDays);
        snapshot.setProject(project);
        return snapshot;
    }

    /*--------------------------------- P6-4 门户 E2 publicCountsByCycles ---------------------------------*/

    @Test
    void publicCountsByCycles_emptyCycleIdsShortCircuits() {
        Map<String, Integer> counts = service.publicCountsByCycles(List.of());
        assertTrue(counts.isEmpty());
        verify(publicMapper, never()).countPublicByCycleIds(anyList());
    }

    @Test
    void publicCountsByCycles_mapsRowsAndDedupesInput() {
        Map<String, Object> r1 = new HashMap<>();
        r1.put("CYCLEID", "c1");
        r1.put("CNT", 5L);
        Map<String, Object> r2 = new HashMap<>();
        r2.put("CYCLEID", "c2");
        r2.put("CNT", 12L);
        when(publicMapper.countPublicByCycleIds(anyList())).thenReturn(Arrays.asList(r1, r2));

        //重复周期 ID 由服务层去重，SQL 只收一份
        Map<String, Integer> counts = service.publicCountsByCycles(List.of("c1", "c2", "c1"));

        assertEquals(2, counts.size());
        assertEquals(5, counts.get("c1"));
        assertEquals(12, counts.get("c2"));
    }

    @Test
    void publicCountsByCycles_blankIdsFilteredToEmptyShortCircuits() {
        Map<String, Integer> counts = service.publicCountsByCycles(Arrays.asList(" ", ""));
        assertTrue(counts.isEmpty());
        verify(publicMapper, never()).countPublicByCycleIds(anyList());
    }
}
