package org.farm2.service.dto.api;

import lombok.Data;

/***
 * accessToken	string	JWT 字符串（或 opaque token，此处用 JWT）
 * tokenType	string	固定为 "Bearer"
 * expiresIn	number	过期时间（秒），例如 1800 = 30 分钟
 * scope	string	权限范围，空格分隔（如 "sync sso"）
 * issuedAt	string	ISO8601 时间戳，令牌签发时间
 */
@Data
public class ApiTokenDto {
    private String accessToken;
    private String tokenType;
    private int expiresIn;
    private String scope;
    private String issuedAt;
}
