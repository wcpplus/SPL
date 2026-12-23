package org.farm2.main.exceptions.handle;

import com.farm2.llm.client.exceptions.AiProcessingInterruptedException;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmEventLogged;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 异常处理
 * 处理系统非安全异常（security中的异常此处不做处理）
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /**
     * 处理 SSE/异步请求超时异常
     * SSE 接口超时时 Content-Type 已是 text/event-stream，无法写入 JSON，直接忽略即可
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public void handleAsyncRequestTimeoutException(AsyncRequestTimeoutException ex, HttpServletResponse response) {
        // SSE 连接超时属于正常现象，不记录错误日志，直接忽略
        log.debug("SSE/异步请求超时（正常关闭）");
    }

    /**
     * 处理业务校验异常（FarmAppException）。
     * <p>
     * 这类异常代表用户操作层面的错误（重复数据、参数非法、状态不允许等），不是服务端故障。
     * 走默认 {@link #handleRuntimeException} 会被 {@code log.error} 记成完整堆栈，淹没真正有用的 ERROR。
     * 降为 warn 且不打堆栈：用户操作错误应被运营/产品关注（如果某用户反复触发可能意味着 UX 有问题），
     * 但不应触发系统告警；消息原样透传给前端。
     */
    @ExceptionHandler(FarmAppException.class)
    public FarmResponseResult<Object> handleFarmAppException(FarmAppException ex) {
        //返回前端的文案不拼操作人（同 handleRuntimeException 口径）；操作人只进日志
        String msg = I18n.msg(ex.getMessage());
        String currentUserKey = FarmUserContextLoader.getCurrentUserKey();
        log.warn("业务校验：{}{}", msg, currentUserKey == null ? "" : ":" + currentUserKey);
        return new FarmResponseResult<Object>(FarmResponseCode.ERROR, msg);
    }

    /**
     * 405：HTTP 方法不被支持。
     * <p>
     * 几乎 100% 由客户端写错方法（GET 写成 POST、爬虫/扫描器探测）触发，不是服务端问题。
     * 走兜底 {@link #handleException} 会被 {@code log.error} 记录成完整堆栈，淹没真正有用的 ERROR。
     * 降为 debug + 返回标准 JSON，前端按 code=0 处理。
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public FarmResponseResult<Object> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        log.debug("HTTP 方法不被支持（客户端写错或探测）：method={}, supported={}",
                ex.getMethod(), ex.getSupportedHttpMethods());
        return new FarmResponseResult<Object>(FarmResponseCode.ERROR,
                "HTTP " + ex.getMethod() + " 不被支持；允许的方法：" + ex.getSupportedHttpMethods());
    }

    /**
     * 415：请求的 Content-Type / Accept 不被支持。
     * <p>
     * 客户端发错了 Content-Type（如把 JSON 写成 form），或 Accept 与服务端不匹配。也不是服务端问题。
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public FarmResponseResult<Object> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        log.debug("媒体类型不被支持（客户端写错或探测）：{}", ex.getMessage());
        return new FarmResponseResult<Object>(FarmResponseCode.ERROR,
                "Content-Type 或 Accept 不被支持：" + ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public FarmResponseResult<Object> handleException(Exception ex, WebRequest request, HttpServletResponse response) {
        if (isSseResponse(response)) {
            // SSE/异步流的 ERROR dispatch：响应 Content-Type 已是 text/event-stream，
            // 无法写回 JSON body（否则抛 HttpMessageNotWritableException），且流已结束，debug 即可。
            log.debug("SSE 响应异常（正常，不写回 body）：{}", ex.toString());
            return null;
        }
        String msg = I18n.msg(ex.getMessage());
        if (isClientAbort(ex)) {
            // 浏览器/客户端中途断开（跳转、取消、关闭 SSE），非服务端错误，降为 debug 且不打堆栈
            log.debug("客户端中止连接（正常）：{}", ex.toString());
        } else {
            log.error(msg, ex);
            emitErrorEvent(msg, ex);
        }
        return new FarmResponseResult<Object>(FarmResponseCode.ERROR, msg);
    }


    @ExceptionHandler(IOException.class)
    public FarmResponseResult<Object> handleIOException(Exception ex, WebRequest request, HttpServletResponse response) {
        if (isSseResponse(response)) {
            // 见 handleException：SSE 流断开后的 ERROR dispatch，不能写 JSON body，否则触发
            // "Failure in @ExceptionHandler ... No converter for FarmResponseResult with preset Content-Type text/event-stream"
            log.debug("SSE 响应 IO 异常（正常，不写回 body）：{}", ex.toString());
            return null;
        }
        String msg = I18n.msg(ex.getMessage());
        if (isClientAbort(ex)) {
            log.debug("客户端中止连接（正常）：{}", ex.toString());
        } else if (ex instanceof AiProcessingInterruptedException) {
            log.warn(msg);
        } else {
            // log.error(msg, ex);  // 其它 IOException 历史上不打堆栈，保持现状
        }
        return new FarmResponseResult<Object>(FarmResponseCode.ERROR, msg);
    }


    @ExceptionHandler(RuntimeException.class)
    public FarmResponseResult<Object> handleRuntimeException(Exception ex, WebRequest request, HttpServletResponse response) {
        if (isSseResponse(response)) {
            // SSE 流上的运行时异常（含被包装的客户端中止）在 ERROR dispatch 阶段同样无法写 JSON body。
            log.debug("SSE 响应运行时异常（正常，不写回 body）：{}", ex.toString());
            return null;
        }
        //返回前端的文案不拼当前操作人（历史上 msg 末尾拼 ":登录名" 会把内部排查信息暴露给用户，
        //且表单错误要内联到字段下方，拼接后文案冗长）；操作人仅保留在日志 logMsg 中供运维排查
        String msg = I18n.msg(ex.getMessage());
        String currentUserKey = FarmUserContextLoader.getCurrentUserKey();
        String logMsg = msg + (currentUserKey == null ? "" : ":" + currentUserKey);
        if (isClientAbort(ex)) {
            // 被包装成 RuntimeException / NestedServletException 的客户端中止，降为 debug 且不打堆栈
            log.debug("客户端中止连接（正常）：{}", ex.toString());
            return new FarmResponseResult<Object>(FarmResponseCode.ERROR, I18n.msg("连接已中断"));
        }
        if (isOpenApiAuthFailure(ex)) {
            // 开放 API (/api/v1/**) 的认证失败：客户端没带 token、token 过期/无效是常见现象，
            // 不是服务端错误。降为 info 且不打堆栈（否则每次无效请求都刷一长段 filter 链堆栈，污染日志）。
            // 返回内容保持原样（code:0 + 明确提示），不改变对客户端的行为。
            log.info("开放API认证失败：{}", ex.getMessage());
            return new FarmResponseResult<Object>(FarmResponseCode.ERROR, msg);
        }
        if (isLoginAuthFailure(ex)) {
            // 登录/会话类失败（密码错误、账户锁定、ticket/state 异常、网络环境变化等）：
            // 用户操作层面的常见问题，不是服务端故障。每次都打完整 ERROR 堆栈会淹没真正的异常，
            // 降为 warn 且不打堆栈、不写 ERROR 事件（保留消息便于发现暴力破解等异常频次），返回内容保持原样。
            log.warn("登录/会话失败：{}", ex.getMessage());
            return new FarmResponseResult<Object>(FarmResponseCode.ERROR, msg);
        }
        if (msg != null && msg.contains("请求没有足够的权限")) {
            log.error(logMsg, ex.toString());
        } else if (msg != null && msg.contains("com.mysql.cj")) {
            log.error(logMsg, ex);//日志保留原始错误+操作人；返回体用下面脱敏后的通用文案
            msg = "当前数据库操作异常，请通过日志查看具体信息";
        } else if (msg != null && msg.contains("SQLSyntaxErrorException")) {
            log.error(logMsg, ex);
            msg = "当前数据库操作异常，请通过日志查看具体信息";
        } else if (msg != null && msg.contains("违反SQL注入风险约束")) {
            log.error(logMsg, ex.toString());
            msg = "检索中勿使用特殊字符";
        } else {
            log.error(logMsg, ex);
        }
        // 走到 log.error 的分支均为需要运维关注的服务端错误，统一写入事件日志
        emitErrorEvent(msg, ex);
        return new FarmResponseResult<Object>(FarmResponseCode.ERROR, msg);
    }

    /**
     * 将服务端错误写入事件日志（供运维在事件日志页面排查）。
     * <p>
     * 只收录走到 {@code log.error} 的真正服务端错误；客户端中止、SSE 断开、登录失败、
     * 开放 API 认证失败、{@link FarmAppException} 业务校验等高频可预期错误不入库，避免噪音淹没。
     * 已在抛出点记录过的异常（{@link FarmEventLogged} 标记，如企微通道）跳过，避免同一错误重复出现。
     * 事件写入本身失败（如 DB 故障）时仅打 warn，绝不影响异常处理主流程。
     */
    private static void emitErrorEvent(String msg, Throwable ex) {
        try {
            if (isEventLogged(ex)) {
                return;
            }
            // 附异常类名辅助排查（message 可能被改写为通用文案，如数据库异常）
            String note = (msg == null ? "" : msg) + "[" + ex.getClass().getSimpleName() + "]";
            Farm2Events.emitError(note);
        } catch (Throwable e) {
            log.warn("服务端错误写入事件日志失败：{}", e.toString());
        }
    }

    /**
     * 判断异常（含其 cause 链）是否已在抛出点写入事件日志（{@link FarmEventLogged} 标记）。
     */
    private static boolean isEventLogged(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof FarmEventLogged) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断是否为开放 API（/api/v1/**）的认证失败：缺少 Authorization 头、access_token 无效/过期等。
     * <p>
     * 各开放 API 控制器（WebApiV1ChatController、FarmSkcApiUtils.getApiUser 等）在鉴权失败时统一抛
     * RuntimeException，消息以 "Missing or invalid Authorization" 或 "Invalid token:" 开头。
     * 这类失败是客户端问题（漏带 token、token 过期、探测请求），不是服务端错误，不应以 ERROR 打堆栈。
     */
    private static boolean isOpenApiAuthFailure(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String message = t.getMessage();
            if (message != null && (message.startsWith("Missing or invalid Authorization")
                    || message.startsWith("Invalid token:"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断异常（含其 cause 链）是否为登录/会话类失败。
     * <p>
     * 登录相关代码（LoginController、FarmUserDetailsServiceImpl、FarmLoginSafeUtils、FarmActionCheck 等）
     * 统一抛 RuntimeException，本方法按消息关键词识别这些用户可预期失败：
     * 密码错误（{@link FarmPasswordEncoder#MATCHES_FALSEMSG}，统一口径防探测用户是否存在）、
     * 账户被锁定（连续输错触发的 10 分钟锁定）、登录用户状态异常（ticket/state 校验失败）、
     * 目标用户不存在（SSO 票据目标登录名查无此人）、
     * 网络环境改变（环境指纹变化要求重新登录）、登录状态异常（会话失效访问受限操作）。
     * 这类失败是日常高频事件，不是服务端错误，不应以 ERROR 打堆栈、不应写 ERROR 事件。
     */
    private static final String[] LOGIN_AUTH_FAILURE_HINTS = {
            FarmPasswordEncoder.MATCHES_FALSEMSG,
            "该账户被锁定",
            "登录用户状态异常",
            "目标用户不存在",
            "网络环境改变",
            "登录状态异常",
    };

    private static boolean isLoginAuthFailure(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String message = t.getMessage();
            if (message == null) {
                continue;
            }
            for (String hint : LOGIN_AUTH_FAILURE_HINTS) {
                if (message.contains(hint)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 判断当前响应是否已经是 SSE 流（Content-Type=text/event-stream）。
     * <p>
     * SSE 接口在开始 {@code emitter.send} 后响应即已提交，Content-Type 固定为
     * {@code text/event-stream;charset=UTF-8}。此后若发生客户端断开/异步错误，Tomcat 会发起
     * ERROR dispatch，异常处理器若返回 JSON body（FarmResponseResult），Spring 找不到能写入
     * text/event-stream 的 HttpMessageConverter，会抛
     * {@code HttpMessageNotWritableException: No converter for FarmResponseResult with preset Content-Type 'text/event-stream'}，
     * 即日志里的 "Failure in @ExceptionHandler"。命中本方法时处理器必须返回 {@code null}（不写 body）。
     */
    private static boolean isSseResponse(HttpServletResponse response) {
        if (response == null) {
            return false;
        }
        String contentType = response.getContentType();
        return contentType != null && contentType.toLowerCase().startsWith("text/event-stream");
    }

    /**
     * 判断异常（含其 cause 链）是否为客户端中途断开连接。
     * <p>
     * 浏览器跳转/取消、关闭或刷新 SSE 流时，Tomcat 会抛
     * {@code org.apache.catalina.connector.ClientAbortException}，消息形如
     * “你的主机中的软件中止了一个已建立的连接”。这类异常极其常见且不是服务端错误，
     * 不应以 ERROR 打印堆栈。它经常被包成 RuntimeException / NestedServletException，
     * 因此需要递归 cause 链判断。用类名判断而非直接 import，避免对 tomcat-embed-core 产生编译期强依赖。
     */
    private static boolean isClientAbort(Throwable ex) {
        Set<Throwable> seen = new HashSet<>();
        for (Throwable t = ex; t != null && seen.add(t); t = t.getCause()) {
            String className = t.getClass().getName();
            if (className.endsWith(".ClientAbortException")
                    || "org.apache.catalina.connector.ClientAbortException".equals(className)) {
                return true;
            }
            String message = t.getMessage();
            if (message != null && (message.contains("你的主机中的软件中止了一个已建立的连接")
                    || message.contains("Connection reset by peer")
                    || message.contains("Broken pipe"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 处理表单验证事件
     *
     * @param ex
     * @return
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public FarmResponseResult<Object> handleValidException(MethodArgumentNotValidException ex) {
        try {
            List<String> errors = new ArrayList<>();
            ex.getBindingResult().getAllErrors().forEach((error) -> {
                String fieldName = ((FieldError) error).getField();
                String errorMessage = error.getDefaultMessage();
                errors.add(fieldName + I18n.msgByExpression(errorMessage));
            });
            String msg = StringUtils.join(errors, ",");
            log.error(I18n.msg(msg), ex);
            return new FarmResponseResult<Object>(FarmResponseCode.ERROR, I18n.msg(msg));
        } catch (Exception ex2) {
            log.error(I18n.msg(ex2.getMessage()), ex2);
            return new FarmResponseResult<Object>(FarmResponseCode.ERROR, I18n.msg("未知异常"));
        }
    }
}
