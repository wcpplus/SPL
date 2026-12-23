package org.farm2.flow.timer;

import org.farm2.flow.dao.FlowTimerDao;
import org.farm2.flow.domain.FlowTimer;
import org.farm2.flow.service.FlowTimerServiceInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * FlowTimerScanner：正式(60s)/试运行(5s)分频率，按实例 DEBUG 过滤；
 * 到期逐行认领、单行异常隔离、空列表无动作、扫描后清理安全上下文。
 */
@ExtendWith(MockitoExtension.class)
class FlowTimerScannerTest {

    @Mock
    private FlowTimerDao timerDao;
    @Mock
    private FlowTimerServiceInter timerService;

    @InjectMocks
    private FlowTimerScanner scanner;

    private FlowTimer timer(String id) {
        FlowTimer timer = new FlowTimer();
        timer.setId(id);
        timer.setInstanceid("ins1");
        timer.setNodeid("t1");
        timer.setState("0");
        return timer;
    }

    @Test
    void dueTimersAreClaimed() {
        when(timerDao.findDue(anyInt(), eq("0")))
                .thenReturn(List.of(timer("tr1"), timer("tr2"), timer("tr3")));

        scanner.scan();

        ArgumentCaptor<FlowTimer> captor = ArgumentCaptor.forClass(FlowTimer.class);
        verify(timerService, org.mockito.Mockito.times(3)).claimAndEnqueue(captor.capture());
        List<String> ids = captor.getAllValues().stream().map(FlowTimer::getId).toList();
        assertTrue(ids.containsAll(List.of("tr1", "tr2", "tr3")));
        //扫描后合成上下文必须清理，防线程池线程复用串身份
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void testScanUsesDebugOne() {
        //试运行扫描：DEBUG=1（5s 频率），与正式扫描互不串
        when(timerDao.findDue(anyInt(), eq("1"))).thenReturn(List.of(timer("tr1")));

        scanner.scanTest();

        verify(timerService).claimAndEnqueue(timer("tr1"));
        verify(timerDao, never()).findDue(anyInt(), eq("0"));
    }

    @Test
    void oneRowThrowsDoesNotStopOthers() {
        when(timerDao.findDue(anyInt(), anyString())).thenReturn(List.of(timer("tr1"), timer("tr2")));
        when(timerService.claimAndEnqueue(timer("tr1")))
                .thenThrow(new RuntimeException("boom"));

        scanner.scan();

        //首行异常被隔离，后续行仍被认领
        verify(timerService).claimAndEnqueue(timer("tr2"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void noDueTimers() {
        when(timerDao.findDue(anyInt(), anyString())).thenReturn(List.of());

        scanner.scan();

        verifyNoInteractions(timerService);
    }

    @Test
    void emptyResultDoesNotCallFindDueTwice() {
        //防回归：findDue 只走一次
        when(timerDao.findDue(anyInt(), anyString())).thenReturn(List.of());

        scanner.scan();

        verify(timerDao, org.mockito.Mockito.times(1)).findDue(anyInt(), anyString());
        verify(timerService, never()).claimAndEnqueue(org.mockito.ArgumentMatchers.any());
    }
}
