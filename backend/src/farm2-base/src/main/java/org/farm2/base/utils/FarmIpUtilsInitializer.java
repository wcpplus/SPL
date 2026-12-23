package org.farm2.base.utils;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * {@link FarmIpUtils} 的启动期初始化器。
 * <p>
 * {@link FarmIpUtils} 是纯静态工具类，无法直接用 {@code @Value} 注入配置。
 * 本组件在应用启动时读取 {@code farm2.security.trust-forwarded-headers}，
 * 通过静态 setter 一次性写入 {@link FarmIpUtils}，并按当前模式打印显式启动日志——
 * 让运维/开发一眼就能确认"当前进程是否信任 XFF 头"，避免部署契约与实际行为对不上而不自知。
 * <p>
 * 参考同模块 {@link FarmAccessLimitUtils#init()} 的桥接模式（静态工具 + {@code @PostConstruct}
 * 初始化器）。详见 ADR-0009 §D3。
 */
@Slf4j
@Component
public class FarmIpUtilsInitializer {

    /**
     * 是否信任 {@code X-Forwarded-For} / {@code X-Real-IP} 请求头。
     * <p>
     * <b>默认 {@code false}</b>（安全默认）——未配置时进入"只用 TCP 层 IP"的安全模式。
     * <p>
     * 仅在部署链路上有反向代理（Nginx / 网关）且代理已用 {@code $remote_addr}
     * <b>覆盖</b> {@code X-Forwarded-For} 头时，才应显式配置为 {@code true}。
     * 详见 ADR-0009 部署契约章节。
     */
    @Value("${farm2.security.trust-forwarded-headers:false}")
    private boolean trustForwardedHeaders;

    /**
     * 把配置值写入 {@link FarmIpUtils} 的静态字段，并打印一次性启动日志。
     * <p>
     * 日志分两种模式明确输出，方便运维检查"是否与部署形态匹配"：
     * <ul>
     *   <li>{@code true} 用 {@code warn} 级：显式提醒"必须有反代且已覆盖 XFF"，
     *       误开就是漏洞——所以要抬到 warn，让默认日志级别下也能看到；</li>
     *   <li>{@code false} 用 {@code info} 级：正常安全模式，只是提醒
     *       Docker 端口映射 / K8s 常规 Service 场景下会把所有请求识别为同一网关 IP。</li>
     * </ul>
     */
    @PostConstruct
    public void init() {
        FarmIpUtils.setTrustForwardedHeaders(trustForwardedHeaders);
        if (trustForwardedHeaders) {
            log.warn("FarmIpUtils - trust-forwarded-headers = TRUE");
            log.warn("FarmIpUtils - 假设前面有反向代理（Nginx/网关），且代理已用 $remote_addr 覆盖 X-Forwarded-For。");
            log.warn("FarmIpUtils - 若无代理直接把 SKC 端口对外暴露，恶意用户可伪造 XFF 骗过 IP 白名单——请立即改为 false。");
        } else {
            log.info("FarmIpUtils - trust-forwarded-headers = FALSE");
            log.info("FarmIpUtils - 使用 TCP 层 remoteAddr 作为客户端 IP。");
            log.info("FarmIpUtils - 若 SKC 跑在 Docker 端口映射或 K8s 常规 Service 后面，所有请求会被识别为同一网关 IP。");
            log.info("FarmIpUtils - 该模式仅适用于'SKC 端口直接对外'或'Docker/K8s host 网络'部署。");
        }
    }
}
