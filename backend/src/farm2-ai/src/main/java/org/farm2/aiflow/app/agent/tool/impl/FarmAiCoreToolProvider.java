package org.farm2.aiflow.app.agent.tool.impl;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolProvider;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * farm2-ai 自带的 Agent 核心工具集（M1：知识库 RAG 检索）。
 * 业务域工具（如 HR）由 farm2-service 等模块各自的 Provider 注册，不放在这里。
 */
@Component
public class FarmAiCoreToolProvider implements AiAgentToolProvider {

    @Override
    public List<AiAgentTool> tools() {
        return List.of(new KnowRagSearchTool());
    }
}
