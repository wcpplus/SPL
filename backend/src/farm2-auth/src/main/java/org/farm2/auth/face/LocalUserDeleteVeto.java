package org.farm2.auth.face;

/**
 * 账号删除扩展校验 SPI：由依赖 farm2-auth 的业务模块实现并注册为 Spring Bean，
 * 在删除账号前被调用。farm2-auth 不感知具体业务模块（依赖倒置，避免反向依赖）。
 *
 * @author SPL
 */
public interface LocalUserDeleteVeto {

    /**
     * 校验是否允许删除指定账号。
     *
     * @param loginname 被删账号登录名（逻辑删除改名前的原值）
     * @return 非空字符串 = 拒绝删除并向用户展示该原因；null 或空串 = 放行
     */
    String vetoDelete(String loginname);
}
