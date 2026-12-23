package com.farm2.llm.client.handle.impl;

import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import lombok.extern.slf4j.Slf4j;
import org.farm2.llm.utils.LLmMsgPrinter;
import org.farm2.llm.utils.LlmEmetMsgUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**（用于引用知识加载）
 * 加载知识库引用知识时通过emitt返回消息，会在多个模型间共享，因此再本接口中不会关闭会话
 */
@Slf4j
public class LlmMessageUnitHandle implements Farm2LlmMessageHandleInter {
    private SseEmitter emitter;

    public LlmMessageUnitHandle(SseEmitter emitter) {
        this.emitter = emitter;
    }


    @Override
    public void onMsg(String msg) {
        try {
            LLmMsgPrinter.println(msg);
            emitter.send(SseEmitter.event()
                    .name("message")
                    .data(LlmEmetMsgUtils.formatMsg(msg)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void onClosed() {
        //log.info("");会在多个模型间共享，因此再本接口中不会关闭会话
    }

    @Override
    public void onError(Throwable throwable, String s) {
        // 知识引用加载失败的错误需可被采集：warn 级并携带堆栈（info 级且无堆栈会导致静默失败）
        log.warn("知识引用加载过程发生错误: {}", s, throwable);
    }

}