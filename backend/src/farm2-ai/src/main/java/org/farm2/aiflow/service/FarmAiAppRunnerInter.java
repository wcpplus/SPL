package org.farm2.aiflow.service;

import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.model.AiAppRunResult;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.llm.dto.AiMsgDto;

import java.util.Map;

public interface FarmAiAppRunnerInter {
    /**
     * 执行AI智能应用流程
     *
     * @param context
     */
    public void run(AiAppRunnerContext context);

    /**
     * 同步执行智能应用（无头：不建立 SSE），返回最终文本与最后一次模型调用 IO。
     *
     * <p>整体限时 timeoutSeconds，超时取消模型生成并抛异常；供工作流 AI 节点等程序式调用。
     *
     * @param appKey         智能应用 key
     * @param slotInputs     AI 应用侧槽位输入（key 为槽位枚举名，如 MSG_FROM_USER）；可空
     * @param timeoutSeconds 整体超时（秒），须为正数
     */
    public AiAppRunResult runSync(String appKey, Map<String, String> slotInputs, long timeoutSeconds);


    /**
     * 加载用户配置参数到上下文中
     *
     * @param context
     * @param msg
     */
    public void loadContext(AiAppRunnerContext context, AiMsgDto msg);
}
