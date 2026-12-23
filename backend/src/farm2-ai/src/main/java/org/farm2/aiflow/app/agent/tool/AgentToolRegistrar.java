package org.farm2.aiflow.app.agent.tool;

import dev.langchain4j.agent.tool.ToolSpecification;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Agent 工具注册器：启动期经 Spring 注入全部 {@link AiAgentToolProvider}（跨模块自动收齐），
 * 一次性完成"收集 → 校验 → Schema 转换 → 缓存"，之后 Agent 组件只读缓存
 * （组件非 Spring Bean、每次节点执行都重建，不能每次重复收集+转换；
 * 组件经 {@code Farm2BeanFactory.getBean(AgentToolRegistrar.class)} 取本实例）。
 *
 * <p><b>启动期 fail-fast 校验</b>（非法即启动失败，比运行期模型报错友好）：
 * <ul>
 *   <li>name 非空、匹配 {@code ^[a-zA-Z0-9_-]{1,64}$}（OpenAI 硬约束）、跨 Provider 全局唯一；</li>
 *   <li>description 非空（模型靠它选工具，空描述等于工具隐形）；</li>
 *   <li>parametersJsonSchema 可解析且落在白名单子集（{@link AgentToolSchemaConverter}）。</li>
 * </ul>
 */
@Slf4j
@Component
public class AgentToolRegistrar {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    /** name → 工具执行体（注册顺序） */
    private final Map<String, AiAgentTool> toolsByName = new LinkedHashMap<>();
    /** name → 给模型看的工具规格（注册顺序） */
    private final Map<String, ToolSpecification> specsByName = new LinkedHashMap<>();

    public AgentToolRegistrar(List<AiAgentToolProvider> providers) {
        for (AiAgentToolProvider provider : providers) {
            List<AiAgentTool> tools = provider.tools();
            if (tools == null) {
                continue;
            }
            for (AiAgentTool tool : tools) {
                register(tool, provider.getClass().getSimpleName());
            }
        }
        log.info("Agent 工具注册完成，共 {} 个：{}", toolsByName.size(), toolsByName.keySet());
    }

    private void register(AiAgentTool tool, String providerName) {
        if (tool == null) {
            throw new IllegalStateException("Agent 工具提供方 " + providerName + " 返回了 null 工具");
        }
        String name = tool.name();
        if (StringUtils.isBlank(name) || !NAME_PATTERN.matcher(name.trim()).matches()) {
            throw new IllegalStateException(
                    "Agent 工具名非法：[" + name + "]（" + providerName + "）；"
                            + "须匹配 ^[a-zA-Z0-9_-]{1,64}$");
        }
        name = name.trim();
        if (toolsByName.containsKey(name)) {
            throw new IllegalStateException(
                    "Agent 工具名重复：[" + name + "]（" + providerName + "），全局须唯一");
        }
        if (StringUtils.isBlank(tool.description())) {
            throw new IllegalStateException(
                    "Agent 工具 [" + name + "]（" + providerName + "）description 为空，模型将无法正确使用它");
        }
        ToolSpecification spec;
        try {
            spec = ToolSpecification.builder()
                    .name(name)
                    .description(tool.description())
                    .parameters(AgentToolSchemaConverter.convert(tool.parametersJsonSchema()))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Agent 工具 [" + name + "]（" + providerName + "）schema 非法：" + e.getMessage(), e);
        }
        toolsByName.put(name, tool);
        specsByName.put(name, spec);
    }

    /** 全部工具规格（给模型的工具清单，只读） */
    public List<ToolSpecification> getToolSpecifications() {
        return List.copyOf(specsByName.values());
    }

    /** 按名取工具执行体；不存在返回 null（组件据此回灌"未知工具"结果而非炸流程） */
    public AiAgentTool getTool(String name) {
        return toolsByName.get(name);
    }

    /** 已注册工具名集（只读） */
    public Map<String, AiAgentTool> getToolsByName() {
        return Collections.unmodifiableMap(toolsByName);
    }
}
