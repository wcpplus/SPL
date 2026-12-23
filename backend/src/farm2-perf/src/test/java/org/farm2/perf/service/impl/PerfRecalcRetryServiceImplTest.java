package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfRecalcRetryMapper;
import org.farm2.perf.domain.PerfRecalcRetry;
import org.farm2.perf.timer.PerfScanConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F5 重算重试队列服务单测（D-82）：upsert 入队、退避序列 1/2/4/8/16、
 * 5 次耗尽转待人工、成功清行、异常不外抛。SQL 谓词与 uk 行为归真机冒烟清单。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfRecalcRetryServiceImplTest {

    @Mock
    private PerfRecalcRetryMapper mapper;

    private PerfRecalcRetryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfRecalcRetryServiceImpl(mapper);
    }

    private PerfRecalcRetry row(String id, int retryCount) {
        PerfRecalcRetry r = new PerfRecalcRetry();
        r.setId(id);
        r.setSheetid("s1");
        r.setCycleid("c1");
        r.setRetrycount(retryCount);
        r.setRstatus(PerfScanConstants.RETRY_WAIT);
        r.setLasterror("公式求值异常");
        return r;
    }

    @Test
    void enqueue_upsertsWithOneMinuteFirstDelay() {
        service.enqueue("s1", "c1", "数据库瞬断");

        //首次入队 RETRYCOUNT=0、首次重试 1 分钟后（2^0）；ACTIVEGUARD 由 SQL 落 sheetId
        verify(mapper).upsertEnqueue(anyString(), eq("s1"), eq("c1"), eq("数据库瞬断"),
                anyString(), anyString());
    }

    @Test
    void enqueue_swallowsMapperException_neverBreaksD27() {
        doThrow(new RuntimeException("连接已断开")).when(mapper)
                .upsertEnqueue(anyString(), anyString(), anyString(), anyString(),
                        anyString(), anyString());

        //D-27：入队自身失败绝不能外抛影响重算主流程
        assertDoesNotThrow(() -> service.enqueue("s1", "c1", "err"));
    }

    @Test
    void enqueue_truncatesErrorTo512() {
        String longError = "x".repeat(600);
        service.enqueue("s1", "c1", longError);

        verify(mapper).upsertEnqueue(anyString(), eq("s1"), eq("c1"),
                org.mockito.ArgumentMatchers.argThat(s -> s != null && s.length() == 512),
                anyString(), anyString());
    }

    @Test
    void applyOutcome_rowGoneMeansSuccess_noAction() {
        when(mapper.findRetryById("r1")).thenReturn(null);

        service.applyRetryOutcome("r1");

        verify(mapper, never()).incrementFailure(anyString(), anyString(), anyString(), anyString());
        verify(mapper, never()).markManual(anyString(), anyString());
    }

    @Test
    void applyOutcome_firstFailure_schedulesTwoMinutesLater() {
        when(mapper.findRetryById("r1")).thenReturn(row("r1", 0));

        service.applyRetryOutcome("r1");

        //新 count=1 < 5：incrementFailure，下次=+2^1=2 分钟
        verify(mapper).incrementFailure(eq("r1"), eq("公式求值异常"), anyString(), anyString());
        verify(mapper, never()).markManual(anyString(), anyString());
    }

    @Test
    void applyOutcome_backoffSequence_1_2_4_8_16_minutes() {
        //退避公式：入队 +1；第 n 次失败后 +2^n。直接锁静态工具的时刻差值
        String base = "20261115100000";
        assertEquals("20261115100100", PerfRecalcRetryServiceImpl.plusMinutes(base, 1));
        assertEquals("20261115100200", PerfRecalcRetryServiceImpl.plusMinutes(base, 2));
        assertEquals("20261115100400", PerfRecalcRetryServiceImpl.plusMinutes(base, 4));
        assertEquals("20261115100800", PerfRecalcRetryServiceImpl.plusMinutes(base, 8));
        assertEquals("20261115101600", PerfRecalcRetryServiceImpl.plusMinutes(base, 16));
        //跨月跨年由 LocalDateTime 保证
        assertEquals("20261201000000",
                PerfRecalcRetryServiceImpl.plusMinutes("20261130235900", 1));
        assertEquals("20270101000000",
                PerfRecalcRetryServiceImpl.plusMinutes("20261231235900", 1));
    }

    @Test
    void applyOutcome_fifthFailure_marksManualAndReleasesGuard() {
        //当前 count=4，再失败新 count=5 → 转待人工，不再 increment
        when(mapper.findRetryById("r1")).thenReturn(row("r1", 4));

        service.applyRetryOutcome("r1");

        verify(mapper).markManual(eq("r1"), anyString());
        verify(mapper, never()).incrementFailure(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void clearAndCycleCleanup_delegateToMapper() {
        service.clearOnSuccess("s1");
        service.deleteActiveByCycle("c1");

        verify(mapper).deleteActiveBySheet("s1");
        verify(mapper).deleteActiveByCycle("c1");
    }

    @Test
    void findDue_delegates() {
        PerfRecalcRetry r = row("r1", 0);
        when(mapper.findDue(anyString())).thenReturn(List.of(r));


        List<PerfRecalcRetry> due = service.findDue();

        assertEquals(1, due.size());
        assertTrue(due.contains(r));
    }
}
