package org.farm2.aiflow.app.flow.utils;

import com.googlecode.aviator.AviatorEvaluator;
import com.googlecode.aviator.AviatorEvaluatorInstance;
import com.googlecode.aviator.Feature;
import com.googlecode.aviator.Options;
import com.googlecode.aviator.runtime.function.AbstractFunction;
import com.googlecode.aviator.runtime.type.AviatorBoolean;
import com.googlecode.aviator.runtime.type.AviatorObject;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.flow.model.Edge;
import org.farm2.aiflow.app.flow.model.GraphData;
import org.farm2.aiflow.app.flow.model.Node;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class FlowGraphUtils {
    /**
     * 沙箱化的表达式执行器（仅用于流程边条件求值）。
     * <p>条件表达式来自流程设计者的配置，必须按"不可信输入"对待：
     * 禁用 NewInstance/StaticMethods/StaticFields/Module/Use 等可触达 Java 运行时的高级特性，
     * 并将类白名单置空（双保险），只保留比较/逻辑/三元等纯表达式能力，
     * 防止通过表达式执行任意 Java 代码（RCE）。
     */
    private static final AviatorEvaluatorInstance CONDITION_EVALUATOR = createSandboxedEvaluator();

    private static AviatorEvaluatorInstance createSandboxedEvaluator() {
        AviatorEvaluatorInstance instance = AviatorEvaluator.newInstance();
        // 特性白名单：在全量特性基础上去除可触达 Java 运行时的危险特性
        java.util.Set<Feature> features = new java.util.HashSet<>(Feature.getFullFeatures());
        features.remove(Feature.NewInstance);
        features.remove(Feature.StaticMethods);
        features.remove(Feature.StaticFields);
        features.remove(Feature.Module);
        features.remove(Feature.Use);
        instance.setOption(Options.FEATURE_SET, features);
        // 类白名单置空：即使上述特性被绕过，也无法访问任何 Java 类
        instance.setOption(Options.ALLOWED_CLASS_SET, java.util.Collections.emptySet());
        //注册自定义函数
        registerCustomFunctions(instance);
        return instance;
    }

    /**
     * 查询开始节点
     * 开始节点 node 的"id"为"start"
     */
    public static Node getStartNode(GraphData graph) {
        if (graph == null || graph.getNodes() == null) {
            return null;
        }
        return graph.getNodes().stream()
                .filter(node -> "start".equals(node.getId()))
                .findFirst()
                .orElse(null);
    }

    /**
     * 查询下一个节点
     * 规则：
     * 1. 先尝试匹配“有条件且成立”的边（按顺序，第一个满足即返回）
     * 2. 若无满足条件的边：
     * - 优先选择“无条件边”（即 condition 为 null 或空），如有多个取第一个，并记录警告日志
     * - 若无任何无条件边，则从所有出边中任选第一条（兜底），并记录警告日志
     */
    public static Node getNextNode(Node node, GraphData graph, AiAppRunnerContext context) {
        if (node == null || graph == null) {
            return null;
        }
        String nodeId = node.getId();
        if (nodeId == null || "end".equals(nodeId)) {
            return null;
        }

        List<Edge> outgoingEdges = graph.getEdges().stream()
                .filter(edge -> nodeId.equals(edge.getSource()))
                .toList();

        if (outgoingEdges.isEmpty()) {
            return null;
        }

        // 分离：有条件边 vs 无条件边
        List<Edge> conditionalEdges = new ArrayList<>();
        List<Edge> unconditionalEdges = new ArrayList<>();

        for (Edge edge : outgoingEdges) {
            String cond = edge.getData().getCondition();
            if (cond == null || cond.trim().isEmpty()) {
                unconditionalEdges.add(edge);
            } else {
                conditionalEdges.add(edge);
            }
        }

        // === 第一步：优先检查有条件边 ===
        for (Edge edge : conditionalEdges) {
            if (evaluateCondition(edge.getData().getCondition(), context)) {
                return findTargetNode(graph.getNodes(), edge.getTarget()).orElse(null);
            }
        }

        // === 第二步：无满足条件 → 尝试走无条件边（默认边）===
        if (!unconditionalEdges.isEmpty()) {
            Edge defaultEdge = unconditionalEdges.get(0); // 取第一个
            context.log("【条件】", "默认通过", AiAppLogEnums.Info);
            if (unconditionalEdges.size() > 1) {
                context.log("【路由警告】",
                        "存在 " + unconditionalEdges.size() + " 条默认边（无条件边），将使用第一条。",
                        AiAppLogEnums.Warn);
            }
            return findTargetNode(graph.getNodes(), defaultEdge.getTarget()).orElse(null);
        }

        // === 第三步：连默认边都没有 → 兜底：随便选一条边（取第一条）===
        context.log("【路由警告】",
                "所有条件均不满足，且无默认边，将随机进入第一条出边作为兜底。",
                AiAppLogEnums.Warn);
        Edge fallbackEdge = outgoingEdges.get(0);
        return findTargetNode(graph.getNodes(), fallbackEdge.getTarget()).orElse(null);
    }

    /**
     * 计算条件是否成立
     */
    private static boolean evaluateCondition(String condition, AiAppRunnerContext context) {
        // 注意：此处不再把空 condition 当作 true！
        // 因为空 condition 已在调用方归类为“无条件边”，不会进入此方法
        if (condition == null || condition.trim().isEmpty()) {
            // 理论上不会走到这里，但防御性处理
            return true;
        }
        try {
            Map<AiAppValsEnum, Object> paras = context.getParas();
            Map<String, Object> contextMap = new HashMap<>();
            for (AiAppValsEnum key : paras.keySet()) {
                contextMap.put(key.name(), paras.get(key));
            }
            boolean result = (boolean) CONDITION_EVALUATOR.execute(condition, contextMap);
            context.log("【条件】", condition + " 结果: " + result, AiAppLogEnums.Info);
            return result;
        } catch (Exception e) {
            context.log("【条件错误】", "表达式 [" + condition + "] 执行异常: " + e.getMessage(), AiAppLogEnums.Error);
            return false; // 表达式错误视为不满足
        }
    }


    private static void registerCustomFunctions(AviatorEvaluatorInstance instance) {
        instance.addFunction(new AbstractFunction() {
            @Override
            public String getName() {
                return "is_null";
            }

            @Override // ← 必须加 @Override，确保签名正确
            public AviatorObject call(Map<String, Object> env, AviatorObject arg) {
                // 注意：这里用单个 AviatorObject arg（不是 ...args）
                Object val = arg.getValue(env);
                return AviatorBoolean.valueOf(val == null);
            }
        });
    }


    private static Optional<Node> findTargetNode(List<Node> nodes, String targetNodeId) {
        if (targetNodeId == null || "end".equals(targetNodeId)) {
            return Optional.empty();
        }
        return nodes.stream()
                .filter(n -> targetNodeId.equals(n.getId()))
                .findFirst();
    }
}