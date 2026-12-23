package org.farm2.openplatform.channel.dingtalk;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.openplatform.enums.TpSource;
import org.farm2.openplatform.support.TpApiException;
import org.farm2.openplatform.support.TpConfig;
import org.farm2.openplatform.support.TpTokenCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 钉钉官方开放平台 REST 薄封装（零新增三方依赖）
 * <p>
 * 依赖选型说明（v0.0.6 实施查证结论）：
 * <ul>
 *     <li>旧版 topapi SDK {@code com.taobao.sdk:taobao-sdk-java-auto} 在 Maven Central 与阿里云仓库均不存在（404），
 *     钉钉私有仓库需鉴权（401），<b>无法通过 Maven 引入</b>；</li>
 *     <li>新版官方 SDK {@code com.aliyun:dingtalk} 虽可下载，但考勤空间仅有
 *     {@code GetCheckinRecordByUser}（单用户），无批量流水接口，500 人规模下额度不可行；</li>
 *     <li>故本类直接调用<b>钉钉官方开放接口</b>（oapi.dingtalk.com），签名用 JDK 自带 HmacSHA256，
 *     与企微侧完全同构，全项目零新增三方依赖。</li>
 * </ul>
 * 签名算法（钉钉官方规范）：除 sign 外全部参数按 key 字典序拼成 {@code k1=v1&k2=v2}，
 * 以 appSecret 为密钥做 HmacSHA256，Base64 后再 URL 编码。
 *
 * @author farm2-openplatform
 */
@Component
public class DingtalkApiClient {

    private static final Logger log = LoggerFactory.getLogger(DingtalkApiClient.class);

    /**
     * 钉钉开放平台根地址
     */
    private static final String BASE = "https://oapi.dingtalk.com";

    /**
     * 钉钉新版（2.0）开放平台根地址：鉴权用请求头 x-acs-dingtalk-access-token，无签名
     */
    private static final String NEW_BASE = "https://api.dingtalk.com";

    /**
     * token 失效类错误码
     */
    private static final int[] TOKEN_INVALID_CODES = {88, 40001, 40014, 41001, 42001};

    /**
     * ApiName 不合法错误码：钉钉服务端已不再注册该接口（接口下线/改名），重试无意义
     */
    private static final int ERRCODE_INVALID_API = 22;

    /**
     * 已失效接口冷却时长（毫秒）：冷却期内直接快速失败，不再发 HTTP 请求、不再重复刷错误事件
     */
    private static final long INVALID_API_COOLDOWN_MS = 30 * 60 * 1000L;

    /**
     * JSON 请求体 Content-Type（钉钉部分旧版接口要求带 charset，否则可能返回 errcode=43005）
     */
    private static final MediaType JSON_MEDIA_TYPE = MediaType.parseMediaType("application/json;charset=UTF-8");

    @Autowired
    private TpConfig tpConfig;
    @Autowired
    private TpTokenCache tokenCache;

    /**
     * 已失效接口记录：接口路径 → 判定失效时间戳
     */
    private final Map<String, Long> invalidApiCache = new ConcurrentHashMap<>();

    /**
     * 单例 RestClient
     */
    private final RestClient restClient = RestClient.builder().baseUrl(BASE).build();

    /**
     * 新版（2.0）RestClient
     */
    private final RestClient newRestClient = RestClient.builder().baseUrl(NEW_BASE).build();

    /**
     * 获取 access_token
     *
     * @return access_token
     */
    public String getAccessToken() {
        return tokenCache.get(TpSource.DINGTALK, this::fetchAccessToken);
    }

    /**
     * 强制 token 失效
     */
    public void invalidateToken() {
        tokenCache.invalidate(TpSource.DINGTALK);
    }

    /**
     * GET 请求（topapi 风格，query 自动签名）
     *
     * @param path   接口路径
     * @param params 业务参数
     * @return 响应 JSON
     */
    public JSONObject get(String path, Map<String, String> params) {
        return callWithToken(path, params, null, true);
    }

    /**
     * POST 表单请求（topapi 风格，表单参数参与签名）
     *
     * @param path   接口路径
     * @param params 业务参数
     * @return 响应 JSON
     */
    public JSONObject post(String path, Map<String, String> params) {
        //业务参数既参与签名、又要作为表单体发送：只传 params 会使表单为空、参数整体丢失
        return callWithToken(path, params, params, false);
    }

    /**
     * POST JSON 请求
     * <p>
     * 钉钉少数旧版接口（如考勤 {@code /attendance/listRecord}）不在 topapi 表单体系下，
     * 要求请求体为 JSON，发表单会返回 {@code errcode=43009 post参数需要json类型}。
     * 这类接口服务端不校验 sign，故业务参数不再并入签名。
     *
     * @param path 接口路径
     * @param body JSON 请求体
     * @return 响应 JSON
     */
    public JSONObject postJson(String path, JSONObject body) {
        return callWithToken(path, null, body, false);
    }

    /**
     * 新版（2.0）GET 请求
     * <p>
     * 钉钉新版接口（{@code api.dingtalk.com}，如审批 {@code /v1.0/workflow/processInstances}）
     * 鉴权走请求头 {@code x-acs-dingtalk-access-token}，<b>不签名、不拼 access_token 到 query</b>，
     * 失败也不返回 errcode（按 HTTP 状态码 + 响应体判断）。access_token 复用同一份缓存。
     *
     * @param path  接口路径（如 /v1.0/workflow/processInstances）
     * @param query 查询参数
     * @return 响应 JSON
     */
    public JSONObject apiGet(String path, Map<String, String> query) {
        String token = getAccessToken();
        StringBuilder uri = new StringBuilder(path);
        if (query != null && !query.isEmpty()) {
            List<String> parts = new ArrayList<>();
            query.forEach((k, v) -> parts.add(k + "=" + URLEncoder.encode(v, StandardCharsets.UTF_8)));
            uri.append("?").append(String.join("&", parts));
        }
        try {
            ResponseEntity<String> response = newRestClient.get()
                    .uri(uri.toString())
                    .header("x-acs-dingtalk-access-token", token)
                    .retrieve().toEntity(String.class);
            return parse(path, response.getBody());
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            String errmsg = e.getMessage();
            try {
                JSONObject json = JSON.parseObject(e.getResponseBodyAsString());
                if (json != null && json.getString("message") != null) {
                    errmsg = json.getString("message");
                }
            } catch (Exception ignore) {
                //响应体非 JSON，按 HTTP 状态码处理
            }
            throw buildError(path, status, "钉钉新版 API HTTP 失败: status=" + status + ", message=" + errmsg);
        } catch (TpApiException e) {
            throw e;
        } catch (Exception e) {
            throw buildError(path, -1, "钉钉新版 API 调用异常: " + e.getMessage(), e);
        }
    }

    /**
     * 带 token 的调用（token 失效自动重取一次）
     *
     * @param path   接口路径
     * @param params 业务参数
     * @param body   请求体（Map 为表单、JSONObject 为 JSON）
     * @param isGet  是否 GET
     * @return 响应 JSON
     */
    private JSONObject callWithToken(String path, Map<String, String> params, Object body, boolean isGet) {
        String token = getAccessToken();
        try {
            return execute(path, params, body, isGet, token);
        } catch (TpApiException e) {
            if (isTokenInvalid(e.getErrcode())) {
                log.warn("[开放平台] 钉钉 access_token 失效(errcode={})，重取后重试一次: {}", e.getErrcode(), path);
                invalidateToken();
                String fresh = getAccessToken();
                return execute(path, params, body, isGet, fresh);
            }
            throw e;
        }
    }

    /**
     * 执行一次调用
     *
     * @param path   接口路径
     * @param params 业务参数
     * @param body   请求体（Map 为表单、JSONObject 为 JSON）
     * @param isGet  是否 GET
     * @param token  access_token
     * @return 响应 JSON
     */
    private JSONObject execute(String path, Map<String, String> params, Object body, boolean isGet, String token) {
        checkApiUsable(path);
        return doHttp(path, params, body, isGet, token);
    }

    /**
     * HTTP 调用 + 业务码校验
     *
     * @param path   接口路径
     * @param params 业务参数
     * @param body   请求体（Map 为表单、JSONObject 为 JSON）
     * @param isGet  是否 GET
     * @param token  access_token
     * @return 响应 JSON
     */
    private JSONObject doHttp(String path, Map<String, String> params, Object body, boolean isGet, String token) {
        //签名只取 query 侧业务参数：topapi 的 post 已将业务参数同时作为 params 与表单体传入
        Map<String, String> signParams = new java.util.LinkedHashMap<>();
        if (params != null) {
            signParams.putAll(params);
        }
        signParams.put("access_token", token);
        signParams.put("timestamp", String.valueOf(System.currentTimeMillis()));
        String sign = sign(signParams, tpConfig.getDingtalkAppSecret());

        StringBuilder uri = new StringBuilder(path);
        List<String> queryParts = new ArrayList<>();
        if (isGet && params != null && !params.isEmpty()) {
            //GET：业务参数进 query（并参与签名）
            params.forEach((k, v) -> queryParts.add(k + "=" + URLEncoder.encode(v, StandardCharsets.UTF_8)));
        }
        queryParts.add("access_token=" + URLEncoder.encode(token, StandardCharsets.UTF_8));
        queryParts.add("timestamp=" + signParams.get("timestamp"));
        queryParts.add("sign=" + sign);
        uri.append("?").append(String.join("&", queryParts));

        try {
            ResponseEntity<String> response;
            if (isGet) {
                response = restClient.get().uri(uri.toString()).retrieve().toEntity(String.class);
            } else if (body instanceof JSONObject jsonBody) {
                //钉钉少数旧版接口（如考勤 listRecord）要求请求体为 JSON，发表单会返回 errcode=43009
                response = restClient.post().uri(uri.toString())
                        .contentType(JSON_MEDIA_TYPE)
                        .body(jsonBody.toJSONString())
                        .retrieve().toEntity(String.class);
            } else {
                MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
                if (body instanceof Map<?, ?> mapBody) {
                    mapBody.forEach((k, v) -> form.add(String.valueOf(k), String.valueOf(v)));
                }
                response = restClient.post().uri(uri.toString())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(form)
                        .retrieve().toEntity(String.class);
            }
            return parse(path, response.getBody());
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            int errcode = status;
            String errmsg = e.getMessage();
            try {
                JSONObject json = JSON.parseObject(e.getResponseBodyAsString());
                if (json != null) {
                    errcode = json.getIntValue("errcode");
                    errmsg = json.getString("errmsg");
                }
            } catch (Exception ignore) {
                //响应体非 JSON，按 HTTP 状态码处理
            }
            throw buildError(path, errcode, "钉钉 API HTTP 失败: status=" + status
                    + ", errcode=" + errcode + ", errmsg=" + errmsg);
        } catch (TpApiException e) {
            throw e;
        } catch (Exception e) {
            throw buildError(path, -1, "钉钉 API 调用异常: " + e.getMessage(), e);
        }
    }

    /**
     * 解析并校验业务返回码
     *
     * @param path 接口路径
     * @param body 响应体
     * @return 响应 JSON
     */
    private JSONObject parse(String path, String body) {
        if (body == null || body.isBlank()) {
            throw buildError(path, -1, "钉钉 API 返回空响应");
        }
        JSONObject json;
        try {
            json = JSON.parseObject(body);
        } catch (Exception e) {
            throw buildError(path, -1, "钉钉 API 响应解析失败: " + e.getMessage(), e);
        }
        if (json == null) {
            throw buildError(path, -1, "钉钉 API 响应解析为空");
        }
        int errcode = json.getIntValue("errcode");
        if (errcode != 0) {
            if (errcode == ERRCODE_INVALID_API) {
                invalidApiCache.put(path, System.currentTimeMillis());
                log.error("[开放平台] 钉钉接口已失效(ApiName 不合法)，冷却 {} 分钟内跳过该接口: {}",
                        INVALID_API_COOLDOWN_MS / 60000L, path);
            }
            throw buildError(path, errcode, "钉钉 API 业务失败: errcode=" + errcode
                    + ", errmsg=" + json.getString("errmsg") + ", path=" + path);
        }
        return json;
    }

    /**
     * 拉取 access_token
     *
     * @return access_token
     */
    private String fetchAccessToken() {
        String appKey = tpConfig.getDingtalkAppKey();
        String appSecret = tpConfig.getDingtalkAppSecret();
        if (appKey.isBlank() || appSecret.isBlank()) {
            throw new TpApiException("DINGTALK", -3,
                    "钉钉凭据未配置（参数 farm2.config.openplatform.dingtalk.appKey / .appSecret）");
        }
        try {
            ResponseEntity<String> response = restClient.get()
                    .uri("/gettoken?appkey={k}&appsecret={s}", appKey, appSecret)
                    .retrieve().toEntity(String.class);
            JSONObject json = JSON.parseObject(response.getBody());
            if (json == null || json.getIntValue("errcode") != 0) {
                int errcode = json == null ? -1 : json.getIntValue("errcode");
                String errmsg = json == null ? "空响应" : json.getString("errmsg");
                throw buildError("/gettoken", errcode, "钉钉 gettoken 失败: errcode=" + errcode + ", errmsg=" + errmsg);
            }
            return json.getString("access_token");
        } catch (TpApiException e) {
            throw e;
        } catch (Exception e) {
            throw buildError("/gettoken", -1, "钉钉 gettoken 调用异常: " + e.getMessage(), e);
        }
    }

    /**
     * 钉钉签名（HmacSHA256 + Base64 + URL 编码）
     *
     * @param params    参与签名的参数（不含 sign）
     * @param appSecret 应用密钥
     * @return 签名值
     */
    public static String sign(Map<String, String> params, String appSecret) {
        List<String> keys = new ArrayList<>(params.keySet());
        keys.sort(String::compareTo);
        StringBuilder plain = new StringBuilder();
        for (String key : keys) {
            String value = params.get(key);
            if (value == null || value.isEmpty()) {
                continue;
            }
            if (plain.length() > 0) {
                plain.append("&");
            }
            plain.append(key).append("=").append(value);
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(plain.toString().getBytes(StandardCharsets.UTF_8));
            String base64 = Base64.getEncoder().encodeToString(digest);
            return URLEncoder.encode(base64, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("钉钉签名计算失败: " + e.getMessage(), e);
        }
    }

    /**
     * 是否 token 失效错误码
     *
     * @param errcode 错误码
     * @return 是否失效
     */
    private boolean isTokenInvalid(int errcode) {
        return Arrays.stream(TOKEN_INVALID_CODES).anyMatch(code -> code == errcode);
    }

    /**
     * 失效接口快速失败检查
     * <p>
     * errcode=22 表示钉钉已不再注册该 ApiName（接口下线或改名），重试与等待都没有意义；
     * 冷却期内直接快速失败，避免定时任务每轮空跑、反复消耗额度并刷屏错误事件。
     * 冷却期满后自动放行一次试探（钉钉恢复接口时无需重启）。
     *
     * @param path 接口路径
     */
    private void checkApiUsable(String path) {
        Long invalidAt = invalidApiCache.get(path);
        if (invalidAt == null) {
            return;
        }
        if (System.currentTimeMillis() - invalidAt < INVALID_API_COOLDOWN_MS) {
            //不写错误事件：熔断期间的重复报错对排查无增量价值
            throw new TpApiException("DINGTALK", ERRCODE_INVALID_API,
                    "钉钉接口已失效(ApiName 不合法)，冷却期内跳过调用: " + path);
        }
        //冷却期满，移除记录，允许试探一次
        invalidApiCache.remove(path);
    }

    /**
     * 构造异常并写入事件日志
     *
     * @param path    接口路径
     * @param errcode 错误码
     * @param msg     错误信息
     * @return 异常
     */
    private TpApiException buildError(String path, int errcode, String msg) {
        emitErrorEvent(msg);
        return new TpApiException("DINGTALK", errcode, msg);
    }

    /**
     * 构造异常并写入事件日志（带 cause）
     *
     * @param path    接口路径
     * @param errcode 错误码
     * @param msg     错误信息
     * @param cause   原始异常
     * @return 异常
     */
    private TpApiException buildError(String path, int errcode, String msg, Throwable cause) {
        emitErrorEvent(msg);
        return new TpApiException("DINGTALK", errcode, msg, cause);
    }

    /**
     * 错误写入事件日志（失败仅告警）
     *
     * @param msg 错误信息
     */
    private void emitErrorEvent(String msg) {
        try {
            Farm2Events.emitError(msg);
        } catch (Throwable e) {
            log.warn("[开放平台] 钉钉错误写入事件日志失败：{}", e.toString());
        }
    }
}