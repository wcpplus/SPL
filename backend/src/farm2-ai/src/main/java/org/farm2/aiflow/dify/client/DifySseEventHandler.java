package org.farm2.aiflow.dify.client;

import java.util.Map;

/**
 * Dify streaming (SSE) 事件回调接口。
 * <p>
 * {@link DifyClient#invokeStreaming} 逐行读取 Dify 返回的 SSE 事件后，按事件类型分派到本接口的方法上。
 * <p>
 * 事件分派规则详见 docs/requirement/conception/aiflow-dify-node-design.md §6.3.1。
 * <p>
 * <b>说明</b>：为兼顾 Agent 场景高频出现的 {@code agent_thought} 事件（实测单次调用可达 1000+ 条），
 * {@link DifyClient} 采用"二级快速路径"：先判 {@code event=agent_thought}，再字符串判 {@code tool} 字段
 * 是否为空 —— 空则回调 {@link #onAgentThoughtSkipped()}（不做完整 JSON 解析）；非空才反序列化并回调
 * {@link #onAgentThought(String, String, String)}。
 */
public interface DifySseEventHandler {

    /**
     * {@code event:message}。Chatflow / Completion 场景的正文增量；Agent 场景末尾快照（应由调用方判定忽略）。
     *
     * @param delta          {@code answer} 字段的增量文本
     * @param conversationId 事件里的 {@code conversation_id}，可能为 null
     */
    default void onMessage(String delta, String conversationId) {
    }

    /**
     * {@code event:agent_message}。Agent 场景的正文增量。
     *
     * @param delta          {@code answer} 字段的增量文本（粒度依 Agent 底层模型而异，可能是段落级也可能是字符级）
     * @param conversationId 事件里的 {@code conversation_id}，可能为 null
     */
    default void onAgentMessage(String delta, String conversationId) {
    }

    /**
     * {@code event:agent_thought}，{@code tool} 为空字符串或缺失时触发。
     * <p>这是纯推理链事件，仅用于计数、不做业务处理。DifyClient 走字符串快速路径不做完整 JSON 解析。
     */
    default void onAgentThoughtSkipped() {
    }

    /**
     * {@code event:agent_thought}，{@code tool} 非空时触发（工具调用事件）。
     * <p>Dify 的同一次工具调用会随 {@code thought} 累积反复推送多次（{@code tool}/{@code toolInput} 不变），
     * 由调用方负责按 {@code (tool, toolInput)} 去重。
     *
     * @param tool        工具名，非空
     * @param toolInput   工具入参（原始字符串，可能是 JSON），可能为空
     * @param observation 工具执行结果，可能为空（工具执行完成前）
     */
    default void onAgentThought(String tool, String toolInput, String observation) {
    }

    /**
     * {@code event:message_end}。流的收尾事件，携带最终 {@code conversation_id} 与 {@code metadata}
     * （含 {@code usage} 中的 token 数与 latency）。
     */
    default void onMessageEnd(String conversationId, Map<String, Object> metadata) {
    }
}
