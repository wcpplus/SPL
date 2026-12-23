package com.farm2.llm.client.impl.deepseek;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 流式响应处理回调接口
 */
public interface DeepSeekMsgHandler {

    Logger log = LoggerFactory.getLogger(DeepSeekMsgHandler.class);

    void onReasoningContent(String partialReasoning);

    void onContent(String partialContent);

    void onComplete(String reasoningContent, String content);

    /**
     * 错误回调。默认实现记录 error 级日志（含堆栈）；调用方需要更友好的错误呈现时应重写本方法
     * （切勿再用 printStackTrace——异常会绕过日志系统，生产环境无法采集）。
     */
    default void onError(Throwable error) {
        log.error("DeepSeek 流式调用发生错误（默认 onError，建议调用方重写以接管错误呈现）", error);
    }
}
