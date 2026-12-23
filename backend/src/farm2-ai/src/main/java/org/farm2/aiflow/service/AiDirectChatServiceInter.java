package org.farm2.aiflow.service;

import org.farm2.aiflow.app.model.AiAppRunResult;

/**
 * AI 简单问答（直接调模型，不经过智能应用编排）同步服务。
 *
 * @author SPL
 */
public interface AiDirectChatServiceInter {
    /**
     * 同步调用模型，返回完整文本与实际提示词。
     *
     * @param llmClientId    模型客户端 ID（或 AUTO）
     * @param sysPrompt      系统提示词（可空）
     * @param userPrompt     用户提示词（必填）
     * @param timeoutSeconds 超时（秒），须为正数
     */
    AiAppRunResult chat(String llmClientId, String sysPrompt, String userPrompt, long timeoutSeconds);
}
