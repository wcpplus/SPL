package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfAppealDao;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfAppeal;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfInterviewServiceInter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 正式发布服务编排单测（P5-R4a）。
 * 四闸各失败路径、CAS 冲突、重复/强停/未到态拒绝、扫描器单行隔离；真库对撞在 PerfPublishIT。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfPublishServiceTest {

    private static final String CYCLE_ID = "c1";
    /** 双期限都设在过去，默认构造的 6 态周期满足第①②闸（now &gt; deadline） */
    private static final String PAST = "20200101000000";
    private static final String FUTURE = "20991231235959";

    @Mock PerfCycleDao cycleDao;
    @Mock PerfCycleMapper cycleMapper;
    @Mock PerfSheetMapper sheetMapper;
    @Mock PerfAppealDao appealDao;
    @Mock PerfResultCompleteness resultCompleteness;
    @Mock PerfAuditServiceInter auditService;
    @Mock PerfRuleRunService ruleRunService;
    @Mock PerfRrunDispatchService rrunDispatchService;
    @Mock PerfInterviewServiceInter interviewService;

    private PerfPublishService service;

    @BeforeEach
    void setUp() {
        service = new PerfPublishService(cycleDao, cycleMapper, sheetMapper, appealDao,
                resultCompleteness, auditService, ruleRunService);
        //扫描器经 self 代理调 publish；单测注入自身，mock 下无事务包装行为等价
        ReflectionTestUtils.setField(service, "self", service);
        //R4c afterCommit 派发字段（回调在单测不真实触发，注入 mock 防潜在 NPE）
        ReflectionTestUtils.setField(service, "rrunDispatchService", rrunDispatchService);
        ReflectionTestUtils.setField(service, "interviewService", interviewService);
        when(interviewService.generateForCycle(any())).thenReturn(java.util.Map.of("created", 0, "missing", 0));
        //模拟发布事务的同步上下文，使 registerSynchronization 可用（生产由 @Transactional 保证）
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.initSynchronization();
        }
        when(appealDao.listOpenByCycle(CYCLE_ID)).thenReturn(List.of());
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private PerfCycle cycle(String cstate) {
        PerfCycle c = new PerfCycle();
        c.setId(CYCLE_ID);
        c.setState("1");
        c.setCstate(cstate);
        c.setPublishend(PAST);
        c.setAppealend(PAST);
        return c;
    }

    @Test
    void publish_missingCycle_throws() {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(null);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.publish(CYCLE_ID));
        assertTrue(ex.getMessage().contains("考核周期不存在"));
        verify(cycleMapper, never()).publishCycle(anyString(), anyString(), anyString());
    }

    @Test
    void publish_alreadyPublished_friendlyReject() {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("7"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.publish(CYCLE_ID));
        assertTrue(ex.getMessage().contains("已正式发布"));
        verify(cycleMapper, never()).publishCycle(anyString(), anyString(), anyString());
    }

    @Test
    void publish_stoppedCycle_throws() {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("8"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.publish(CYCLE_ID));
        assertTrue(ex.getMessage().contains("已停止"));
    }

    @Test
    void publish_notInPublicity_throws() {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("5"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.publish(CYCLE_ID));
        assertTrue(ex.getMessage().contains("仅公示中"));
    }

    @Test
    void publish_publishDeadlineNotDue_blocksWithReason() {
        PerfCycle c = cycle("6");
        c.setPublishend(FUTURE); //公示未到期
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(c);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.publish(CYCLE_ID));
        assertTrue(ex.getMessage().contains("公示展示尚未到期"));
        verify(cycleMapper, never()).publishCycle(anyString(), anyString(), anyString());
    }

    @Test
    void publish_appealDeadlineNotDue_blocksWithReason() {
        PerfCycle c = cycle("6");
        c.setAppealend(FUTURE); //申诉受理未到期
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(c);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.publish(CYCLE_ID));
        assertTrue(ex.getMessage().contains("申诉受理尚未到期"));
    }

    @Test
    void publish_openAppeals_blocksWithCount() {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("6"));
        PerfAppeal open = new PerfAppeal();
        open.setId("a1");
        when(appealDao.listOpenByCycle(CYCLE_ID)).thenReturn(List.of(open));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.publish(CYCLE_ID));
        assertTrue(ex.getMessage().contains("1 条申诉未办结"));
    }

    @Test
    void publish_completenessFails_noWriteAndRollsBack() {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("6"));
        doThrow(new RuntimeException("结果完整性检查未通过：张三：无计算结果"))
                .when(resultCompleteness).assertCompleteByCycle(CYCLE_ID);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.publish(CYCLE_ID));
        assertTrue(ex.getMessage().contains("结果完整性检查未通过"));
        //第④闸不过：周期 CAS、考核表迁移、审计一律不发生
        verify(cycleMapper, never()).publishCycle(anyString(), anyString(), anyString());
        verify(sheetMapper, never()).publishSheets(anyString(), anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
        //R4b：完整性不过时不生成执行记录
        verify(ruleRunService, never()).generateForCycle(any());
    }

    @Test
    void publish_casZeroRows_throwsConflict() {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("6"));
        when(cycleMapper.publishCycle(eq(CYCLE_ID), anyString(), anyString())).thenReturn(0);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.publish(CYCLE_ID));
        assertTrue(ex.getMessage().contains("状态已变化"));
        verify(sheetMapper, never()).publishSheets(anyString(), anyString(), anyString());
    }

    @Test
    void publish_allFourGatesPass_transitionsSheetsAndAudits() {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("6"));
        when(cycleMapper.publishCycle(eq(CYCLE_ID), anyString(), anyString())).thenReturn(1);
        when(sheetMapper.publishSheets(eq(CYCLE_ID), anyString(), anyString())).thenReturn(3);

        IdResult result = service.publish(CYCLE_ID);

        assertEquals(CYCLE_ID, result.getId());
        verify(resultCompleteness).assertCompleteByCycle(CYCLE_ID);
        verify(cycleMapper).publishCycle(eq(CYCLE_ID), anyString(), anyString());
        verify(sheetMapper).publishSheets(eq(CYCLE_ID), anyString(), anyString());
        //R4b：发布同事务触发结果规则求值生成执行记录
        verify(ruleRunService).generateForCycle(any());
        //PUBLISH 审计落库，after 含发布时间与迁移数
        verify(auditService).append(eq("CYCLE"), eq(CYCLE_ID), eq("PUBLISH"), any(), any(), anyString());
    }

    @Test
    void forcePublish_bothDeadlinesFuture_usesSameChainAndAuditsReason() {
        PerfCycle cycle = cycle("6");
        cycle.setPublishend(FUTURE);
        cycle.setAppealend(FUTURE);
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle);
        when(cycleMapper.publishCycle(eq(CYCLE_ID), anyString(), anyString())).thenReturn(1);
        when(sheetMapper.publishSheets(eq(CYCLE_ID), anyString(), anyString())).thenReturn(2);

        IdResult result = service.forcePublish(CYCLE_ID, "公司要求提前定格本期结果");

        assertEquals(CYCLE_ID, result.getId());
        verify(resultCompleteness).assertCompleteByCycle(CYCLE_ID);
        verify(cycleMapper).publishCycle(eq(CYCLE_ID), anyString(), anyString());
        verify(sheetMapper).publishSheets(eq(CYCLE_ID), anyString(), anyString());
        verify(ruleRunService).generateForCycle(cycle);
        verify(auditService).append(eq("CYCLE"), eq(CYCLE_ID), eq("FORCE_PUBLISH"), any(),
                argThat(after -> Boolean.TRUE.equals(after.get("force"))
                        && Boolean.TRUE.equals(after.get("skippedPublishDeadline"))
                        && Boolean.TRUE.equals(after.get("skippedAppealDeadline"))),
                eq("公司要求提前定格本期结果"));
    }

    @Test
    void forcePublish_openAppealsStillBlockBeforeAnyWrite() {
        PerfCycle cycle = cycle("6");
        cycle.setPublishend(FUTURE);
        cycle.setAppealend(FUTURE);
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle);
        when(appealDao.listOpenByCycle(CYCLE_ID)).thenReturn(List.of(new PerfAppeal()));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.forcePublish(CYCLE_ID, "仍需拦截未办结申诉"));

        assertTrue(ex.getMessage().contains("1 条申诉未办结"));
        verify(resultCompleteness, never()).assertCompleteByCycle(anyString());
        verify(cycleMapper, never()).publishCycle(anyString(), anyString(), anyString());
        verify(ruleRunService, never()).generateForCycle(any());
    }

    @Test
    void forcePublish_incompleteResultStillBlocks() {
        PerfCycle cycle = cycle("6");
        cycle.setPublishend(FUTURE);
        cycle.setAppealend(FUTURE);
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle);
        doThrow(new RuntimeException("结果完整性检查未通过：张三：无计算结果"))
                .when(resultCompleteness).assertCompleteByCycle(CYCLE_ID);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.forcePublish(CYCLE_ID, "不能越过结果完整性"));

        assertTrue(ex.getMessage().contains("结果完整性检查未通过"));
        verify(cycleMapper, never()).publishCycle(anyString(), anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void forcePublish_reasonRequiredAndLimitedBeforeLock() {
        assertThrows(RuntimeException.class, () -> service.forcePublish(CYCLE_ID, "  "));
        assertThrows(RuntimeException.class, () -> service.forcePublish(CYCLE_ID, "长".repeat(513)));
        verify(cycleDao, never()).lockById(anyString());
    }

    @Test
    void forcePublish_alreadyPublishedRejectsWithoutDuplicateRuleRuns() {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("7"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.forcePublish(CYCLE_ID, "重复操作"));

        assertTrue(ex.getMessage().contains("已正式发布"));
        verify(cycleMapper, never()).publishCycle(anyString(), anyString(), anyString());
        verify(ruleRunService, never()).generateForCycle(any());
    }

    @Test
    void scanDuePublishes_isolatesRowFailureAndCountsSuccess() {
        //扫描候选需不同 ID，不能用固定 id 的 cycle() 辅助方法
        PerfCycle bad = dueCycle("bad");
        PerfCycle good = dueCycle("good");
        when(cycleMapper.listPublishDueCycles(anyString())).thenReturn(List.of(bad, good));
        //第一行锁不到（模拟并发被抢/已删），publish 抛异常被单行隔离；第二行正常走完四闸
        when(cycleDao.lockById("bad")).thenReturn(null);
        when(cycleDao.lockById("good")).thenReturn(good);
        when(cycleMapper.publishCycle(eq("good"), anyString(), anyString())).thenReturn(1);

        int published = service.scanDuePublishes();

        assertEquals(1, published, "坏行被单行 try/catch 隔离，好行照常发布");
        verify(cycleMapper).publishCycle(eq("good"), anyString(), anyString());
        verify(cycleMapper, never()).publishCycle(eq("bad"), anyString(), anyString());
    }

    /** 扫描器专用：指定 ID 的到期公示周期（cycle() 辅助方法 ID 固定为 c1） */
    private PerfCycle dueCycle(String id) {
        PerfCycle c = new PerfCycle();
        c.setId(id);
        c.setState("1");
        c.setCstate("6");
        c.setPublishend(PAST);
        c.setAppealend(PAST);
        return c;
    }
}
