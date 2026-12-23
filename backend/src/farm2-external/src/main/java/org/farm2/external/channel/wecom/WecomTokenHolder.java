package org.farm2.external.channel.wecom;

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
 * 企微 access_token 持有者（v0.4.1）
 * <p>
 * 用 {@link FarmCaches} 缓存 access_token，TTL 115 分钟（企微默认 7200 秒，提前 5 分钟刷新）。
 * 多线程安全：{@code synchronized} 保证只有一个线程去企微 gettoken。
 * <p>
 * 4 个 wecom.* 参数从 {@link FarmParameterInter#getStringParameter} 读
 * （启动时 {@code FarmParameter.initXmlToDatabase} 会从 farm2config.xml 加载到 DB，
 * DB 是事实源；代码不出现明文 Secret）。
 *
 * @author wecom-integration 2026-08-29
 */
@Component
@Slf4j
public class WecomTokenHolder {

    private static final String CACHE_KEY = "wecom:access_token";
    /**
     * 企微 corpId 参数键（openplatform 分组，与 farm2config.xml 定义一致）
     */
    private static final String PARAM_CORPID = "farm2.config.openplatform.wecom.corpId";
    /**
     * 企微 corpId 旧参数键（存量库兼容：新键为空时回落）
     */
    private static final String PARAM_CORPID_LEGACY = "farm2.config.auth.wecom.corpId";
    /**
     * 企微 secret 参数键（openplatform 分组，与 farm2config.xml 定义一致）
     */
    private static final String PARAM_SECRET = "farm2.config.openplatform.wecom.secret";
    /**
     * 企微 secret 旧参数键（存量库兼容：新键为空时回落）
     */
    private static final String PARAM_SECRET_LEGACY = "farm2.config.auth.wecom.secret";
    private static final String TOKEN_URL = "https://qyapi.weixin.qq.com/cgi-bin/gettoken";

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
     * 获取 access_token（带缓存 + 线程安全）
     *
     * @throws IllegalStateException 4 个 wecom.* 参数未配置时
     * @throws RuntimeException 企微 gettoken 调用失败时
     */
    public synchronized String getAccessToken() {
        // 1. 从缓存读
        String token = FarmCaches.getInstance().getCacheData(CACHE_KEY, FarmCacheKeys.WECOM_TOKEN);
        if (token != null) {
            return token;
        }

        // 2. 缓存未命中：调企微 gettoken
        String corpId = farmParameter.getStringParameterWithLegacy(PARAM_CORPID, PARAM_CORPID_LEGACY);
        String secret = farmParameter.getStringParameterWithLegacy(PARAM_SECRET, PARAM_SECRET_LEGACY);
        if (corpId == null || corpId.isBlank()) {
            throw new IllegalStateException("企微 corpId 未配置（管理控制台 → 参数管理 → farm2.config.openplatform.wecom.corpId）");
        }
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("企微 secret 未配置（管理控制台 → 参数管理 → farm2.config.openplatform.wecom.secret）");
        }
        String url = TOKEN_URL + "?corpid=" + corpId + "&corpsecret=" + secret;
        Request request = new Request.Builder().url(url).get().build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new RuntimeException("企微 gettoken HTTP 失败: status=" + response.code());
            }
            String body = response.body().string();
            JSONObject json = JSON.parseObject(body);
            int errcode = json.getIntValue("errcode");
            if (errcode != 0) {
                throw new RuntimeException("企微 gettoken 业务失败: errcode=" + errcode
                        + ", errmsg=" + json.getString("errmsg"));
            }
            token = json.getString("access_token");
            int expiresIn = json.getIntValue("expires_in");  // 7200 秒

            // 3. 写缓存（FarmCacheKeys.WECOM_TOKEN TTL=115 分钟，企微 7200 秒提前 5 分钟刷新）
            FarmCaches.getInstance().putCacheData(CACHE_KEY, token, FarmCacheKeys.WECOM_TOKEN);
            log.info("WecomTokenHolder: 新 token 已缓存, expires_in={}秒", expiresIn);
            return token;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("企微 gettoken 调用异常: " + e.getMessage(), e);
        }
    }
}
