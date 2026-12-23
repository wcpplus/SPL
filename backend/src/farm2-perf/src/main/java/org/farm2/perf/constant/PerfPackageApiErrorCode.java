package org.farm2.perf.constant;

/**
 * 方案包开放校验接口（/api/v1/perf/package/validate）请求级错误码。
 *
 * <p>本接口只做只读校验：方案包本身的问题全部落在响应 data.errors[]（中文清单，不阻断 HTTP 成功），
 * 这里的枚举仅用于请求级失败（鉴权/空体/未预期异常），整单 code=0 返回。
 * 枚举 {@link #name()} 即对外错误码字符串（稳定标识，契约 yaml 同名枚举），
 * {@link #getMessage()} 是面向调用方的中文文案，不得包含 token/IP/异常原文。
 *
 * @author farm2-perf
 */
public enum PerfPackageApiErrorCode {

    /** 令牌缺失/失效或接口账号不存在（Bearer 鉴权失败） */
    AUTH_FAILED("鉴权失败：令牌无效或接口账号不存在"),
    /** 来源 IP 不在该账号白名单 */
    IP_DENIED("来源 IP 未授权"),
    /** 请求体为空或不是可读取的 JSON 请求体 */
    EMPTY_BODY("请求体不能为空，请提交完整方案包 JSON"),
    /** 未预期的服务端异常（细节只记日志，不外泄） */
    INTERNAL_ERROR("请求处理失败，请联系管理员");

    private final String message;

    PerfPackageApiErrorCode(String message) {
        this.message = message;
    }

    public String getMessage() {
        return message;
    }
}
