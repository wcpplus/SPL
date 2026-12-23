package org.farm2.base.exception;

/**
 * 限流异常
 */
public class FarmAccessLimitException extends RuntimeException {
    public FarmAccessLimitException(String msg) {
        super(msg);
    }
}
