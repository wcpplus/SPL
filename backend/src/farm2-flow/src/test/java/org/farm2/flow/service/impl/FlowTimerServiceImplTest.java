package org.farm2.flow.service.impl;

import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowRecordDao;
import org.farm2.flow.dao.FlowSegmentJobDao;
import org.farm2.flow.dao.FlowTimerDao;
import org.farm2.flow.domain.FlowRuntimeRecord;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.domain.FlowTimer;
import org.farm2.flow.enums.FlowRecordAction;
import org.farm2.flow.service.FlowSegmentServiceInter;
import org.farm2.flow.timer.FlowTimerConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowTimerServiceImpl 测试：认领五步的 happy path 与各护栏分支。
 */
@ExtendWith(MockitoExtension.class)
class FlowTimerServiceImplTest {

    @Mock
    private FlowTimerDao timerDao;
    @Mock
    private FlowInstanceDao instanceDao;
    @Mock
    private org.farm2.flow.dao.FlowBranchDao branchDao;
    @Mock
    private FlowSegmentJobDao segmentJobDao;
    @Mock
    private FlowRecordDao recordDao;
    @Mock
    private FlowSegmentServiceInter segmentService;
    @Mock
    private org.farm2.luser.dao.LocalUserDao localUserDao;

    @InjectMocks
    private FlowTimerServiceImpl service;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private FlowTimer dueTimer() {
        FlowTimer timer = new FlowTimer();
        timer.setId("tr1");
        timer.setInstanceid("ins1");
        timer.setNodeid("t1");
        timer.setState("0");
        timer.setTrigertime("20261008120000");
        return timer;
    }

    private FlowSegmentJob jobWithState(String state) {
        FlowSegmentJob job = new FlowSegmentJob();
        job.setId("job1");
        job.setState(state);
        return job;
    }

    @Test
    void happyPathClaimsRecordsAndEnqueues() {
        when(timerDao.claim("tr1")).thenReturn(1);
        when(instanceDao.casTouchForTimer("ins1", "t1")).thenReturn(true);
        when(segmentJobDao.findLatestByInstance("ins1")).thenReturn(jobWithState("2"));

        assertTrue(service.claimAndEnqueue(dueTimer()));

        ArgumentCaptor<FlowRuntimeRecord> rc = ArgumentCaptor.forClass(FlowRuntimeRecord.class);
        verify(recordDao).insert(rc.capture());
        FlowRuntimeRecord record = rc.getValue();
        assertEquals(FlowRecordAction.TIMER, record.getAction());
        assertEquals(FlowTimerConstants.SYSTEM_KEY, record.getOperatorkey());
        assertEquals("t1", record.getFromnodeid());

        verify(segmentService).enqueue("ins1", FlowTimerConstants.TRIGGER_TIMER,
                "t1", FlowTimerConstants.SYSTEM_KEY, FlowTimerConstants.SYSTEM_NAME, "NONE", "NONE");
    }

    @Test
    void claimLostReturnsFalse() {
        when(timerDao.claim("tr1")).thenReturn(0);

        assertFalse(service.claimAndEnqueue(dueTimer()));
        verify(instanceDao, never()).casTouchForTimer(anyString(), anyString());
        verify(segmentService, never())
                .enqueue(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void instanceGuardFailsCancelsTimer() {
        when(timerDao.claim("tr1")).thenReturn(1);
        when(instanceDao.casTouchForTimer("ins1", "t1")).thenReturn(false);

        assertFalse(service.claimAndEnqueue(dueTimer()));
        verify(timerDao).cancel("tr1");//1→9
        verify(segmentService, never())
                .enqueue(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void activeSegmentJobState0ReleasesClaim() {
        when(timerDao.claim("tr1")).thenReturn(1);
        when(instanceDao.casTouchForTimer("ins1", "t1")).thenReturn(true);
        when(segmentJobDao.findLatestByInstance("ins1")).thenReturn(jobWithState("0"));

        assertFalse(service.claimAndEnqueue(dueTimer()));
        verify(timerDao).releaseClaim("tr1");//1→0 等下轮
        verify(recordDao, never()).insert(any());
        verify(segmentService, never())
                .enqueue(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void activeSegmentJobState1ReleasesClaim() {
        when(timerDao.claim("tr1")).thenReturn(1);
        when(instanceDao.casTouchForTimer("ins1", "t1")).thenReturn(true);
        when(segmentJobDao.findLatestByInstance("ins1")).thenReturn(jobWithState("1"));

        assertFalse(service.claimAndEnqueue(dueTimer()));
        verify(timerDao).releaseClaim("tr1");
        verify(segmentService, never())
                .enqueue(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void noLatestJobStillEnqueues() {
        //实例从未有过段作业的场景理论不可达，但 null 必须安全放行
        when(timerDao.claim("tr1")).thenReturn(1);
        when(instanceDao.casTouchForTimer("ins1", "t1")).thenReturn(true);
        when(segmentJobDao.findLatestByInstance("ins1")).thenReturn(null);

        assertTrue(service.claimAndEnqueue(dueTimer()));
        verify(segmentService).enqueue("ins1", FlowTimerConstants.TRIGGER_TIMER,
                "t1", FlowTimerConstants.SYSTEM_KEY, FlowTimerConstants.SYSTEM_NAME, "NONE", "NONE");
    }

    @Test
    void debugInstanceDrivesByTestRunner() {
        //试运行实例：到期段以试运行人（STARTERKEY）驱动——代位派单给本人，而非 SYSTEM
        org.farm2.flow.domain.FlowRuntimeInstance ins =
                new org.farm2.flow.domain.FlowRuntimeInstance();
        ins.setId("ins1");
        ins.setState("1");
        ins.setDebug("1");
        ins.setStarterkey("u1");
        when(timerDao.claim("tr1")).thenReturn(1);
        when(instanceDao.findById("ins1")).thenReturn(ins);
        when(instanceDao.casTouchForTimer("ins1", "t1")).thenReturn(true);
        when(segmentJobDao.findLatestByInstance("ins1")).thenReturn(jobWithState("2"));
        org.farm2.luser.domain.LocalUser user = new org.farm2.luser.domain.LocalUser();
        user.setLoginname("u1");
        user.setName("用户一");
        when(localUserDao.queryData(any())).thenReturn(
                new org.farm2.tools.db.DataResult(
                        java.util.List.of(java.util.Map.of(
                                "LOGINNAME", "u1", "NAME", "用户一")), 1));

        assertTrue(service.claimAndEnqueue(dueTimer()));

        verify(segmentService).enqueue("ins1", FlowTimerConstants.TRIGGER_TIMER,
                "t1", "u1", "用户一", "NONE", "NONE");
        ArgumentCaptor<FlowRuntimeRecord> rc = ArgumentCaptor.forClass(FlowRuntimeRecord.class);
        verify(recordDao).insert(rc.capture());
        assertEquals("u1", rc.getValue().getOperatorkey());
    }

    //------------------------------------------------------------- 支路定时认领二分（M3-4）

    private FlowTimer branchDueTimer() {
        FlowTimer timer = dueTimer();
        timer.setBranchedge("s1");
        return timer;
    }

    private org.farm2.flow.domain.FlowRuntimeInstance instanceWithState(String state) {
        var ins = new org.farm2.flow.domain.FlowRuntimeInstance();
        ins.setId("ins1");
        ins.setState(state);
        return ins;
    }

    @Test
    void branchTimerClaimUsesBranchGuardAndEnqueues() {
        //支路定时：guard 走令牌；第4步按支路查；入队透传支路身份；不碰实例 guard
        when(timerDao.claim("tr1")).thenReturn(1);
        when(instanceDao.findById("ins1")).thenReturn(instanceWithState("1"));
        when(branchDao.casTouchBranch("ins1", "s1", "t1")).thenReturn(1);
        when(segmentJobDao.findActiveByInstanceAndBranch("ins1", "s1"))
                .thenReturn(java.util.List.of());

        assertTrue(service.claimAndEnqueue(branchDueTimer()));
        verify(instanceDao, never()).casTouchForTimer(any(), any());
        verify(segmentService).enqueue("ins1", FlowTimerConstants.TRIGGER_TIMER,
                "t1", FlowTimerConstants.SYSTEM_KEY, FlowTimerConstants.SYSTEM_NAME,
                "NONE", "s1");
    }

    @Test
    void branchTimerAfterInstanceFailedStillEnqueues() {
        //兄弟支路已置实例异常(STATE=3)、本支路 token 仍活：guard 通过、照常入支路作业——
        //作业随后被 runSegment 非运行态拦下置失败（接受每支路一条失败作业噪声，链路闭合）
        when(timerDao.claim("tr1")).thenReturn(1);
        when(instanceDao.findById("ins1")).thenReturn(instanceWithState("3"));
        when(branchDao.casTouchBranch("ins1", "s1", "t1")).thenReturn(1);
        when(segmentJobDao.findActiveByInstanceAndBranch("ins1", "s1"))
                .thenReturn(java.util.List.of());

        assertTrue(service.claimAndEnqueue(branchDueTimer()));
        verify(timerDao, never()).cancel(any());
        verify(segmentService).enqueue(any(), any(), any(), any(), any(), any(), eq("s1"));
    }

    @Test
    void branchTimerGuardZeroRowsCancels() {
        //支路令牌 guard 0 行（token 已废/游标离开）：取消定时、不入队
        when(timerDao.claim("tr1")).thenReturn(1);
        when(instanceDao.findById("ins1")).thenReturn(instanceWithState("1"));
        when(branchDao.casTouchBranch("ins1", "s1", "t1")).thenReturn(0);

        assertFalse(service.claimAndEnqueue(branchDueTimer()));
        verify(timerDao).cancel("tr1");
        verify(segmentService, never())
                .enqueue(any(), any(), any(), any(), any(), any(), any());
    }
}
