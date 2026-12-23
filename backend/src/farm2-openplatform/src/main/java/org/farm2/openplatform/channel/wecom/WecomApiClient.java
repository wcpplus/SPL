package org.farm2.openplatform.channel.wecom;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.base.event.face.Farm2Events;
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

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 企业微信官方 REST API 薄封装（零新增三方依赖）
 * <p>
 * 企业微信官方未提供维护中的 Java SDK，故直接调用官方 REST 接口（qyapi.weixin.qq.com）：
 * <ul>
 *     <li>HTTP：Spring 官方 {@link RestClient}（Spring Boot 3.4 内置），不引入新 HTTP 库；</li>
 *     <li>JSON：项目已有 fastjson2；</li>
 *     <li>access_token：内存缓存 + JVM 锁 + 提前 5 分钟续期，token 失效自动重取一次。</li>
 * </ul>
 * 约定：异常 message 只带接口路径，<b>不带 query</b>（防 access_token 泄漏进日志与事件）。
 *
 * @author farm2-openplatform
 */
@Component
public class WecomApiClient {

    private static final Logger log = LoggerFactory.getLogger(WecomApiClient.class);

    /**
     * 企微 API 根地址
     */
    private static final String BASE = "https://qyapi.weixin.qq.com";

    /**
     * token 失效类错误码（需重取 token 后重试一次）
     */
    private static final int[] TOKEN_INVALID_CODES = {40001, 40014, 41001, 42001};

    @Autowired
    private TpConfig tpConfig;
    @Autowired
    private TpTokenCache tokenCache;

    /**
     * 单例 RestClient（连接池复用）
     */
    private final RestClient restClient = RestClient.builder().baseUrl(BASE).build();

    /**
     * 获取 access_token
     *
     * @return access_token
     */
    public String getAccessToken() {
        return tokenCache.get(org.farm2.openplatform.enums.TpSource.WECOM, this::fetchAccessToken);
    }

    /**
     * 强制 token 失效
     */
    public void invalidateToken() {
        tokenCache.invalidate(org.farm2.openplatform.enums.TpSource.WECOM);
    }

    /**
     * GET 请求（自动附加 access_token）
     *
     * @param path  接口路径（如 /cgi-bin/department/list）
     * @param query 查询参数（不含 access_token）
     * @return 响应 JSON
     */
    public JSONObject get(String path, Map<String, String> query) {
        return callWithToken(path, query, null, true);
    }

    /**
     * POST JSON 请求（自动附加 access_token）
     *
     * @param path 接口路径
     * @param body 请求体（fastjson2 可序列化对象）
     * @return 响应 JSON
     */
    public JSONObject postJson(String path, Object body) {
        return callWithToken(path, null, body, false);
    }

    /**
     * POST 表单请求（自动附加 access_token）
     *
     * @param path   接口路径
     * @param params 表单参数
     * @return 响应 JSON
     */
    public JSONObject postForm(String path, Map<String, String> params) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        if (params != null) {
            params.forEach(form::add);
        }
        return callWithToken(path, null, form, false);
    }

    /**
     * 带 token 的调用（token 失效自动重取一次）
     *
     * @param path  接口路径
     * @param query 查询参数
     * @param body  请求体（JSON 对象或表单）
     * @param isGet 是否 GET
     * @return 响应 JSON
     */
    private JSONObject callWithToken(String path, Map<String, String> query, Object body, boolean isGet) {
        String token = getAccessToken();
        try {
            return execute(path, query, body, isGet, token);
        } catch (TpApiException e) {
            if (isTokenInvalid(e.getErrcode())) {
                log.warn("[开放平台] 企微 access_token 失效(errcode={})，重取后重试一次: {}", e.getErrcode(), path);
                invalidateToken();
                String fresh = getAccessToken();
                return execute(path, query, body, isGet, fresh);
            }
            throw e;
        }
    }

    /**
     * 执行一次 HTTP 调用
     *
     * @param path  接口路径
     * @param query 查询参数
     * @param body  请求体
     * @param isGet 是否 GET
     * @param token access_token
     * @return 响应 JSON
     */
    private JSONObject execute(String path, Map<String, String> query, Object body, boolean isGet, String token) {
        return doHttp(path, query, body, isGet, token);
    }

    /**
     * HTTP 调用 + 业务码校验
     *
     * @param path  接口路径
     * @param query 查询参数
     * @param body  请求体
     * @param isGet 是否 GET
     * @param token access_token
     * @return 响应 JSON
     */
    private JSONObject doHttp(String path, Map<String, String> query, Object body, boolean isGet, String token) {
        StringBuilder uri = new StringBuilder(path);
        uri.append("?access_token=").append(token);
        if (query != null && !query.isEmpty()) {
            query.forEach((k, v) -> uri.append("&").append(k).append("=").append(encode(v)));
        }
        String target = uri.toString();
        try {
            ResponseEntity<String> response;
            if (isGet) {
                response = restClient.get().uri(target).retrieve().toEntity(String.class);
            } else if (body instanceof MultiValueMap) {
                MultiValueMap<String, String> form = (MultiValueMap<String, String>) body;
                response = restClient.post().uri(target)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(form)
                        .retrieve().toEntity(String.class);
            } else {
                String json = body == null ? "{}" : JSON.toJSONString(body);
                response = restClient.post().uri(target)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(json)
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
            throw buildError(path, errcode, "企微 API HTTP 失败: status=" + status
                    + ", errcode=" + errcode + ", errmsg=" + errmsg);
        } catch (TpApiException e) {
            throw e;
        } catch (Exception e) {
            throw buildError(path, -1, "企微 API 调用异常: " + e.getMessage(), e);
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
            throw buildError(path, -1, "企微 API 返回空响应");
        }
        JSONObject json;
        try {
            json = JSON.parseObject(body);
        } catch (Exception e) {
            throw buildError(path, -1, "企微 API 响应解析失败: " + e.getMessage(), e);
        }
        if (json == null) {
            throw buildError(path, -1, "企微 API 响应解析为空");
        }
        int errcode = json.getIntValue("errcode");
        if (errcode != 0) {
            throw buildError(path, errcode, "企微 API 业务失败: errcode=" + errcode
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
        String corpId = tpConfig.getWecomCorpId();
        String secret = tpConfig.getWecomSecret();
        if (corpId.isBlank() || secret.isBlank()) {
            throw new TpApiException("WECOM", -3,
                    "企微凭据未配置（参数 farm2.config.openplatform.wecom.corpId / .secret）");
        }
        try {
            ResponseEntity<String> response = restClient.get()
                    .uri("/cgi-bin/gettoken?corpid={c}&corpsecret={s}", corpId, secret)
                    .retrieve().toEntity(String.class);
            JSONObject json = JSON.parseObject(response.getBody());
            if (json == null || json.getIntValue("errcode") != 0) {
                int errcode = json == null ? -1 : json.getIntValue("errcode");
                String errmsg = json == null ? "空响应" : json.getString("errmsg");
                throw buildError("/cgi-bin/gettoken", errcode, "企微 gettoken 失败: errcode=" + errcode + ", errmsg=" + errmsg);
            }
            return json.getString("access_token");
        } catch (TpApiException e) {
            throw e;
        } catch (Exception e) {
            throw buildError("/cgi-bin/gettoken", -1, "企微 gettoken 调用异常: " + e.getMessage(), e);
        }
    }

    /**
     * 是否 token 失效错误码
     *
     * @param errcode 错误码
     * @return 是否失效
     */
    private boolean isTokenInvalid(int errcode) {
        for (int code : TOKEN_INVALID_CODES) {
            if (code == errcode) {
                return true;
            }
        }
        return false;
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
        return new TpApiException("WECOM", errcode, msg);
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
        return new TpApiException("WECOM", errcode, msg, cause);
    }

    /**
     * 错误写入事件日志（失败仅告警，不影响主流程）
     *
     * @param msg 错误信息
     */
    private void emitErrorEvent(String msg) {
        try {
            Farm2Events.emitError(msg);
        } catch (Throwable e) {
            log.warn("[开放平台] 企微错误写入事件日志失败：{}", e.toString());
        }
    }

    /**
     * query 值编码
     *
     * @param value 值
     * @return 编码结果
     */
    private String encode(String value) {
        if (value == null) {
            return "";
        }
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}