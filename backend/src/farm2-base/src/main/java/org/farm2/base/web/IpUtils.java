package org.farm2.base.web;

import jakarta.servlet.http.HttpServletRequest;
import org.farm2.base.utils.FarmIpUtils;

/**
 * 兼容保留的 IP 工具类。<b>请勿在新代码里使用</b>——直接调用 {@link FarmIpUtils#getClientIp}。
 * <p>
 * <h3>为什么保留 & 为什么委托</h3>
 * 历史上项目里有两条并行的取 IP 链路：
 * <ul>
 *   <li>{@link FarmIpUtils#getClientIp} —— 用于 {@code /api/v1/**} 的 IP 白名单校验；</li>
 *   <li>本类的 {@link #getClientIp} —— 被 {@code FilterIpListenner} 塞进 {@code FarmRequestContext}，
 *       下游给 {@code Farm2Events} 审计操作者 IP、{@code FarmAccessLimitUtils} 限流 key、
 *       {@code JwtAuthenticationTokenFilter} JWT 绑 IP 用。</li>
 * </ul>
 * 两条链路都从 HTTP 头读 IP，但只有前者受 ADR-0009 的 {@code trust-forwarded-headers} 开关约束。
 * 这会产生分层错乱：开关=false 时，攻击者伪造 {@code X-Forwarded-For} 仍能污染审计事件里的
 * operator.ip，并绕过基于 IP 分桶的限流 key。
 * <p>
 * 因此本类的 {@link #getClientIp} <b>委托到 {@link FarmIpUtils#getClientIp}</b>，让一个开关同时覆盖
 * 两条链路——彻底消除"白名单守住了但审计/限流已被污染"的攻击面。
 * <p>
 * <h3>行为变化（相对历史实现）</h3>
 * <ul>
 *   <li><b>不再读</b> {@code Proxy-Client-IP} / {@code WL-Proxy-Client-IP} /
 *       {@code HTTP_CLIENT_IP} / {@code HTTP_X_FORWARDED_FOR} 这四个老代理头
 *       （Weblogic / Apache mod_proxy 老风格）——它们本就属于 HTTP 头信任范畴，
 *       与主流 Nginx / Ingress 部署无关；</li>
 *   <li><b>新增读</b> {@code X-Real-IP}（主流 Nginx 默认头，历史 {@link IpUtils} 反而没读）；</li>
 *   <li><b>新增</b> IPv6 loopback（{@code 0:0:0:0:0:0:0:1}）归一化为 {@code 127.0.0.1}；</li>
 *   <li>是否读上述任何 HTTP 头，都由 {@code farm2.security.trust-forwarded-headers} 开关统一控制。</li>
 * </ul>
 * 详见 ADR-0009 及其"待观察"章节。
 */
public class IpUtils {

    /**
     * @deprecated 委托实现，新代码请直接使用 {@link FarmIpUtils#getClientIp(HttpServletRequest)}。
     */
    @Deprecated
    public static String getClientIp(HttpServletRequest request) {
        return FarmIpUtils.getClientIp(request);
    }
}
