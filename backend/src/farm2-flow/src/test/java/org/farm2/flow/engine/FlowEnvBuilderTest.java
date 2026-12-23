package org.farm2.flow.engine;

import org.farm2.flow.domain.FlowRuntimeVariable;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * env 组装：标量类型转换、明细 list/count/sum、异常容错、路径冲突。
 */
class FlowEnvBuilderTest {

    private final FlowEnvBuilder builder = new FlowEnvBuilder();

    private FlowRuntimeVariable var(String vkey, String vtype, String vvalue) {
        FlowRuntimeVariable v = new FlowRuntimeVariable();
        v.setState("1");
        v.setVkey(vkey);
        v.setVtype(vtype);
        v.setVvalue(vvalue);
        return v;
    }

    @Test
    @SuppressWarnings("unchecked")
    void scalarTypesAreNested() {
        Map<String, Object> env = builder.build(List.of(
                var("FLOW_X.f001", "S", "张三"),
                var("FLOW_X.f002", "N", "3"),
                var("FLOW_X.f003", "N", "3.5"),
                var("FLOW_X.f004", "B", "true")
        ), List.of(), null);

        Map<String, Object> x = (Map<String, Object>) env.get("FLOW_X");
        assertEquals("张三", x.get("f001"));
        assertEquals(Long.valueOf(3), x.get("f002"));
        assertEquals(Double.valueOf(3.5), x.get("f003"));
        assertEquals(Boolean.TRUE, x.get("f004"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void decisionVariableIsNested() {
        Map<String, Object> env = builder.build(
                List.of(var("node.n1.result", "S", "1")), List.of(), null);
        Map<String, Object> result = (Map<String, Object>)
                ((Map<String, Object>) env.get("node")).get("n1");
        assertEquals("1", result.get("result"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void detailStructuresAreBuiltWithDecimalSum() {
        DetailSpec spec = new DetailSpec("FLOW_X.items", Set.of("amount"));
        Map<String, Object> env = builder.build(List.of(
                var("FLOW_X.items", "S",
                        "[{\"name\":\"笔\",\"amount\":10},{\"name\":\"本\",\"amount\":20.5}]")
        ), List.of(spec), null);

        Map<String, Object> items = (Map<String, Object>)
                ((Map<String, Object>) env.get("FLOW_X")).get("items");
        assertEquals(2, items.get("count"));
        List<Map<String, Object>> list = (List<Map<String, Object>>) items.get("list");
        assertEquals(2, list.size());
        Map<String, Object> sum = (Map<String, Object>) items.get("sum");
        assertEquals(Double.valueOf(30.5), sum.get("amount"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void integerSumIsLongAndStringNumbersCount() {
        DetailSpec spec = new DetailSpec("FLOW_X.items", Set.of("amount"));
        //数字列以字符串提交 → 容错计入；合计为整数 → Long
        Map<String, Object> env = builder.build(List.of(
                var("FLOW_X.items", "S",
                        "[{\"amount\":\"10\"},{\"amount\":\"20\"}]")
        ), List.of(spec), null);

        Map<String, Object> items = (Map<String, Object>)
                ((Map<String, Object>) env.get("FLOW_X")).get("items");
        assertEquals(Long.valueOf(30), ((Map<String, Object>) items.get("sum")).get("amount"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void emptyAndBrokenDetailJsonAreSafe() {
        DetailSpec spec = new DetailSpec("FLOW_X.items", Set.of("amount"));
        Map<String, Object> emptyEnv = builder.build(
                List.of(var("FLOW_X.items", "S", "[]")), List.of(spec), null);
        Map<String, Object> empty = (Map<String, Object>)
                ((Map<String, Object>) emptyEnv.get("FLOW_X")).get("items");
        assertEquals(0, empty.get("count"));
        assertTrue(((List<?>) empty.get("list")).isEmpty());
        assertEquals(Long.valueOf(0), ((Map<String, Object>) empty.get("sum")).get("amount"));

        Map<String, Object> brokenEnv = builder.build(
                List.of(var("FLOW_X.items", "S", "not-json")), List.of(spec), null);
        Map<String, Object> broken = (Map<String, Object>)
                ((Map<String, Object>) brokenEnv.get("FLOW_X")).get("items");
        assertEquals(0, broken.get("count"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void invalidStateRowsAreSkippedAndPathConflictsDoNotCrash() {
        FlowRuntimeVariable deleted = var("FLOW_X.gone", "S", "x");
        deleted.setState("9");
        //a.b 是叶子，a.b.c 无法继续嵌套 → 跳过，a.b 保持原值
        Map<String, Object> env = builder.build(List.of(
                deleted,
                var("a.b", "S", "leaf"),
                var("a.b.c", "S", "child")
        ), List.of(), null);

        Map<String, Object> a = (Map<String, Object>) env.get("a");
        assertEquals("leaf", a.get("b"));
        assertFalse(env.containsKey("FLOW_X"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void currentOperatorIsInjectedUnderSys() {
        //与持久化的 sys.starterKey 同处 sys 下；当前办理人动态注入
        Map<String, Object> withOp = builder.build(
                List.of(var("sys.starterKey", "S", "starter")), List.of(), "u1");
        Map<String, Object> sys = (Map<String, Object>) withOp.get("sys");
        assertEquals("u1", sys.get("currentOperator"));
        assertEquals("starter", sys.get("starterKey"));

        //null/空白：不注入（无 sys 变量行时 env 中不存在 sys）
        Map<String, Object> noOp = builder.build(List.of(), List.of(), null);
        assertNull(noOp.get("sys"));
    }
}
