package org.farm2.perf.service.impl;

import org.farm2.base.event.EventReceipt;
import org.farm2.perf.constant.PerfR4Constants;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfRrunDao;
import org.farm2.perf.dao.PerfRrunMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfRrun;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.event.PerfResultEventEmitter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 结果事件派发服务单测（P5-R4c）：认领三态、手工重试三段、巡检只转人工不重发、宽限候选。
 * 事务边界（self 代理）在单测注入自身、mock 环境下行为等价；真库条件翻转在 IT 验证。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfRrunDispatchServiceTest {

    @Mock PerfRrunDao rrunDao;
    @Mock PerfRrunMapper rrunMapper;
    @Mock PerfSheetDao sheetDao;
    @Mock PerfCycleDao cycleDao;
    @Mock PerfResultEventEmitter emitter;

    private PerfRrunDispatchService service;

    @BeforeEach
    void setUp() {
        service = new PerfRrunDispatchService(rrunDao, rrunMapper, sheetDao, cycleDao, emitter);
        ReflectionTestUtils.setField(service, "self", service);
        ReflectionTestUtils.setField(service, "gracePendingMs", 300000L);
        ReflectionTestUtils.setField(service, "graceClaimedMs", 900000L);
        when(sheetDao.findById("s1")).thenReturn(new PerfSheet());
        when(cycleDao.findById("c1")).thenReturn(new PerfCycle());
        when(rrunDao.findById(anyString())).thenAnswer(call -> run(call.getArgument(0), "0"));
        PerfCycle active = new PerfCycle(); active.setArchstate("0");
        when(cycleDao.lockById("c1")).thenReturn(active);
    }

    private PerfRrun run(String id, String rstate) {
        PerfRrun r = new PerfRrun();
        r.setId(id);
        r.setState("1");
        r.setCycleid("c1");
        r.setSheetid("s1");
        r.setExeckey("rule-1:c1:s1");
        r.setActiontype("PERF_RESULT.HONOR");
        r.setRstate(rstate);
        return r;
    }

    @Test
    void dispatchOne_claimLoses_skipsWithoutEmitting() {
        when(rrunMapper.claimPending(eq("r1"), anyString())).thenReturn(0);
        boolean emitted = service.dispatchOne(run("r1", "0"));
        assertFalse(emitted);
        verify(emitter, never()).emit(any(), anyString(), any());
        verify(rrunMapper, never()).markEmitted(anyString(), anyString());
    }

    @Test
    void dispatchOne_accepted_marksEmitted() {
        when(rrunMapper.claimPending(eq("r1"), anyString())).thenReturn(1);
        when(emitter.emit(any(), any(), any())).thenReturn(EventReceipt.accepted());
        boolean emitted = service.dispatchOne(run("r1", "0"));
        assertTrue(emitted);
        verify(rrunMapper).markEmitted(eq("r1"), anyString());
        verify(rrunMapper, never()).markManual(anyString(), anyString(), anyString());
    }

    @Test
    void dispatchOne_rejected_marksManualWithReason() {
        when(rrunMapper.claimPending(eq("r1"), anyString())).thenReturn(1);
        when(emitter.emit(any(), any(), any()))
                .thenReturn(EventReceipt.rejected("队列已满"));
        boolean emitted = service.dispatchOne(run("r1", "0"));
        assertFalse(emitted);
        verify(rrunMapper).markManual(eq("r1"), anyString(), eq("队列已满"));
        verify(rrunMapper, never()).markEmitted(anyString(), anyString());
    }

    @Test
    void dispatchCyclePending_iteratesEveryPendingRow() {
        when(rrunMapper.listPendingByCycle("c1")).thenReturn(List.of(run("r1", "0"), run("r2", "0")));
        when(rrunMapper.claimPending(anyString(), anyString())).thenReturn(1);
        when(emitter.emit(any(), any(), any())).thenReturn(EventReceipt.accepted());
        int emitted = service.dispatchCyclePending("c1");
        assertEquals(2, emitted);
        verify(rrunMapper).claimPending(eq("r1"), anyString());
        verify(rrunMapper).claimPending(eq("r2"), anyString());
    }

    @Test
    void retry_nonManualState_throwsAndDoesNotClaim() {
        when(rrunDao.findById("r1")).thenReturn(run("r1", PerfR4Constants.RSTATE_PENDING));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.retry("r1"));
        assertTrue(ex.getMessage().contains("待人工"));
        verify(rrunMapper, never()).claimForRetry(anyString(), anyString());
    }

    @Test
    void retry_manualButClaimLoses_throws() {
        when(rrunDao.findById("r1")).thenReturn(run("r1", PerfR4Constants.RSTATE_MANUAL));
        when(rrunMapper.claimForRetry(eq("r1"), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.retry("r1"));
        verify(emitter, never()).emit(any(), any(), any());
    }

    @Test
    void retry_manualAccepted_marksEmittedAndReturnsTrue() {
        when(rrunDao.findById("r1")).thenReturn(run("r1", PerfR4Constants.RSTATE_MANUAL));
        when(rrunMapper.claimForRetry(eq("r1"), anyString())).thenReturn(1);
        when(emitter.emit(any(), any(), any())).thenReturn(EventReceipt.accepted());
        assertTrue(service.retry("r1"));
        verify(rrunMapper).claimForRetry(eq("r1"), anyString());
        verify(rrunMapper).markEmitted(eq("r1"), anyString());
    }

    @Test
    void retry_recordMissing_throws() {
        when(rrunDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.retry("gone"));
    }

    @Test
    void archivedCycle_rejectsClaimAndRetryBeforeEmitting() {
        PerfCycle archived = new PerfCycle(); archived.setArchstate("1");
        when(cycleDao.lockById("c1")).thenReturn(archived);
        when(rrunDao.findById("r1")).thenReturn(run("r1", PerfR4Constants.RSTATE_MANUAL));
        assertThrows(RuntimeException.class, () -> service.retry("r1"));
        verify(rrunMapper, never()).claimForRetry(anyString(), anyString());
        verify(emitter, never()).emit(any(), any(), any());
    }

    @Test
    void scanStale_onlyTurnsToManualNeverReEmits() {
        when(rrunMapper.listStalePending(anyString(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of(run("p1", "0")));
        when(rrunMapper.listStaleClaimed(anyString(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of(run("c1", "1")));
        int turned = service.scanStale();
        assertEquals(2, turned);
        //巡检纪律：只转人工，绝不触发发射
        verify(emitter, never()).emit(any(), any(), any());
        verify(rrunMapper).markManual(eq("p1"), anyString(), anyString());
        verify(rrunMapper).markManual(eq("c1"), anyString(), anyString());
    }
}
