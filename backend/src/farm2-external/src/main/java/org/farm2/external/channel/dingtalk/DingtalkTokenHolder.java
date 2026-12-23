package org.farm2.external.channel.dingtalk;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 钉钉应用级 access_token 持有者
 * <p>
 * 用 {@link FarmCaches} 缓存 access_token，TTL 115 分钟（钉钉默认 7200 秒，提前 5 分钟刷新）。
 * 多线程安全：{@code synchronized} 保证只有一个线程去调 gettoken。
 * <p>
 * <b>为什么需要应用级 token</b>：钉钉 OAuth 换来的「用户级 token」只能代表被授权的单个用户调
 * 少量个人接口；而 {@code topapi/user/getbyunionid}（unionId → userid 转换）明确要求
 * <b>应用级 access_token</b>，用免登 token 调用会失败。
 * <p>
 * 凭据参数从 {@link FarmParameterInter#getStringParameter} 读（DB 事实源），
 * 代码不出现明文 AppSecret。
 *
 * @author farm2-dingtalk-login
 */
@Component
@Slf4j
public class DingtalkTokenHolder {

    private static final String CACHE_KEY = "dingtalk:access_token";
    /** 钉钉应用 AppKey（企业内部应用的 Client ID） */
    private static final String PARAM_APPKEY = "farm2.config.openplatform.dingtalk.appKey";
    /** 钉钉应用 AppSecret（企业内部应用的 Client Secret） */
    private static final String PARAM_SECRET = "farm2.config.openplatform.dingtalk.appSecret";
    private static final String TOKEN_URL = "https://oapi.dingtalk.com/gettoken";

    @Autowired
    private FarmParameterInter farmParameter;

    private OkHttpClient httpClient;

    @PostConstruct
    public void init() {
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build();
    }

    /**
     * 获取应用级 access_token（带缓存 + 线程安全）
     *
     * @throws IllegalStateException appKey / appSecret 未配置时
     * @throws RuntimeException 钉钉 gettoken 调用失败时
     */
    public synchronized String getAccessToken() {
        // 1. 从缓存读
        String token = FarmCaches.getInstance().getCacheData(CACHE_KEY, FarmCacheKeys.DINGTALK_TOKEN);
        if (token != null) {
            return token;
        }

        // 2. 缓存未命中：调钉钉 gettoken
        String appKey = farmParameter.getStringParameter(PARAM_APPKEY);
        String appSecret = farmParameter.getStringParameter(PARAM_SECRET);
        if (appKey == null || appKey.isBlank()) {
            throw new IllegalStateException("钉钉 appKey 未配置（管理控制台 → 参数管理 → dingtalk.appKey）");
        }
        if (appSecret == null || appSecret.isBlank()) {
            throw new IllegalStateException("钉钉 appSecret 未配置（管理控制台 → 参数管理 → dingtalk.appSecret）");
        }
        String url = TOKEN_URL + "?appkey=" + appKey + "&appsecret=" + appSecret;
        Request request = new Request.Builder().url(url).get().build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new RuntimeException("钉钉 gettoken HTTP 失败: status=" + response.code());
            }
            String body = response.body().string();
            JSONObject json = JSON.parseObject(body);
            int errcode = json.getIntValue("errcode");
            if (errcode != 0) {
                throw new RuntimeException("钉钉 gettoken 业务失败: errcode=" + errcode
                        + ", errmsg=" + json.getString("errmsg"));
            }
            token = json.getString("access_token");
            int expiresIn = json.getIntValue("expires_in");  // 7200 秒

            // 3. 写缓存（FarmCacheKeys.DINGTALK_TOKEN TTL=115 分钟，钉钉 7200 秒提前 5 分钟刷新）
            FarmCaches.getInstance().putCacheData(CACHE_KEY, token, FarmCacheKeys.DINGTALK_TOKEN);
            log.info("DingtalkTokenHolder: 新 token 已缓存, expires_in={}秒", expiresIn);
            return token;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("钉钉 gettoken 调用异常: " + e.getMessage(), e);
        }
    }
}
