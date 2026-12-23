package com.farm2.llm.client.exceptions;

/**
 * 用户主动停止 / 前端断开导致的“正常取消”。
 *
 * <p>继承 {@link CloseTalkException}，因此上层既有的
 * {@code catch (CloseTalkException)} 静默处理（不打 ERROR 堆栈、不向已断开的连接发失败提示）
 * 对它同样生效，无需在每处重复判断。模型客户端在读循环检查点
 * （{@code CancellationToken.throwIfCancelled()}）抛出本异常，向上冒泡触发 try-with-resources
 * 关闭到模型的连接。
 */
public class CancelledException extends CloseTalkException {
    public CancelledException(String message) {
        super(message);
    }
}
