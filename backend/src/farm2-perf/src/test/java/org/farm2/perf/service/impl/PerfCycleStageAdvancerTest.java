package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.event.PerfCycleStageEmitter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * P8-2 阶段推进收口器单测：唯一发射判据是条件 SQL 的原子返值，
 * 返 1 才发 EXECUTION_ENTER，返 0（已被并发/前置路径推进）幂等静默。
 */
@ExtendWith(MockitoExtension.class)
class PerfCycleStageAdvancerTest {

    @Mock
    private PerfCycleMapper perfCycleMapper;
    @Mock
    private PerfCycleDao perfCycleDao;
    @Mock
    private PerfCycleStageEmitter stageEmitter;

    @InjectMocks
    private PerfCycleStageAdvancer advancer;

    @Test
    void safeAdvance_returns1_emitsExecutionEnter() {
        PerfCycle cycle = new PerfCycle();
        cycle.setId("c1");
        when(perfCycleMapper.advanceCycleIfAllConfirmed("c1", "now")).thenReturn(1);
        when(perfCycleDao.findById("c1")).thenReturn(cycle);

        int moved = advancer.tryEnterExecutionByAllConfirmed("c1", "now");

        assertEquals(1, moved);
        verify(stageEmitter).emitExecutionEnter(cycle);
    }

    @Test
    void safeAdvance_returns0_silentNoEvent() {
        when(perfCycleMapper.advanceCycleIfAllConfirmed("c1", "now")).thenReturn(0);

        int moved = advancer.tryEnterExecutionByAllConfirmed("c1", "now");

        assertEquals(0, moved);
        verify(stageEmitter, never()).emitExecutionEnter(org.mockito.ArgumentMatchers.any());
        verify(perfCycleDao, never()).findById(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void forceAdvance_returns1_emitsExecutionEnter() {
        PerfCycle cycle = new PerfCycle();
        cycle.setId("c1");
        when(perfCycleMapper.forceAdvanceCycle("c1", "now", "admin")).thenReturn(1);
        when(perfCycleDao.findById("c1")).thenReturn(cycle);

        int moved = advancer.forceEnterExecution("c1", "now", "admin");

        assertEquals(1, moved);
        verify(stageEmitter).emitExecutionEnter(cycle);
    }

    @Test
    void forceAdvance_returns0_noEventAndReturnZero() {
        when(perfCycleMapper.forceAdvanceCycle("c1", "now", "admin")).thenReturn(0);

        int moved = advancer.forceEnterExecution("c1", "now", "admin");

        assertEquals(0, moved);
        verify(stageEmitter, never()).emitExecutionEnter(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void emitterFailure_doesNotChangeReturnedRowCount() {
        //推进已落库，事件失败只记日志不改变返值语义（发射器内部已吞异常，这里验证收口器不额外抛错）
        PerfCycle cycle = new PerfCycle();
        cycle.setId("c1");
        when(perfCycleMapper.advanceCycleIfAllConfirmed("c1", "now")).thenReturn(1);
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        org.mockito.Mockito.doThrow(new RuntimeException("event bus down"))
                .when(stageEmitter).emitExecutionEnter(cycle);

        int moved = advancer.tryEnterExecutionByAllConfirmed("c1", "now");

        assertEquals(1, moved);
    }
}
