package org.farm2.perf.event;

import org.farm2.base.event.EventDefinition;
import org.farm2.base.event.EventKey;
import org.farm2.base.event.EventLevel;
import org.farm2.base.event.EventParamSpec;
import org.farm2.base.event.EventReceipt;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.enums.F2EParamT;
import org.farm2.base.event.registry.EventDefinitionRegistry;
import org.farm2.perf.domain.PerfRrun;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 结果事件发射组件单测（P5-R4c）。
 * 重点钉参数装配铁律（M1）：静态/运行期合并、运行期覆盖、未登记键不注入；
 * emit 集成路径验证未登记动作 REJECTED、规格外键被过滤后仍 ACCEPTED、非 PERF_RESULT 既有事件可正常发射。
 */
class PerfResultEventEmitterTest {

    private final PerfResultEventEmitter emitter = new PerfResultEventEmitter();

    private EventDefinition definitionWith(Map<String, EventParamSpec> specs) {
        return new EventDefinition(new EventKey(F2EObjectT.PERF_RESULT, F2EActionT.HONOR),
                EventLevel.AUDIT, null, null, new LinkedHashMap<>(specs));
    }

    private EventParamSpec spec(String name, F2EParamT type) {
        return new EventParamSpec(name, name, type);
    }

    private PerfRrun run(String actionType, String parasJson) {
        PerfRrun r = new PerfRrun();
        r.setId("run1");
        r.setCycleid("c1");
        r.setSheetid("s1");
        r.setExeckey("rule-1:c1:s1");
        r.setActiontype(actionType);
        r.setParasjson(parasJson);
        return r;
    }

    @Test
    void assemble_mergesStaticAndRuntimeAndRuntimeOverrides() {
        Map<String, EventParamSpec> specs = new LinkedHashMap<>();
        specs.put("cycle_name", spec("cycle_name", F2EParamT.TEXT));
        specs.put("grade", spec("grade", F2EParamT.TEXT));
        EventDefinition def = definitionWith(specs);

        //静态带 cycle_name，运行期同名覆盖；另带一个规格外键须被剔除
        Map<String, String> runtime = new LinkedHashMap<>();
        runtime.put("cycle_name", "运行期周期名");
        runtime.put("grade", "A");
        runtime.put("unknown_key", "应被过滤");

        Map<String, String> out = PerfResultEventEmitter.assembleParams(
                "{\"cycle_name\":\"静态周期名\"}", runtime, def);

        assertEquals("运行期周期名", out.get("cycle_name"), "运行期同名键覆盖静态键");
        assertEquals("A", out.get("grade"));
        assertFalse(out.containsKey("unknown_key"), "未登记键一律不注入（M1 铁律）");
        assertEquals(2, out.size());
    }

    @Test
    void assemble_keepsStaticParamWhenRuntimeAbsentAndDropsUnregistered() {
        Map<String, EventParamSpec> specs = new LinkedHashMap<>();
        specs.put("cycle_id", spec("cycle_id", F2EParamT.TEXT));
        EventDefinition def = definitionWith(specs);

        Map<String, String> out = PerfResultEventEmitter.assembleParams(
                "{\"cycle_id\":\"c1\",\"bogus\":\"x\"}", Map.of(), def);

        assertEquals("c1", out.get("cycle_id"));
        assertFalse(out.containsKey("bogus"));
    }

    @Test
    void emit_unknownAction_returnsRejected() {
        EventReceipt receipt = emitter.emit(run("NO_SUCH_OBJECT.MADE_UP", null), "u1", Map.of());
        assertFalse(receipt.isAccepted());
        assertTrue(receipt.reason().contains("未登记"));
    }

    @Test
    void emit_perfResultWithExtraRuntimeKey_filteredThenAccepted() {
        //HONOR 已在注册表登记 11 参；传入规格外键 unknown，若不过滤 builder.build() 会抛异常→REJECTED
        PerfRrun r = run("PERF_RESULT.HONOR", null);
        Map<String, String> runtime = new LinkedHashMap<>();
        runtime.put("cycle_id", "c1");
        runtime.put("cycle_name", "2026Q1");
        runtime.put("grade", "A");
        runtime.put("publish_time", "20260405120000");
        runtime.put("not_a_spec_key", "必须被过滤");

        EventReceipt receipt = emitter.emit(r, "u1", runtime);
        assertTrue(receipt.isAccepted(), "规格外键被过滤后应正常入队: " + receipt.reason());
    }

    @Test
    void emit_existingNonPerfResultEvent_stillWorksAfterFiltering() {
        //M1 关键：规则动作可指向任意已登记事件。SYSTEM.NOTIFY 无 paramSpecs，所有参数被过滤后正常发射
        PerfRrun r = run("SYSTEM.NOTIFY", null);
        EventReceipt receipt = emitter.emit(r, "u1", Map.of("anything", "v"));
        assertTrue(receipt.isAccepted(), "非 PERF_RESULT 既有事件应正常发射: " + receipt.reason());
        //防御：确认 SYSTEM.NOTIFY 确实无规格
        EventDefinition def = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.SYSTEM, F2EActionT.NOTIFY));
        assertTrue(def.getParamSpecs().isEmpty());
    }

    @Test
    void emit_allSevenPerfResultActionsResolvable() {
        for (F2EActionT action : List.of(F2EActionT.BONUS_COEF, F2EActionT.SALARY_STEP,
                F2EActionT.PROMO_FREEZE, F2EActionT.PIP, F2EActionT.DEMOTE,
                F2EActionT.DISMISS, F2EActionT.HONOR)) {
            EventDefinition def = EventDefinitionRegistry.get(
                    new EventKey(F2EObjectT.PERF_RESULT, action));
            assertEquals(11, def.getParamSpecs().size(), action + " 应共享 11 个公共参数");
        }
    }
}
