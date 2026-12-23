package org.farm2.aiflow.dify.enums;

/**
 * Dify 应用类型。
 * <p>
 * 与 Dify API 的对应关系（详见 docs/requirement/conception/aiflow-dify-node-design.md §6.1）：
 * <ul>
 *   <li>{@link #CHATFLOW}   —— ROLE {base_url}/chat-messages   （streaming / blocking 都支持，本节点走 streaming）</li>
 *   <li>{@link #AGENT}      —— ROLE {base_url}/chat-messages   （<b>Dify 硬约束：仅支持 streaming</b>，blocking 会 400）</li>
 *   <li>{@link #WORKFLOW}   —— ROLE {base_url}/workflows/run   （本节点走 blocking，Workflow 无逐字文本流概念）</li>
 *   <li>{@link #COMPLETION} —— ROLE {base_url}/completion-messages（走 streaming）</li>
 * </ul>
 * <p>
 * <b>关键约束</b>：一个 Dify API Key 只能调用其自身应用类型对应的那一个端点，跨类型调用 Dify 会返回
 * 400（{@code code=not_workflow_app} / {@code not_chat_app} 等）。因此本枚举值必须与用户配置的 Key
 * 严格匹配，节点内不做类型转换或猜测。
 */
public enum DifyAppTypeEnum {
    /** Chatflow / Chat 应用，走 {@code /chat-messages} + streaming。事件流以 {@code event:message} 为增量。 */
    CHATFLOW,
    /**
     * Agent 应用（工具调用型），走 {@code /chat-messages} + streaming。
     * 事件流以 {@code event:agent_message} 为增量；末尾可能出现 {@code event:message}（新 Agent 变体）
     * 或直接跳到 {@code event:message_end}（传统 Agent 变体）；{@code event:agent_thought} 中 {@code tool}
     * 字段非空时携带工具调用信息。详见设计文档 §12.4。
     */
    AGENT,
    /** Workflow 应用，走 {@code /workflows/run} + blocking。响应中 {@code data.status} 必须为 {@code succeeded}。 */
    WORKFLOW,
    /** Completion 应用，走 {@code /completion-messages} + streaming。事件流与 CHATFLOW 相同。 */
    COMPLETION;

    /**
     * 是否走 streaming 模式（本节点内部对 Dify 的调用模式，与流程引擎无关）。
     * <p>WORKFLOW 走 blocking，其余三种都走 streaming。
     */
    public boolean isStreaming() {
        return this != WORKFLOW;
    }
}
