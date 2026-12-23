package org.farm2.external.channel.dingtalk;

import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.external.channel.AuthChannel;
import org.farm2.external.channel.dto.ExternalUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 钉钉 Auth Channel 真实实现
 * <p>
 * 钉钉 OAuth 2.0 扫码登录流程：
 * <ol>
 *     <li>{@link #buildAuthorizeUrl} → 拼 {@code https://login.dingtalk.com/oauth2/auth}，
 *         拼上 client_id(appKey) / redirect_uri / response_type / scope / state / prompt</li>
 *     <li>用户在钉钉端授权后回调，携 {@code code} 回到本系统</li>
 *     <li>{@link #getUserByCode} →
 *         <ol>
 *             <li>{@code POST /v1.0/oauth2/userAccessToken}（code 换**用户级** access_token）</li>
 *             <li>{@code GET /v1.0/contact/users/me}（用户级 token 换用户信息，拿到 unionId）</li>
 *             <li>{@code POST /topapi/user/getbyunionid}（**应用级** token，把 unionId 转成 userid）</li>
 *         </ol>
 *     </li>
 * </ol>
 * <p>
 * <b>为什么要 unionId → userid 转换</b>：钉钉 OAuth 免登拿到的是 {@code unionId}（开放平台体系内标识），
 * 而本系统 {@code LOCAL_OUTER.EXUSERID} 存的是钉钉<b>企业内部 userid</b>
 * （由 openplatform 的 {@code DingtalkChannel} 从通讯录同步写入）。两者不是同一个 ID，
 * 必须经 {@code topapi/user/getbyunionid} 转换后才能与本地绑定记录对上。
 * <p>
 * <b>注意</b>：{@code topapi/user/getbyunionid} 明确要求<b>应用级 access_token</b>，
 * 用上一步的用户级（免登）token 调用会失败，因此这里取 {@link DingtalkTokenHolder} 的应用级 token。
 * <p>
 * appKey / appSecret 都走 {@link FarmParameterInter} 读（DB 事实源），代码不出现明文。
 *
 * @author farm2-dingtalk-login
 */
@Component
@Slf4j
public class DingtalkAuthChannel implements AuthChannel {

    /** 钉钉应用 AppKey（企业内部应用的 Client ID） */
    private static final String PARAM_APPKEY = "farm2.config.openplatform.dingtalk.appKey";
    /** 钉钉应用 AppSecret（企业内部应用的 Client Secret） */
    private static final String PARAM_SECRET = "farm2.config.openplatform.dingtalk.appSecret";

    /** 钉钉 OAuth 授权页地址 */
    private static final String AUTHORIZE_URL = "https://login.dingtalk.com/oauth2/auth";
    /** code 换用户级 access_token */
    private static final String USER_ACCESS_TOKEN_URL = "https://api.dingtalk.com/v1.0/oauth2/userAccessToken";
    /** 用户级 token 换当前用户信息 */
    private static final String USER_INFO_URL = "https://api.dingtalk.com/v1.0/contact/users/me";
    /** unionId → userid 转换（需应用级 access_token） */
    private static final String GET_USERID_BY_UNIONID_URL = "https://oapi.dingtalk.com/topapi/user/getbyunionid";

    /** 授权范围：openid 表示授权后可获得用户标识 */
    private static final String SCOPE_OPENID = "openid";

    @Autowired
    private FarmParameterInter farmParameter;
    @Autowired
    private DingtalkTokenHolder tokenHolder;

    @Override
    public String buildAuthorizeUrl(String redirectUri, String state) {
        String appKey = farmParameter.getStringParameter(PARAM_APPKEY);
        if (appKey == null || appKey.isBlank()) {
            throw new IllegalStateException("钉钉 appKey 未配置（管理控制台 → 参数管理 → dingtalk.appKey）");
        }
        // redirect_uri 必须 URL 编码（钉钉 OAuth 严格要求），且需与开放平台登记的地址一致
        String encodedRedirect = URLEncoder.encode(redirectUri, StandardCharsets.UTF_8);
        return AUTHORIZE_URL
                + "?redirect_uri=" + encodedRedirect
                + "&response_type=code"
                + "&client_id=" + appKey
                + "&scope=" + SCOPE_OPENID
                + "&state=" + state
                + "&prompt=consent";
    }

    @Override
    public ExternalUser getUserByCode(String code) {
        String appKey = farmParameter.getStringParameter(PARAM_APPKEY);
        String appSecret = farmParameter.getStringParameter(PARAM_SECRET);
        if (appKey == null || appKey.isBlank()) {
            throw new IllegalStateException("钉钉 appKey 未配置（管理控制台 → 参数管理 → dingtalk.appKey）");
        }
        if (appSecret == null || appSecret.isBlank()) {
            throw new IllegalStateException("钉钉 appSecret 未配置（管理控制台 → 参数管理 → dingtalk.appSecret）");
        }

        // 1) code 换用户级 access_token
        JSONObject tokenReq = new JSONObject();
        tokenReq.put("clientId", appKey);
        tokenReq.put("clientSecret", appSecret);
        tokenReq.put("code", code);
        tokenReq.put("grantType", "authorization_code");
        JSONObject tokenResp = DingtalkHttpUtils.postJsonV1(USER_ACCESS_TOKEN_URL, tokenReq.toJSONString());
        String userAccessToken = tokenResp.getString("accessToken");
        if (userAccessToken == null || userAccessToken.isBlank()) {
            throw new IllegalStateException("钉钉 code 换用户凭证失败：未返回 accessToken（code=" + code + "）");
        }

        // 2) 用户级 token 换当前用户信息
        JSONObject userResp = DingtalkHttpUtils.getV1(USER_INFO_URL, userAccessToken);
        log.debug("DingtalkAuthChannel.getUserByCode raw response: {}", userResp.toJSONString());
        String unionId = userResp.getString("unionId");
        String nick = userResp.getString("nick");
        String mobile = userResp.getString("mobile");
        if (unionId == null || unionId.isBlank()) {
            throw new IllegalStateException("钉钉用户信息获取失败：未返回 unionId");
        }

        // 3) unionId → userid（应用级 token），与 LOCAL_OUTER.EXUSERID 口径对齐
        String appToken = tokenHolder.getAccessToken();
        Map<String, String> form = new LinkedHashMap<>();
        form.put("unionid", unionId);
        JSONObject convertResp = DingtalkHttpUtils.postTop(
                GET_USERID_BY_UNIONID_URL + "?access_token=" + appToken, form);
        // getbyunionid 的常见失败（如 errcode=60121「unionId 在当前企业无对应员工」）已由 postTop
        // 在 errcode!=0 时抛 DingtalkApiException（消息含 errcode/errmsg，供上层解析展示），不会走到下面。
        // 此处仅兜底「errcode=0 但 result/userid 缺失」的异常响应形态。
        JSONObject result = convertResp.getJSONObject("result");
        String userid = result == null ? null : result.getString("userid");
        if (userid == null || userid.isBlank()) {
            throw new IllegalStateException("钉钉 unionId 未能转换为 userid（unionId=" + unionId
                    + "），响应缺少 result.userid，请确认该员工在当前企业通讯录内");
        }

        ExternalUser user = new ExternalUser();
        user.setExuserid(userid);
        user.setName(nick != null && !nick.isBlank() ? nick : userid);
        user.setMobile(mobile);
        log.info("DingtalkAuthChannel.getUserByCode: userid={}, nick={}", userid, user.getName());
        return user;
    }
}
