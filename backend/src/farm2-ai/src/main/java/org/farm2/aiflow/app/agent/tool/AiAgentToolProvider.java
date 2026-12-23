package org.farm2.aiflow.app.agent.tool;

import java.util.List;

/**
 * Agent 工具提供方。业务模块以 Spring Bean（@Component/@Service）形式实现本接口，
 * farm2-ai 的 {@link AgentToolRegistrar} 启动时经 Spring 注入全部实现、跨模块自动收齐
 * （先例：ChunkKnowFace 由 farm2-know 实现、farm2-ai 注入使用）。
 *
 * <p>farm2-ai 自身不依赖业务模块的红线不破：业务工具经本 SPI 反向注册进来。
 */
public interface AiAgentToolProvider {

    /**
     * 本模块提供的工具集（启动期一次性收集，不会重复调用）。
     */
    List<AiAgentTool> tools();
}
