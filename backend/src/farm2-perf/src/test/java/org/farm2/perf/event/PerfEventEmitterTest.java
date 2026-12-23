package org.farm2.perf.event;

import org.farm2.base.event.F2EventBuilder;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F5/P8-3 事件发射器单测：
 * 开窗/催办/关闭均为聚合 1 条携带 receiverKeys 名单（去重、排 NONE、无逐人参数），
 * 补派复用 WINDOW_OPEN 身份带 source；发射异常不外抛。
 */
class PerfEventEmitterTest {

    private final PerfEventEmitter emitter = new PerfEventEmitter();

    private PerfCycle cycle() {
        PerfCycle c = new PerfCycle();
        c.setId("c1");
        c.setName("2026年下半年考核");
        return c;
    }

    private PerfCycleWindow window() {
        PerfCycleWindow w = new PerfCycleWindow();
        w.setWinbegin("20261118000000");
        w.setWinend("20261125235959");
        return w;
    }

    private PerfEtask etask(String id, String raterKey, String raterName, String anonymous) {
        PerfEtask t = new PerfEtask();
        t.setId(id);
        t.setRaterkey(raterKey);
        t.setRatername(raterName);
        t.setAnonymous(anonymous);
        t.setSheetid("s1");
        return t;
    }

    @Test
    void windowOpen_aggregatesOneEventWithDistinctRaterKeys() {
        //同一 rater 对两个下属的票只计 1 次；NONE 占位排除；聚合后只发 1 条、无逐人参数
        List<PerfEtask> tasks = List.of(
                etask("t1", "user001", "张三", "0"),
                etask("t2", "user001", "张三", "0"),
                etask("t3", "user002", "李四", "1"),
                etask("t4", "NONE", "跳过（无评价人）", "0"));
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.WINDOW_OPEN))
                    .thenReturn(b);

            emitter.emitWindowOpen(cycle(), "评价组1", "主管评价", window(), tasks);

            verify(b, times(1)).emit();
            verify(b).receiverKeys(List.of("user001", "user002"));
            verify(b).text("source", PerfEventEmitter.SOURCE_WINDOW_OPEN);
            //P8-3：逐人参数与 objectOwner 全部移除，匿名/实名同构
            verify(b, never()).objectOwner(anyString());
            verify(b, never()).text(eq("rater_key"), anyString());
            verify(b, never()).text(eq("rater_name"), anyString());
            verify(b).date("win_end", "20261125235959");
        }
    }

    @Test
    void windowSupplement_emitsWithEachSourceAndSkipsEmpty() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.WINDOW_OPEN))
                    .thenReturn(b);

            //三个来源各发一条，均复用 WINDOW_OPEN 身份
            emitter.emitWindowSupplement(cycle(), "评价组1", "主管评价", "20261125235959",
                    List.of("u1"), PerfEventEmitter.SOURCE_FAIL_ASSIGN);
            emitter.emitWindowSupplement(cycle(), "评价组1", "主管评价", "20261125235959",
                    List.of("u2"), PerfEventEmitter.SOURCE_RECONCILE);
            emitter.emitWindowSupplement(cycle(), "评价组1", "主管评价", "20261125235959",
                    List.of("u3"), PerfEventEmitter.SOURCE_REOPEN);
            //空名单不发
            emitter.emitWindowSupplement(cycle(), "g", "u", "20261125235959",
                    List.of(), PerfEventEmitter.SOURCE_REOPEN);

            verify(b, times(3)).emit();
            verify(b).text("source", PerfEventEmitter.SOURCE_FAIL_ASSIGN);
            verify(b).text("source", PerfEventEmitter.SOURCE_RECONCILE);
            verify(b).text("source", PerfEventEmitter.SOURCE_REOPEN);
            verify(b).receiverKeys(List.of("u1"));
        }
    }

    @Test
    void taskWarn_aggregatesOneEventWithRosterAndEnvWording() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_TASK, "c1", F2EActionT.WARN))
                    .thenReturn(b);

            //环评组文案"待提交"，聚合名单，无 obj_name 逐人参数
            emitter.emitTaskWarn(cycle(), "评价组1", "主管评价", "20261125235959",
                    List.of("user001", "user002"), false);
            verify(b).content(contains("待提交"));
            verify(b).receiverKeys(List.of("user001", "user002"));
            verify(b, never()).text(eq("obj_name"), anyString());
            verify(b, times(1)).emit();
        }
    }

    @Test
    void taskWarn_sharedGroupUsesFillCopyWording() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_TASK, "c1", F2EActionT.WARN))
                    .thenReturn(b);

            //共评组文案"待填写/窗口将关闭"
            emitter.emitTaskWarn(cycle(), "民主测评共评组", "同事评价人", "20261125235959",
                    List.of("user001"), true);
            verify(b).content(contains("待填写"));
            verify(b).content(contains("窗口将关闭"));
            verify(b, never()).content(contains("待提交"));
            verify(b, times(1)).emit();
        }
    }

    @Test
    void taskClose_aggregatesOneEventWithRoster() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_TASK, "c1", F2EActionT.CLOSE))
                    .thenReturn(b);

            emitter.emitTaskClose(cycle(), "主管评价", "20261125235959", List.of("user001", "user002"));

            verify(b, times(1)).emit();
            verify(b).receiverKeys(List.of("user001", "user002"));
            verify(b, never()).text(eq("obj_name"), anyString());
        }
    }

    @Test
    void emptyRoster_emitsNothing() {
        //空名单循环不进入 builder 调用，静态 mock 只需占位，不注册具体 stub
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            emitter.emitWindowOpen(cycle(), "g", "u", window(), List.of());
            emitter.emitTaskClose(cycle(), "u", "20261125235959", List.of());
            emitter.emitTaskWarn(cycle(), "g", "u", "20261125235959", List.of(), false);

            ms.verifyNoInteractions();
        }
    }

    @Test
    void cycleStart_andTerminate_emitWithSpecParamsAndRoster() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.START))
                    .thenReturn(b);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.TERMINATE))
                    .thenReturn(b);

            emitter.emitCycleStart(cycle(), "联创考核项目", 12, List.of("u1", "u2"));
            emitter.emitCycleTerminate(cycle(), "方案错误作废", List.of("u3"));

            verify(b).text("proj_name", "联创考核项目");
            verify(b, times(2)).text("cycle_name", "2026年下半年考核");
            verify(b).number("roster_count", 12);
            verify(b).text("reason", "方案错误作废");
            verify(b).receiverKeys(List.of("u1", "u2"));
            verify(b).receiverKeys(List.of("u3"));
            verify(b, times(2)).emit();
        }
    }

    @Test
    void emitter_swallowsBuilderExceptionWithoutPropagating() {
        //事件参数错配/总线异常不能连累开窗关窗主事务（FLOW_TASK.WARN 同范式）
        List<PerfEtask> tasks = List.of(etask("t1", "user001", "张三", "0"));
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.WINDOW_OPEN))
                    .thenReturn(b);
            doThrow(new IllegalStateException("事件参数规格不匹配")).when(b).emit();

            assertDoesNotThrow(() ->
                    emitter.emitWindowOpen(cycle(), "g", "u", window(), tasks));
            assertDoesNotThrow(() ->
                    emitter.emitWindowSupplement(cycle(), "g", "u", "x", List.of("u1"),
                            PerfEventEmitter.SOURCE_REOPEN));
        }
    }

    @Test
    void p84ConfirmTask_emitsWithRosterAndDeadline() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.CONFIRM_TASK))
                    .thenReturn(b);

            emitter.emitConfirmTask(cycle(), List.of("u1", "u2"), "20260710180000");
            verify(b).date("confirm_deadline", "20260710180000");
            verify(b).receiverKeys(List.of("u1", "u2"));
            verify(b, times(1)).emit();
        }
    }

    @Test
    void p84ConfirmTask_blankDeadlineOmitsParam_andEmptyRosterSkips() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_CYCLE, "c1", F2EActionT.CONFIRM_TASK))
                    .thenReturn(b);

            //null 截止日少传参数，不触发 date()
            emitter.emitConfirmTask(cycle(), List.of("u1"), null);
            verify(b, never()).date(eq("confirm_deadline"), anyString());
            //空名单不发
            emitter.emitConfirmTask(cycle(), List.of(), "20260710180000");
            verify(b, times(1)).emit();
        }
    }

    @Test
    void p84InterviewAssign_emitsPerSourceAndSkipsEmpty() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_INTERVIEW, "c1", F2EActionT.ASSIGN))
                    .thenReturn(b);

            emitter.emitInterviewAssign(cycle(), List.of("r1"), PerfEventEmitter.INTERVIEW_SOURCE_GENERATE);
            emitter.emitInterviewAssign(cycle(), List.of("r2"), PerfEventEmitter.INTERVIEW_SOURCE_MANUAL);
            emitter.emitInterviewAssign(cycle(), List.of("r1"), PerfEventEmitter.INTERVIEW_SOURCE_REOPEN);
            //全 missing（无有效点评人）不发
            emitter.emitInterviewAssign(cycle(), List.of(), PerfEventEmitter.INTERVIEW_SOURCE_GENERATE);

            verify(b, times(3)).emit();
            verify(b).text("source", PerfEventEmitter.INTERVIEW_SOURCE_GENERATE);
            verify(b).text("source", PerfEventEmitter.INTERVIEW_SOURCE_MANUAL);
            verify(b).text("source", PerfEventEmitter.INTERVIEW_SOURCE_REOPEN);
        }
    }

    @Test
    void p84InterviewFinish_emitsToIntervieweeAndSkipsBlank() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_INTERVIEW, "c1", F2EActionT.FINISH))
                    .thenReturn(b);

            emitter.emitInterviewFinish(cycle(), "emp1");
            verify(b).receiverKeys(List.of("emp1"));
            verify(b, times(1)).emit();
            //空白被点评人不发
            emitter.emitInterviewFinish(cycle(), "  ");
            verify(b, times(1)).emit();
        }
    }

    @Test
    void valueInject_emitsFiveSpecParamsAndOutboundMarkerWithSubjectAsObjectId() {
        org.farm2.perf.dto.data.PerfPushLine line = new org.farm2.perf.dto.data.PerfPushLine();
        line.setRegKey("P-crm_amount-amount");
        line.setSubjectKey("zhangsan");
        line.setOccurDate("20261116");
        line.setValue("12.50");
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_VALUE, "zhangsan", F2EActionT.INJECT))
                    .thenReturn(b);

            emitter.emitValueInject(line, "CRM回款金额（人）");

            verify(b).text("regname", "CRM回款金额（人）");
            verify(b).text("regkey", "P-crm_amount-amount");
            verify(b).text("occur_date", "20261116");
            verify(b).text("subjectkey", "zhangsan");
            verify(b).text("value", "12.50");
            verify(b).text(org.farm2.perf.constant.PerfDataConstants.EVENT_PARAM_POOL_EMITTED, "1");
            verify(b).emit();
        }
    }

    @Test
    void valueInject_builderFailure_swallowedAndNotRethrown() {
        org.farm2.perf.dto.data.PerfPushLine line = new org.farm2.perf.dto.data.PerfPushLine();
        line.setSubjectKey("NONE");
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_VALUE, "NONE", F2EActionT.INJECT))
                    .thenThrow(new RuntimeException("event bus down"));

            assertDoesNotThrow(() -> emitter.emitValueInject(line, "公司级指标"));
        }
    }
}
