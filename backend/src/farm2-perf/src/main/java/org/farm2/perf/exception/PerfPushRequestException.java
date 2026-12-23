package org.farm2.perf.exception;

import org.farm2.perf.constant.PerfPushErrorCode;

/**
 * F6-2 请求/批次级失败异常（5 个请求级错误码专用）：整单退回、响应无 errors[]。
 *
 * <p>构造期断言错误码分层，防止把行级码误抛成请求级（14 码两层不串层的编译期后第二道闸）。
 * 控制器 try/catch 本异常生成安全响应；{@link #getMessage()} 已是面向调用方文案，不含内部信息。
 *
 * @author farm2-perf
 */
public class PerfPushRequestException extends RuntimeException {

    private final transient PerfPushErrorCode errorCode;

    public PerfPushRequestException(PerfPushErrorCode errorCode) {
        super(errorCode.getMessage());
        if (!errorCode.isRequestLevel()) {
            throw new IllegalArgumentException("请求级异常只能携带请求级错误码，误传：" + errorCode);
        }
        this.errorCode = errorCode;
    }

    public PerfPushRequestException(PerfPushErrorCode errorCode, String detail) {
        super(detail == null || detail.isBlank() ? errorCode.getMessage() : errorCode.getMessage() + "：" + detail);
        if (!errorCode.isRequestLevel()) {
            throw new IllegalArgumentException("请求级异常只能携带请求级错误码，误传：" + errorCode);
        }
        this.errorCode = errorCode;
    }

    public PerfPushErrorCode getErrorCode() {
        return errorCode;
    }
}
