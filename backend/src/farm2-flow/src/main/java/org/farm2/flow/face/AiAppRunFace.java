package org.farm2.flow.face;

import java.util.Map;

/**
 * 工作流 AI 节点的 AI 能力 SPI（M4.4）。
 *
 * <p>接口定义在 farm2-flow、实现在 farm2-service（内部调 farm2-ai 的同步入口），
 * 使 farm2-flow 对 farm2-ai 保持编译期零依赖；引擎以
 * {@code @Autowired(required = false)} 注入，AI 能力缺席时不阻断 flow 独立测试，
 * 运行到 AI 节点按"能力缺席"降级为节点失败。
 *
 * @author SPL
 */
public interface AiAppRunFace {

    /**
     * 同步执行智能应用（无头：不建立 SSE），整体限时。
     *
     * @param appKey         智能应用 key（NodeParas.appId）
     * @param slotInputs     AI 应用侧槽位输入（key 为槽位枚举名 MSG_FROM_USER/BG_INFO_FROM_USER）；可空
     * @param timeoutSeconds 整体超时（秒）
     */
    AiNodeResult runApp(String appKey, Map<String, String> slotInputs, long timeoutSeconds);

    /**
     * 简单问答：直接调用模型客户端，不经过智能应用编排，整体限时。
     *
     * @param llmClientId    模型客户端 ID（或 AUTO）
     * @param sysPrompt      系统提示词（可空）
     * @param userPrompt     用户提示词（必填）
     * @param timeoutSeconds 整体超时（秒）
     */
    AiNodeResult runChat(String llmClientId, String sysPrompt, String userPrompt, long timeoutSeconds);

    /**
     * 智能应用是否存在（发布校验用）。
     *
     * @param appKey 智能应用 key
     */
    boolean appExists(String appKey);
}
