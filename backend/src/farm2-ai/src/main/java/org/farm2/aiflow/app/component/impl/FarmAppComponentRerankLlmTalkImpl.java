package org.farm2.aiflow.app.component.impl;

import com.alibaba.fastjson2.JSON;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import lombok.extern.slf4j.Slf4j;
import org.farm2.aiflow.app.component.enums.AiAppMsgTypeEnum;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.component.inter.FarmAppComponentInter;
import org.farm2.aiflow.app.component.utils.AppComponentAiClients;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.model.SkcChunkIndexDoc;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.app.utils.AiAppRunnerUtils;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.utils.AiSyncMsgHandle;
import org.farm2.llm.utils.AiSyncUtils;
import org.farm2.tools.json.FarmJsons;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 智能对话
 * <p>
 * 基于 LLM 的 Listwise Rerank 组件：取前 N 条候选材料，让 LLM 按相关性排序并输出 ID 列表。
 * <p>
 * 关键设计（保证可用性，避免一次解析失败就清空所有材料）：
 * <ol>
 *   <li>JSON 解析失败时返回空列表，由上层决定如何处理；</li>
 *   <li>解析失败 / 返回空 / 返回的 ID 全部不匹配候选时，<b>不再清空材料</b>，改为保留输入前 N 条
 *       （按原始召回顺序），保证下游 LLM 至少有材料可用；</li>
 *   <li>默认输入/输出从 10/5 提到 30/10，覆盖更多候选；</li>
 *   <li>支持纯本地 LLM（Ollama 等），不引入新模型依赖。</li>
 * </ol>
 *
 * <p><b>注意：</b>此实现是工程上的"轻量级 Rerank"，不替代专用 Rerank 模型。
 * 对于召回质量要求极高的场景，建议后续接入 bge-reranker / jina-rerank 等专用模型，
 * 本类可作为 Rerank 不可用时的兜底路径。
 */
@Slf4j
public class FarmAppComponentRerankLlmTalkImpl implements FarmAppComponentInter {
    /** 处理材料最大数量默认值。提高以覆盖更多候选（主流 Listwise Rerank 一般 30-50）。 */
    private static final int DEFAULT_INPUT_SIZE = 30;
    /** 单次输入上限。超过此值受 LLM 上下文限制，需截断。 */
    private static final int MAX_INPUT_SIZE = 100;
    /** 返回材料最大数量默认值。 */
    private static final int DEFAULT_OUTPUT_SIZE = 10;
    /** 单次返回上限。 */
    private static final int MAX_OUTPUT_SIZE = 30;

    @Override
    public String getTitle() {
        return "模型生成-优化材料";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-LLMTALK-RERANK";
    }

    @Override
    public String getDescription() {
        return "通过模型优化筛选召回材料";
    }

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        try {
            context.log(getTitle(), "---组件开始---", AiAppLogEnums.Debug);
            String llmClientId = (String) params.get("llm_client_id");
            Integer inputSizeParam = (Integer) params.get("quote_input_size");
            Integer outPutSizeParam = (Integer) params.get("quote_output_size");
            String prompt = (String) params.get("prompt");
            String sysPrompt = (String) params.get("sys_prompt");
            if (llmClientId == null || llmClientId.trim().isEmpty()) {
                throw new IllegalArgumentException("参数 'llm_client_id' 不能为空");
            }
            if (prompt == null || prompt.trim().isEmpty()) {
                throw new IllegalArgumentException("参数 'prompt' 不能为空");
            }
            // 输入/输出数量：参数缺省或非法走默认值，超过硬上限走硬上限
            int inputSize = (inputSizeParam != null && inputSizeParam > 0)
                    ? Math.min(inputSizeParam, MAX_INPUT_SIZE)
                    : DEFAULT_INPUT_SIZE;
            int outPutSize = (outPutSizeParam != null && outPutSizeParam > 0)
                    ? Math.min(outPutSizeParam, MAX_OUTPUT_SIZE)
                    : DEFAULT_OUTPUT_SIZE;

            // 全部材料
            List<SkcChunkIndexDoc> fullList = context.getParaQuoteDocs(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey());
            if (fullList == null || fullList.isEmpty()) {
                context.setParas(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey(), List.of());
                context.setNodeSummary("优化材料：候选 0 条，返回 0 条");
                context.log(getTitle(), "---组件结束（无输入文档）---", AiAppLogEnums.Info);
                return;
            }
            // 需要处理的菜单（备选材料）
            List<SkcChunkIndexDoc> subList = fullList.subList(0, Math.min(inputSize, fullList.size()));
            context.setParas(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey(), subList);
            Farm2LlmClientInter client = AppComponentAiClients.getTalkClient(llmClientId, context);
            if (client == null) {
                throw new IllegalStateException("无法创建 LLM 调用客户端（可能配置无效），ID: " + llmClientId);
            }
            // 加载参数
            prompt = AppComponentUtils.insertParas(prompt, context);
            sysPrompt = AppComponentUtils.insertParas(sysPrompt != null ? sysPrompt : "", context);
            context.log("prompt", prompt, AiAppLogEnums.Debug);
            context.log("sysPrompt", sysPrompt, AiAppLogEnums.Debug);
            String indexKey =
                    AiSyncUtils.sendMsgSync(client,
                            AiAppRunnerUtils.trimPromptToFitContext(new AiTextPrompt(prompt, sysPrompt, LlmCommandModelEnum.NONE), client.getTokenSize())
                            , 120, new AiSyncMsgHandle() {
                                @Override
                                public void handle(String msg) {
                                }
                            }, context.getCancellationToken());
            context.log(getTitle() + "返回", indexKey, AiAppLogEnums.Debug);
            // 用模型返回的 id 筛选材料；解析失败 / 全部不匹配时由 getRerankDocs 内部兜底保留输入前 N 条
            List<SkcChunkIndexDoc> backList = getRerankDocs(indexKey, fullList, outPutSize);
            int finalSize = Math.min(outPutSize, backList.size());
            context.setParas(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey(),
                    finalSize > 0 ? backList.subList(0, finalSize) : List.of());
            context.setNodeSummary("优化材料：候选 " + fullList.size() + " 条，返回 " + finalSize + " 条");
            context.log(getTitle(), "优化完成：候选材料" + fullList.size() + "条，本次返回" + finalSize + "条", AiAppLogEnums.Info);
            context.sendToClientMsg("有效材料" + backList.size() + "条", AiAppMsgTypeEnum.SYS_MSG);
            context.sendToClientMsg(AiAppMsgTypeEnum.SYS_BR);
            context.log(
                    "优化结果详情",
                    backList.stream().map(SkcChunkIndexDoc::getTitle).collect(Collectors.joining("\n")),
                    AiAppLogEnums.Debug
            );
            context.log(getTitle(), "---组件结束---", AiAppLogEnums.Debug);

        } catch (Exception e) {
            if (AppComponentUtils.isClientAbort(e)) {
                // 客户端已断开（关闭/跳转/停止）：正常路径，不打 ERROR 也不再向死连接发失败消息
                log.debug("客户端中止重排对话流（正常）：{}", e.getMessage());
                return;
            }
            // === 统一异常处理：记录并告知前端后上抛，由引擎统一标记节点失败并结束流程（组件不再直接关闭连接）===
            context.log(getModelKey(), e.getMessage(), AiAppLogEnums.Error);
            context.sendToClientMsg("智能组件执行失败:" + getModelKey(), AiAppMsgTypeEnum.SYS_MSG);
            throw new RuntimeException("智能组件执行失败:" + getModelKey() + "：" + e.getMessage(), e);
        }
    }

    /**
     * 解析 LLM 返回内容得到 ID 列表（按 LLM 认为的相关性顺序）。
     * <p>
     * 解析失败时返回空列表，由 {@link #getRerankDocs} 走兜底逻辑（不抛异常到 run，避免单次解析失败导致整次 RAG 归零）。
     * <p>
     * 解析策略：
     * <ul>
     *   <li>先尝试剥离 {@code ```json ... ```} 代码块包裹；</li>
     *   <li>用 fastjson2 解析为 String 列表；</li>
     *   <li>去 null、去空白、去重、trim。</li>
     * </ul>
     */
    private List<String> parseIds(String indexKey) {
        if (indexKey == null || indexKey.trim().isEmpty()) {
            log.warn("Rerank LLM 返回为空");
            return List.of();
        }
        try {
            String json = extractJsonArray(indexKey);
            if (json == null) {
                log.warn("Rerank 响应中未找到 JSON 数组: {}",
                        indexKey.substring(0, Math.min(100, indexKey.length())));
                return List.of();
            }
            List<String> ids = JSON.parseArray(json, String.class).stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .distinct()
                    .collect(Collectors.toList());
            if (ids.isEmpty()) {
                log.warn("Rerank 解析得到空 ID 列表");
            } else {
                log.debug("Rerank 解析成功，得到 {} 个 ID", ids.size());
            }
            return ids;
        } catch (Exception e) {
            log.warn("Rerank JSON 解析失败: {}, 原文: {}", e.getMessage(),
                    indexKey.substring(0, Math.min(200, indexKey.length())));
            return List.of();
        }
    }

    /**
     * 从 LLM 响应文本中提取 JSON 数组部分。支持 {@code ```json ... ```} / {@code ``` ... ```} 代码块包裹。
     */
    private String extractJsonArray(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        // 优先剥离 ```json / ``` 代码块包裹，避免 ``` 内的 [ ] 干扰位置判断
        String stripped = text.trim();
        if (stripped.startsWith("```")) {
            int firstNewline = stripped.indexOf('\n');
            int lastFence = stripped.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                stripped = stripped.substring(firstNewline + 1, lastFence).trim();
            }
        }
        int startIndex = stripped.indexOf('[');
        int endIndex = stripped.lastIndexOf(']');
        if (startIndex >= 0 && endIndex > startIndex) {
            return stripped.substring(startIndex, endIndex + 1);
        }
        return null;
    }

    /**
     * 从 LLM 返回的 ID 列表中召回对应材料，并按 LLM 顺序排序。
     * <p>
     * 关键兜底：当 LLM 解析失败、返回空、或返回的 ID 全部不匹配候选时，<b>不再清空材料</b>，
     * 而是保留输入前 {@code fallbackSize} 条（按原始召回顺序），保证下游 LLM 至少有材料可用，
     * 避免在无参考材料时出现幻觉。
     */
    private List<SkcChunkIndexDoc> getRerankDocs(String indexKey, List<SkcChunkIndexDoc> fullList, int fallbackSize) {
        if (fullList == null || fullList.isEmpty()) {
            return List.of();
        }
        // 构建 doc map：id 与 appId 都作为 key，兼容 LLM 两种返回风格
        Map<String, SkcChunkIndexDoc> docMap = new LinkedHashMap<>();
        for (SkcChunkIndexDoc doc : fullList) {
            if (doc.getId() != null && !doc.getId().isEmpty()) {
                docMap.putIfAbsent(doc.getId(), doc);
            }
            if (doc.getAppId() != null && !doc.getAppId().isEmpty()) {
                docMap.putIfAbsent(doc.getAppId(), doc);
            }
        }
        // 1. 尝试按 LLM 返回顺序重组材料
        List<String> ids = parseIds(indexKey);
        if (!ids.isEmpty()) {
            List<SkcChunkIndexDoc> matched = new ArrayList<>();
            int unmatched = 0;
            for (String id : ids) {
                SkcChunkIndexDoc doc = docMap.get(id);
                if (doc == null) {
                    unmatched++;
                    continue;
                }
                // 同一 appId 下的多个切片只保留第一个，避免单篇知识塞满 top N
                if (matched.stream().noneMatch(item -> isSameApp(item, doc))) {
                    matched.add(doc);
                }
            }
            if (!matched.isEmpty()) {
                log.info("Rerank 命中：LLM 返回 {} 个 ID，匹配 {} 条，未匹配 {} 条",
                        ids.size(), matched.size(), unmatched);
                return matched;
            }
            log.warn("Rerank 返回的 {} 个 ID 全部未匹配候选材料，触发兜底", ids.size());
        }
        // 2. 兜底：保留输入前 N 条（按原始召回顺序），不再清空
        int n = Math.min(fallbackSize, fullList.size());
        log.warn("Rerank 触发兜底，保留输入前 {} 条（按原始召回顺序）", n);
        return new ArrayList<>(fullList.subList(0, n));
    }

    private boolean isSameApp(SkcChunkIndexDoc left, SkcChunkIndexDoc right) {
        String leftId = left.getAppId() == null ? left.getId() : left.getAppId();
        String rightId = right.getAppId() == null ? right.getId() : right.getAppId();
        return leftId != null && leftId.equals(rightId);
    }

    @Override
    public List<JsonParamFieldModel> getParams() {
        return List.of(
                JsonParamFieldModel.getInstance("llm_client_id", "推理模型客户端 ID", JsonParamFieldType.CHAT_MODEL_LLM, ""),
                JsonParamFieldModel.getInstance("quote_input_size", "处理材料最大数量", JsonParamFieldType.NUMBER, 30),
                JsonParamFieldModel.getInstance("quote_output_size", "返回材料最大数量", JsonParamFieldType.NUMBER, 10),
                JsonParamFieldModel.getInstance("sys_prompt", "系统提示词", JsonParamFieldType.TEXTAREA, """
                        你是专业信息检索专家，任务：根据用户问题，从候选材料片段里筛选相关资料的ID。
                        规则：
                        1. 相关性判定：通过材料标题和正文判断候选材料与用户检索内容的关联性；给标题更高的权重；
                        2. 最终只输出标准JSON数组，无多余文字、注释、说明，格式示例：["ID1","ID2"]；
                        3. 只能使用给出的候选材料内ID，禁止编造、禁止补充额外内容。
                        4. 最重要的是把相关的性高材料排在前面。
                        5. 如果所有候选材料都不相关，输出空数组 []，不要尝试编造 ID。
                        6. 严格使用候选材料中的 ID 字面值（区分大小写），不要做任何修改或简化。
                        """),
                JsonParamFieldModel.getInstance("prompt", "用户提示词", JsonParamFieldType.TEXTAREA, """
                        【任务】从【候选材料列表】中筛选与【用户问题】相关的资料ID。

                        【用户问题】
                         {{{MSG_FROM_USER}}}

                        【候选材料列表】
                             {{{DOCS_CONTEXT_SYS}}}

                        【输出要求】
                        - 严格输出 JSON 数组：["ID1","ID2"]
                        - 按相关性从高到低排序
                        - 只使用候选材料中出现的 ID
                        - 全部不相关时返回 []
                        """, AiAppValsEnum.getHelpText())
        );
    }
}
