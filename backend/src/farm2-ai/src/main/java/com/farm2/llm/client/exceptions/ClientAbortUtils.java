package com.farm2.llm.client.exceptions;

/**
 * 识别"客户端中途断开连接"（浏览器关闭/跳转/停止生成）的工具。
 * <p>覆盖 Tomcat ClientAbortException 与常见网络层错误信息（Connection reset / Broken pipe）。
 * 用类名结尾判断，避免对 tomcat-embed-core 产生编译期强依赖。
 */
public class ClientAbortUtils {

    private ClientAbortUtils() {
    }

    /**
     * 沿 cause 链判断异常是否由客户端断开连接引起。
     * 命中即"正常停止"：应降级为 debug 日志、不再向该连接写数据。
     */
    public static boolean isClientAbort(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t.getClass().getName().endsWith(".ClientAbortException")) {
                return true;
            }
            String message = t.getMessage();
            if (message != null && (message.contains("你的主机中的软件中止了一个已建立的连接")
                    || message.contains("Connection reset by peer")
                    || message.contains("Broken pipe"))) {
                return true;
            }
        }
        return false;
    }
}
