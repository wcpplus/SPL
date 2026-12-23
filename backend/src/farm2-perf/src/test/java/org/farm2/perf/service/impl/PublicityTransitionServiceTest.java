package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.publicity.PerfPublicStartView;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.resolve.PerfAppealHandlerResolver;
import org.farm2.perf.utils.PerfPublicityDeadlineTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 公示状态机推进组件单测（从 PerfPublicServiceImplTest 迁移，方案 A 后完成校准同事务复用本组件）。
 * 考核表三类落点的 SQL 过滤由真库验证，mock 单测钉服务层编排与期限推算。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PublicityTransitionServiceTest {

    @Mock PerfCycleDao cycleDao;
    @Mock PerfCycleMapper cycleMapper;
    @Mock PerfSheetMapper sheetMapper;
    @Mock ConfSnapshotParser snapshotParser;
    @Mock PerfAuditServiceInter auditService;
    @Mock PerfAppealHandlerResolver handlerResolver;
    //P8-2：进入公示阶段广播发射器（字段注入，手工塞 mock）
    @Mock org.farm2.perf.event.PerfCycleStageEmitter stageEmitter;

    private PublicityTransitionService service;
    private PerfCycle cycle;

    private static final String GRADE_JSON = "{\"grades\":["
            + "{\"key\":\"A\",\"name\":\"优秀\",\"color\":null,\"sort\":1},"
            + "{\"key\":\"B\",\"name\":\"合格\",\"color\":null,\"sort\":2}],"
            + "\"distScope\":\"1\",\"gradeTree\":[]}";

    @BeforeEach
    void setUp() {
        service = new PublicityTransitionService(cycleDao, cycleMapper, sheetMapper,
                snapshotParser, auditService, handlerResolver);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "stageEmitter", stageEmitter);
        cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setState("1");
        cycle.setCstate("5");
        cycle.setCalibtime("20261122100000");
        cycle.setConfjson("{\"version\":4}");
        when(cycleDao.lockById("c1")).thenReturn(cycle);
        when(snapshotParser.parse(cycle)).thenReturn(snapshot(5, 10));
        when(cycleMapper.startPublicity(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(1);
        when(sheetMapper.advanceToPublicity(eq("c1"), anyString(), anyString())).thenReturn(2);
        //R3a 零处理人硬闸：默认存在持权处理人，零人场景由专例覆盖
        when(handlerResolver.hasHandler(PerfAppealConstants.ACTION_HANDLE)).thenReturn(true);
    }

    @Test
    void start_freezesDeadlinesFromSnapshotAndMigratesSheets() {
        PerfPublicStartView view = service.start("c1");

        assertEquals("c1", view.getCycleId());
        assertEquals("6", view.getCstate());
        assertEquals(5, view.getPublishDays());
        assertEquals(10, view.getAppealDays());
        assertEquals(2, view.getMigratedCount());

        ArgumentCaptor<String> beginCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> publishEndCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> appealEndCap = ArgumentCaptor.forClass(String.class);
        verify(cycleMapper).startPublicity(eq("c1"), beginCap.capture(), publishEndCap.capture(),
                appealEndCap.capture(), anyString(), anyString());
        String begin = beginCap.getValue();
        assertEquals(begin, view.getPublishBegin());
        //期限必须由快照天数推算，而非任何活表配置（配置改动隔离语义）
        assertEquals(PerfPublicityDeadlineTool.endOfDayAfterWorkdays(begin, 5), publishEndCap.getValue());
        assertEquals(PerfPublicityDeadlineTool.endOfDayAfterWorkdays(begin, 10), appealEndCap.getValue());
        assertEquals(publishEndCap.getValue(), view.getPublishEnd());
        assertEquals(appealEndCap.getValue(), view.getAppealEnd());

        verify(sheetMapper).advanceToPublicity(eq("c1"), anyString(), anyString());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("CYCLE"), eq("c1"), eq("PUBLICITY_START"),
                any(), afterCap.capture(), anyString());
        Map<String, Object> after = afterCap.getValue();
        assertEquals("6", after.get("cstate"));
        assertEquals(2, after.get("migratedCount"));
        assertEquals(publishEndCap.getValue(), after.get("publishEnd"));
    }

    @Test
    void start_nonCalibrationStateRejected() {
        cycle.setCstate("4");

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.start("c1"));
        assertTrue(error.getMessage().contains("校准中"));
        verify(cycleMapper, never()).startPublicity(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        verify(sheetMapper, never()).advanceToPublicity(anyString(), anyString(), anyString());
        verifyNoAudit();
    }

    @Test
    void start_missingCalibtimeRejected() {
        cycle.setCalibtime("  ");

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.start("c1"));
        assertTrue(error.getMessage().contains("完成校准"));
        verify(cycleMapper, never()).startPublicity(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        verifyNoAudit();
    }

    @Test
    void start_duplicateCasZeroRejectedAndSheetsUntouched() {
        //并发下周期已被另一事务推进，窄 CAS 返 0
        when(cycleMapper.startPublicity(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(0);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.start("c1"));
        assertTrue(error.getMessage().contains("状态已变化"));
        verify(sheetMapper, never()).advanceToPublicity(anyString(), anyString(), anyString());
        verifyNoAudit();
    }

    @Test
    void start_nullSnapshotDaysFailFastWithoutSilentDefault() {
        when(snapshotParser.parse(cycle)).thenReturn(snapshot(null, 10));

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.start("c1"));
        assertTrue(error.getMessage().contains("工作日配置"));
        verify(cycleMapper, never()).startPublicity(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        verifyNoAudit();
    }

    @Test
    void start_outOfRangeSnapshotDaysRejected() {
        when(snapshotParser.parse(cycle)).thenReturn(snapshot(-1, 10));

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.start("c1"));
        assertTrue(error.getMessage().contains("合法范围"));
        verify(cycleMapper, never()).startPublicity(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        verifyNoAudit();
    }

    @Test
    void start_zeroHandlerRollsBackAndKeepsCalibrationState() {
        //R3a 零处理人硬闸：无启用持权账号时拒绝开始公示，CAS/迁表/审计全不触发，周期留 5 态
        when(handlerResolver.hasHandler(PerfAppealConstants.ACTION_HANDLE)).thenReturn(false);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.start("c1"));
        assertTrue(error.getMessage().contains("申诉处理"));
        verify(cycleMapper, never()).startPublicity(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        verify(sheetMapper, never()).advanceToPublicity(anyString(), anyString(), anyString());
        verifyNoAudit();
    }

    @Test
    void start_oldSnapshotVersionRejected() {
        ConfSnapshot old = snapshot(5, 10);
        old.setVersion(3);
        when(snapshotParser.parse(cycle)).thenReturn(old);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.start("c1"));
        assertTrue(error.getMessage().contains("版本过旧"));
        verify(cycleMapper, never()).startPublicity(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        verifyNoAudit();
    }

    @Test
    void start_zeroDaysBothDeadlinesEndAtBeginDayNight() {
        when(snapshotParser.parse(cycle)).thenReturn(snapshot(0, 0));

        PerfPublicStartView view = service.start("c1");

        ArgumentCaptor<String> beginCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> publishEndCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> appealEndCap = ArgumentCaptor.forClass(String.class);
        verify(cycleMapper).startPublicity(eq("c1"), beginCap.capture(), publishEndCap.capture(),
                appealEndCap.capture(), anyString(), anyString());
        String expected = beginCap.getValue().substring(0, 8) + "235959";
        assertEquals(expected, publishEndCap.getValue());
        assertEquals(expected, appealEndCap.getValue());
        assertEquals(expected, view.getPublishEnd());
    }

    @Test
    void start_zeroMigrationWhenAllSheetsSpecialIsLegal() {
        //全场 EXEMPTTYPE≠0 时批量 5→6 影响 0 行，周期仍正常进入公示
        when(sheetMapper.advanceToPublicity(eq("c1"), anyString(), anyString())).thenReturn(0);

        PerfPublicStartView view = service.start("c1");

        assertEquals("6", view.getCstate());
        assertEquals(0, view.getMigratedCount());
        verify(cycleMapper).startPublicity(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString());
    }

    @Test
    void start_missingCycleRejected() {
        when(cycleDao.lockById("gone")).thenReturn(null);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.start("gone"));
        assertTrue(error.getMessage().contains("周期不存在"));
        verify(cycleMapper, never()).startPublicity(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    private void verifyNoAudit() {
        verify(auditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    private static ConfSnapshot snapshot(Integer publishDays, Integer appealDays) {
        ConfSnapshot snapshot = new ConfSnapshot();
        snapshot.setVersion(4);
        ConfSnapshot.Project project = new ConfSnapshot.Project();
        project.setNoGrade(false);
        project.setGradeJson(GRADE_JSON);
        project.setPublishDays(publishDays);
        project.setAppealDays(appealDays);
        snapshot.setProject(project);
        return snapshot;
    }
}
