package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F6-4/F6-5 异步刷新 bean：坐标内存匹配、SSTATE/定格双守卫、按 sheet 合并重算、
 * 零成功短路、队列拒绝审计补偿；F6-5 M2 增补 skip 台账持久化/恢复废弃、撤票触发重算、
 * 坐标刷新入口（作废/停用派单）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfExtractionRefresherTest {

    @Mock
    private PerfCycleMapper cycleMapper;
    @Mock
    private PerfSheetDao sheetDao;
    @Mock
    private PerfScoreMapper scoreMapper;
    @Mock
    private PerfDataRegisterDao registerDao;
    @Mock
    private PerfResolveFailMapper resolveFailMapper;
    @Mock
    private PerfRuntimeWriter runtimeWriter;
    @Mock
    private CycleSchemeAssembler cycleSchemeAssembler;
    @Mock
    private ExtractionResolver extractionResolver;
    @Mock
    private SharedExtractionWriter sharedExtractionWriter;
    @Mock
    private PerfRecalcService recalcService;
    @Mock
    private PerfAuditServiceInter auditService;

    private PerfExtractionRefresher refresher;

    @BeforeEach
    void setUp() {
        //同步执行器：回调内联跑完，测试确定性
        refresher = new PerfExtractionRefresher(cycleMapper, sheetDao, scoreMapper, registerDao,
                resolveFailMapper, runtimeWriter, cycleSchemeAssembler, extractionResolver,
                sharedExtractionWriter, recalcService, auditService, Runnable::run);
        //mock 默认返 null，跳过键查询统一兜底空列表（loadSkippedKeys 要遍历）
        when(resolveFailMapper.listSkippedReasons(anyString())).thenReturn(List.of());
        when(cycleMapper.lockById(anyString())).thenAnswer(inv -> cycleMapper.listInFlightCycles().stream()
                .filter(c -> inv.getArgument(0).equals(c.getId())).findFirst().orElse(null));
    }

    private PerfPushCommand command(String regKey) {
        PerfPushLine line = new PerfPushLine();
        line.setRegKey(regKey);
        PerfPushCommand cmd = new PerfPushCommand();
        cmd.setBatchId("B1");
        cmd.setLines(List.of(line));
        return cmd;
    }

    private PerfReceiveResult successResult() {
        PerfReceiveResult r = new PerfReceiveResult();
        r.setSuccess(1);
        r.setTotal(1);
        return r;
    }

    private PerfDataRegister register(String regKey, String indid, String valuekey) {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg1");
        r.setRegkey(regKey);
        r.setIndid(indid);
        r.setValuekey(valuekey);
        return r;
    }

    private PerfCycle cycle() {
        PerfCycle c = new PerfCycle();
        c.setId("c1");
        c.setBegindate("20260101");
        c.setEnddate("20260131");
        c.setCstate("3");
        return c;
    }

    private PerfSheet sheet(String id, String sstate) {
        PerfSheet s = new PerfSheet();
        s.setId(id);
        s.setCycleid("c1");
        s.setSstate(sstate);
        return s;
    }

    private Scheme schemeWithExtractUnit(String indid, String valuekey) {
        Scheme scheme = new Scheme();
        String evalref = "{\"name\":\"ERP 推送\",\"items\":{\"gi1\":{\"values\":{"
                + "\"" + valuekey + "\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}}}}";
        Scheme.Unit u = new Scheme.Unit();
        u.setId("eu1");
        u.setGroupId("g1");
        u.setEvaltype("7");
        u.setEvalref(PerfEvalRefUtils.normalize(evalref, "7"));
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId("gi1");
        gi.setGroupId("g1");
        gi.setIndid(indid);
        gi.setIndkey("i001");
        scheme.setUnits(List.of(u));
        scheme.setGitems(List.of(gi));
        scheme.ensureIndexes();
        return scheme;
    }

    private ExtractionResolver.ExtractResult resultWithTicket() {
        PerfScore t = new PerfScore();
        t.setId("sc1");
        return new ExtractionResolver.ExtractResult("eu1", List.of(t), List.of(), false, 0);
    }

    @Test
    void matchedUnitOnOpenedSheetRefreshesAndRecalcs() {
        when(registerDao.findEnabledByRegKey("P-i001-value"))
                .thenReturn(register("P-i001-value", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(schemeWithExtractUnit("ind1", "value"));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("s1", "3")));
        when(scoreMapper.countFrozenSystemTickets("s1", "eu1")).thenReturn(0);
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(resultWithTicket());

        refresher.afterValuesCommitted(command("P-i001-value"), successResult());

        verify(extractionResolver).resolve(any(), any(), any(), any());
        verify(recalcService).recalc("s1");
    }

    @Test
    void refreshRecalcRunsOnlyAfterOuterTransactionCommit() {
        when(registerDao.findEnabledByRegKey("P-i001-value"))
                .thenReturn(register("P-i001-value", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(schemeWithExtractUnit("ind1", "value"));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("s1", "3")));
        when(scoreMapper.countFrozenSystemTickets("s1", "eu1")).thenReturn(0);
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(resultWithTicket());
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            refresher.afterValuesCommitted(command("P-i001-value"), successResult());
            verify(recalcService, never()).recalc(anyString());

            for (var synchronization : org.springframework.transaction.support
                    .TransactionSynchronizationManager.getSynchronizations()) {
                synchronization.afterCommit();
            }
            verify(recalcService).recalc("s1");
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void baselineClosedAtCycleLockDropsLateRefreshBeforeAnyTicketOrLedgerWrite() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        PerfCycle closed = cycle();
        closed.setCstate("5");
        org.mockito.Mockito.doReturn(closed).when(cycleMapper).lockById("c1");

        refresher.afterValuesCommitted(command("k"), successResult());

        verify(extractionResolver, never()).resolve(any(), any(), any(), any());
        verify(runtimeWriter, never()).insertResolveFails(anyList(), any());
        verify(resolveFailMapper, never()).discardAutoSkippedByKeys(anyList(), anyString(), anyString());
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void unopenedSheetSkipped() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(schemeWithExtractUnit("ind1", "value"));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("s1", "2")));

        refresher.afterValuesCommitted(command("k"), successResult());

        verify(extractionResolver, never()).resolve(any(), any(), any(), any());
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void frozenTicketSkipsUnit() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(schemeWithExtractUnit("ind1", "value"));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("s1", "5")));
        when(scoreMapper.countFrozenSystemTickets("s1", "eu1")).thenReturn(1);

        refresher.afterValuesCommitted(command("k"), successResult());

        verify(extractionResolver, never()).resolve(any(), any(), any(), any());
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void coordinateNotReferencedNoWork() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "indOther", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(schemeWithExtractUnit("ind1", "value"));

        refresher.afterValuesCommitted(command("k"), successResult());

        verify(sheetDao, never()).listByCycle(anyString());
        verify(extractionResolver, never()).resolve(any(), any(), any(), any());
    }

    @Test
    void noInFlightCyclesNoWork() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of());

        refresher.afterValuesCommitted(command("k"), successResult());

        verify(extractionResolver, never()).resolve(any(), any(), any(), any());
    }

    @Test
    void zeroSuccessBatchShortCircuits() {
        PerfReceiveResult allFail = new PerfReceiveResult();
        allFail.setSuccess(0);
        allFail.setFail(2);

        refresher.afterValuesCommitted(command("k"), allFail);

        verify(cycleMapper, never()).listInFlightCycles();
        verify(extractionResolver, never()).resolve(any(), any(), any(), any());
    }

    @Test
    void rejectedExecutionAudited() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "ind1", "value"));
        PerfExtractionRefresher rejecting = new PerfExtractionRefresher(cycleMapper, sheetDao,
                scoreMapper, registerDao, resolveFailMapper, runtimeWriter, cycleSchemeAssembler,
                extractionResolver, sharedExtractionWriter, recalcService, auditService, command1 -> {
            throw new RejectedExecutionException("queue full");
        });

        rejecting.afterValuesCommitted(command("k"), successResult());

        verify(auditService).append(eq("REGDATA"), eq("B1"),
                eq(PerfExtractionRefresher.ACT_REFRESH_REJECTED), any(), any(), anyString());
        verify(extractionResolver, never()).resolve(any(), any(), any(), any());
    }

    @Test
    void refreshFailureAuditedNotThrown() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenThrow(new RuntimeException("snapshot broken"));

        //异常被吞且落审计，不影响入池主链路
        refresher.afterValuesCommitted(command("k"), successResult());

        verify(auditService).append(eq("REGDATA"), eq("B1"),
                eq(PerfExtractionRefresher.ACT_REFRESH_FAIL), any(), any(), anyString());
    }

    @Test
    void skipOutcomePersistsLedgerAndTriggersRecalc() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(schemeWithExtractUnit("ind1", "value"));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("s1", "3")));
        when(scoreMapper.countFrozenSystemTickets("s1", "eu1")).thenReturn(0);
        ExtractionResolver.ExtractResult skip = new ExtractionResolver.ExtractResult(
                "eu1", List.of(), List.of(new PerfResolveFail()), true, 1);
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(skip);

        refresher.afterValuesCommitted(command("k"), successResult());

        //M2：刷新链 skip 台账必须落库（与开窗链对齐），撤票+落账都改变算分输入→重算
        verify(runtimeWriter).insertResolveFails(anyList(), any());
        verify(recalcService).recalc("s1");
    }

    @Test
    void skipLedgerAlreadyExistsNoDuplicateNoRecalc() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(schemeWithExtractUnit("ind1", "value"));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("s1", "3")));
        when(scoreMapper.countFrozenSystemTickets("s1", "eu1")).thenReturn(0);
        //同键跳过台账已存在（FSTATE=3），刷新再遇 skip 不重复写、无票无撤票→无任何算分变化
        when(resolveFailMapper.listSkippedReasons("c1"))
                .thenReturn(List.of(Map.of("SID", "s1", "UID", "eu1", "RSN", "零行跳过")));
        ExtractionResolver.ExtractResult skip = new ExtractionResolver.ExtractResult(
                "eu1", List.of(), List.of(new PerfResolveFail()), true, 0);
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(skip);

        refresher.afterValuesCommitted(command("k"), successResult());

        verify(runtimeWriter, never()).insertResolveFails(anyList(), any());
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void dataRecoveryDiscardsAutoSkippedLedgerAndRecalcs() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(schemeWithExtractUnit("ind1", "value"));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("s1", "3")));
        when(scoreMapper.countFrozenSystemTickets("s1", "eu1")).thenReturn(0);
        //上轮是 SKIP（台账 FSTATE=3 在），本轮数据恢复正常出票：自动跳过台账须废弃，引擎不再吞该单元
        when(resolveFailMapper.listSkippedReasons("c1"))
                .thenReturn(List.of(Map.of("SID", "s1", "UID", "eu1", "RSN", "零行跳过")));
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(resultWithTicket());

        refresher.afterValuesCommitted(command("k"), successResult());

        verify(resolveFailMapper).discardAutoSkippedByKeys(anyList(), anyString(), eq("SYSTEM"));
        verify(recalcService).recalc("s1");
    }

    @Test
    void blockRetractOutcomeTriggersRecalc() {
        when(registerDao.findEnabledByRegKey(anyString()))
                .thenReturn(register("k", "ind1", "value"));
        when(cycleMapper.listInFlightCycles()).thenReturn(List.of(cycle()));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(schemeWithExtractUnit("ind1", "value"));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("s1", "3")));
        when(scoreMapper.countFrozenSystemTickets("s1", "eu1")).thenReturn(0);
        //block 结局：无新票但取数器撤掉 1 行陈旧系统票，必须重算把错分摘掉
        ExtractionResolver.ExtractResult blocked = new ExtractionResolver.ExtractResult(
                "eu1", List.of(), List.of(), false, 1);
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(blocked);

        refresher.afterValuesCommitted(command("k"), successResult());

        verify(recalcService).recalc("s1");
    }

    @Test
    void coordRefreshEntryRejectedAudited() {
        PerfExtractionRefresher rejecting = new PerfExtractionRefresher(cycleMapper, sheetDao,
                scoreMapper, registerDao, resolveFailMapper, runtimeWriter, cycleSchemeAssembler,
                extractionResolver, sharedExtractionWriter, recalcService, auditService, command1 -> {
            throw new RejectedExecutionException("queue full");
        });

        rejecting.submitCoordRefresh(
                Set.of(new PerfExtractionRefresher.Coord("ind1", "value")), "value-cancel:v1");

        //作废派单遇队列饱和：显式审计，触发标签可追溯
        verify(auditService).append(eq("REGDATA"), eq("value-cancel:v1"),
                eq(PerfExtractionRefresher.ACT_REFRESH_REJECTED), any(), any(), anyString());
    }

    @Test
    void emptyCoordRefreshIsNoop() {
        refresher.submitCoordRefresh(Set.of(), "value-cancel:v1");

        verify(cycleMapper, never()).listInFlightCycles();
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), anyString());
    }
}
