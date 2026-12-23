package org.farm2.aiflow.app.flow.utils;

import org.farm2.aiflow.app.flow.model.Edge;
import org.farm2.aiflow.app.flow.model.EdgeData;
import org.farm2.aiflow.app.flow.model.GraphData;
import org.farm2.aiflow.app.flow.model.Node;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 流程边条件表达式的沙箱行为测试：
 * 验证合法条件表达式正常工作，且危险表达式（Java 互操作）被拦截而非执行。
 */
class FlowGraphUtilsSandboxTest {

    /** 构造 start -> (condition) -> target 的最小流程图，返回条件命中后的下一节点 id */
    private String evalNext(String condition, AiAppRunnerContext context) {
        Node start = new Node();
        start.setId("start");
        Node targetA = new Node();
        targetA.setId("nodeA");
        Node targetB = new Node();
        targetB.setId("nodeB");

        Edge condEdge = new Edge();
        condEdge.setSource("start");
        condEdge.setTarget("nodeA");
        EdgeData data = new EdgeData();
        data.setCondition(condition);
        condEdge.setData(data);

        Edge defaultEdge = new Edge();
        defaultEdge.setSource("start");
        defaultEdge.setTarget("nodeB");
        defaultEdge.setData(new EdgeData());

        GraphData graph = new GraphData();
        graph.setNodes(List.of(start, targetA, targetB));
        graph.setEdges(List.of(condEdge, defaultEdge));

        Node next = FlowGraphUtils.getNextNode(start, graph, context);
        return next == null ? null : next.getId();
    }

    @Test
    void normalComparisonConditionWorks() {
        AiAppRunnerContext context = new AiAppRunnerContext();
        context.setParas("MSG_FROM_USER", "你好");
        assertEquals("nodeA", evalNext("MSG_FROM_USER == '你好'", context));
        assertEquals("nodeB", evalNext("MSG_FROM_USER == '再见'", context));
    }

    @Test
    void logicalAndRegexConditionWorks() {
        AiAppRunnerContext context = new AiAppRunnerContext();
        context.setParas("MSG_FROM_USER", "绩效评分 admin");
        // 逻辑与 + 正则匹配（前端"包含"操作符生成 =~ /.*xxx.*/ 形式）
        assertEquals("nodeA",
                evalNext("MSG_FROM_USER =~ /.*admin.*/ && MSG_FROM_USER =~ /.*绩效.*/", context));
        assertEquals("nodeB",
                evalNext("MSG_FROM_USER =~ /.*admin.*/ && MSG_FROM_USER =~ /.*财务.*/", context));
    }

    @Test
    void customIsNullFunctionWorks() {
        AiAppRunnerContext context = new AiAppRunnerContext();
        // 变量未设置 → is_null 为 true
        assertEquals("nodeA", evalNext("is_null(MSG_FROM_USER)", context));
        context.setParas("MSG_FROM_USER", "x");
        assertEquals("nodeB", evalNext("is_null(MSG_FROM_USER)", context));
    }

    @Test
    void newInstanceExpressionIsBlocked() {
        AiAppRunnerContext context = new AiAppRunnerContext();
        // NewInstance 特性已禁用：表达式应执行失败并被视为"条件不成立"（走默认边），而不是抛错或执行成功
        assertEquals("nodeB", evalNext("new java.lang.ProcessBuilder('calc') != nil", context));
    }

    @Test
    void staticMethodExpressionIsBlocked() {
        AiAppRunnerContext context = new AiAppRunnerContext();
        // StaticMethods 特性已禁用：不允许调用 Java 静态方法
        assertEquals("nodeB", evalNext("Runtime.getRuntime().availableProcessors() > 0", context));
    }

    @Test
    void useDirectiveIsBlocked() {
        AiAppRunnerContext context = new AiAppRunnerContext();
        assertEquals("nodeB", evalNext("use java.lang.Runtime; true", context));
    }

    @Test
    void invalidExpressionFallsToDefaultEdge() {
        AiAppRunnerContext context = new AiAppRunnerContext();
        // 语法错误的表达式不应中断流程，按"条件不成立"处理
        assertEquals("nodeB", evalNext("MSG_FROM_USER === ", context));
    }
}
