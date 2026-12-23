package org.farm2.perf.engine.grade;

import org.farm2.perf.engine.PerfEngines;
import org.farm2.perf.engine.fn.PerfGradeFunctions;
import org.farm2.perf.engine.model.EngineInput;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F4 分档树条件函数探针：has_event/event_count/opt_value 三函数在沙箱中的真实行为
 * （含多值从严语义、nil 边界、Long×Decimal 跨类型比较）。
 *
 * @author farm2-perf
 */
class GradeFunctionsProbeTest {

    private Map<String, Object> env(List<EngineInput.EventRow> events,
                                    Map<String, Map<String, List<String>>> raw) {
        Map<String, Object> env = new java.util.HashMap<>();
        env.put(PerfGradeFunctions.ENV_EVENTS, events);
        env.put(PerfGradeFunctions.ENV_RAW_ITEMS, raw);
        return env;
    }

    private EngineInput.EventRow event(String type, String key, Integer level) {
        EngineInput.EventRow e = new EngineInput.EventRow();
        e.setType(type);
        e.setKey(key);
        e.setLevel(level);
        return e;
    }

    @Test
    void hasEventAndCount() {
        var env = env(List.of(event("PUNISH", "p1", 1), event("PUNISH", "p2", 3)), Map.of());
        assertEquals(Boolean.TRUE, PerfEngines.get().evaluate("has_event('PUNISH')", env));
        assertEquals(Boolean.TRUE, PerfEngines.get().evaluate("has_event('PUNISH','p2')", env));
        assertEquals(Boolean.FALSE, PerfEngines.get().evaluate("has_event('PUNISH','p9')", env));
        assertEquals(Boolean.TRUE, PerfEngines.get().evaluate("has_event('PUNISH','p2',3)", env));
        assertEquals(Boolean.FALSE, PerfEngines.get().evaluate("has_event('PUNISH','p2',4)", env));
        assertEquals(Boolean.FALSE, PerfEngines.get().evaluate("has_event('AWARD')", env));
        assertEquals(2L, PerfEngines.get().evaluate("event_count('PUNISH')", env));
        assertEquals(1L, PerfEngines.get().evaluate("event_count('PUNISH','p1')", env));
        assertEquals(0L, PerfEngines.get().evaluate("event_count('X')", env));
    }

    @Test
    void emptyEventsScoreOnlyRun() {
        var env = env(List.of(), Map.of());
        assertEquals(Boolean.FALSE, PerfEngines.get().evaluate("has_event('PUNISH')", env));
        assertEquals(0L, PerfEngines.get().evaluate("event_count('PUNISH')", env));
        //事件降级：!has_event 在双跑中恒真
        assertEquals(Boolean.TRUE, PerfEngines.get().evaluate("!has_event('PUNISH')", env));
    }

    @Test
    void optValueAnyMatchStrict() {
        var raw = Map.of("i_self", Map.of("v_level", List.of("opt_low")));
        var env = env(List.of(), raw);
        //任一命中：=='低档'真、!='低档'假
        assertEquals(Boolean.TRUE,
                PerfEngines.get().evaluate("opt_value('i_self','v_level') == 'opt_low'", env));
        assertEquals(Boolean.FALSE,
                PerfEngines.get().evaluate("opt_value('i_self','v_level') != 'opt_low'", env));
        assertEquals(Boolean.FALSE,
                PerfEngines.get().evaluate("opt_value('i_self','v_level') == 'opt_high'", env));
        assertEquals(Boolean.TRUE,
                PerfEngines.get().evaluate("opt_value('i_self','v_level') != 'opt_high'", env));
        //多票任一命中
        var rawMulti = Map.of("i_self", Map.of("v_level", List.of("opt_mid", "opt_low")));
        var envMulti = env(List.of(), rawMulti);
        assertEquals(Boolean.TRUE,
                PerfEngines.get().evaluate("opt_value('i_self','v_level') == 'opt_low'", envMulti));
        assertEquals(Boolean.FALSE,
                PerfEngines.get().evaluate("opt_value('i_self','v_level') != 'opt_low'", envMulti));
    }

    @Test
    void optValueNilWhenAbsent() {
        var env = env(List.of(), Map.of());
        //未填报=nil：!='低档'为真（不禁入高档）；=='低档'为假
        assertEquals(Boolean.TRUE,
                PerfEngines.get().evaluate("opt_value('i_self','v_level') != 'opt_low'", env));
        assertEquals(Boolean.FALSE,
                PerfEngines.get().evaluate("opt_value('i_self','v_level') == 'opt_low'", env));
        //nil 判定可用
        assertEquals(Boolean.TRUE,
                PerfEngines.get().evaluate("opt_value('i_self','v_level') == nil", env));
    }

    @Test
    void rankLongComparesDecimal() {
        //{rank} 是 Long、名额边界常比较 Decimal；跨类型比较必须可用
        var env = new java.util.HashMap<String, Object>();
        env.put("rank", 5L);
        env.put("roster_size", 100L);
        env.put("node", Map.of("g001", Map.of("total", new java.math.BigDecimal("95.0000"))));
        assertEquals(Boolean.TRUE, PerfEngines.get().evaluate("{rank} <= 5", env));
        assertEquals(Boolean.FALSE, PerfEngines.get().evaluate("{rank} <= 4", env));
        assertEquals(Boolean.TRUE, PerfEngines.get().evaluate("{roster_size} >= 100", env));
        assertEquals(Boolean.TRUE, PerfEngines.get().evaluate("{node.g001.total} >= 95", env));
        //event_count 结果（Long）参与比较
        env.put(PerfGradeFunctions.ENV_EVENTS, List.of(event("X", null, null)));
        assertEquals(Boolean.TRUE, PerfEngines.get().evaluate("event_count('X') >= 1", env));
    }

    @Test
    void gradeParamStringCompare() {
        var env = new java.util.HashMap<String, Object>();
        env.put("param", Map.of("org", "A"));
        assertTrue((Boolean) PerfEngines.get().evaluate("{param.org} == 'A'", env));
        assertFalse((Boolean) PerfEngines.get().evaluate("{param.org} != 'A'", env));
        assertEquals("C", PerfEngines.get().evaluate("{param.org} == 'A' ? 'C' : 'D'", env));
    }
}
