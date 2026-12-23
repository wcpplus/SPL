package org.farm2.perf.event;

import org.farm2.base.event.F2EventBuilder;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSheet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * P8-2 阶段进入事件发射器单测：6 个阶段各发 1 条、名单来自花名册 objkey、
 * 空名单/取数异常不阻断、DATETIME 空值守卫（M1）、发射异常吞噬不外抛。
 */
@ExtendWith(MockitoExtension.class)
class PerfCycleStageEmitterTest {

    @Mock
    private PerfSheetDao perfSheetDao;

    private PerfCycleStageEmitter emitter;

    @BeforeEach
    void setUp() {
        emitter = new PerfCycleStageEmitter(perfSheetDao);
    }

    private PerfCycle cycle() {
        PerfCycle c = new PerfCycle();
        c.setId("c1");
        c.setName("2026年下半年考核");
        c.setBegindate("20260701");
        c.setEnddate("20261231");
        c.setConfirmdeadline("20260710180000");
        return c;
    }

    private void stubRoster() {
        PerfSheet s1 = new PerfSheet();
        s1.setObjkey("u1");
        PerfSheet s2 = new PerfSheet();
        s2.setObjkey("u2");
        when(perfSheetDao.listByCycle("c1")).thenReturn(List.of(s1, s2));
    }

    @Test
    void confirmEnter_carriesRosterAndDeadline() {
        stubRoster();
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.CONFIRM_ENTER))
                    .thenReturn(b);

            emitter.emitConfirmEnter(cycle());

            verify(b).text("cycle_name", "2026年下半年考核");
            verify(b).date("confirm_deadline", "20260710180000");
            verify(b).receiverKeys(List.of("u1", "u2"));
            verify(b).emit();
        }
    }

    @Test
    void confirmEnter_blankDeadline_omitsDateParam() {
        stubRoster();
        PerfCycle c = cycle();
        c.setConfirmdeadline(null);
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.CONFIRM_ENTER))
                    .thenReturn(b);

            assertDoesNotThrow(() -> emitter.emitConfirmEnter(c));
            //null 截止日少传参数，不触发 date()（date() 对 null 会 NPE）
            verify(b, never()).date(eq("confirm_deadline"), anyString());
            verify(b).emit();
        }
    }

    @Test
    void executionEnter_carriesRosterAndDateRange() {
        stubRoster();
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.EXECUTION_ENTER))
                    .thenReturn(b);

            emitter.emitExecutionEnter(cycle());

            verify(b).text("begin_date", "20260701");
            verify(b).text("end_date", "20261231");
            verify(b).receiverKeys(List.of("u1", "u2"));
            verify(b).emit();
        }
    }

    @Test
    void evalAndCalibrationEnter_eachEmitsOnceWithRoster() {
        stubRoster();
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.EVAL_ENTER)).thenReturn(b);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.CALIBRATION_ENTER)).thenReturn(b);

            emitter.emitEvalEnter(cycle());
            emitter.emitCalibrationEnter(cycle());

            verify(b, org.mockito.Mockito.times(2)).receiverKeys(List.of("u1", "u2"));
            verify(b, org.mockito.Mockito.times(2)).emit();
        }
    }

    @Test
    void publicityEnter_carriesBothDeadlines() {
        stubRoster();
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.PUBLICITY_ENTER))
                    .thenReturn(b);

            emitter.emitPublicityEnter(cycle(), "20261220235959", "20261225235959");

            verify(b).date("publicity_end", "20261220235959");
            verify(b).date("appeal_end", "20261225235959");
            verify(b).receiverKeys(List.of("u1", "u2"));
            verify(b).emit();
        }
    }

    @Test
    void cyclePublish_carriesPublishTime() {
        stubRoster();
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.CYCLE_PUBLISH))
                    .thenReturn(b);

            emitter.emitCyclePublish(cycle(), "20261228100000");

            verify(b).date("publish_time", "20261228100000");
            verify(b).receiverKeys(List.of("u1", "u2"));
            verify(b).emit();
        }
    }

    @Test
    void emptyRoster_stillEmitsWithoutReceiverKeys() {
        when(perfSheetDao.listByCycle("c1")).thenReturn(List.of());
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.EVAL_ENTER)).thenReturn(b);

            assertDoesNotThrow(() -> emitter.emitEvalEnter(cycle()));
            //空名单归一为不携带，不调用 receiverKeys，事件照发（审计价值不依赖名单）
            verify(b, never()).receiverKeys(any(java.util.List.class));
            verify(b).emit();
        }
    }

    @Test
    void rosterQueryFailure_doesNotBlockEmission() {
        when(perfSheetDao.listByCycle("c1")).thenThrow(new RuntimeException("db down"));
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.EVAL_ENTER)).thenReturn(b);

            assertDoesNotThrow(() -> emitter.emitEvalEnter(cycle()));
            verify(b).emit();
        }
    }

    @Test
    void builderException_isSwallowedNotPropagated() {
        stubRoster();
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.EVAL_ENTER)).thenReturn(b);
            doThrow(new IllegalStateException("事件参数规格不匹配")).when(b).emit();

            assertDoesNotThrow(() -> emitter.emitEvalEnter(cycle()));
        }
    }
}
