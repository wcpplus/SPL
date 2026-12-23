package org.farm2.base.utils;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.event.face.Farm2Events;

public class FarmIpUtils {

    /**
     * 是否信任 {@code X-Forwarded-For} / {@code X-Real-IP} 请求头。
     * <p>
     * <b>默认 {@code false}（安全默认）</b>：一律使用 TCP 层 {@link HttpServletRequest#getRemoteAddr()} 作为客户端 IP，
     * 忽略任何 HTTP 头。这样即使 SKC 端口直接对外暴露（无 Nginx / 网关前置），
     * 攻击者也无法通过伪造 {@code X-Forwarded-For} 骗过 {@link #checkIp} 的 IP 白名单校验。
     * <p>
     * <b>仅当</b>部署链路上有反向代理（Nginx / 网关），且代理已用 {@code $remote_addr} <b>覆盖</b>
     * （不是 {@code $proxy_add_x_forwarded_for} 追加）{@code X-Forwarded-For} 头时，
     * 才应把此开关打开为 {@code true}。
     * <p>
     * 启动期由 {@link FarmIpUtilsInitializer} 通过 {@code @Value} 从
     * {@code farm2.security.trust-forwarded-headers} 配置项一次性写入；<b>不支持运行期热切换</b>，
     * 改配置必须重启进程——这是有意为之，避免运行中 IP 校验语义跳变导致行为不一致。
     * <p>
     * 详见 ADR-0009。
     */
    private static volatile boolean trustForwardedHeaders = false;

    /**
     * 由 {@link FarmIpUtilsInitializer} 在启动期调用，把配置值写入静态字段。
     * <p>
     * 之所以走"初始化器 + 静态 setter"这条路而不是把 {@code FarmIpUtils} 改成 Spring bean：
     * 该类被大量非 bean 的位置（静态调用点）使用，改成 bean 会传染所有调用点，
     * 成本远大于本 setter 的桥接方案。详见 ADR-0009 §D3。
     */
    public static void setTrustForwardedHeaders(boolean value) {
        trustForwardedHeaders = value;
    }

    /**
     * 是否当前信任转发头。仅供初始化器日志/自检使用；业务代码不应据此分支。
     */
    public static boolean isTrustForwardedHeaders() {
        return trustForwardedHeaders;
    }

    /**
     * 取客户端 IP。
     * <p>
     * 行为受 {@link #trustForwardedHeaders} 开关控制：
     * <ul>
     *   <li>{@code true}：依次读 {@code X-Forwarded-For}（取逗号分隔的第一个，即最原始客户端 IP）
     *       → {@code X-Real-IP} → {@code remoteAddr}；</li>
     *   <li>{@code false}（默认）：直接返回 {@code remoteAddr}，忽略所有 HTTP 头，
     *       彻底堵住无反向代理场景下客户端伪造 XFF 骗过白名单的漏洞。</li>
     * </ul>
     * IPv6 loopback（{@code 0:0:0:0:0:0:0:1}）统一归一化为 {@code 127.0.0.1}，
     * 便于 {@link #matchIp} 的字符串通配符匹配。
     * <p>
     * 详见 ADR-0009。
     */
    public static String getClientIp(HttpServletRequest request) {
        if (trustForwardedHeaders) {
            String ip = request.getHeader("X-Forwarded-For");
            if (ip != null && !ip.isEmpty() && !"unknown".equalsIgnoreCase(ip)) {
                // X-Forwarded-For 可能是多个 IP，取第一个（最原始客户端 IP）
                return ip.split(",")[0].trim();
            }
            ip = request.getHeader("X-Real-IP");
            if (ip != null && !ip.isEmpty() && !"unknown".equalsIgnoreCase(ip)) {
                return ip;
            }
        }
        // 开关关闭 或 上面两个头都没拿到 → 一律用 TCP 层真实 IP
        String ip = request.getRemoteAddr();
        // 如果是 IPv6 的 localhost，转为 IPv4 格式
        if ("0:0:0:0:0:0:0:1".equals(ip)) {
            return "127.0.0.1";
        }
        return ip;
    }

    /**
     * 校验客户端 IP 是否在允许列表中。
     * <p>
     * ips 支持逗号分隔的多个模式，每个模式可使用 {@code *} 作为通配符，
     * 匹配任意字符（含 0 个）。例如：
     * <ul>
     *     <li>{@code 192.168.1.10,10.0.0.1}</li>
     *     <li>{@code 192.168.1.*}</li>
     *     <li>{@code 10.*.*.*,127.0.0.1}</li>
     * </ul>
     * 当 ips 为空时不做校验。
     */
    public static void checkIp(String clientIp, String ips) {
        if (StringUtils.isBlank(ips)) {
            return;
        }
        if (matchIp(clientIp, ips)) {
            return;
        }
        Farm2Events.emitError("invalid apiUserKey user ip:" + clientIp + " by " + ips);
        throw new RuntimeException("Invalid ip:" + clientIp);
    }

    /**
     * 面向 servlet 请求的 IP 白名单校验入口，等价于 {@code checkIp(getClientIp(request), ips)}。
     * 新代码应使用本方法而非 {@link #checkIp(String, String)}——后者仍保留 public 用于向后兼容。
     * <p>
     * 详见 ADR-0008。
     */
    public static void checkIpForRequest(HttpServletRequest request, String ips) {
        checkIp(getClientIp(request), ips);
    }

    /**
     * 判断 clientIp 是否匹配 ips 中任一模式。ips 为逗号分隔，模式中支持 {@code *} 通配符。
     */
    public static boolean matchIp(String clientIp, String ips) {
        if (StringUtils.isBlank(ips) || StringUtils.isBlank(clientIp)) {
            return false;
        }
        for (String pattern : ips.split(",")) {
            String p = pattern.trim();
            if (p.isEmpty()) {
                continue;
            }
            if (matchSingle(clientIp, p)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchSingle(String clientIp, String pattern) {
        if (pattern.indexOf('*') < 0) {
            return pattern.equals(clientIp);
        }
        // 把模式转成正则：先转义所有正则元字符，再把 \* 还原为 .*
        StringBuilder regex = new StringBuilder(pattern.length() + 8);
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c == '*') {
                regex.append(".*");
            } else if ("\\.[]{}()+-?^$|".indexOf(c) >= 0) {
                regex.append('\\').append(c);
            } else {
                regex.append(c);
            }
        }
        return clientIp.matches(regex.toString());
    }
}
