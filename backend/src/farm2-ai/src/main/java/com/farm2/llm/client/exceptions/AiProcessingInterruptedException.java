package com.farm2.llm.client.exceptions;

/**
 * AI处理中断异常
 * 用于在AI处理过程中发生严重错误时中断处理流程
 */
public class AiProcessingInterruptedException extends RuntimeException {

    public AiProcessingInterruptedException(String message) {
        super(message);
    }

    public AiProcessingInterruptedException(String message, Throwable cause) {
        super(message, cause);
    }
}
