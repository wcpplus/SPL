package org.farm2.aiflow.controller;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.enums.AiAppMsgTypeEnum;
import org.farm2.aiflow.app.enums.AiAppKeyIdEnums;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.utils.AiAppRunnerUtils;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.service.AiflowAppServiceInter;
import org.farm2.aiflow.service.FarmAiAppRunnerInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmAccessLimitException;
import org.farm2.base.utils.FarmAccessLimitUtils;
import com.farm2.llm.client.exceptions.CloseTalkException;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/aiAppRunner")
@Slf4j
public class AiflowRunnerController {

    @Autowired
    FarmAiAppRunnerInter farmAiAppRunnerImpl;
    @Autowired
    private AiflowAppServiceInter aiflowAppServiceImpl;
    /**
     * 对话运行线程池（有界队列，集中在 AiExecutorConfig 管理；满时拒绝并提示"系统繁忙"）
     */
    @Autowired
    @Qualifier("aiTalkExecutor")
    private ThreadPoolExecutor executorService;

    /**
     * 加载知识内容(用于编辑知识)
     *
     * @param msg 对话消息
     * @return
     */
    @PostMapping("/creattalk")
    public FarmResponseResult creattalk(@RequestBody AiMsgDto msg) {
        AiflowApp app = aiflowAppServiceImpl.getAbleAppByKey(StringUtils.isBlank(msg.getCommandMode()) ?
                msg.getAiFlowAppKey() : msg.getCommandMode());
        if (app == null && StringUtils.isBlank(msg.getLogLevel())) {
            throw new RuntimeException("无效应用：" + msg.getCommandMode());
        }
        AiAppRunnerContext context = AiAppRunnerUtils.getAiAppRunnerContext(msg);
        farmAiAppRunnerImpl.loadContext(context, msg);
        Farm2Events.builder(F2EObjectT.AI, context.getId(), F2EActionT.RUN).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Map.of("id", context.getId()));
    }

    @GetMapping("/stream")
    public SseEmitter stream(@RequestParam String id) {
        try {
            //属主校验必须先于 getContent 的"一次性消费"：否则非本人的探测请求会把他人会话
            //从待接入缓存中消费掉，导致属主本人随后无法接入（拒绝服务）。
            //这里只做只读窥探做校验，真正的消费（含限流检查）仍由 getContent 完成。
            AiAppRunnerContext peek = FarmCaches.getInstance().getCacheData(id, FarmCacheKeys.AI_APP_CONTEXT);
            if (peek == null) {
                throw new RuntimeException("会话已过期或不存在，请重新发起请求");
            }
            if (!isOwnerOrAnonymousSession(peek)) {
                log.warn("拒绝接入非本人 AI 会话：id={}", id);
                return FarmAccessLimitUtils.getErrorEmitter(new RuntimeException("无权访问该会话"));
            }
            //加载历史消息（一次性消费：从待接入缓存移入历史缓存，并做限流检查）
            AiAppRunnerContext context = AiAppRunnerContext.getContent(id);
            context.initSseEmitter(60L * 5);
            //启动一个线程，执行对话（线程池满时给出明确提示，而不是无限排队）
            try {
                executorService.submit(() -> {
                    try {
                        //传递当前用户信息
                        FarmUserContextLoader.put(context.getCurrentUser());

                        farmAiAppRunnerImpl.run(context);

                    } catch (CloseTalkException e) {
                        // 客户端中途断开 SSE（关闭/跳转/停止生成）导致连接关闭，属正常现象，
                        // 不记“AI处理异常”日志，也不向已断开的连接发消息。
                        log.debug("客户端中止 AI 流（正常）：{}", e.getMessage());
                    } catch (Exception e) {
                        context.log("AI处理异常", e.getMessage() + Arrays.stream(e.getStackTrace()).map(StackTraceElement::toString).collect(Collectors.joining(",\n")), AiAppLogEnums.Warn);
                        try {
                            context.sendToClientMsg("遇到一个问题，已生成日志！", AiAppMsgTypeEnum.SYS_MSG);
                        } catch (Exception closeException) {
                            log.warn("关闭AI流时发生异常: " + closeException.getMessage());
                        }
                        return; // 发生异常后直接返回，结束线程
                    } finally {
                        context.close();
                        // 池化线程归还前清理 ThreadLocal 用户，防下一个复用该线程的任务看到陈旧用户
                        org.springframework.security.core.context.SecurityContextHolder.clearContext();
                    }
                });
            } catch (RejectedExecutionException e) {
                // 线程池/队列已满：告知用户重试，并释放本次会话（取消登记、关闭 emitter）
                log.warn("AI 对话线程池已满，拒绝请求：id={}", id);
                context.close();
                return FarmAccessLimitUtils.getErrorEmitter(new RuntimeException("系统繁忙，请稍后重试"));
            }
            return context.getEmitter();
        } catch (FarmAccessLimitException e) {
            return FarmAccessLimitUtils.getErrorEmitter(e);
        }
    }

    /**
     * 停止正在进行的模型生成。
     *
     * <p>前端点“停止”按钮时调用：按 id 找到正在运行的上下文，触发其
     * {@link AiAppRunnerContext#cancel()}，各模型客户端注册在 CancellationToken 上的回调会
     * 立即关闭到模型的 HTTP 连接（OkHttp Call.cancel 等），模型停止生成、停止消耗 token。
     * 方法本身立即返回（不等待 run 线程收尾）；run 线程随后因 CancelledException 退出并 complete emitter。
     *
     * <p>找不到运行中的上下文（已结束/过期/非法 id）时返回 {@code found=false}，不报错——
     * 停止是幂等操作，重复点击或 run 恰好在点击瞬间结束都属正常。
     *
     * @param body 请求体，含 {@code id}（/creattalk 返回的运行 id）
     */
    @PostMapping("/stop")
    public FarmResponseResult stop(@RequestBody Map<String, String> body) {
        String id = body == null ? null : body.get("id");
        if (StringUtils.isBlank(id)) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "缺少参数 id");
        }
        AiAppRunnerContext context = AiAppRunnerContext.getActiveRun(id);
        if (context == null) {
            log.debug("停止 AI 生成：未找到运行中的上下文 id={}（可能已结束）", id);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Map.of("found", false));
        }
        //属主校验：登录用户创建的会话只允许本人停止；非本人时按"未找到"应答，不泄露会话存在性
        if (!isOwnerOrAnonymousSession(context)) {
            log.warn("拒绝停止非本人 AI 会话：id={}", id);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Map.of("found", false));
        }
        log.debug("停止 AI 生成：id={}", id);
        context.cancel();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Map.of("found", true));
    }

    /**
     * 会话属主校验（可用性优先的保守策略）：
     * <ul>
     *     <li>会话由登录用户创建 → 要求当前请求者已登录且为同一用户；</li>
     *     <li>会话由匿名访客创建（门户未登录场景）→ 放行，安全性依赖运行 id 为不可枚举的 UUID32。</li>
     * </ul>
     * 门户接口当前为 permitAll（匿名可用 AI 对话是产品决策），本方法在不破坏匿名场景的前提下
     * 堵住"凭 id 劫持/干扰登录用户会话"的缺口；后续若收紧为全登录态，仅需调整 SecurityConfig。
     */
    private boolean isOwnerOrAnonymousSession(AiAppRunnerContext context) {
        FarmUserContext owner = context.getCurrentUser();
        if (owner == null) {
            return true;
        }
        FarmUserContext requester = FarmUserContextLoader.getCurrentUser();
        return requester != null && owner.getLoginname().equals(requester.getLoginname());
    }


    @PostMapping("/allApp")
    public FarmResponseResult allApp(@RequestBody AiMsgDto msg) {
        List<AiflowApp> apps = aiflowAppServiceImpl.getAiflowApps(DataQuery.getInstance()
                .addRule(new DBRule("STATE", 1, "=")).setPageSize(50));
        Set<String> sysKeys = Set.of("APP_TASK_REPORT", "APP_WTS_SUBJECT_CREATE",  "APP_FORM_KNOWTAG", "APP_FORM_COMPLETE", "APP_FORM_KNOWTYPE", "APP_PERF_INTERVIEW");
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, apps.stream().
                filter(app ->
                        !sysKeys.contains(app.getKeyid()) || app.getKeyid().equals(msg.getAiFlowAppKey())
                ).sorted((o1, o2) -> o1.getSortcode() - o2.getSortcode()).toList());
    }
}
