package org.farm2.base.exception;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * throwNullEx 异常身份契约：查询未命中是业务校验（FarmAppException），
 * 不是服务端故障——全局处理器据此只 warn 透传，不打堆栈、不产生 ERROR.ERROR 事件。
 */
class FarmExceptionUtilsTest {

    @Test
    void nullObjectThrowsFarmAppExceptionWithMessage() {
        FarmAppException ex = assertThrows(FarmAppException.class,
                () -> FarmExceptionUtils.throwNullEx(null, "员工不存在:u1"));
        assertTrue(ex.getMessage().contains("员工不存在:u1"));
    }

    @Test
    void nonNullObjectPassesSilently() {
        assertDoesNotThrow(() -> FarmExceptionUtils.throwNullEx(new Object(), "不应抛出"));
    }
}
