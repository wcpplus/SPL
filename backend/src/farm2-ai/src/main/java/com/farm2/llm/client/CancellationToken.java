package com.farm2.llm.client;

import com.farm2.llm.client.exceptions.CancelledException;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 模型生成取消信号。
 *
 * <p>把"用户主动停止 / 前端断开"从"靠 emitter.send() 抛异常的副作用"提升为一等信号：
 * <ul>
 *   <li>用户点停止 → 后端 stop 接口调 {@link #cancel()}；</li>
 *   <li>SSE 连接被动断开 → {@code SseEmitter.onCompletion/onTimeout/onError} 调 {@link #cancel()}；</li>
 *   <li>模型客户端在读循环每个 chunk 之间调 {@link #throwIfCancelled()}，命中即快速退出，
 *       并通过 {@link #onCancel} 注册的动作主动关闭到模型的 HTTP 连接（OkHttp Call.cancel 等），
 *       从而真正停止服务端生成、节省 token。</li>
 * </ul>
 *
 * <p>线程安全：状态用 {@code volatile}，回调列表用 {@link CopyOnWriteArrayList}，
 * 可在请求线程、模型读取线程、SSE 容器线程之间共享。
 */
public final class CancellationToken {

    /** 永不取消的令牌：给不支持取消的调用方用，避免 null 判断。 */
    public static final CancellationToken NONE = new CancellationToken();

    static {
        // NONE 是“永不取消”单例，禁止外部 cancel。
        NONE.sealed = true;
    }

    private volatile boolean cancelled = false;
    private volatile boolean sealed = false;
    private final List<Runnable> cancelCallbacks = new CopyOnWriteArrayList<>();

    /** 注册取消时执行的动作（如关闭到模型的 HTTP 连接）。已取消则立即执行。 */
    public CancellationToken onCancel(Runnable action) {
        if (action == null) {
            return this;
        }
        if (cancelled) {
            runQuietly(action);
        } else {
            cancelCallbacks.add(action);
            // double-check：注册与 cancel 并发时，避免漏执行
            if (cancelled) {
                runQuietly(action);
            }
        }
        return this;
    }

    /** 触发取消：幂等，只生效一次。 */
    public void cancel() {
        if (sealed || cancelled) {
            return;
        }
        cancelled = true;
        for (Runnable action : cancelCallbacks) {
            runQuietly(action);
        }
    }

    public boolean isCancelled() {
        return cancelled;
    }

    /**
     * 读循环检查点：已取消则抛出 {@link CancelledException}（运行时异常），
     * 让调用栈向上冒泡、由 try-with-resources 关闭连接，同时被上层识别为“正常停止”。
     */
    public void throwIfCancelled() {
        if (cancelled) {
            throw new CancelledException("模型生成已被取消");
        }
    }

    private static void runQuietly(Runnable action) {
        try {
            action.run();
        } catch (Exception ignored) {
            // 取消动作（关连接等）失败不应影响其它回调或主流程
        }
    }
}
