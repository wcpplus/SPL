package com.farm2.llm.client.handle.impl;

import com.farm2.llm.client.exceptions.ClientAbortUtils;
import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.exceptions.CloseTalkException;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.llm.dto.TestMsgDto;
import org.farm2.llm.utils.LLmMsgPrinter;
import org.farm2.llm.utils.LlmEmetMsgUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/**
 * 测试客户端可用性时使用
 */
@Slf4j
public class LlmMessageTestHandle implements Farm2LlmMessageHandleInter {
    private SseEmitter emitter;
    private final CancellationToken cancellationToken;

    public LlmMessageTestHandle(SseEmitter emitter, TestMsgDto msg) {
        this(emitter, msg, CancellationToken.NONE);
    }

    public LlmMessageTestHandle(SseEmitter emitter, TestMsgDto msg, CancellationToken cancellationToken) {
        this.emitter = emitter;
        this.cancellationToken = cancellationToken != null ? cancellationToken : CancellationToken.NONE;
    }

    @Override
    public void onMsg(String msg) {
        try {
            LLmMsgPrinter.println(msg);
            msg = LlmEmetMsgUtils.formatMsg(msg);
            emitter.send(SseEmitter.event()
                    .name("message")
                    .data(msg));
        } catch (Exception e) {
            try {
                if (isClientAbort(e)) {
                    // 客户端断开：正常 complete，避免触发容器 ERROR 堆栈；并取消模型生成
                    log.debug("客户端中止 SSE 测试连接（正常）：{}", e.toString());
                    emitter.complete();
                    cancellationToken.cancel();
                } else {
                    // SSE 已开始发送即响应已提交，completeWithError 会触发容器 ERROR dispatch 到 /error
                    // （响应已提交只会刷堆栈）。用 complete() 正常结束。
                    log.warn("SSE 测试流发送失败，结束连接：{}", e.getMessage());
                    emitter.complete();
                }
            } catch (Exception e1) {
                log.warn(e1.getMessage());
            }
            throw new CloseTalkException(e.getMessage());
        }
    }

    @Override
    public void onClosed() {
        emitter.complete(); // 完成流
    }

    @Override
    public void onError(Throwable throwable, String s) {
        try {
            Farm2Events.emitError(s);
            // 发送错误消息
            emitter.send(SseEmitter.event()
                    .name("message")
                    .data((throwable == null ? "未知错误" : throwable.getMessage()) + ":" + s));

            // 使用异步方式延迟关闭
            CompletableFuture.runAsync(() -> {
                try {
                    Thread.sleep(200); // 给客户端更多时间
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    try {
                        emitter.complete();
                    } catch (Exception ignored) {
                        // 忽略关闭异常
                    }
                }
            });

        } catch (IOException e) {
            // 发送失败（多半是客户端已断开）：响应已提交，completeWithError 只会触发容器 ERROR dispatch 刷堆栈，
            // 用 complete() 正常关闭即可。
            try {
                emitter.complete();
            } catch (Exception closeException) {
                // 客户端中止连接时的关闭异常很常见，不是服务端错误，不打堆栈
                if (isClientAbort(e) || isClientAbort(closeException)) {
                    log.debug("客户端中止 SSE 测试连接（正常）：{}", e.toString());
                } else {
                    log.warn("关闭 SSE 测试流时异常：{}", closeException.getMessage());
                }
            }
        }
    }

    /** 判断是否为客户端中途断开：统一委托 {@link ClientAbortUtils}（消除多处重复实现） */
    private static boolean isClientAbort(Throwable ex) {
        return ClientAbortUtils.isClientAbort(ex);
    }
}