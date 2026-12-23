package org.farm2.base.exception;

public class FarmExceptionUtils {
    /**
     * 对象为空时抛出异常。
     * <p>抛 {@link FarmAppException}（业务校验语义："XX 不存在"是用户可预期的查询未命中，
     * 不是服务端故障）：全局处理器只 warn 透传消息，不打堆栈、不产生 ERROR.ERROR 事件噪音。
     * 异步引擎/worker 链路同样按 RuntimeException 捕获与回滚，行为不变。
     *
     * @param obj 待判空对象
     * @param msg 为空时的提示消息
     */
    public static void throwNullEx(Object obj, String msg) {
        if (obj == null) {
            throw new FarmAppException(msg);
        }
    }
}
