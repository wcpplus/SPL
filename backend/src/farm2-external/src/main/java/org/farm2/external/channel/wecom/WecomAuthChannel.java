package org.farm2.external.channel.wecom;

import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.external.channel.AuthChannel;
import org.farm2.external.channel.dto.ExternalUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 企微 Auth Channel 真实实现（v0.4.2 B）
 * <p>
 * 企微 OAuth v3 网页授权流程（{@code snsapi_base} scope，静默授权拿 UserId）：
 * <ul>
 *     <li>{@link #buildAuthorizeUrl} → 拼 {@code https://open.weixin.qq.com/connect/oauth2/authorize}，
 *         拼上 appid(corpId) / redirect_uri / response_type / scope / state / #wechat_redirect</li>
 *     <li>{@link #getUserByCode} → 调企微 {@code /cgi-bin/auth/getuserinfo} 换 {@code UserId}（snsapi_base 不返 OpenId）</li>
 * </ul>
 *
 * <p><b>注意</b>：corpId / secret 都走 {@link FarmParameterInter} 读（DB 事实源），
 * 代码不出现明文，符合 ADR 0021 D7。
 *
 * @author wecom-integration 2026-08-30
 */
@Component
@Slf4j
public class WecomAuthChannel implements AuthChannel {

    private static final String PARAM_CORPID = "farm2.config.openplatform.wecom.corpId";
    /**
     * 企微 corpId 旧参数键（存量库兼容：新键为空时回落）
     */
    private static final String PARAM_CORPID_LEGACY = "farm2.config.auth.wecom.corpId";
    private static final String AUTHORIZE_URL = "https://open.weixin.qq.com/connect/oauth2/authorize";
    private static final String GET_USERINFO_URL = "https://qyapi.weixin.qq.com/cgi-bin/auth/getuserinfo";
    private static final String SCOPE_SNSAPI_BASE = "snsapi_base";

    @Autowired
    private FarmParameterInter farmParameter;
    @Autowired
    private WecomTokenHolder tokenHolder;

    @Override
    public String buildAuthorizeUrl(String redirectUri, String state) {
        String corpId = farmParameter.getStringParameterWithLegacy(PARAM_CORPID, PARAM_CORPID_LEGACY);
        if (corpId == null || corpId.isBlank()) {
            throw new IllegalStateException("企微 corpId 未配置（管理控制台 → 参数管理 → farm2.config.openplatform.wecom.corpId）");
        }
        // redirect_uri 必须 URL 编码（企微 OAuth 严格要求）
        String encodedRedirect = URLEncoder.encode(redirectUri, StandardCharsets.UTF_8);
        return AUTHORIZE_URL
                + "?appid=" + corpId
                + "&redirect_uri=" + encodedRedirect
                + "&response_type=code"
                + "&scope=" + SCOPE_SNSAPI_BASE
                + "&state=" + state
                + "#wechat_redirect";
    }

    @Override
    public ExternalUser getUserByCode(String code) {
        String token = tokenHolder.getAccessToken();
        String url = GET_USERINFO_URL + "?access_token=" + token + "&code=" + code;
        JSONObject json = WecomHttpUtils.get(url);
        // 企微 /cgi-bin/auth/getuserinfo 实际返：
        //   { errcode:0, errmsg:"ok", userid:"WoXxY", openid:"oXxY", deviceid:"xxx" }
        // 注：字段名是**小写 userid**（非 UserId），v0.4.2 B 写错大写导致整个 OAuth 流拿到 null
        // 这里加防御性 fallback 兼容大写（如果企微以后改字段名也不至于静默失败）
        log.debug("WecomAuthChannel.getUserByCode raw response: {}", json.toJSONString());
        String userId = json.getString("userid");
        if (userId == null || userId.isBlank()) {
            userId = json.getString("UserId"); // 兜底
        }
        ExternalUser user = new ExternalUser();
        user.setExuserid(userId);
        user.setName(userId);
        return user;
    }
}
