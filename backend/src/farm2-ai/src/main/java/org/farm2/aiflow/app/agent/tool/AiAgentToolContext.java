package org.farm2.aiflow.app.agent.tool;

import lombok.Getter;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.base.domain.FarmUserContext;

/**
 * Agent 工具执行上下文。
 *
 * <p>工具在 Agent 组件 run() 所在 runner 线程执行（runner 线程在请求入口已 put 当前用户，
 * ThreadLocal 权限链路天然继承）；本对象额外显式携带，供工具不依赖 ThreadLocal 的口径判断
 * 与 M2 权限双层防护（visibleTo + execute 内二次校验）使用。
 */
@Getter
public class AiAgentToolContext {

    /** 当前登录用户（门户/控制台场景非空；无登录态的调用链可能为空，工具须自行判空） */
    private final FarmUserContext currentUser;

    /** 运行上下文（写日志、取消信号、SSE 推送） */
    private final AiAppRunnerContext runnerContext;

    /**
     * 请求级属性缓存：Agent 组件在 runToolLoop 全程复用同一 context 实例，
     * 一轮对话内多次工具调用可经此共享快照（如 M2 权限视野，避免重复解析 SQL）。
     * 键由使用方自定义（建议 类名+用途 常量），值自行判型。
     */
    private final java.util.concurrent.ConcurrentHashMap<String, Object> attributes =
            new java.util.concurrent.ConcurrentHashMap<>();

    public AiAgentToolContext(FarmUserContext currentUser, AiAppRunnerContext runnerContext) {
        this.currentUser = currentUser;
        this.runnerContext = runnerContext;
    }

    public Object getAttribute(String key) {
        return attributes.get(key);
    }

    public void setAttribute(String key, Object value) {
        attributes.put(key, value);
    }
}
