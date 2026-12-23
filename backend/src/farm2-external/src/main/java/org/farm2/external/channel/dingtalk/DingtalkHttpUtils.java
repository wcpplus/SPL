package org.farm2.external.channel.dingtalk;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import okhttp3.FormBody;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmEventLogged;

import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 钉钉 HTTP 工具
 * <p>
 * 单例 {@link OkHttpClient} 调钉钉开放接口，统一处理 HTTP 状态码与业务错误码。
 * 静态工具类，禁止实例化。
 * <p>
 * <b>两套接口协议差异</b>（钉钉历史原因，同一应用需同时支持）：
 * <ul>
 *     <li><b>新版 v1.0</b>（{@code api.dingtalk.com}）：错误走 HTTP 状态码 + 响应体 {@code code}/{@code message}，
 *         无 {@code errcode} 字段；用户级 token 走请求头 {@code x-acs-dingtalk-access-token}。</li>
 *     <li><b>老版 topapi</b>（{@code oapi.dingtalk.com}）：错误走响应体 {@code errcode}/{@code errmsg}，
 *         成功数据在 {@code result} 字段内。</li>
 * </ul>
 * 对应方法分别为 {@link #getV1} / {@link #postJsonV1} / {@link #postTop}。
 * <p>
 * 错误处理约定：所有失败（HTTP 非 2xx / 业务 errcode!=0 / 网络异常）在抛出前写入事件日志
 * （{@link Farm2Events#emitError}），并抛出带 {@link FarmEventLogged} 标记的异常，
 * 全局异常处理器据此不再重复记录。
 *
 * @author farm2-dingtalk-login
 */
@Slf4j
public final class DingtalkHttpUtils {

    /** 单例 OkHttpClient（连接池复用，避免每个请求 new） */
    public static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();

    /** 新版 v1.0 接口的 JSON Content-Type */
    private static final MediaType JSON_MEDIA = MediaType.parse("application/json;charset=utf-8");

    /**
     * 新版 v1.0 接口 GET 请求（带可选的用户级 token 请求头）
     *
     * @param url        完整 URL
     * @param tokenValue 用户级 access_token（为空则不带 token 头）
     * @return 响应 JSON
     * @throws RuntimeException HTTP 失败（非 2xx）或网络异常
     */
    public static JSONObject getV1(String url, String tokenValue) {
        Request.Builder builder = new Request.Builder().url(url).get();
        if (tokenValue != null && !tokenValue.isBlank()) {
            builder.addHeader("x-acs-dingtalk-access-token", tokenValue);
        }
        Request request = builder.build();
        try (Response response = CLIENT.newCall(request).execute()) {
            String body = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                throw buildError("钉钉 API HTTP 失败: status=" + response.code()
                        + ", msg=" + extractV1Message(body) + ", url=" + safeUrl(url));
            }
            JSONObject json = JSON.parseObject(body);
            if (json == null) {
                throw buildError("钉钉 API 响应解析为空, url=" + safeUrl(url));
            }
            return json;
        } catch (DingtalkApiException e) {
            throw e;
        } catch (Exception e) {
            throw buildError("钉钉 API 调用异常: " + e.getMessage() + ", url=" + safeUrl(url), e);
        }
    }

    /**
     * 新版 v1.0 接口 POST JSON 请求
     *
     * @param url      完整 URL
     * @param jsonBody 请求体 JSON 字符串
     * @return 响应 JSON
     * @throws RuntimeException HTTP 失败（非 2xx）或网络异常
     */
    public static JSONObject postJsonV1(String url, String jsonBody) {
        Request request = new Request.Builder()
                .url(url)
                .post(RequestBody.create(JSON_MEDIA, jsonBody))
                .build();
        try (Response response = CLIENT.newCall(request).execute()) {
            String body = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                throw buildError("钉钉 API HTTP 失败: status=" + response.code()
                        + ", msg=" + extractV1Message(body) + ", url=" + safeUrl(url));
            }
            JSONObject json = JSON.parseObject(body);
            if (json == null) {
                throw buildError("钉钉 API 响应解析为空, url=" + safeUrl(url));
            }
            return json;
        } catch (DingtalkApiException e) {
            throw e;
        } catch (Exception e) {
            throw buildError("钉钉 API 调用异常: " + e.getMessage() + ", url=" + safeUrl(url), e);
        }
    }

    /**
     * 老版 topapi 接口 POST 表单请求（自动校验 {@code errcode=0}）
     *
     * @param url  完整 URL（query 需自带 access_token）
     * @param form 表单参数
     * @return 响应 JSON（含 {@code result} 字段）
     * @throws RuntimeException HTTP 失败（status != 2xx）或业务失败（errcode != 0）或网络异常
     */
    public static JSONObject postTop(String url, Map<String, String> form) {
        FormBody.Builder formBuilder = new FormBody.Builder();
        for (Map.Entry<String, String> entry : form.entrySet()) {
            if (entry.getValue() != null) {
                formBuilder.add(entry.getKey(), entry.getValue());
            }
        }
        Request request = new Request.Builder()
                .url(url)
                .post(formBuilder.build())
                .build();
        try (Response response = CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw buildError("钉钉 API HTTP 失败: status=" + response.code() + ", url=" + safeUrl(url));
            }
            String body = response.body().string();
            JSONObject json = JSON.parseObject(body);
            if (json == null) {
                throw buildError("钉钉 API 响应解析为空, url=" + safeUrl(url));
            }
            int errcode = json.getIntValue("errcode");
            if (errcode != 0) {
                throw buildError("钉钉 API 业务失败: errcode=" + errcode
                        + ", errmsg=" + json.getString("errmsg") + ", url=" + safeUrl(url));
            }
            return json;
        } catch (DingtalkApiException e) {
            throw e;
        } catch (Exception e) {
            throw buildError("钉钉 API 调用异常: " + e.getMessage() + ", url=" + safeUrl(url), e);
        }
    }

    /**
     * 钉钉 API 调用失败异常。实现 {@link FarmEventLogged} 标记：错误已在抛出点写入事件日志，
     * 全局异常处理器不再重复记录。
     * <p>
     * message 格式保持 "钉钉 API 业务失败: errcode=X, errmsg=Y, url=..." 不变
     * （DingtalkController 依赖该格式解析 errcode/errmsg）。
     */
    private static final class DingtalkApiException extends RuntimeException implements FarmEventLogged {
        private DingtalkApiException(String message) {
            super(message);
        }

        private DingtalkApiException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** 构造失败异常：先写事件日志，再返回待抛出的异常 */
    private static DingtalkApiException buildError(String msg) {
        emitErrorEvent(msg);
        return new DingtalkApiException(msg);
    }

    /** 构造失败异常（带原始 cause）：先写事件日志，再返回待抛出的异常 */
    private static DingtalkApiException buildError(String msg, Throwable cause) {
        emitErrorEvent(msg);
        return new DingtalkApiException(msg, cause);
    }

    /**
     * 错误信息写入事件日志（异步队列，不阻塞主流程）。
     * 事件写入本身失败（如 DB 故障）时仅打 warn，绝不影响主流程的异常抛出。
     */
    private static void emitErrorEvent(String msg) {
        try {
            Farm2Events.emitError(msg);
        } catch (Throwable e) {
            log.warn("钉钉错误写入事件日志失败：{}", e.toString());
        }
    }

    /**
     * 从新版 v1.0 错误响应体中提取错误信息（字段名可能是 {@code message} 或 {@code code}）
     */
    private static String extractV1Message(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        try {
            JSONObject json = JSON.parseObject(body);
            if (json == null) {
                return body;
            }
            String message = json.getString("message");
            if (message == null || message.isBlank()) {
                message = json.getString("errmsg");
            }
            if (message == null || message.isBlank()) {
                message = json.getString("code");
            }
            return message == null ? "" : message;
        } catch (Exception e) {
            return body;
        }
    }

    /**
     * 去掉 url 的 query 部分（含 access_token 等敏感参数），
     * 避免 token 落入异常 message、logback 与事件日志。
     */
    private static String safeUrl(String url) {
        int idx = url == null ? -1 : url.indexOf('?');
        return idx > 0 ? url.substring(0, idx) : url;
    }

    private DingtalkHttpUtils() {
    }
}
