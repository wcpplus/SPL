package org.farm2.openplatform.support;

import org.farm2.base.exception.FarmEventLogged;

/**
 * 开放平台渠道调用异常
 * <p>
 * 实现 {@link FarmEventLogged} 标记：错误已在抛出点写入事件日志，全局异常处理器不再重复记录。
 * 渠道调用常发生在定时任务线程中（GlobalExceptionHandler 覆盖不到），故必须在通道入口自行记录。
 *
 * @author farm2-openplatform
 */
public class TpApiException extends RuntimeException implements FarmEventLogged {

    /**
     * 渠道错误码（企微 errcode / 钉钉 errcode；HTTP 失败时为状态码）
     */
    private final int errcode;

    /**
     * 渠道名
     */
    private final String source;

    public TpApiException(String source, int errcode, String message) {
        super(message);
        this.source = source;
        this.errcode = errcode;
    }

    public TpApiException(String source, int errcode, String message, Throwable cause) {
        super(message, cause);
        this.source = source;
        this.errcode = errcode;
    }

    public int getErrcode() {
        return errcode;
    }

    public String getSource() {
        return source;
    }
}
