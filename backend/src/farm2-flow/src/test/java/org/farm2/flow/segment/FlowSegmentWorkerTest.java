package org.farm2.flow.segment;

import org.farm2.flow.dao.FlowSegmentJobDao;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.engine.FlowEngine;
import org.farm2.flow.engine.FlowEngineResult;
import org.farm2.flow.engine.StaleLeaseException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowSegmentWorker：认领互斥、系统性异常退避重试、超限置异常、租约失效静默退出。
 */
@ExtendWith(MockitoExtension.class)
class FlowSegmentWorkerTest {

    @Mock
    private FlowSegmentJobDao jobDao;
    @Mock
    private FlowEngine engine;
    @InjectMocks
    private FlowSegmentWorker worker;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private FlowSegmentJob job(String state, int retrycount) {
        FlowSegmentJob job = new FlowSegmentJob();
        job.setId("j1");
        job.setInstanceid("ins1");
        job.setState(state);
        job.setRetrycount(retrycount);
        job.setOperatorkey("u1");
        job.setOperatorname("用户1");
        job.setWorkertoken("j1:token");
        return job;
    }

    @Test
    void claimZeroRowsSkipsEngine() {
        when(jobDao.findById("j1")).thenReturn(job("0", 0));
        when(jobDao.claim(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(0);

        worker.run("j1");

        verify(engine, never()).runSegment(any());
    }

    @Test
    void claimedJobRunsSegment() {
        when(jobDao.findById("j1")).thenReturn(job("0", 0));
        when(jobDao.claim(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(1);
        when(engine.runSegment(any())).thenReturn(FlowEngineResult.WAIT);

        worker.run("j1");

        verify(engine).runSegment(any());
    }

    @Test
    void systemExceptionRequeuesWithBackoff() {
        FlowSegmentJob j = job("0", 0);
        //findById：起始 + catch 重查各一次
        when(jobDao.findById("j1")).thenReturn(j, j);
        when(jobDao.claim(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(1);
        when(engine.runSegment(any())).thenThrow(new RuntimeException("deadlock"));

        worker.run("j1");

        //重试次数 1，退避时刻非空；段内进度保留（不动 attempt）
        verify(jobDao).requeue(eq("j1"), anyString(), eq("u1"), anyString(),
                anyString(), eq(1), eq("deadlock"));
        verify(jobDao, never()).markFailed(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void retriesExhaustedMarksInstanceAndJobError() {
        FlowSegmentJob j = job("0", FlowSegmentConstants.RETRY_MAX);
        when(jobDao.findById("j1")).thenReturn(j, j);
        when(jobDao.claim(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(1);
        when(engine.runSegment(any())).thenThrow(new RuntimeException("conn lost"));

        worker.run("j1");

        verify(engine).failInstanceForSegment(any(), anyString());
        verify(jobDao).markFailed(eq("j1"), anyString(), eq("u1"), anyString());
        verify(jobDao, never()).requeue(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyInt(), anyString());
    }

    @Test
    void claimFailureIsRecordedNotSilentlySwallowed() {
        //claim UPDATE 本身抛异常（作业仍 STATE=0）：必须记原因/次数，不能静默吞掉（本次回归）
        FlowSegmentJob j = job("0", 0);
        when(jobDao.findById("j1")).thenReturn(j, j);
        when(jobDao.claim(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("Data too long"));

        worker.run("j1");

        verify(jobDao).noteClaimFailure(eq("j1"), anyString(), anyString(),
                anyString(), eq(1), eq("Data too long"));
        verify(jobDao, never()).requeue(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyInt(), anyString());
    }

    @Test
    void staleLeaseExitsSilentlyWithoutRequeue() {
        FlowSegmentJob j = job("0", 0);
        when(jobDao.findById("j1")).thenReturn(j);
        when(jobDao.claim(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(1);
        when(engine.runSegment(any())).thenThrow(new StaleLeaseException("lease lost"));

        worker.run("j1");

        verify(jobDao, never()).requeue(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyInt(), anyString());
    }
}
