package org.farm2.flow.taskwarn;

import org.farm2.base.event.F2EventBuilder;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowTaskDao;
import org.farm2.flow.dao.FlowTaskWarnDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.domain.FlowTaskWarn;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Answers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 任务预警排队与认领发射（v0.18.0 SLA）：
 * 排队按档位预算 FIRETIME/DEADLINE、未配置零插入；认领互斥、护栏失败置 9、事件参数对齐。
 */
@ExtendWith(MockitoExtension.class)
class FlowTaskWarnServiceImplTest {

    @Mock
    private FlowTaskWarnDao warnDao;
    @Mock
    private FlowTaskDao taskDao;
    @Mock
    private FlowInstanceDao instanceDao;
    @Mock
    private FlowDefineDao defineDao;
    @Mock
    private LocalUserDao localUserDao;

    @InjectMocks
    private FlowTaskWarnServiceImpl service;

    private static FlowRuntimeTask task(String id, String ctime) {
        FlowRuntimeTask task = new FlowRuntimeTask();
        task.setId(id);
        task.setCtime(ctime);
        task.setAssigneekey("zhangsan");
        task.setState("1");
        return task;
    }

    private static FlowRuntimeInstance instance() {
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        instance.setFlowkey("LEAVE");
        instance.setTitle("张三的请假");
        instance.setState("1");
        return instance;
    }

    private static NodeParas paras(Double warn, Double due) {
        NodeParas paras = new NodeParas();
        paras.setWarnHours(warn);
        paras.setDueHours(due);
        return paras;
    }

    @Test
    void queueBothTiersWithPrecomputedFiretime() {
        service.queueForNewTask(instance(), "n2", "审批", paras(2d, 24d),
                task("t1", "20261013090000"));

        ArgumentCaptor<FlowTaskWarn> captor = ArgumentCaptor.forClass(FlowTaskWarn.class);
        verify(warnDao, org.mockito.Mockito.times(2)).insert(captor.capture());
        FlowTaskWarn warnRow = captor.getAllValues().get(0);
        FlowTaskWarn dueRow = captor.getAllValues().get(1);
        assertEquals(FlowTaskWarnConstants.TIER_WARN, warnRow.getTier());
        assertEquals("20261013110000", warnRow.getFiretime());//+2h
        assertEquals("20261014090000", warnRow.getDeadline());//+24h
        assertEquals(FlowTaskWarnConstants.TIER_DUE, dueRow.getTier());
        assertEquals("20261014090000", dueRow.getFiretime());//超期档触发时刻=超期时刻
        assertEquals("zhangsan", warnRow.getAssigneekey());
        assertEquals("审批", warnRow.getNodetitle());
    }

    @Test
    void queueDueOnlyTier() {
        //仅超期档：DEADLINE=触发时刻
        service.queueForNewTask(instance(), "n2", "审批", paras(null, 1d),
                task("t1", "20261013090000"));
        ArgumentCaptor<FlowTaskWarn> captor = ArgumentCaptor.forClass(FlowTaskWarn.class);
        verify(warnDao).insert(captor.capture());
        assertEquals(FlowTaskWarnConstants.TIER_DUE, captor.getValue().getTier());
        assertEquals("20261013100000", captor.getValue().getFiretime());
        assertEquals("20261013100000", captor.getValue().getDeadline());
    }

    @Test
    void queueWarnOnlyTierHasNoneDeadline() {
        //仅临期档：DEADLINE=NONE
        service.queueForNewTask(instance(), "n2", "审批", paras(1d, null),
                task("t2", "20261013090000"));
        ArgumentCaptor<FlowTaskWarn> captor = ArgumentCaptor.forClass(FlowTaskWarn.class);
        verify(warnDao).insert(captor.capture());
        assertEquals(FlowTaskWarnConstants.TIER_WARN, captor.getValue().getTier());
        assertEquals("20261013100000", captor.getValue().getFiretime());
        assertEquals("NONE", captor.getValue().getDeadline());
    }

    @Test
    void queueUnconfiguredInsertsNothing() {
        //未配置/paras null：零插入
        service.queueForNewTask(instance(), "n2", "审批", paras(0d, 0d), task("t3", "20261013090000"));
        service.queueForNewTask(instance(), "n2", "审批", null, task("t4", "20261013090000"));
        verify(warnDao, never()).insert(any());
    }

    @Test
    void claimLostReturnsFalse() {
        when(warnDao.claim("w1")).thenReturn(0);
        assertFalse(service.claimAndFire(row("w1", FlowTaskWarnConstants.TIER_WARN)));
        verify(warnDao, never()).cancelClaimed(anyString());
    }

    @Test
    void guardFailureCancelsClaimedRow() {
        //任务已不在办：认领成功但护栏失败 → 1→9，不发事件
        when(warnDao.claim("w1")).thenReturn(1);
        when(taskDao.findById("t1")).thenReturn(task("t1", "20261013090000"));//state=1
        FlowRuntimeInstance stopped = instance();
        stopped.setState("4");
        when(instanceDao.findById("ins1")).thenReturn(stopped);

        assertTrue(service.claimAndFire(row("w1", FlowTaskWarnConstants.TIER_WARN)));
        verify(warnDao).cancelClaimed("w1");
    }

    @Test
    void fireEmitsWarnEventWithAlignedParams() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.FLOW_TASK, "t1", F2EActionT.WARN))
                    .thenReturn(b);
            when(warnDao.claim("w1")).thenReturn(1);
            when(taskDao.findById("t1")).thenReturn(task("t1", "20261013090000"));
            when(instanceDao.findById("ins1")).thenReturn(instance());
            FlowDefine define = new FlowDefine();
            define.setName("请假流程");
            when(defineDao.findByKey("LEAVE")).thenReturn(define);
            when(localUserDao.queryData(any())).thenReturn(new DataResult(List.of(), 0));

            assertTrue(service.claimAndFire(row("w1", FlowTaskWarnConstants.TIER_WARN)));

            verify(b).subject("张三的请假");
            verify(b).text("task_id", "t1");
            verify(b).text("instance_id", "ins1");
            verify(b).text("instance_title", "张三的请假");
            verify(b).text("node_title", "审批");
            verify(b).text("flow_key", "LEAVE");
            verify(b).text("flow_name", "请假流程");
            verify(b).text("assignee", "zhangsan");
            //姓名解析失败回退登录名
            verify(b).text("assignee_name", "zhangsan");
            //WARN 行带超期时刻（排队时冗余）
            verify(b).date("deadline", "20261013100000");
            verify(b).operatorLoginName("zhangsan");
            verify(b).content(contains("即将到期"));
            verify(b).emit();
        }
    }

    @Test
    void fireDueTierWithoutDeadlineSkipsDateParam() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.FLOW_TASK, "t1", F2EActionT.DUE))
                    .thenReturn(b);
            when(warnDao.claim("w2")).thenReturn(1);
            when(taskDao.findById("t1")).thenReturn(task("t1", "20261013090000"));
            when(instanceDao.findById("ins1")).thenReturn(instance());
            when(defineDao.findByKey("LEAVE")).thenReturn(null);
            when(localUserDao.queryData(any())).thenReturn(new DataResult(List.of(), 0));

            //warn-only 配置的超期档不存在，此处模拟 DEADLINE=NONE 的行（防御路径）
            FlowTaskWarn dueRow = row("w2", FlowTaskWarnConstants.TIER_DUE);
            dueRow.setDeadline("NONE");
            assertTrue(service.claimAndFire(dueRow));

            verify(b).content(contains("已超期"));
            //无硬期限：deadline 参数少传合法（规格校验只查已传参数）
            verify(b, never()).date(anyString(), anyString());
            verify(b).emit();
        }
    }

    private static FlowTaskWarn row(String id, String tier) {
        FlowTaskWarn row = new FlowTaskWarn();
        row.setId(id);
        row.setTaskkey("t1");
        row.setInstanceid("ins1");
        row.setNodeid("n2");
        row.setNodetitle("审批");
        row.setAssigneekey("zhangsan");
        row.setTier(tier);
        row.setFiretime("20261013100000");
        row.setDeadline("20261013100000");
        row.setState("0");
        return row;
    }
}
