package org.farm2.service.utils;

/**
 * 开放接口（/api/v1/**）鉴权链路异常的统一分类器。
 *
 * <p>各控制器是唯一异常边界，据此把内部异常收口为固定中文文案与稳定机器码，
 * 原始异常消息（含 token/IP 原文）只进服务端日志、不回调用方。
 * 独立成类而非并入 {@link FarmSkcApiUtils}：后者在单测中常被 mockStatic 整体替身，
 * 分类逻辑需要始终走真实实现。
 *
 * @author farm2-service
 */
public final class OpenApiAuthFailures {

    private OpenApiAuthFailures() {
    }

    /** 鉴权失败性质；GENERIC 表示非鉴权类未预期异常 */
    public enum Kind {
        /** 来源 IP 不在白名单 */
        IP_DENIED,
        /** 令牌缺失/失效、Authorization 头形状不对或接口账号不存在 */
        AUTH_FAILED,
        /** 非鉴权类未预期异常 */
        GENERIC
    }

    /**
     * 按鉴权链路的固定异常措辞分类，全 toLowerCase 后做短语匹配。
     *
     * <p>纪律：只认 {@code FarmIpUtils} 与 {@code FarmSkcApiUtils} 实际抛出的固定前缀
     * （"invalid ip"/"user ip"、"invalid token"/"authorization header"），
     * 禁止裸 {@code contains("ip")}——"multiple"/"skip"/"mapping" 等普通英文词含 "ip" 子串，
     * 会把业务异常误报成 IP 拒绝，带偏集成方排查方向。
     */
    public static Kind classify(Throwable e) {
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        if (message.startsWith("invalid ip") || message.contains("user ip")) {
            return Kind.IP_DENIED;
        }
        if (message.startsWith("invalid token") || message.contains("authorization header")) {
            return Kind.AUTH_FAILED;
        }
        return Kind.GENERIC;
    }
}
