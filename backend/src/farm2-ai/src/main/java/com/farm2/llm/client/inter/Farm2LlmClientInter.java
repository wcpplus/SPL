package com.farm2.llm.client.inter;

import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.domainx.LlmSendInfo;

/**
 * 大模型对话接口
 */
public interface Farm2LlmClientInter extends Farm2ClientInter {
    public String getName();

    /**
     * 设置客户端参数
     *
     * @param client
     */
    public void init(LlmClient client);

    /**
     * 获得最大token数量
     *
     * @return
     */
    public int getTokenSize();

    /**
     * 发送消息（不支持取消，等价 {@link #sendMsg(AiTextPrompt, Farm2LlmMessageHandleInter, CancellationToken)}
     * 传 {@link CancellationToken#NONE}）。
     *
     * @param msg    消息
     * @param handle 流式回复消息处理
     */
    public default LlmSendInfo sendMsg(AiTextPrompt msg, Farm2LlmMessageHandleInter handle) {
        return sendMsg(msg, handle, CancellationToken.NONE);
    }

    /**
     * 发送消息（支持取消）。
     *
     * <p>实现应：①请求发出前把取消动作（OkHttp {@code Call.cancel()} / JDK HttpClient future.cancel /
     * EventSource.cancel 等）注册到 {@code token.onCancel(...)}；②读模型流的循环每个 chunk 之间调
     * {@code token.throwIfCancelled()}，命中即快速退出。默认实现忽略 token（向后兼容尚未改造的客户端）。
     *
     * @param msg    消息
     * @param handle 流式回复消息处理
     * @param token  取消信号；{@link CancellationToken#NONE} 表示不可取消
     */
    public default LlmSendInfo sendMsg(AiTextPrompt msg, Farm2LlmMessageHandleInter handle,
                                       CancellationToken token) {
        return sendMsg(msg, handle);
    }
}
