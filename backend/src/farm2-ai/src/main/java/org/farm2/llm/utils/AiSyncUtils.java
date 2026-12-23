package org.farm2.llm.utils;

import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.exceptions.AiProcessingInterruptedException;
import com.farm2.llm.client.exceptions.CancelledException;
import com.farm2.llm.client.exceptions.CloseTalkException;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.process.FarmProcessUtils;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * AI 模型调用工具类
 */
@Slf4j
public class AiSyncUtils {

    /**
     * 同步调用 AI 模型，返回完整的响应文本（不支持取消）。
     *
     * @param client  AI 客户端
     * @param prompt  提示词
     * @param timeout 超时时间（秒）
     * @return AI 响应的完整文本
     */
    public static String sendMsgSync(Farm2LlmClientInter client, AiTextPrompt prompt, long timeout, AiSyncMsgHandle handle) {
        return sendMsgSync(client, prompt, timeout, handle, CancellationToken.NONE);
    }

    /**
     * 同步调用 AI 模型，返回完整的响应文本（支持取消）。
     *
     * <p>取消传播：{@code token} 同时传给 {@code client.sendMsg(...)}，由具体客户端把
     * {@code Call.cancel()/future.cancel()/EventSource.cancel()} 注册到 token；本方法在等待循环里
     * 每 100ms 检查一次 token，命中即抛 {@link CancelledException}（继承 {@link CloseTalkException}，
     * 上层按“正常停止”静默处理）。此时到模型的 HTTP 连接已被客户端关闭，token 停止消耗。
     *
     * @param client  AI 客户端
     * @param prompt  提示词
     * @param timeout 超时时间（秒）
     * @param handle  流式消息回调
     * @param token   取消信号；{@link CancellationToken#NONE} 表示不可取消
     * @return AI 响应的完整文本
     */
    public static String sendMsgSync(Farm2LlmClientInter client, AiTextPrompt prompt, long timeout,
                                     AiSyncMsgHandle handle, CancellationToken token) {
        final CancellationToken ct = token != null ? token : CancellationToken.NONE;
        AtomicReference<StringBuilder> result = new AtomicReference<>(new StringBuilder());
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicReference<Throwable> error = new AtomicReference<>();

        try {
            client.sendMsg(prompt, new Farm2LlmMessageHandleInter() {
                @Override
                public void onMsg(String msg) {
                    handle.handle(msg);
                    result.get().append(msg);
                }

                @Override
                public void onClosed() {
                    completed.set(true);
                }

                @Override
                public void onError(Throwable throwable, String s) {
                    error.set(throwable);
                    completed.set(true);
                }
            }, ct);

            // 等待完成、取消或超时
            long startTime = System.currentTimeMillis();
            while (!completed.get()) {
                FarmProcessUtils.sleep(100);
                // 用户主动停止：快速跳出等待（底层 HTTP 由客户端的 onCancel 回调关闭）
                if (ct.isCancelled()) {
                    throw new CancelledException("模型生成已被取消");
                }
                if (System.currentTimeMillis() - startTime > timeout * 1000) {
                    throw new RuntimeException("AI 调用超时：" + timeout + "秒");
                }
            }

            // 完成路径上也可能恰好被取消
            ct.throwIfCancelled();

            // 如果有错误，抛出异常
            if (error.get() != null) {
                Throwable cause = error.get();
                String msg = cause.getMessage();
                // 前端中途断开 SSE / 用户主动停止：底层回调会把 CloseTalkException 作为 error 回传
                // （异步客户端可能包在 CompletionException 等里，需沿 cause 链查找）。
                // 这里必须原样抛出（不能包成 AiProcessingInterruptedException），
                // 否则上层节点识别不到“客户端正常断开”，会误记 ERROR 并提示“智能组件执行失败”。
                // 此时上游到模型的流式连接已被客户端关闭，token 已停止消耗。
                CloseTalkException closeTalk = findCloseTalk(cause);
                if (closeTalk != null) {
                    throw closeTalk;
                }
                if (StringUtils.isNotBlank(msg) && msg.indexOf("AsyncRequestNotUsableException") > 0) {
                    throw new CloseTalkException(msg);
                }
                // 取消导致的底层 IO 中断（部分客户端不经过 CloseTalkException，而是 SocketException/"Canceled"）
                if (ct.isCancelled()) {
                    throw new CancelledException("模型生成已被取消");
                }
                throw new AiProcessingInterruptedException("AI 处理失败", cause);
            }

            return result.get().toString();

        } catch (CloseTalkException e) {
            // 客户端正常断开 / 用户主动停止：不记 ERROR，向上抛交由节点静默处理
            log.debug("客户端中止模型流（正常）：{}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error(e.getMessage());
            throw e;
        }
    }

    /** 沿 cause 链查找 CloseTalkException（异步客户端可能用 CompletionException 等包裹）。 */
    private static CloseTalkException findCloseTalk(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof CloseTalkException cte) {
                return cte;
            }
        }
        return null;
    }


    /**
     * 同步调用 AI 模型并判断结果是否为 true（不支持取消）。
     */
    public static boolean sendMsgSyncAndCheckBoolean(Farm2LlmClientInter client, AiTextPrompt prompt, long timeout, AiSyncMsgHandle handle) {
        return sendMsgSyncAndCheckBoolean(client, prompt, timeout, handle, CancellationToken.NONE);
    }

    /**
     * 同步调用 AI 模型并判断结果是否为 true（支持取消）。
     */
    public static boolean sendMsgSyncAndCheckBoolean(Farm2LlmClientInter client, AiTextPrompt prompt, long timeout,
                                                     AiSyncMsgHandle handle, CancellationToken token) {
        String response = sendMsgSync(client, prompt, timeout, handle, token);
        // 检查响应中是否包含"true"或"false"
        return response.toLowerCase().contains("\"status\":\\s*\"?true\"?".replace("\\", "")) ||
                response.toLowerCase().contains("true");
    }
}