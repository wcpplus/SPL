package org.farm2.base.utils;

/**
 * 请求上下文工具类，用于在单个 HTTP 请求的生命周期内传递客户端 IP 地址。
 * <p>
 * 利用 ThreadLocal 实现线程隔离，确保每个请求线程持有独立的 IP 值，
 * 避免在多线程环境下（如 Tomcat 线程池）发生数据污染。
 * </p>
 * <p>
 * 使用说明：
 * 1. 在请求入口 Filter 中调用 {@link #setClientIp(String)} 设置 IP；
 * 2. 在 Controller、Service 等任意组件中通过 {@link #getClientIp()} 获取；
 * 3. 请求结束前必须调用 {@link #clear()} 清理资源，防止内存泄漏。
 * </p>
 */
public class FarmRequestContext {

    /**
     * 当前线程绑定的客户端 IP 地址。
     * 使用 ThreadLocal 保证每个请求线程拥有独立的副本。
     */
    private static final ThreadLocal<String> clientIp = new ThreadLocal<>();

    /**
     * 将客户端 IP 地址存入当前线程的上下文中。
     */
    public static void setClientIp(String ip) {
        clientIp.set(ip);
    }

    /**
     * 获取当前请求线程中存储的客户端 IP 地址。
     */
    public static String getClientIp() {
        return clientIp.get();
    }

    /**
     * 清除当前线程中存储的 IP 地址。
     */
    public static void clear() {
        clientIp.remove(); // 移除当前线程的 ThreadLocal 值，释放引用
    }
}