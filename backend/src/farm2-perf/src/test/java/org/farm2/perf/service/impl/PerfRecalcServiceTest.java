package org.farm2.perf.service.impl;

import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F3-1 M3b：重算服务编排单测（P4-详设 §7.6/§20.8-6）。
 * 全 Mockito：Scheme 装配由 CycleSchemeAssemblerTest 独立覆盖，此处 mock 装配器聚焦
 * 桶锁/CAS 重试/失败留痕编排；有分值端到端黄金对照留 PerfGoldenFixture。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfRecalcServiceTest {

    private static final String SHEET = "sheet1";
    private static final String CYCLE = "cyc1";
    private static final String OBJ = "user001";

    @Mock private PerfSheetDao sheetDao;
    @Mock private PerfCycleDao cycleDao;
    @Mock private PerfSheetMapper sheetMapper;
    @Mock private PerfScoreMapper scoreMapper;
    @Mock private PerfEtaskMapper etaskMapper;
    @Mock private PerfResolveFailMapper resolveFailMapper;
    @Mock private PerfKeyeventMapper keyeventMapper;
    @Mock private HrEmpStatusClassifier hrClassifier;
    @Mock private org.farm2.perf.dao.PerfSharedScoreDao sharedScoreDao;
    @Mock private PerfDynitemMapper dynitemMapper;
    @Mock private CycleSchemeAssembler schemeAssembler;
    @Mock private SchemeSnapshotLoader schemeSnapshotLoader;
    @Mock private PerfExternalFactResolver externalFactResolver;
    @Mock private PerfAuditServiceInter auditService;
    @Mock private org.farm2.perf.service.PerfRecalcRetryServiceInter retryService;

    private PerfRecalcService recalcService;

    @BeforeEach
    void setUp() {
        recalcService = new PerfRecalcService(sheetDao, cycleDao, sheetMapper, scoreMapper,
                etaskMapper, resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao, dynitemMapper,
                schemeAssembler, schemeSnapshotLoader, externalFactResolver, auditService, retryService);

        when(etaskMapper.listSkippedUnitIds(CYCLE)).thenReturn(List.of());
        when(resolveFailMapper.listSkippedUnitIds(CYCLE)).thenReturn(List.of());
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(minScheme());
        when(externalFactResolver.resolveForRuntime(any(), any(), any()))
                .thenReturn(PerfResultExternalFacts.empty());
        when(schemeSnapshotLoader.buildUniverse(any())).thenReturn(Map.of());
        when(schemeSnapshotLoader.buildSharedUniverse(any(), any())).thenReturn(Map.of());
        when(sharedScoreDao.listBySheet(anyString())).thenReturn(List.of());
        when(etaskMapper.listByCycle(CYCLE)).thenReturn(List.of());
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of());
        when(keyeventMapper.listBySheet(anyString(), anyString())).thenReturn(List.of());

        HrEmpStatusClassifier.Snapshot hrSnapshot = org.mockito.Mockito.mock(HrEmpStatusClassifier.Snapshot.class);
        when(hrSnapshot.statusCodes()).thenReturn(Map.of());
        when(hrClassifier.load()).thenReturn(hrSnapshot);
        //Map.of 不支持 null 值（TOTAL 可能为空），用 HashMap
        Map<String, Object> revision = new java.util.HashMap<>();
        revision.put("REV", 0);
        revision.put("TOTAL", null);
        when(sheetMapper.findRevisionById(SHEET)).thenReturn(revision);
    }

    @Test
    void recalc_sheetMissing_noAction() {
        when(sheetDao.findById(SHEET)).thenReturn(null);
        recalcService.recalc(SHEET);
        verify(sheetMapper, never()).casUpdateTotal(anyString(), any(), any(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void recalc_emptyVotes_writesNullTotalViaCas() {
        stubLiveSheet();
        when(sheetMapper.casUpdateTotal(eq(SHEET), any(), eq(0), anyString())).thenReturn(1);

        recalcService.recalc(SHEET);

        //无票→pending→TOTALSCORE 诚实置 null（D-28），仍走 CAS 落库
        verify(sheetMapper).casUpdateTotal(eq(SHEET), eq(null), eq(0), anyString());
    }

    @Test
    void recalc_casConflict_restartsFromInputAndNeverBlindWritesLatestRevision() {
        stubLiveSheet();
        when(sheetMapper.casUpdateTotal(eq(SHEET), any(), eq(0), anyString())).thenReturn(0);

        recalcService.recalc(SHEET);

        //同一旧输出绝不借新 REVISION 二次写回；允许的是从头再取数后的完整重试。
        verify(sheetMapper, org.mockito.Mockito.times(2))
                .casUpdateTotal(eq(SHEET), eq(null), eq(0), anyString());
        verify(sheetMapper, never()).casUpdateTotal(eq(SHEET), any(), eq(1), anyString());
        verify(sheetMapper, never()).findRevisionById(anyString());
    }

    @Test
    void recalc_afterBaseline_discardsLateWorkWithoutReadingTickets() {
        stubLiveSheet();
        cycleDao.findById(CYCLE).setCstate("5");

        recalcService.recalc(SHEET);

        verify(scoreMapper, never()).listSubmittedBySheet(anyString());
        verify(sheetMapper, never()).casUpdateTotal(anyString(), any(), any(), anyString());
        verify(retryService).clearOnSuccess(SHEET);
    }

    @Test
    void manualRecalcGate_afterBaselineThrowsInsteadOfReturningFakeSuccess() {
        stubLiveSheet();
        cycleDao.findById(CYCLE).setCstate("5");

        RuntimeException error = org.junit.jupiter.api.Assertions.assertThrows(
                RuntimeException.class, () -> recalcService.assertRecalcAllowed(SHEET));

        org.junit.jupiter.api.Assertions.assertTrue(error.getMessage().contains("旧单人重算入口已关闭"));
        verify(sheetMapper, never()).casUpdateTotal(anyString(), any(), any(), anyString());
    }

    @Test
    void recalc_exception_caughtAndRecalcFailAudited() {
        stubLiveSheet();
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenThrow(new RuntimeException("db down"));

        //D-27：异常不外抛（afterCommit 调用方不受影响）
        recalcService.recalc(SHEET);

        verify(auditService).append(eq("SHEET"), eq(SHEET), eq("RECALC_FAIL"),
                any(), any(), anyString());
        verify(sheetMapper, never()).casUpdateTotal(anyString(), any(), any(), anyString());
    }

    @Test
    void recalc_success_clearsRetryQueue() {
        //F5（D-82）：本轮无异常=成功（含 pending 空分），物理清活跃重试行，不入队
        stubLiveSheet();
        when(sheetMapper.casUpdateTotal(eq(SHEET), any(), eq(0), anyString())).thenReturn(1);

        recalcService.recalc(SHEET);

        verify(retryService).clearOnSuccess(SHEET);
        verify(retryService, never()).enqueue(anyString(), anyString(), anyString());
    }

    @Test
    void recalc_failure_enqueuesWithCycleIdAndNeverClears() {
        //F5（D-82）：失败入队带 cycleId（供强停/删除按周期收口），清队不允许触发
        stubLiveSheet();
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenThrow(new RuntimeException("db down"));

        recalcService.recalc(SHEET);

        verify(retryService).enqueue(eq(SHEET), eq(CYCLE), contains("db down"));
        verify(retryService, never()).clearOnSuccess(anyString());
    }

    /*--------------------------------- helpers ---------------------------------*/

    private void stubLiveSheet() {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(SHEET);
        sheet.setCycleid(CYCLE);
        sheet.setState("1");
        sheet.setObjkey(OBJ);
        sheet.setRevision(0);
        sheet.setCoef(BigDecimal.ONE);
        when(sheetDao.findById(SHEET)).thenReturn(sheet);
        when(sheetDao.listByCycle(CYCLE)).thenReturn(List.of(sheet));

        PerfCycle cycle = new PerfCycle();
        cycle.setId(CYCLE);
        cycle.setCstate("4");
        cycle.setConfjson("{}");
        when(cycleDao.findById(CYCLE)).thenReturn(cycle);
    }

    private Scheme minScheme() {
        Scheme scheme = new Scheme();
        Scheme.Group root = new Scheme.Group();
        root.setId("g1");
        root.setGrpkey("g001");
        root.setParentId("NONE");
        root.setGrouptype("1");//聚合根组（switch 对 null 抛 NPE，必须显式）
        root.setChildaggr("weighted_sum");
        scheme.setGroups(List.of(root));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        unit.setGroupId("g1");
        scheme.setUnits(List.of(unit));
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setGroupId("g1");
        gitem.setIndkey("ind1");
        scheme.setGitems(List.of(gitem));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }
}
