package org.farm2.external.channel.wecom;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmEventLogged;

import java.util.concurrent.TimeUnit;

/**
 * 企微 HTTP 工具（v0.4.1）
 * <p>
 * 单例 {@link OkHttpClient} 调企微 Open API，统一处理 HTTP 状态码 + 业务 {@code errcode}。
 * 静态工具类，禁止实例化。
 * <p>
 * 错误处理约定：所有失败（HTTP 非 2xx / errcode!=0 / 网络异常）在抛出前写入事件日志
 * （{@link Farm2Events#emitError}），并抛出带 {@link FarmEventLogged} 标记的异常，
 * 全局异常处理器据此不再重复记录。企微调用常发生在定时任务/同步线程中
 * （GlobalExceptionHandler 覆盖不到），故必须在通道入口自行记录。
 *
 * @author wecom-integration 2026-08-29
 */
@Slf4j
public final class WecomHttpUtils {

    /** 单例 OkHttpClient（连接池复用，避免每个请求 new） */
    public static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();

    /**
     * 企微 GET 请求，返回 JSONObject（自动校验 {@code errcode=0}）。
     *
     * @param url 完整 URL（含 {@code access_token} 参数）
     * @return 企微响应 JSON
     * @throws RuntimeException HTTP 失败（status != 2xx）或业务失败（errcode != 0）或网络异常；
     *                          失败信息已同步写入事件日志，异常 message 中 url 已脱敏（去掉 query）
     */
    public static JSONObject get(String url) {
        Request request = new Request.Builder().url(url).get().build();
        try (Response response = CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw buildError("企微 API HTTP 失败: status=" + response.code() + ", url=" + safeUrl(url));
            }
            String body = response.body().string();
            JSONObject json = JSON.parseObject(body);
            int errcode = json.getIntValue("errcode");
            if (errcode != 0) {
                throw buildError("企微 API 业务失败: errcode=" + errcode
                        + ", errmsg=" + json.getString("errmsg") + ", url=" + safeUrl(url));
            }
            return json;
        } catch (WecomApiException e) {
            throw e;
        } catch (Exception e) {
            throw buildError("企微 API 调用异常: " + e.getMessage() + ", url=" + safeUrl(url), e);
        }
    }

    /**
     * 企微 API 调用失败异常。实现 {@link FarmEventLogged} 标记：错误已在抛出点写入事件日志，
     * 全局异常处理器不再重复记录。message 格式保持 "企微 API 业务失败: errcode=X, errmsg=Y, url=..."
     * 不变（WecomController 依赖该格式解析 errcode/errmsg）。
     */
    private static final class WecomApiException extends RuntimeException implements FarmEventLogged {
        private WecomApiException(String message) {
            super(message);
        }

        private WecomApiException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** 构造失败异常：先写事件日志，再返回待抛出的异常 */
    private static WecomApiException buildError(String msg) {
        emitErrorEvent(msg);
        return new WecomApiException(msg);
    }

    /** 构造失败异常（带原始 cause）：先写事件日志，再返回待抛出的异常 */
    private static WecomApiException buildError(String msg, Throwable cause) {
        emitErrorEvent(msg);
        return new WecomApiException(msg, cause);
    }

    /**
     * 错误信息写入事件日志（异步队列，不阻塞主流程）。
     * 事件写入本身失败（如 DB 故障）时仅打 warn，绝不影响主流程的异常抛出。
     */
    private static void emitErrorEvent(String msg) {
        try {
            Farm2Events.emitError(msg);
        } catch (Throwable e) {
            log.warn("企微错误写入事件日志失败：{}", e.toString());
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

    private WecomHttpUtils() {
    }
}
