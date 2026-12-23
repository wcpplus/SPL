package org.farm2.perf.event;

import org.farm2.base.event.F2EventBuilder;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.domain.PerfAppeal;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * P8-5 申诉五身份名单化：objectOwner 路由全部切换为 receiverKeys；
 * FINISH 由 1+N 合并为 1 条聚合事件；事件参数去人名化（无 obj_name/proxy_name/resolver_name）。
 */
class PerfAppealEventEmitterTest {

    private final PerfEventEmitter emitter = new PerfEventEmitter();
    private static final String CYCLE = "2026年Q4考核";

    private PerfAppeal appeal(String objkey, String resolverkey) {
        PerfAppeal a = new PerfAppeal();
        a.setId("ap1");
        a.setObjkey(objkey);
        a.setObjname("张三");
        a.setResolverkey(resolverkey);
        a.setResolvername("处理人甲");
        a.setDeadline("20261220180000");
        a.setContactway("电话 13800000000");
        return a;
    }

    @Test
    void submitProxyTerminate_routeToObjectOwnerViaReceiverKeysWithoutPersonNameParams() {
        PerfAppeal a = appeal("emp1", "h1");
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_APPEAL, "ap1", F2EActionT.SUBMIT)).thenReturn(b);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_APPEAL, "ap1", F2EActionT.PROXY)).thenReturn(b);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_APPEAL, "ap1", F2EActionT.TERMINATE)).thenReturn(b);

            emitter.emitAppealSubmit(a, CYCLE);
            emitter.emitAppealProxy(a, CYCLE, "前台小李");
            emitter.emitAppealTerminate(a, CYCLE, PerfAppealConstants.CANCEL_SOURCE_SELF, "本人撤回");

            //三身份都按被考核人名单路由，且不再有人名参数
            verify(b, times(3)).receiverKeys(List.of("emp1"));
            verify(b, never()).objectOwner(anyString());
            verify(b, never()).text(eq("obj_name"), anyString());
            verify(b, never()).text(eq("proxy_name"), anyString());
            verify(b, times(3)).emit();
        }
    }

    @Test
    void assign_routeToResolverAndSkipNoneOrBlank() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_APPEAL, "ap1", F2EActionT.ASSIGN)).thenReturn(b);

            //正常分派：名单=处理人，无 resolver_name/obj_name 参数
            emitter.emitAppealAssign(appeal("emp1", "h1"), CYCLE, "处理人甲", false);
            verify(b).receiverKeys(List.of("h1"));
            verify(b, never()).text(eq("resolver_name"), anyString());
            verify(b, never()).text(eq("obj_name"), anyString());

            //NONE 处理人（待分派态）不发
            emitter.emitAppealAssign(appeal("emp1", PerfAppealConstants.NONE), CYCLE, "x", false);
            //空白处理人不发
            emitter.emitAppealAssign(appeal("emp1", "  "), CYCLE, "x", true);
            verify(b, times(1)).emit();
        }
    }

    @Test
    void finish_aggregatesOwnerAndImpactedIntoSingleEventWithDedup() {
        PerfAppeal a = appeal("emp1", "h1");
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_APPEAL, "ap1", F2EActionT.FINISH)).thenReturn(b);

            //本人 + 两个受影响人，其中一个与本人重复 → 去重后 3 人，只发 1 条
            emitter.emitAppealFinish(a, CYCLE, "20261221100000",
                    List.of("emp2", "emp1", "emp3", " "));

            verify(b, times(1)).emit();
            verify(b).receiverKeys(List.of("emp1", "emp2", "emp3"));
            verify(b, never()).objectOwner(anyString());
        }
    }

    @Test
    void finish_emptyRosterSkipsEmission() {
        PerfAppeal a = new PerfAppeal();
        a.setId("ap2");
        //无 objkey，impacted 也空
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_APPEAL, "ap2", F2EActionT.FINISH)).thenReturn(b);

            assertDoesNotThrow(() -> emitter.emitAppealFinish(a, CYCLE, "20261221100000", List.of()));
            verify(b, never()).emit();
        }
    }

    @Test
    void builderException_isSwallowedNotPropagated() {
        PerfAppeal a = appeal("emp1", "h1");
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.PERF_APPEAL, "ap1", F2EActionT.SUBMIT)).thenReturn(b);
            org.mockito.Mockito.doThrow(new IllegalStateException("规格不匹配")).when(b).emit();

            assertDoesNotThrow(() -> emitter.emitAppealSubmit(a, CYCLE));
        }
    }
}
