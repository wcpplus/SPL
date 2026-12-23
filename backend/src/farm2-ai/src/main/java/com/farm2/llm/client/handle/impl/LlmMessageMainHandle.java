package com.farm2.llm.client.handle.impl;

import com.farm2.llm.client.exceptions.ClientAbortUtils;
import com.farm2.llm.client.exceptions.CloseTalkException;
import com.farm2.llm.client.handle.inter.EmitHandle;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.material.AiMaterial;
import org.farm2.llm.utils.LLmMsgPrinter;
import org.farm2.llm.utils.LlmEmetMsgUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**（用于最终用户对话）
 * AI对话模型通过Emitter返回消息
 */
@Slf4j
public class LlmMessageMainHandle implements Farm2LlmMessageHandleInter {
    private SseEmitter emitter;
    private AiMsgDto sendMsg;
    private List<EmitHandle> handles = new ArrayList<>();

    public LlmMessageMainHandle(SseEmitter emitter, AiMsgDto msg, List<EmitHandle> completeHandles) {
        this.emitter = emitter;
        this.sendMsg = msg;
        if (completeHandles != null) {
            this.handles = completeHandles;
        }
    }

    @Override
    public void onMsg(String msg) {
        try {
            LLmMsgPrinter.println(msg);
            msg = LlmEmetMsgUtils.formatMsg(msg);
            emitter.send(SseEmitter.event()
                    .name("message")
                    .data(msg));
            sendMsg.setBackMsg((sendMsg.getBackMsg() == null ? "" : sendMsg.getBackMsg()) + msg);
        } catch (Exception e) {
            try {
                // send 失败时响应通常已提交（SSE 已开始），completeWithError 会触发容器 ERROR dispatch 到
                // /error 并刷 "response is already committed" 堆栈；用 complete() 正常结束即可。
                emitter.complete();
            } catch (Exception e1) {
                log.debug("关闭 SSE 流时异常（可忽略）：{}", e1.getMessage());
            }
            throw new CloseTalkException(e.getMessage());
        }
    }

    @Override
    public void onClosed() {
        try {
            for (EmitHandle handle : handles) {
                handle.handle(this);
            }
        } finally {
            emitter.complete(); // 完成流
        }
    }

    @Override
    public void onError(Throwable throwable, String s) {
        try {
            Farm2Events.emitError(s);
            if (isClientAbort(throwable)) {
                // 浏览器/客户端中途断开 SSE（关闭、跳转、停止生成），非服务端错误，降为 debug 且不打堆栈，
                // 也不再向已断开的连接发送错误消息（发送必失败）。
                log.debug("客户端中止 SSE 连接（正常）：{}", throwable.toString());
            } else {
                log.error(throwable.getMessage(), throwable);
                emitter.send(SseEmitter.event()
                        .name("message")
                        .data("\n接口错误,可以联系管理员获取日志"));
            }
        } catch (IOException e) {
            // 发送失败通常也是因为客户端已断开，避免 printStackTrace 污染控制台
            if (isClientAbort(e)) {
                log.debug("发送 SSE 错误消息时客户端已断开（正常）：{}", e.toString());
            } else {
                log.warn("发送 SSE 错误消息失败：{}", e.getMessage());
            }
        } finally {
            emitter.complete();
        }
    }

    /** 判断是否为客户端中途断开：统一委托 {@link ClientAbortUtils}（消除多处重复实现） */
    private static boolean isClientAbort(Throwable ex) {
        return ClientAbortUtils.isClientAbort(ex);
    }
}