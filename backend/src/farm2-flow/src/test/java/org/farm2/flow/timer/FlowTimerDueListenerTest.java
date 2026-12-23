package org.farm2.flow.timer;

import org.farm2.flow.dao.FlowTimerDao;
import org.farm2.flow.domain.FlowTimer;
import org.farm2.flow.service.FlowTimerServiceInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowTimerDueListener：事务提交后立即认领到期定时行（扫描器抢先时 findById 行已变/认领0行）。
 */
@ExtendWith(MockitoExtension.class)
class FlowTimerDueListenerTest {

    @Mock private FlowTimerDao timerDao;
    @Mock private FlowTimerServiceInter timerService;
    @InjectMocks private FlowTimerDueListener listener;

    @Test
    void dueRowFoundIsClaimed() {
        FlowTimer due = new FlowTimer();
        due.setId("tr1");
        when(timerDao.findById("tr1")).thenReturn(due);

        listener.onTimerDue(new FlowTimerDueEvent("tr1"));

        verify(timerService).claimAndEnqueue(due);
    }

    @Test
    void rowGoneDoesNotClaim() {
        when(timerDao.findById("tr1")).thenReturn(null);

        listener.onTimerDue(new FlowTimerDueEvent("tr1"));

        verify(timerService, never()).claimAndEnqueue(org.mockito.ArgumentMatchers.any());
    }
}
