package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfPublicMapper;
import org.farm2.perf.dao.PerfRecalcRetryMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfRversionDao;
import org.farm2.perf.dao.PerfRversionItemDao;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.OrgTreeCode;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfRversion;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfBaselineResult;
import org.farm2.perf.dto.cycle.PerfCalibrationGuardView;
import org.farm2.perf.dto.cycle.PerfCalibrationPreview;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.farm2.perf.dto.cycle.PerfFormalResultBatch;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.dto.publicity.PerfPublicityFilter;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfCalibrationServiceImplTest {

    @Mock PerfCycleDao cycleDao;
    @Mock PerfCycleMapper cycleMapper;
    @Mock PerfSheetDao sheetDao;
    @Mock PerfSheetMapper sheetMapper;
    @Mock PerfCycleWindowMapper windowMapper;
    @Mock PerfEtaskMapper etaskMapper;
    @Mock PerfResolveFailMapper resolveFailMapper;
    @Mock PerfRecalcRetryMapper retryMapper;
    @Mock PerfFormalResultCalculator calculator;
    @Mock PerfExternalFactResolver externalFactResolver;
    @Mock PerfResultSnapshotService snapshotService;
    @Mock PerfRversionDao versionDao;
    @Mock PerfRversionItemDao versionItemDao;
    @Mock PerfAuditServiceInter auditService;
    @Mock ConfSnapshotParser snapshotParser;
    @Mock PerfExtractionBlockGuard extractionBlockGuard;
    @Mock PerfCalibrationInputService inputService;
    @Mock PerfCalibrationWriter calibrationWriter;
    @Mock PerfPublicMapper publicMapper;
    @Mock org.farm2.perf.dao.PerfInterviewMapper interviewMapper;
    @Mock PerfScopeMapper scopeMapper;
    @Mock PublicityTransitionService publicityTransition;
    @Mock org.farm2.perf.service.PerfCycleServiceInter cycleService;
    @Mock org.farm2.perf.event.PerfCycleStageEmitter stageEmitter;

    private PerfCalibrationServiceImpl service;
    private PerfCycle cycle;
    private PerfSheet normal;
    private PerfSheet special;

    @BeforeEach
    void setUp() {
        //R3c 重构：内核与纯判定用真实实例包裹同一批 mock，submit 主干交互断言继续落在 mock 上
        PerfResultChangeKernel kernel = new PerfResultChangeKernel(sheetDao, versionDao, versionItemDao,
                snapshotService, auditService, calibrationWriter, externalFactResolver);
        //R4a：DB 装配下沉后判定组件持有 sheetDao 字段，注入同一 mock 让 assertResultComplete 委托链路可跑
        PerfResultCompleteness resultCompleteness = new PerfResultCompleteness();
        org.springframework.test.util.ReflectionTestUtils.setField(resultCompleteness, "sheetDao", sheetDao);
        service = new PerfCalibrationServiceImpl(cycleDao, cycleMapper, sheetDao, sheetMapper,
                windowMapper, etaskMapper, resolveFailMapper, retryMapper, calculator,
                externalFactResolver, snapshotService, versionDao, versionItemDao, auditService,
                snapshotParser, extractionBlockGuard, inputService, calibrationWriter,
                kernel, resultCompleteness,
                publicMapper, interviewMapper, scopeMapper, publicityTransition, cycleService);
        //P8-2：阶段事件发射器为字段注入，手工塞 mock（默认 do nothing，不干扰既有断言）
        org.springframework.test.util.ReflectionTestUtils.setField(service, "stageEmitter", stageEmitter);
        cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setState("1");
        cycle.setCstate("4");
        cycle.setConfjson("{\"version\":4}");
        when(snapshotParser.parse(cycle)).thenReturn(new org.farm2.perf.dto.cycle.ConfSnapshot());
        when(extractionBlockGuard.findBlockers(any(), eq("c1"))).thenReturn(List.of());
        when(externalFactResolver.blockedDetails(any())).thenReturn(List.of());
        normal = sheet("s1", "user001", "张三", "0", "5");
        special = sheet("s2", "user002", "李四", "1", "9");
        when(cycleDao.findById("c1")).thenReturn(cycle);
        when(cycleDao.lockById("c1")).thenReturn(cycle);
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(normal, special));
        when(sheetDao.lockById("s1")).thenReturn(normal);
        when(sheetDao.lockById("s2")).thenReturn(special);
        when(snapshotService.save(anyString(), anyString(), any())).thenReturn("{}");
        when(externalFactResolver.hash(any())).thenReturn("ext-hash");
        when(externalFactResolver.toJson(any())).thenReturn("{\"version\":1}");
        when(sheetMapper.writeBaselineResult(any(), any(), any(), any(), any(), any(),
                any(), any(), any())).thenReturn(1);
        when(cycleMapper.completeBaseline(any(), any(), any(), any())).thenReturn(1);
        //R2c 合并公示：默认无名单，防 List 返回 null
        when(publicMapper.listSheetIdsByCycle(anyString())).thenReturn(List.of());
        when(interviewMapper.findByCycleId(anyString())).thenReturn(List.of());
    }

    @Test
    void guard_collectsEveryBlocker() {
        when(windowMapper.countOpenByCycle("c1")).thenReturn(1);
        when(etaskMapper.countPendingByCycle("c1")).thenReturn(2);
        when(resolveFailMapper.countActiveByCycle("c1")).thenReturn(3);
        when(retryMapper.countUnfinishedByCycle("c1")).thenReturn(4);
        normal.setSstate("4");

        PerfCalibrationGuardView view = service.guard("c1");

        assertFalse(view.isAllowed());
        assertEquals(5, view.getBlockers().size());
        assertEquals(1, view.getInvalidSheetCount());
        //多种阻断项并存时不可自动放行
        assertFalse(view.isAutoClosable());
    }

    @Test
    void guard_autoClosableTrueWhenOnlyUnclosedWindowBlocks() {
        //待关窗口=1，其余硬条件全过、无待评票，唯一阻断项=窗口未关
        when(windowMapper.countOpenByCycle("c1")).thenReturn(1);
        when(etaskMapper.countPendingByCycle("c1")).thenReturn(0);
        when(resolveFailMapper.countActiveByCycle("c1")).thenReturn(0);
        when(retryMapper.countUnfinishedByCycle("c1")).thenReturn(0);

        PerfCalibrationGuardView view = service.guard("c1");

        assertFalse(view.isAllowed());
        assertTrue(view.isAutoClosable());
        assertEquals(1, view.getBlockers().size());
    }

    @Test
    void guard_autoClosableTrueWhenOpenWindowsLeaveSheetsPending() {
        //真机回归：1 个未关窗口连带 2 张普通考核表停在评价中，两项都可由补关事务解决
        when(windowMapper.countOpenByCycle("c1")).thenReturn(1);
        when(etaskMapper.countPendingByCycle("c1")).thenReturn(0);
        normal.setSstate("4");
        special.setExempttype("0");
        special.setSstate("4");

        PerfCalibrationGuardView view = service.guard("c1");

        assertFalse(view.isAllowed());
        assertTrue(view.isAutoClosable());
        assertEquals(2, view.getInvalidSheetCount());
        assertEquals(2, view.getBlockers().size());
    }

    @Test
    void guard_autoClosableFalseWhenPendingTasksRemain() {
        //窗口未关+仍有待评真人票：必须人工处理，不允许自动补关
        when(windowMapper.countOpenByCycle("c1")).thenReturn(1);
        when(etaskMapper.countPendingByCycle("c1")).thenReturn(1);
        when(resolveFailMapper.countActiveByCycle("c1")).thenReturn(0);
        when(retryMapper.countUnfinishedByCycle("c1")).thenReturn(0);

        PerfCalibrationGuardView view = service.guard("c1");

        assertFalse(view.isAllowed());
        assertFalse(view.isAutoClosable());
    }

    @Test
    void enter_writesBaselineVersionsAndFreezesSpecialPersonDecision() {
        PerfFormalResultBatch batch = batch();
        when(calculator.calculate(cycle)).thenReturn(batch);

        PerfBaselineResult result = service.enter("c1");

        assertEquals(Integer.valueOf(1), result.getResultRev());
        assertEquals(Integer.valueOf(2), result.getVersionCount());
        ArgumentCaptor<PerfRversion> versions = ArgumentCaptor.forClass(PerfRversion.class);
        verify(versionDao, org.mockito.Mockito.times(2)).insert(versions.capture());
        assertTrue(versions.getAllValues().stream().allMatch(v -> v.getVersionno() == 1
                && "0".equals(v.getSource()) && v.getResultrev() == 1));
        ArgumentCaptor<String> resultJson = ArgumentCaptor.forClass(String.class);
        verify(sheetMapper).writeBaselineResult(eq("s1"), eq(new BigDecimal("90")), eq("A"), eq("A"),
                eq(1), resultJson.capture(), eq(0), anyString(), anyString());
        PerfSheetResultSnapshot normalShot = com.alibaba.fastjson2.JSON.parseObject(
                resultJson.getValue(), PerfSheetResultSnapshot.class);
        assertTrue(normalShot.isExpectedResult());
        assertTrue(normalShot.isGradeRequired());
        verify(sheetMapper).writeBaselineResult(eq("s2"), eq(new BigDecimal("80")), eq(null), eq(null),
                eq(null), anyString(), eq(0), anyString(), anyString());
        verify(cycleMapper).completeBaseline(eq("c1"), anyString(), anyString(), anyString());
    }

    @Test
    void enter_autoClosesOpenWindowsBeforeBaselineWhenTasksAllSubmitted() {
        //票已交齐但窗口未全关、考核表仍停在评价中：补关负责推进考核表，再复校并生成基线
        //第一次=入口判定有未关窗口（2），自动补关后 guard 复算应为 0
        normal.setSstate("4");
        when(windowMapper.countOpenByCycle("c1")).thenReturn(2, 0);
        when(cycleService.autoCloseWindowsForClosure("c1")).thenAnswer(invocation -> {
            normal.setSstate("5");
            return 2;
        });
        when(calculator.calculate(cycle)).thenReturn(batch());

        service.enter("c1");

        verify(cycleService).autoCloseWindowsForClosure("c1");
        verify(cycleMapper).completeBaseline(eq("c1"), anyString(), anyString(), anyString());
    }

    @Test
    void enter_allWindowsClosedSkipsAutoClose() {
        when(windowMapper.countOpenByCycle("c1")).thenReturn(0);
        when(calculator.calculate(cycle)).thenReturn(batch());

        service.enter("c1");

        verify(cycleService, never()).autoCloseWindowsForClosure(anyString());
    }

    @Test
    void enter_autoCloseFailurePropagatesAndRollsBack() {
        when(windowMapper.countOpenByCycle("c1")).thenReturn(1);
        org.mockito.Mockito.doThrow(new RuntimeException("仍有待评价任务，请先收齐评价或手动关窗后再评价收口"))
                .when(cycleService).autoCloseWindowsForClosure("c1");

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.enter("c1"));

        assertTrue(error.getMessage().contains("待评价任务"));
        verify(cycleMapper, never()).completeBaseline(anyString(), anyString(), anyString(), anyString());
        verify(versionDao, never()).insert(any());
    }

    @Test
    void enter_autoCloseRecheckRejectsSheetsStillNotReady() {
        //补关后仍不到待校准：二次完整护栏必须拒绝，不能因前端已放行就绕过
        normal.setSstate("4");
        when(windowMapper.countOpenByCycle("c1")).thenReturn(1, 0);
        when(cycleService.autoCloseWindowsForClosure("c1")).thenReturn(1);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.enter("c1"));

        assertTrue(error.getMessage().contains("考核表未到待校准/特殊处理状态"));
        verify(calculator, never()).calculate(any());
        verify(cycleMapper, never()).completeBaseline(anyString(), anyString(), anyString(), anyString());
        verify(versionDao, never()).insert(any());
    }

    @Test
    void enter_revisionChangedDuringCalculationRollsBackBeforeCycleAdvance() {
        when(calculator.calculate(cycle)).thenReturn(batch());
        PerfSheet changed = sheet("s1", "user001", "张三", "0", "5");
        changed.setRevision(1);
        when(sheetDao.lockById("s1")).thenReturn(changed);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.enter("c1"));

        assertTrue(error.getMessage().contains("发生变化"));
        verify(cycleMapper, never()).completeBaseline(anyString(), anyString(), anyString(), anyString());
        verify(versionDao, never()).insert(any());
    }

    @Test
    void enter_oldConfSnapshotRejectedBeforeCalculation() {
        org.farm2.perf.dto.cycle.ConfSnapshot old = new org.farm2.perf.dto.cycle.ConfSnapshot();
        old.setVersion(3);
        when(snapshotParser.parse(cycle)).thenReturn(old);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.enter("c1"));

        assertTrue(error.getMessage().contains("快照版本过旧"));
        verify(calculator, never()).calculate(any());
        verify(versionDao, never()).insert(any());
    }

    @Test
    void enter_blockedExternalFactsRejectedBeforeAnyVersionWrite() {
        when(calculator.calculate(cycle)).thenReturn(batch());
        when(externalFactResolver.blockedDetails(any())).thenReturn(List.of("user001 / 引用参数 history"));

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.enter("c1"));

        assertTrue(error.getMessage().contains("阻断型外部引用缺失"));
        verify(versionDao, never()).insert(any());
        verify(cycleMapper, never()).completeBaseline(any(), any(), any(), any());
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void currentResultJsonIsCompactWhileVersionSnapshotKeepsFullEvidence() {
        PerfFormalResultBatch batch = batch();
        EngineOutput output = batch.getMembers().get(0).getOutput();
        output.setItemScores(new java.util.ArrayList<>(List.of(new EngineOutput.ItemScoreDetail())));
        output.setTicketScores(new java.util.ArrayList<>(List.of(new EngineOutput.TicketScoreDetail())));
        output.getGrade().setTimeline(List.of(new EngineOutput.TimelineStep()));
        output.setWarnings(new java.util.ArrayList<>());
        for (int i = 0; i < 25; i++) {
            EngineOutput.Warning warning = new EngineOutput.Warning();
            warning.setCode("DROPPED_TICKET");
            warning.setMessage("x".repeat(1000) + i);
            output.getWarnings().add(warning);
        }
        when(calculator.calculate(cycle)).thenReturn(batch);

        service.enter("c1");

        ArgumentCaptor<String> currentJson = ArgumentCaptor.forClass(String.class);
        verify(sheetMapper).writeBaselineResult(eq("s1"), any(), any(), any(), any(), currentJson.capture(),
                eq(0), anyString(), anyString());
        assertFalse(currentJson.getValue().contains("itemScores"));
        assertFalse(currentJson.getValue().contains("ticketScores"));
        assertFalse(currentJson.getValue().contains("timeline"));
        ArgumentCaptor<Map> snapshots = ArgumentCaptor.forClass(Map.class);
        verify(snapshotService, org.mockito.Mockito.atLeastOnce())
                .save(eq("VERSION"), anyString(), snapshots.capture());
        Map<String, Object> first = snapshots.getAllValues().get(0);
        String full = com.alibaba.fastjson2.JSON.toJSONString(first.get("AFTERRESULT"));
        assertTrue(full.contains("itemScores"));
        assertTrue(full.contains("ticketScores"));
        assertTrue(full.contains("timeline"));
        ArgumentCaptor<PerfRversion> versions = ArgumentCaptor.forClass(PerfRversion.class);
        verify(versionDao, org.mockito.Mockito.atLeastOnce()).insert(versions.capture());
        String warnSummary = versions.getAllValues().get(0).getWarnjson();
        assertTrue(warnSummary.contains("\"count\":25"));
        assertTrue(warnSummary.contains("\"truncated\":true"));
        assertTrue(warnSummary.length() < 10000);
    }

    @Test
    void pureRecordProject_usesSchemeStructureAndDoesNotCountAsPending() {
        PerfFormalResultBatch batch = batch();
        batch.getScheme().setNoGrade(true);
        batch.getScheme().setGitems(List.of());
        batch.getScheme().setRefs(List.of());
        EngineOutput output = batch.getMembers().get(0).getOutput();
        output.setComputable(false);
        output.setPendingReason("TOTAL_NULL");
        output.setTotalScore(null);
        when(calculator.calculate(cycle)).thenReturn(batch);

        PerfBaselineResult result = service.enter("c1");
        assertEquals(Integer.valueOf(0), result.getPendingCount());
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(sheetMapper).writeBaselineResult(eq("s1"), eq(null), any(), any(), any(), json.capture(),
                eq(0), anyString(), anyString());
        normal.setResultjson(json.getValue());
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(1), true)));

        service.assertResultComplete("c1");
        PerfSheetResultSnapshot shot = com.alibaba.fastjson2.JSON.parseObject(
                json.getValue(), PerfSheetResultSnapshot.class);
        assertTrue(shot.isPureRecordProject());
        assertTrue(shot.getResultVersionId() != null);
    }

    @Test
    void assertComplete_rejectsPendingNormalButIgnoresSpecial() {
        PerfFormalResultBatch batch = batch();
        batch.getMembers().get(0).getOutput().setComputable(false);
        batch.getMembers().get(0).getOutput().setPendingReason("NO_VOTE");
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(0), false)));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(1), true)));

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.assertResultComplete("c1"));
        assertTrue(error.getMessage().contains("张三"));
        assertFalse(error.getMessage().contains("李四"));
    }

    @Test
    void complete_passesSharedHardGateAndLocksCalibration() {
        cycle.setCstate("5");
        PerfFormalResultBatch batch = batch();
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(0), false)));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(1), true)));
        when(cycleMapper.completeCalibration(eq("c1"), anyString(), anyString())).thenReturn(1);

        service.complete("c1");

        verify(cycleMapper).completeCalibration(eq("c1"), anyString(), anyString());
        verify(auditService).append(eq("CYCLE"), eq("c1"), eq("CALIBRATION_COMPLETE"),
                any(), any(), anyString());
        //方案 A：完成校准后同事务自动进入公示
        verify(publicityTransition).start("c1");
    }

    @Test
    void complete_pendingPersonPreventsLock() {
        cycle.setCstate("5");
        PerfFormalResultBatch batch = batch();
        batch.getMembers().get(0).getOutput().setComputable(false);
        batch.getMembers().get(0).getOutput().setPendingReason("NO_VOTE");
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(0), false)));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(1), true)));

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.complete("c1"));

        assertTrue(error.getMessage().contains("张三"));
        verify(cycleMapper, never()).completeCalibration(anyString(), anyString(), anyString());
    }

    @Test
    void complete_alreadyCompletedCannotRepeat() {
        cycle.setCstate("5");
        cycle.setCalibtime("20261122000000");

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.complete("c1"));

        assertTrue(error.getMessage().contains("已经完成"));
        verify(cycleMapper, never()).completeCalibration(anyString(), anyString(), anyString());
    }

    @Test
    void preview_runsWholeDraftCalculationWithoutAnyDatabaseWrite() {
        cycle.setCstate("5");
        cycle.setResultrev(3);
        normal.setCycleid("c1");
        special.setCycleid("c1");
        PerfFormalResultBatch batch = batch();
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(0), false)));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(1), true)));
        batch.getInputs().put("user001", new java.util.LinkedHashMap<>(Map.of("marker", "before")));
        batch.getInputs().put("user002", new java.util.LinkedHashMap<>(Map.of("marker", "other")));
        when(sheetDao.findById("s1")).thenReturn(normal);

        PerfCalibrationRequest request = new PerfCalibrationRequest();
        request.setSheetId("s1");
        request.setResultRev(3);
        request.setCoef(new BigDecimal("1.25"));
        PerfCalibrationDraft draft = new PerfCalibrationDraft();
        draft.setSheet(normal);
        draft.setScheme(batch.getScheme());
        draft.setRequest(request);
        draft.setBeforeCoef(BigDecimal.ONE);
        draft.setChanged(true);
        when(inputService.prepare(cycle, normal, batch.getScheme(), request, false)).thenReturn(draft);

        CycleRuntimeDataProvider provider = org.mockito.Mockito.mock(CycleRuntimeDataProvider.class);
        when(provider.scheme()).thenReturn(batch.getScheme());
        when(provider.roster()).thenReturn(batch.getMembers().stream()
                .map(RosterGradeContext.Member::getPerson).toList());
        when(provider.votesOf(anyString())).thenReturn(List.of());
        when(provider.sharedVotesOf(anyString())).thenReturn(List.of());
        when(provider.eventsOf(anyString())).thenReturn(List.of());
        when(provider.paramValues(anyString())).thenReturn(Map.of());
        when(provider.refScoresOf(anyString())).thenReturn(Map.of());
        when(calculator.calculate(eq(cycle), any(), anySet())).thenAnswer(invocation -> {
            java.util.function.UnaryOperator<CycleRuntimeDataProvider> customizer = invocation.getArgument(1);
            customizer.apply(provider);
            return batch;
        });

        PerfCalibrationPreview preview = service.preview(request);

        assertEquals("c1", preview.getCycleId());
        assertEquals(Integer.valueOf(3), preview.getResultRev());
        assertNull(preview.getVersionId());
        assertEquals(2, preview.getImpacts().size());
        assertTrue(preview.getImpacts().stream().anyMatch(item -> "s1".equals(item.getSheetid())));
        assertTrue(preview.getInput().containsKey("scoreRows"));
        verify(provider).applyCalibration(any());
        verify(calibrationWriter, never()).write(any());
        verify(versionDao, never()).insert(any());
        verify(versionItemDao, never()).insert(any());
        verify(snapshotService, never()).save(anyString(), anyString(), any());
        verify(sheetMapper, never()).writeCalibrationCoef(anyString(), any(), any(), anyString(), anyString());
        verify(sheetMapper, never()).writeCalibrationResult(anyString(), any(), any(), any(), any(),
                anyString(), any(), anyString(), anyString());
        verify(sheetMapper, never()).writeBaselineResult(anyString(), any(), any(), any(), any(),
                anyString(), any(), anyString(), anyString());
        verify(cycleMapper, never()).bumpCalibrationResultRev(anyString(), any(), anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), anyString());
        //预览给目标人开算分留痕，供前端得分树下钻
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Set> previewTraceKeys = ArgumentCaptor.forClass(Set.class);
        verify(calculator).calculate(eq(cycle), any(), previewTraceKeys.capture());
        assertEquals(Set.of("user001"), previewTraceKeys.getValue());
    }

    @Test
    void sheet_opensTraceForTargetPersonAndReturnsItsOutput() {
        cycle.setCstate("5");
        normal.setCycleid("c1");
        special.setCycleid("c1");
        PerfFormalResultBatch batch = batch();
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(0), false)));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(1), true)));
        when(sheetDao.findById("s1")).thenReturn(normal);
        when(calculator.calculate(eq(cycle), any(), anySet())).thenReturn(batch);
        when(versionDao.listBySheet("s1")).thenReturn(List.of());
        when(versionDao.listLinkedBySheet("s1")).thenReturn(List.of());

        PerfCalibrationSheetView view = service.sheet("s1");

        assertEquals("c1", view.getCycleId());
        assertSame(batch.getMembers().get(0).getOutput(), view.getResult().getOutput());
        //只读“结果依据”窗同样只给当前查看人开留痕
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Set> traceKeys = ArgumentCaptor.forClass(Set.class);
        verify(calculator).calculate(eq(cycle), any(), traceKeys.capture());
        assertEquals(Set.of("user001"), traceKeys.getValue());
    }

    @Test
    void versions_mergeOwnMainAndLinkedVersions() {
        cycle.setCstate("5");
        normal.setCycleid("c1");
        special.setCycleid("c1");
        when(sheetDao.findById("s1")).thenReturn(normal);
        PerfRversion own = version("v-own", "s1", 1, "20261122000000");
        PerfRversion linked = version("v-linked", "s2", 2, "20261122010000");
        when(versionDao.listBySheet("s1")).thenReturn(List.of(own));
        when(versionDao.listLinkedBySheet("s1")).thenReturn(List.of(linked));

        var entries = service.versions("s1");

        assertEquals(2, entries.size());
        assertEquals("v-linked", entries.get(0).getVersion().getId());
        assertEquals("LINK", entries.get(0).getRelation());
        assertEquals("李四", entries.get(0).getSourceObjname());
        assertEquals("MAIN", entries.get(1).getRelation());
    }

    @Test
    void sheets_currentVersionAnchorUsesActualAffectingVersion() {
        cycle.setCstate("5");
        normal.setCycleid("c1");
        special.setCycleid("c1");
        PerfFormalResultBatch batch = batch();
        var normalSnapshot = snapshotOf(batch.getMembers().get(0), false);
        normalSnapshot.setResultVersionId("v-linked");
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(normalSnapshot));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(1), true)));
        PerfRversion own = version("v-own", "s1", 1, "20261122000000");
        PerfRversion linked = version("v-linked", "s2", 2, "20261122010000");
        when(versionDao.listByCycle("c1")).thenReturn(List.of(own, linked));

        var view = service.sheets("c1", new PerfPublicityFilter());
        var row = view.getRows().stream().filter(r -> "s1".equals(r.getSheetId())).findFirst().orElseThrow();

        assertEquals("v-linked", row.getVersionId());
        assertTrue(row.isLinkedVersion());
        assertEquals("李四", row.getSourceObjname());
    }

    @Test
    void sheets_flagsRowWhenAnchoredVersionComesFromAppealFinish() {
        cycle.setCstate("6");
        normal.setCycleid("c1");
        special.setCycleid("c1");
        PerfFormalResultBatch batch = batch();
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(0), false)));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(1), true)));
        PerfRversion appealVersion = version("v-appeal", "s1", 3, "20261124170000");
        appealVersion.setSource("2");
        when(versionDao.listByCycle("c1")).thenReturn(List.of(appealVersion));

        var view = service.sheets("c1", new PerfPublicityFilter());
        var row = view.getRows().stream().filter(r -> "s1".equals(r.getSheetId())).findFirst().orElseThrow();

        assertTrue(row.isAppealAdjusted(), "锚点版本来源申诉办结时管理端行打已调整标识");
    }

    @Test
    void submit_recalculatesAndWritesOneVersionAndImpactsAtomically() {
        cycle.setCstate("5");
        cycle.setResultrev(3);
        normal.setCycleid("c1");
        special.setCycleid("c1");
        PerfFormalResultBatch before = batch();
        PerfFormalResultBatch after = batch();
        after.getInputs().put("user001", new java.util.LinkedHashMap<>(Map.of("marker", "after")));
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(before.getMembers().get(0), false)));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(before.getMembers().get(1), true)));
        when(sheetDao.findById("s1")).thenReturn(normal);
        when(calculator.calculate(cycle)).thenReturn(before);
        CycleRuntimeDataProvider provider = org.mockito.Mockito.mock(CycleRuntimeDataProvider.class);
        when(provider.scheme()).thenReturn(after.getScheme());
        when(provider.roster()).thenReturn(after.getMembers().stream()
                .map(RosterGradeContext.Member::getPerson).toList());
        when(provider.votesOf(anyString())).thenReturn(List.of());
        when(provider.sharedVotesOf(anyString())).thenReturn(List.of());
        when(provider.eventsOf(anyString())).thenReturn(List.of());
        when(provider.paramValues(anyString())).thenReturn(Map.of());
        when(provider.refScoresOf(anyString())).thenReturn(Map.of());
        when(calculator.calculate(eq(cycle), any(), anySet())).thenAnswer(invocation -> {
            java.util.function.UnaryOperator<CycleRuntimeDataProvider> customizer = invocation.getArgument(1);
            customizer.apply(provider);
            return after;
        });
        PerfCalibrationRequest request = new PerfCalibrationRequest();
        request.setSheetId("s1");
        request.setResultRev(3);
        request.setReason("纠正原始评分");
        request.setCoef(new BigDecimal("1.25"));
        PerfCalibrationDraft draft = new PerfCalibrationDraft();
        draft.setSheet(normal);
        draft.setScheme(after.getScheme());
        draft.setRequest(request);
        draft.setBeforeCoef(BigDecimal.ONE);
        draft.setChanged(true);
        when(inputService.prepare(cycle, normal, after.getScheme(), request, true)).thenReturn(draft);
        when(versionDao.nextVersionNo("s1")).thenReturn(2);
        when(sheetMapper.writeCalibrationCoef(anyString(), any(), any(), anyString(), anyString())).thenReturn(1);
        when(sheetMapper.writeCalibrationResult(anyString(), any(), any(), any(), any(), anyString(),
                any(), anyString(), anyString())).thenReturn(1);
        when(cycleMapper.bumpCalibrationResultRev(eq("c1"), eq(3), anyString(), anyString())).thenReturn(1);

        PerfCalibrationPreview result = service.submit(request);

        assertEquals(Integer.valueOf(4), result.getResultRev());
        assertEquals(2, result.getImpacts().size());
        ArgumentCaptor<PerfRversion> version = ArgumentCaptor.forClass(PerfRversion.class);
        verify(versionDao).insert(version.capture());
        assertEquals("1", version.getValue().getSource());
        assertEquals(Integer.valueOf(2), version.getValue().getVersionno());
        assertEquals(Integer.valueOf(4), version.getValue().getResultrev());
        verify(versionItemDao, org.mockito.Mockito.times(2)).insert(any());
        verify(sheetMapper).writeCalibrationCoef(eq("s1"), eq(new BigDecimal("1.25")), eq(0),
                anyString(), anyString());
        verify(sheetMapper, org.mockito.Mockito.times(2)).writeCalibrationResult(anyString(), any(), any(),
                any(), any(), anyString(), eq(0), anyString(), anyString());
        verify(cycleMapper).bumpCalibrationResultRev(eq("c1"), eq(3), anyString(), anyString());
        verify(auditService).append(eq("CYCLE"), eq("c1"), eq("CALIBRATION_SUBMIT"),
                any(), any(), anyString());
        //提交落库链路不开留痕，版本快照不膨胀
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Set> submitTraceKeys = ArgumentCaptor.forClass(Set.class);
        verify(calculator).calculate(eq(cycle), any(), submitTraceKeys.capture());
        assertTrue(submitTraceKeys.getValue().isEmpty());
    }

    /*--------------------------------- R3c 申诉办结落账（applyAppealFinish） ---------------------------------*/

    @Test
    void applyAppealFinish_usesAppealSideSqlAndSource2VersionWithoutCoef() {
        cycle.setCstate("6");
        cycle.setResultrev(3);
        normal.setCycleid("c1");
        special.setCycleid("c1");
        PerfFormalResultBatch before = batch();
        PerfFormalResultBatch after = batch();
        after.getInputs().put("user001", new java.util.LinkedHashMap<>(Map.of("marker", "after")));
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(before.getMembers().get(0), false)));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(before.getMembers().get(1), true)));
        when(sheetDao.findById("s1")).thenReturn(normal);
        when(calculator.calculate(cycle)).thenReturn(before);
        CycleRuntimeDataProvider provider = org.mockito.Mockito.mock(CycleRuntimeDataProvider.class);
        when(provider.scheme()).thenReturn(after.getScheme());
        when(provider.roster()).thenReturn(after.getMembers().stream()
                .map(RosterGradeContext.Member::getPerson).toList());
        when(provider.votesOf(anyString())).thenReturn(List.of());
        when(provider.sharedVotesOf(anyString())).thenReturn(List.of());
        when(provider.eventsOf(anyString())).thenReturn(List.of());
        when(provider.paramValues(anyString())).thenReturn(Map.of());
        when(provider.refScoresOf(anyString())).thenReturn(Map.of());
        when(calculator.calculate(eq(cycle), any(), anySet())).thenAnswer(invocation -> {
            java.util.function.UnaryOperator<CycleRuntimeDataProvider> customizer = invocation.getArgument(1);
            customizer.apply(provider);
            return after;
        });
        //申诉请求：无 coef、无 reason（意见走独立参数）；草稿零修改也必须放行
        PerfCalibrationRequest request = new PerfCalibrationRequest();
        request.setSheetId("s1");
        request.setResultRev(3);
        PerfCalibrationDraft draft = new PerfCalibrationDraft();
        draft.setSheet(normal);
        draft.setScheme(after.getScheme());
        draft.setRequest(request);
        draft.setBeforeCoef(BigDecimal.ONE);
        draft.setChanged(false);
        when(inputService.prepare(cycle, normal, after.getScheme(), request, true)).thenReturn(draft);
        when(versionDao.nextVersionNo("s1")).thenReturn(2);
        when(sheetMapper.writeAppealResult(anyString(), any(), any(), any(), any(), anyString(),
                any(), anyString(), anyString())).thenReturn(1);
        when(cycleMapper.bumpAppealResultRev(eq("c1"), eq(3), anyString(), anyString())).thenReturn(1);
        String longOpinion = "意".repeat(600);

        org.farm2.perf.dto.appeal.PerfAppealFinishResult result =
                service.applyAppealFinish(request, "AP20261124001", longOpinion);

        assertNotNull(result);
        assertEquals(Integer.valueOf(2), result.getVersionNo());
        assertEquals(4, result.getNextResultRev());
        assertFalse(result.isChanged(), "零修改草稿也得出维持原值版本");
        assertEquals(List.of("user002"), result.getImpactedObjkeys());
        assertEquals(1, result.getImpactCount());
        ArgumentCaptor<PerfRversion> version = ArgumentCaptor.forClass(PerfRversion.class);
        verify(versionDao).insert(version.capture());
        assertEquals("2", version.getValue().getSource());
        assertEquals("AP20261124001", version.getValue().getAppealid());
        //版本 REASON 列仅容 512：全文存工单，版本副本截断
        assertEquals(org.farm2.perf.constant.PerfAppealConstants.VERSION_REASON_MAX_LEN,
                version.getValue().getReason().length());
        //6 态平行写口与申诉侧 REV 递增，校准侧 SQL 一条不许碰
        verify(sheetMapper, org.mockito.Mockito.times(2)).writeAppealResult(anyString(), any(), any(),
                any(), any(), anyString(), eq(0), anyString(), anyString());
        verify(cycleMapper).bumpAppealResultRev(eq("c1"), eq(3), anyString(), anyString());
        verify(sheetMapper, never()).writeCalibrationResult(anyString(), any(), any(), any(), any(),
                anyString(), any(), anyString(), anyString());
        verify(cycleMapper, never()).bumpCalibrationResultRev(anyString(), anyInt(), anyString(), anyString());
        //系数写口整条线不参与
        verify(sheetMapper, never()).writeCalibrationCoef(anyString(), any(), anyInt(), anyString(), anyString());
        verify(auditService).append(eq("CYCLE"), eq("c1"), eq("APPEAL_FINISH"), any(), any(), anyString());
    }

    @Test
    void applyAppealFinish_fullCompletenessGateRollsBackWhenLinkedMemberNotEntered() {
        cycle.setCstate("6");
        cycle.setResultrev(3);
        normal.setCycleid("c1");
        special.setCycleid("c1");
        //两人都是应出分应定档的普通成员；李四内存重算后未进等次
        PerfFormalResultBatch before = batch();
        PerfFormalResultBatch after = batch();
        after.getMembers().get(1).getPerson().setExempttype("0");
        //内核 attachRowSnapshots 会回写目标人 input，Map.of 不可变须换可变 Map（同 submit 夹具）
        after.getInputs().put("user001", new java.util.LinkedHashMap<>(Map.of("marker", "after")));
        EngineOutput blocked = new EngineOutput();
        blocked.setTotalScore(new BigDecimal("70"));
        blocked.setComputable(true);
        EngineOutput.GradeResult noGrade = new EngineOutput.GradeResult();
        noGrade.setNotEntered(true);
        blocked.setGrade(noGrade);
        after.getMembers().get(1).setOutput(blocked);
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(after.getMembers().get(0), false)));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(after.getMembers().get(1), false)));
        when(sheetDao.findById("s1")).thenReturn(normal);
        when(calculator.calculate(cycle)).thenReturn(before);
        CycleRuntimeDataProvider provider = org.mockito.Mockito.mock(CycleRuntimeDataProvider.class);
        when(provider.scheme()).thenReturn(after.getScheme());
        when(provider.roster()).thenReturn(after.getMembers().stream()
                .map(RosterGradeContext.Member::getPerson).toList());
        when(provider.votesOf(anyString())).thenReturn(List.of());
        when(provider.sharedVotesOf(anyString())).thenReturn(List.of());
        when(provider.eventsOf(anyString())).thenReturn(List.of());
        when(provider.paramValues(anyString())).thenReturn(Map.of());
        when(provider.refScoresOf(anyString())).thenReturn(Map.of());
        when(calculator.calculate(eq(cycle), any(), anySet())).thenAnswer(invocation -> {
            java.util.function.UnaryOperator<CycleRuntimeDataProvider> customizer = invocation.getArgument(1);
            customizer.apply(provider);
            return after;
        });
        PerfCalibrationRequest request = new PerfCalibrationRequest();
        request.setSheetId("s1");
        PerfCalibrationDraft draft = new PerfCalibrationDraft();
        draft.setSheet(normal);
        draft.setScheme(after.getScheme());
        draft.setRequest(request);
        draft.setBeforeCoef(BigDecimal.ONE);
        draft.setChanged(true);
        when(inputService.prepare(cycle, normal, after.getScheme(), request, true)).thenReturn(draft);

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.applyAppealFinish(request, "AP20261124002", "维持或调整"));
        assertTrue(error.getMessage().contains("结果完整性检查未通过"));
        assertTrue(error.getMessage().contains("李四：未进入最终等次"));
        //闸在内核任何写入之前：版本、结果、REV、正式输入全部零调用
        verify(versionDao, never()).insert(any());
        verify(versionItemDao, never()).insert(any());
        verify(sheetMapper, never()).writeAppealResult(anyString(), any(), any(), any(), any(),
                anyString(), any(), anyString(), anyString());
        verify(cycleMapper, never()).bumpAppealResultRev(anyString(), anyInt(), anyString(), anyString());
        verify(calibrationWriter, never()).write(any());
    }

    private static PerfRversion version(String id, String sheetId, int versionNo, String ctime) {
        PerfRversion version = new PerfRversion();
        version.setId(id);
        version.setCycleid("c1");
        version.setSheetid(sheetId);
        version.setVersionno(versionNo);
        version.setCtime(ctime);
        version.setReason("校准");
        version.setCuserkey("admin");
        return version;
    }

    private PerfFormalResultBatch batch() {
        PerfFormalResultBatch batch = new PerfFormalResultBatch();
        Scheme scheme = new Scheme();
        scheme.setNoGrade(false);
        batch.setScheme(scheme);
        batch.setExternalFacts(PerfResultExternalFacts.empty());
        batch.getMembers().add(member("user001", "90", false));
        batch.getMembers().add(member("user002", "80", true));
        batch.getInputs().put("user001", Map.of("marker", "a"));
        batch.getInputs().put("user002", Map.of("marker", "b"));
        return batch;
    }

    private static RosterGradeContext.Member member(String objkey, String score, boolean special) {
        EngineInput.Person person = new EngineInput.Person();
        person.setObjkey(objkey);
        person.setExempttype(special ? "1" : "0");
        EngineOutput output = new EngineOutput();
        output.setTotalScore(new BigDecimal(score));
        output.setComputable(true);
        if (!special) {
            EngineOutput.GradeResult grade = new EngineOutput.GradeResult();
            grade.setFinalGrade("A");
            grade.setGradeByScoreOnly("A");
            grade.setRankNo(1L);
            output.setGrade(grade);
        }
        RosterGradeContext.Member member = new RosterGradeContext.Member();
        member.setPerson(person);
        member.setOutput(output);
        return member;
    }

    private static PerfSheetResultSnapshot snapshotOf(RosterGradeContext.Member member, boolean special) {
        PerfSheetResultSnapshot snapshot = new PerfSheetResultSnapshot();
        snapshot.setExpectedResult(!special);
        snapshot.setExpectedReason(special ? "EXEMPT" : "NORMAL_REQUIRED");
        snapshot.setGradeRequired(true);
        snapshot.setOutput(member.getOutput());
        return snapshot;
    }

    private static PerfSheet sheet(String id, String objkey, String name, String exempt, String state) {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(id);
        sheet.setObjkey(objkey);
        sheet.setObjname(name);
        sheet.setExempttype(exempt);
        sheet.setSstate(state);
        sheet.setState("1");
        sheet.setRevision(0);
        return sheet;
    }

    /*--------------------------------- R2c 公示合并进考核结果工作台 ---------------------------------*/

    private static final String GRADE_JSON = "{\"grades\":["
            + "{\"key\":\"A\",\"name\":\"优秀\",\"sort\":1},"
            + "{\"key\":\"B\",\"name\":\"合格\",\"sort\":2}],\"distScope\":\"1\",\"gradeTree\":[]}";

    private org.farm2.perf.dto.cycle.ConfSnapshot publicitySnapshot(boolean noGrade) {
        org.farm2.perf.dto.cycle.ConfSnapshot snapshot = new org.farm2.perf.dto.cycle.ConfSnapshot();
        snapshot.setVersion(4);
        org.farm2.perf.dto.cycle.ConfSnapshot.Project project =
                new org.farm2.perf.dto.cycle.ConfSnapshot.Project();
        project.setNoGrade(noGrade);
        project.setGradeJson(noGrade ? "{\"grades\":[],\"distScope\":null,\"gradeTree\":[]}" : GRADE_JSON);
        project.setPublishDays(5);
        project.setAppealDays(10);
        snapshot.setProject(project);
        return snapshot;
    }

    private PerfPublicityFilter filter(String orgId, String grade, String keyword) {
        PerfPublicityFilter f = new PerfPublicityFilter();
        f.setOrgId(orgId);
        f.setGrade(grade);
        f.setKeyword(keyword);
        return f;
    }

    /** sheets 行装配要求每张表有评价收口基线（currentSnapshot 读取 RESULTJSON） */
    private void stubBaselines() {
        PerfFormalResultBatch batch = batch();
        normal.setCycleid("c1");
        special.setCycleid("c1");
        normal.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(0), false)));
        special.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(
                snapshotOf(batch.getMembers().get(1), true)));
    }

    @Test
    void sheets_state5MergesPublicityFieldsAndSelection() {
        stubBaselines();
        cycle.setCstate("5");
        normal.setCycleid("c1");
        special.setCycleid("c1");
        normal.setOrgid("o1");
        normal.setGrade("A");
        when(snapshotParser.parse(cycle)).thenReturn(publicitySnapshot(false));
        when(publicMapper.listSheetIdsByCycle("c1")).thenReturn(List.of("s1"));
        when(versionDao.listByCycle("c1")).thenReturn(List.of());

        var view = service.sheets("c1", new PerfPublicityFilter());

        assertTrue(view.isEditable());
        assertNull(view.getPublishEnd());
        assertNotNull(view.getProjectedPublishEnd());
        assertTrue(view.getProjectedPublishEnd().endsWith("235959"));
        assertEquals(1, view.getPublicityTotal());
        assertEquals(List.of("A", "B"),
                view.getGradeOptions().stream().map(g -> g.getKey()).toList());
        var normalRow = view.getRows().stream().filter(r -> "s1".equals(r.getSheetId())).findFirst().orElseThrow();
        assertTrue(normalRow.isSelected());
        assertEquals("优秀", normalRow.getGradeName());
        var specialRow = view.getRows().stream().filter(r -> "s2".equals(r.getSheetId())).findFirst().orElseThrow();
        assertFalse(specialRow.isSelected());
    }

    @Test
    void sheets_filtersByOrgSubtreeGradeAndKeyword() {
        stubBaselines();
        cycle.setCstate("5");
        normal.setCycleid("c1");
        special.setCycleid("c1");
        normal.setOrgid("o1");
        normal.setGrade("A");
        special.setOrgid("o2");
        special.setGrade("B");
        when(snapshotParser.parse(cycle)).thenReturn(publicitySnapshot(false));
        when(versionDao.listByCycle("c1")).thenReturn(List.of());
        OrgTreeCode tree = new OrgTreeCode();
        tree.setId("org-rd");
        tree.setTreecode("T01T02");
        when(scopeMapper.findOrgTreeCodes(List.of("org-rd"))).thenReturn(List.of(tree));
        when(scopeMapper.findOrgIdsByTreeCodes(List.of("T01T02"))).thenReturn(List.of("o1"));

        //机构子树：只剩 s1（o1），s2（o2）被过滤；已选全集仍由 publicityTotal 独立计数
        var byOrg = service.sheets("c1", filter("org-rd", null, null));
        assertEquals(List.of("s1"), byOrg.getRows().stream().map(r -> r.getSheetId()).toList());

        //等次过滤
        var byGrade = service.sheets("c1", filter(null, "B", null));
        assertEquals(List.of("s2"), byGrade.getRows().stream().map(r -> r.getSheetId()).toList());

        //登录名关键字
        var byKeyword = service.sheets("c1", filter(null, null, "user001"));
        assertEquals(List.of("s1"), byKeyword.getRows().stream().map(r -> r.getSheetId()).toList());

        //未知机构→空候选
        when(scopeMapper.findOrgTreeCodes(List.of("ghost"))).thenReturn(List.of());
        var empty = service.sheets("c1", filter("ghost", null, null));
        assertTrue(empty.getRows().isEmpty());
    }

    @Test
    void sheets_noGradeProjectRejectsGradeFilterAndShowsBuDingDang() {
        stubBaselines();
        cycle.setCstate("5");
        normal.setCycleid("c1");
        special.setCycleid("c1");
        when(snapshotParser.parse(cycle)).thenReturn(publicitySnapshot(true));
        when(versionDao.listByCycle("c1")).thenReturn(List.of());

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.sheets("c1", filter(null, "A", null)));
        assertTrue(error.getMessage().contains("不定档"));

        var view = service.sheets("c1", new PerfPublicityFilter());
        assertTrue(view.isNoGrade());
        assertTrue(view.getGradeOptions().isEmpty());
        var normalRow = view.getRows().stream().filter(r -> "s1".equals(r.getSheetId())).findFirst().orElseThrow();
        assertEquals("不定档", normalRow.getGradeName());
    }

    @Test
    void sheets_state6UsesActualDeadlinesAndState8NotEditable() {
        stubBaselines();
        normal.setCycleid("c1");
        special.setCycleid("c1");
        when(snapshotParser.parse(cycle)).thenReturn(publicitySnapshot(false));
        when(versionDao.listByCycle("c1")).thenReturn(List.of());

        cycle.setCstate("6");
        cycle.setPublishbegin("20261123101500");
        cycle.setPublishend("99991231235959");
        cycle.setAppealend("99991231235959");
        var open = service.sheets("c1", new PerfPublicityFilter());
        assertTrue(open.isEditable());
        assertEquals("99991231235959", open.getPublishEnd());
        assertNull(open.getProjectedPublishEnd());

        //过了公示截止：只读
        cycle.setPublishend("20000101000000");
        var frozen = service.sheets("c1", new PerfPublicityFilter());
        assertFalse(frozen.isEditable());

        //已发布恒只读，但仍给实际期限
        cycle.setCstate("7");
        var published = service.sheets("c1", new PerfPublicityFilter());
        assertFalse(published.isEditable());
        assertEquals("20000101000000", published.getPublishEnd());

        //已停止：无编辑权、无期限
        cycle.setCstate("8");
        var stopped = service.sheets("c1", new PerfPublicityFilter());
        assertFalse(stopped.isEditable());
        assertNull(stopped.getPublishEnd());
    }
}
