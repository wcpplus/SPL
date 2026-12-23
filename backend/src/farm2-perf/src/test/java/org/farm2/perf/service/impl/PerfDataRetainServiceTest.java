package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F6-5 保留期清理服务单测：RECEIVETIME 基准、注册行 RETAINDAYS 截止点、
 * 分批循环、软删注册行兼扫、无注册行防御跳过、单行异常隔离。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfDataRetainServiceTest {

    private static final String NOW = "20261118120000";

    @Mock
    private PerfDataValueDao valueDao;
    @Mock
    private PerfDataRegisterDao registerDao;

    private PerfDataRetainService service;

    @BeforeEach
    void setUp() {
        service = new PerfDataRetainService(valueDao, registerDao);
    }

    private PerfDataRegister register(String id, Integer retainDays, String state) {
        PerfDataRegister r = new PerfDataRegister();
        r.setId(id);
        r.setRetaindays(retainDays);
        r.setState(state);
        return r;
    }

    @Test
    void emptyPoolNoWork() {
        when(valueDao.listDistinctRegisterIds()).thenReturn(List.of());

        assertEquals(0, service.purgeExpiredAt(NOW));
        verify(valueDao, never()).deleteExpiredByRegister(anyString(), anyString(), anyInt());
    }

    @Test
    void cutoffBasedOnReceiveTimeAndRetainDays() {
        when(valueDao.listDistinctRegisterIds()).thenReturn(List.of("r1"));
        when(registerDao.findById("r1")).thenReturn(register("r1", 30, "1"));
        when(valueDao.deleteExpiredByRegister(eq("r1"), anyString(), eq(PerfDataRetainService.BATCH)))
                .thenReturn(0);

        service.purgeExpiredAt(NOW);

        //2026-11-18 12:00 减 30 天 = 2026-10-19 12:00；基准是 RECEIVETIME 不是 OCCURDATE
        verify(valueDao).deleteExpiredByRegister("r1", "20261019120000", PerfDataRetainService.BATCH);
    }

    @Test
    void loopsBatchesUntilPartial() {
        when(valueDao.listDistinctRegisterIds()).thenReturn(List.of("r1"));
        when(registerDao.findById("r1")).thenReturn(register("r1", 365, "1"));
        //首批满 50 继续，二批 30 不足一批收口
        when(valueDao.deleteExpiredByRegister(eq("r1"), anyString(), anyInt()))
                .thenReturn(50).thenReturn(30);

        int deleted = service.purgeExpiredAt(NOW);

        assertEquals(80, deleted);
        verify(valueDao, org.mockito.Mockito.times(2))
                .deleteExpiredByRegister(eq("r1"), eq("20251118120000"), eq(50));
    }

    @Test
    void softDeletedRegisterStillSwept() {
        //F6-1 挂账③：软删注册行（STATE=9）名下池行照样按保留期清理
        when(valueDao.listDistinctRegisterIds()).thenReturn(List.of("rGone"));
        when(registerDao.findById("rGone")).thenReturn(register("rGone", 365, "9"));
        when(valueDao.deleteExpiredByRegister(anyString(), anyString(), anyInt())).thenReturn(7);

        int deleted = service.purgeExpiredAt(NOW);

        assertEquals(7, deleted);
        verify(valueDao).deleteExpiredByRegister(eq("rGone"), eq("20251118120000"), eq(50));
    }

    @Test
    void missingRegisterSkippedWithoutGuessingRetention() {
        //注册行已物理删的残留池行：不猜保留期，跳过等人工核对
        when(valueDao.listDistinctRegisterIds()).thenReturn(List.of("ghost"));
        when(registerDao.findById("ghost")).thenReturn(null);

        assertEquals(0, service.purgeExpiredAt(NOW));
        verify(valueDao, never()).deleteExpiredByRegister(anyString(), anyString(), anyInt());
    }

    @Test
    void nullRetainDaysFallsBackDefault() {
        when(valueDao.listDistinctRegisterIds()).thenReturn(List.of("r1"));
        when(registerDao.findById("r1"))
                .thenReturn(register("r1", null, "1"));
        when(valueDao.deleteExpiredByRegister(anyString(), anyString(), anyInt())).thenReturn(0);

        service.purgeExpiredAt(NOW);

        //默认 365 天截止点
        verify(valueDao).deleteExpiredByRegister("r1", "20251118120000", PerfDataRetainService.BATCH);
        assertEquals(365, PerfDataConstants.RETAIN_DAYS_DEFAULT);
    }

    @Test
    void oneRegisterFailureDoesNotStopOthers() {
        when(valueDao.listDistinctRegisterIds()).thenReturn(List.of("bad", "good"));
        when(registerDao.findById("bad")).thenThrow(new RuntimeException("db hiccup"));
        when(registerDao.findById("good")).thenReturn(register("good", 10, "1"));
        when(valueDao.deleteExpiredByRegister(eq("good"), anyString(), anyInt())).thenReturn(2);

        int deleted = service.purgeExpiredAt(NOW);

        assertEquals(2, deleted);
        verify(valueDao).deleteExpiredByRegister(eq("good"), eq("20261108120000"), eq(50));
    }
}
