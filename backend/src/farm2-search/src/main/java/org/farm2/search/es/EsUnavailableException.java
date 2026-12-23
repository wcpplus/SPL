package org.farm2.search.es;

/**
 * 业务层统一的"ES 不可用"异常：检索/写入调用前 {@code holder.getClient()} 返回 null 时抛出。
 *
 * <p>通过 GlobalExceptionHandler 转 500 给前端（用户要求：ES 不可用时返回 500）。
 * 前端可在 catch 处展示"检索后端暂不可用，请联系管理员"等友好提示。
 */
public class EsUnavailableException extends RuntimeException {
    public EsUnavailableException(String message) {
        super(message);
    }
}
