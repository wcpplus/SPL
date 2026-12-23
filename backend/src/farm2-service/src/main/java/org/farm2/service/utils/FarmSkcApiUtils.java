package org.farm2.service.utils;

import jakarta.servlet.http.HttpServletRequest;
import org.farm2.base.utils.FarmIpUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;

public class FarmSkcApiUtils {
    /**
     * 获得api接口中的bearerToken用于权限验证
     *
     * @param request
     * @return
     */
    public static String getBearerToken(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7).trim(); // "Bearer " 长度为 7
        }
        return null;
    }

    /**
     * 获得接口用户（从head的token中加载）
     *
     * @param httpRequest
     * @return
     */
    public static LocalUser getApiUser(HttpServletRequest httpRequest) {
        String token = getBearerToken(httpRequest);
        if (token == null || token.isEmpty()) {
            throw new RuntimeException("Missing or invalid Authorization header");
        }
        LocalUser user = FarmCaches.getInstance().getCacheData(token, FarmCacheKeys.API_TOKEN_USER);
        if (user == null) {
            throw new RuntimeException("Invalid token:" + token);
        }
        // IP 白名单校验：checkIp(getClientIp(req), ips) 逻辑。
        // 详见 ADR-0008 §D2。
        FarmIpUtils.checkIpForRequest(httpRequest, user.getIps());

        return user;
    }
}
