package org.farm2.flow.segment;

import org.farm2.flow.dao.FlowSegmentJobDao;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.engine.FlowEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowSegmentJobScanner：到期作业投递、超时租约回收（回收数+1、立即重投）、回收超限置失败。
 */
@ExtendWith(MockitoExtension.class)
class FlowSegmentJobScannerTest {

    @Mock
    private FlowSegmentJobDao jobDao;
    @Mock
    private FlowSegmentDispatcher dispatcher;
    @Mock
    private FlowEngine engine;
    @InjectMocks
    private FlowSegmentJobScanner scanner;

    private FlowSegmentJob job(int reclaimcount) {
        FlowSegmentJob job = new FlowSegmentJob();
        job.setId("j1");
        job.setInstanceid("ins1");
        job.setState("1");
        job.setReclaimcount(reclaimcount);
        job.setOperatorkey("u1");
        job.setOperatorname("用户1");
        return job;
    }

    @Test
    void dueJobsAreDispatched() {
        FlowSegmentJob due = job(0);
        due.setState("0");
        when(jobDao.findDue(anyString(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of(due));
        when(jobDao.findStale(anyString(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of());

        scanner.scan();

        verify(dispatcher).dispatch("j1");
    }

    @Test
    void staleLeaseReclaimedAndReDispatched() {
        when(jobDao.findDue(anyString(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of());
        when(jobDao.findStale(anyString(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of(job(2)));
        when(jobDao.reclaimLease(eq("j1"), anyString(), eq("u1"), eq(3))).thenReturn(1);

        scanner.scan();

        //回收次数 +1（不增重试）；回 0 后立即重投
        verify(jobDao).reclaimLease(eq("j1"), anyString(), eq("u1"), eq(3));
        verify(dispatcher).dispatch("j1");
    }

    @Test
    void reclaimCountOverLimitMarksFailed() {
        when(jobDao.findDue(anyString(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of());
        when(jobDao.findStale(anyString(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of(job(FlowSegmentConstants.RECLAIM_MAX)));

        scanner.scan();

        verify(engine).failInstanceForSegment(any(), anyString());
        verify(jobDao).markFailed(eq("j1"), anyString(), eq("u1"), anyString());
        verify(jobDao, never()).reclaimLease(anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.anyInt());
    }
}
