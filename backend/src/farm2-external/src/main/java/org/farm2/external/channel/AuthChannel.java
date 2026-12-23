package org.farm2.external.channel;

import org.farm2.external.channel.dto.ExternalUser;

/**
 * 外部系统鉴权 Channel 接口
 * <p>
 * 承担 OAuth 授权 URL 构造 + code 换用户信息。
 * v0.4.1 N-4 用户自助绑账密用 {@link #getUserByCode(String)}。
 *
 * @author wecom-integration 2026-08-29
 */
public interface AuthChannel {

    /**
     * 构造 OAuth 授权 URL（用户点击后跳到外部系统登录）
     *
     * @param redirectUri 回调地址（SKC 端 Controller 路径）
     * @param state 防 CSRF 随机串
     */
    String buildAuthorizeUrl(String redirectUri, String state);

    /**
     * 用 OAuth 回调的 code 换用户信息
     *
     * @param code 外部系统回调的 code
     * @return 外部用户信息（exuserid 是关键）
     */
    ExternalUser getUserByCode(String code);
}
