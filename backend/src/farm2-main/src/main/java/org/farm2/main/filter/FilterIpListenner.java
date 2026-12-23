package org.farm2.main.filter;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import org.farm2.base.utils.FarmIpUtils;
import org.farm2.base.utils.FarmRequestContext;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 监听访问量：每请求把真实客户端 IP 塞进 {@link FarmRequestContext}，供下游
 * {@code Farm2Events} 审计操作者 IP、{@code FarmAccessLimitUtils} 限流 key、
 * {@code JwtAuthenticationTokenFilter} JWT 绑 IP 使用。
 * <p>
 * IP 由 {@link FarmIpUtils#getClientIp} 提供，受 ADR-0009 的
 * {@code farm2.security.trust-forwarded-headers} 开关统一治理。
 */
@Component
@Order(100)
public class FilterIpListenner implements Filter {
    @Override
    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain filterChain)
            throws IOException, ServletException {
        // 提取 IP
        String ip = FarmIpUtils.getClientIp((HttpServletRequest) servletRequest);
        FarmRequestContext.setClientIp(ip);
        try {
            // 继续处理
            filterChain.doFilter(servletRequest, servletResponse);
        } finally {
            FarmRequestContext.clear();
        }
    }
}
