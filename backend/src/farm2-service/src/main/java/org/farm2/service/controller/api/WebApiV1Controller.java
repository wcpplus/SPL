package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.dto.KeyValueDto;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.base.utils.FarmIpUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.service.dto.api.ApiRequestDto;
import org.farm2.service.dto.api.ApiTicketDto;
import org.farm2.service.dto.api.ApiTokenDto;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/v1")
@Slf4j
public class WebApiV1Controller {
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;

    /**
     * 获取接口访问授权token，带 scope 和过期时间
     *
     * @return
     */
    @PostMapping("/auth/token")
    public FarmResponseResult token(@RequestBody ApiRequestDto request,
                                    HttpServletRequest httpRequest) {
        String secret = FarmParameter.getInstance().getStringParameter("farm2.config.safe.restful.api.secret");
        if (!secret.equals(request.getSecret())) {
            Farm2Events.emitError("invalid apiUserKey[" + request.getApiUserKey() + "] clientSecret:" + request.getSecret());
            throw new RuntimeException("Invalid apiUserKey or clientSecret or clientPassword");
        }
        LocalUser cuser = localUserServiceImpl.getLocalUserByLoginName(request.getApiUserKey());
        if (cuser == null) {
            Farm2Events.emitError("invalid apiUserKey[" + request.getApiUserKey() + "] ");
            throw new RuntimeException("Invalid apiUserKey or clientSecret or clientPassword");
        }
        // IP 白名单校验：checkIp(getClientIp(req), ips) 语义。
        // 详见 ADR-0008 §D2、ADR-0009。
        FarmIpUtils.checkIpForRequest(httpRequest, cuser.getIps());
        //验证用户密码
        FarmPasswordEncoder passwordEncoder = new FarmPasswordEncoder();
        if (!passwordEncoder.matchesByPlainPwd(request.getApiUserPwd(), cuser.getPassword())) {
            Farm2Events.emitError("invalid apiUserKey[" + request.getApiUserKey() + "] password:***...[len:" + request.getApiUserPwd().length() + "]");
            throw new RuntimeException("Invalid apiUserKey or clientSecret or clientPassword");
        }
        ApiTokenDto atd = new ApiTokenDto();
        /**
         *accessToken	string	JWT 字符串（或 opaque token，此处用 JWT）
         * tokenType	string	固定为 "Bearer"
         * expiresIn	number	过期时间（秒），例如 1800 = 30 分钟
         * scope	string	权限范围，空格分隔（如 "sync sso"）
         * issuedAt	string	ISO8601 时间戳，令牌签发时间
         */
        String token = "TOKEN-" + FarmUUID.getUUID32();
        FarmCaches.getInstance().putCacheData(token, cuser, FarmCacheKeys.API_TOKEN_USER);
        atd.setAccessToken(token);
        atd.setScope("all");
        atd.setExpiresIn(1800);
        atd.setIssuedAt(FarmTimeTool.getTimeDate14());
        atd.setTokenType("Bearer");
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, atd);
    }

    /**
     * 获取临时登录ticket
     *
     * @param userKey
     * @param httpRequest
     * @return
     */
    @PostMapping("/sso/ticket")
    public FarmResponseResult ticket(@RequestBody KeyValueDto userKey,// 如果不需要 body 可设为 false
                                     HttpServletRequest httpRequest) {
        // 1. 从 Authorization Header 中提取 Bearer Token
        String token = FarmSkcApiUtils.getBearerToken(httpRequest);
        if (token == null || token.isEmpty()) {
            throw new RuntimeException("Missing or invalid Authorization header");
        }
        LocalUser user = FarmCaches.getInstance().getCacheData(token, FarmCacheKeys.API_TOKEN_USER);
        if (user == null) {
            throw new RuntimeException("Invalid token:" + token);
        }
        FarmIpUtils.checkIpForRequest(httpRequest, user.getIps());
        user = localUserServiceImpl.getLocalUserByLoginName(userKey.getKey());
        //目标用户不存在时显式报错，避免 null 指针被全局异常兜底成含义不明的通用错误
        if (user == null) {
            throw new RuntimeException("目标用户不存在：" + userKey.getKey());
        }
        if (!user.getState().equals("1") || Set.of("4", "9").contains(user.getType())) {
            throw new RuntimeException("登录用户状态异常state：" + user.getState() + ",type:" + user.getType());
        }
        String ticket = "TICKET-" + FarmUUID.getUUID32();
        FarmCaches.getInstance().putCacheData(ticket, user, FarmCacheKeys.API_TICKET_USER);
        ApiTicketDto atd = new ApiTicketDto();
        atd.setTicket(ticket);
        atd.setExpiresIn(300);
        atd.setIssuedAt(FarmTimeTool.getTimeDate14());
        atd.setUserKey(user.getLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, atd);
    }
}
