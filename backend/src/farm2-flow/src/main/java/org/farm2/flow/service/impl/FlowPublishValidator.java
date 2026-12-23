package org.farm2.flow.service.impl;

import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.flow.dto.FlowVarLeaf;
import org.farm2.flow.engine.FlowConditionEvaluator;
import org.farm2.flow.face.AiAppRunFace;
import org.farm2.flow.node.FlowBizActionRegistry;
import org.farm2.flow.node.FlowDynamicFieldRegistry;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程发布校验入口（薄外观）：真正的解析与校验逻辑见 {@link FlowPublishReview}。
 * 发布动作中 validate → collectWarnings 可复用同一个 Review，FLOWJSON 只解析
 * 一次、并行块只分析一次；此处静态签名保留，供试运行等单点调用方使用。
 *
 * @author SPL
 */
public class FlowPublishValidator {

    private FlowPublishValidator() {
    }

    /**
     * 校验入口；不合法抛 RuntimeException（message 面向用户）。
     *
     * @param knownLeaves 当前画布节点清单下可用变量叶子（存在性与类型兼容；null=空）
     * @param testMode    true=试运行（TIMER 秒单位放行）；false=正式发布（秒单位拦截）
     */
    public static void validate(String flowjson, FlowConditionEvaluator conditionEvaluator,
                                List<FlowNodeDto> nodeDtos, AiAppRunFace aiRunFace,
                                FlowBizActionRegistry bizRegistry,
                                FlowDynamicFieldRegistry dynamicRegistry,
                                Map<String, FlowVarLeaf> knownLeaves, boolean testMode) {
        FlowPublishReview.of(flowjson).validate(conditionEvaluator, nodeDtos,
                aiRunFace, bizRegistry, dynamicRegistry, knownLeaves, testMode);
    }

    /**
     * 收集非阻断发布警告（AI 节点无失败边；并行块单支路/变量写冲突）。
     */
    public static List<String> collectWarnings(String flowjson) {
        return collectWarnings(flowjson, null, null);
    }

    /**
     * 收集非阻断发布警告。
     *
     * @param nodeDtos 节点参数清单（变量写冲突警告需要节点 PARAS；null=跳过该警告）
     */
    public static List<String> collectWarnings(String flowjson, List<FlowNodeDto> nodeDtos) {
        return collectWarnings(flowjson, nodeDtos, null);
    }

    /**
     * 收集非阻断发布警告。
     *
     * @param bizRegistry 业务动作注册表（零映射警告用；null=跳过）
     */
    public static List<String> collectWarnings(String flowjson, List<FlowNodeDto> nodeDtos,
                                               FlowBizActionRegistry bizRegistry) {
        return FlowPublishReview.of(flowjson).warnings(nodeDtos, bizRegistry);
    }

    /** 兼容旧签名的静态工具（按 key 集合构建无类型叶子） */
    public static Map<String, FlowVarLeaf> leavesOfKeys(Set<String> keys) {
        Map<String, FlowVarLeaf> map = new java.util.HashMap<>();
        if (keys != null) {
            for (String key : keys) {
                map.put(key, new FlowVarLeaf(key, "S", false, null));
            }
        }
        return map;
    }
}
