package org.farm2.aiflow.app.component.impl;

import com.farm2.llm.client.exceptions.CloseTalkException;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import org.apache.commons.lang3.StringUtils;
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
import org.farm2.aiflow.dao.AiflowChunkInfoDao;
import org.farm2.aiflow.domain.AiflowChunkInfo;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.utils.AiSyncMsgHandle;
import org.farm2.llm.utils.AiSyncUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 智能对话 - 上下文补充组件
 * 通过大模型判断当前chunk是否需要补充上下文，如果需要则从数据库加载相邻的chunk
 */
public class FarmAppComponentInjectLlmTalkImpl implements FarmAppComponentInter {
    @Override
    public String getTitle() {
        return "模型生成-补充上下文";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-LLMTALK-INJECT";
    }

    @Override
    public String getDescription() {
        return "通过模型判断哪些切片需要补充上下文，并从数据库加载相邻切片进行补充";
    }

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        try {
            context.log(getTitle(), "---组件开始---", AiAppLogEnums.Debug);

            // 1. 获取参数
            String llmClientId = (String) params.get("llm_client_id");
            Integer maxCheckChunks = (Integer) params.get("max_check_chunks");
            Integer forwardCount = (Integer) params.get("forward_count");
            Integer backwardCount = (Integer) params.get("backward_count");
            String prompt = (String) params.get("prompt");
            String sysPrompt = (String) params.get("sys_prompt");

            // 2. 参数校验
            if (llmClientId == null || llmClientId.trim().isEmpty()) {
                throw new IllegalArgumentException("参数 'llm_client_id' 不能为空");
            }
            if (prompt == null || prompt.trim().isEmpty()) {
                throw new IllegalArgumentException("参数 'prompt' 不能为空");
            }

            // 设置默认值并限制范围
            maxCheckChunks = maxCheckChunks != null && maxCheckChunks > 0 ? Math.min(maxCheckChunks, 50) : 10;
            forwardCount = forwardCount != null && forwardCount > 0 ? Math.min(forwardCount, 10) : 2;
            backwardCount = backwardCount != null && backwardCount > 0 ? Math.min(backwardCount, 10) : 2;

            // 3. 获取当前文档列表
            List<SkcChunkIndexDoc> currentDocs = context.getParaQuoteDocs(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey());
            if (currentDocs == null || currentDocs.isEmpty()) {
                context.setNodeSummary("补充上下文：候选 0 条，补充 0 条");
                context.log(getTitle(), "---组件结束（无输入文档）---", AiAppLogEnums.Info);
                return;
            }

            // 4. 截取需要检查的文档数量
            List<SkcChunkIndexDoc> docsToCheck = currentDocs.subList(0, Math.min(maxCheckChunks, currentDocs.size()));

            context.log(getTitle(), "待检查文档数: " + docsToCheck.size(), AiAppLogEnums.Info);

            // 5. 调用LLM判断哪些chunk需要补充上下文
            List<String> needInjectChunkIds = analyzeChunksNeedInjection(
                    docsToCheck, llmClientId, prompt, sysPrompt, context);

            context.log(getTitle(), "需要补充上下文的chunk IDs: " + needInjectChunkIds, AiAppLogEnums.Info);

            // 6. 如果没有需要补充的，直接返回
            if (needInjectChunkIds.isEmpty()) {
                context.setNodeSummary("补充上下文：检查 " + docsToCheck.size() + " 条，补充 0 条");
                context.sendToClientMsg("无需补充上下文\n", AiAppMsgTypeEnum.SYS_MSG);
                context.sendToClientMsg(AiAppMsgTypeEnum.SYS_BR);
                context.log(getTitle(), "---组件结束（无需补充）---", AiAppLogEnums.Debug);
                return;
            }

            // 7. 从数据库加载相邻的chunks并补充到上下文中
            List<SkcChunkIndexDoc> injectedDocs = loadAdjacentChunks(docsToCheck, needInjectChunkIds,
                    forwardCount, backwardCount, context);

            // 8. 更新上下文中的文档列表（去重并保持顺序）
            List<SkcChunkIndexDoc> mergedDocs = mergeDocsWithInjection(currentDocs, injectedDocs);
            context.setParas(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey(), mergedDocs);
            context.setNodeSummary("补充上下文：检查 " + docsToCheck.size() + " 条，补充 " + injectedDocs.size() + " 条");

            context.sendToClientMsg("已补充 " + injectedDocs.size() + " 条相关上下文", AiAppMsgTypeEnum.SYS_MSG);
            context.sendToClientMsg(AiAppMsgTypeEnum.SYS_BR);
            context.log(getTitle(), "补充后总文档数: " + mergedDocs.size(), AiAppLogEnums.Info);
            context.log(getTitle(), "---组件结束---", AiAppLogEnums.Debug);

        } catch (Exception e) {
            if (isClientAbort(e)) {
                // 前端中途断开 / 用户主动停止：正常路径，不报“智能组件执行失败”
                return;
            }
            // === 统一异常处理：记录并告知前端后上抛，由引擎统一标记节点失败并结束流程（组件不再直接关闭连接）===
            context.log(getModelKey(), "执行失败: " + e.getMessage(), AiAppLogEnums.Error);
            context.sendToClientMsg("智能组件执行失败:" + getModelKey(), AiAppMsgTypeEnum.SYS_MSG);
            throw new RuntimeException("智能组件执行失败:" + getModelKey() + "：" + e.getMessage(), e);
        }
    }

    /** 沿 cause 链识别前端断开：统一委托 {@link AppComponentUtils#isClientAbort}（消除重复实现） */
    private static boolean isClientAbort(Throwable ex) {
        return AppComponentUtils.isClientAbort(ex);
    }

    /**
     * 调用LLM分析哪些chunk需要补充上下文
     */
    private List<String> analyzeChunksNeedInjection(List<SkcChunkIndexDoc> docsToCheck,
                                                    String llmClientId,
                                                    String prompt,
                                                    String sysPrompt,
                                                    AiAppRunnerContext context) {
        try {
            // 构建候选材料列表
            StringBuilder candidatesBuilder = new StringBuilder();
            for (int i = 0; i < docsToCheck.size(); i++) {
                SkcChunkIndexDoc doc = docsToCheck.get(i);
                candidatesBuilder.append("- ")
                        .append(doc.getId())
                        .append(": ")
                        .append(StringUtils.substring(doc.getText(), 0, 200))
                        .append("...\n");
            }

            // 替换提示词中的变量：
            // 1) DOCS_CONTEXT_SYS 必须注入"候选切片列表"（id+摘要），而非上下文中已召回文档的完整渲染，
            //    因此先单独替换掉该占位符；
            // 2) 其余变量（MSG_FROM_USER 及用户配置的任何上下文变量）统一走 AppComponentUtils.insertParas
            prompt = prompt.replace("{{{DOCS_CONTEXT_SYS}}}", candidatesBuilder.toString());
            prompt = AppComponentUtils.insertParas(prompt, context);
            sysPrompt = (sysPrompt != null ? sysPrompt : "").replace("{{{DOCS_CONTEXT_SYS}}}", candidatesBuilder.toString());
            sysPrompt = AppComponentUtils.insertParas(sysPrompt, context);

            context.log("发送给LLM的prompt", prompt, AiAppLogEnums.Debug);

            // 调用LLM
            Farm2LlmClientInter client = AppComponentAiClients.getTalkClient(llmClientId, context);
            if (client == null) {
                throw new IllegalStateException("无法创建 LLM 调用客户端，ID: " + llmClientId);
            }

            String response = AiSyncUtils.sendMsgSync(
                    client,
                    AiAppRunnerUtils.trimPromptToFitContext(
                            new AiTextPrompt(prompt, sysPrompt, LlmCommandModelEnum.NONE),
                            client.getTokenSize()),
                    120,
                    new AiSyncMsgHandle() {
                        @Override
                        public void handle(String msg) {
                        }
                    }, context.getCancellationToken());
            context.log("LLM返回结果", response, AiAppLogEnums.Debug);
            // 解析LLM返回的JSON数组
            return parseChunkIdsFromResponse(response);

        } catch (CloseTalkException e) {
            // 前端断开 / 用户停止：向上抛，不能当成“分析出错返回空列表”（否则会继续后续组件、白跑模型）
            throw e;
        } catch (Exception e) {
            context.log("分析chunk时出错", e.getMessage(), AiAppLogEnums.Error);
            return Collections.emptyList();
        }
    }

    /**
     * 简单解析JSON字符串数组
     */
    private List<String> parseJsonArray(String jsonArray) {
        try {
            // 移除方括号和空格
            String content = jsonArray.trim();
            if (content.startsWith("[")) {
                content = content.substring(1);
            }
            if (content.endsWith("]")) {
                content = content.substring(0, content.length() - 1);
            }

            // 按逗号分割并清理每个元素
            String[] items = content.split(",");
            List<String> result = new ArrayList<>();
            for (String item : items) {
                String trimmed = item.trim();
                // 移除引号
                if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
                    trimmed = trimmed.substring(1, trimmed.length() - 1);
                }
                if (!trimmed.isEmpty()) {
                    result.add(trimmed);
                }
            }
            return result;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /**
     * 从LLM响应中解析chunk IDs
     */
    private List<String> parseChunkIdsFromResponse(String response) {
        try {
            // 清理响应，提取JSON数组
            String cleaned = response.trim();

            // 尝试找到JSON数组
            int startIdx = cleaned.indexOf('[');
            int endIdx = cleaned.lastIndexOf(']');

            if (startIdx >= 0 && endIdx > startIdx) {
                String jsonArray = cleaned.substring(startIdx, endIdx + 1);
                List<String> ids = parseJsonArray(jsonArray);
                // 去除可能的 "id" 前缀
                return ids.stream()
                        .map(id -> id.startsWith("id") ? id.substring(2) : id)
                        .collect(Collectors.toList());
            }

            return Collections.emptyList();
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /**
     * 从数据库加载指定chunk的相邻chunks
     */
    private List<SkcChunkIndexDoc> loadAdjacentChunks(List<SkcChunkIndexDoc> currentDocs,
                                                      List<String> needInjectChunkIds,
                                                      Integer forwardCount,
                                                      Integer backwardCount,
                                                      AiAppRunnerContext context) {
        List<SkcChunkIndexDoc> injectedDocs = new ArrayList<>();
        AiflowChunkInfoDao chunkInfoDao = (AiflowChunkInfoDao) Farm2BeanFactory.getBean(AiflowChunkInfoDao.class);

        // 建立当前文档ID到文档的映射
        Map<String, SkcChunkIndexDoc> docMap = currentDocs.stream()
                .collect(Collectors.toMap(SkcChunkIndexDoc::getId, doc -> doc, (a, b) -> a));

        Set<String> addedIds = new HashSet<>();

        for (String chunkId : needInjectChunkIds) {
            try {
                SkcChunkIndexDoc targetDoc = null;
                Integer currentPartNo = null;
                String appId = null;
                String fileId = null;

                // 首先尝试从当前文档列表中查找
                if (docMap.containsKey(chunkId)) {
                    targetDoc = docMap.get(chunkId);
                    // 从SkcChunkIndexDoc中获取信息（需要通过其他方式获取partno）
                    // 如果SkcChunkIndexDoc中没有partno，则需要从数据库查询
                    context.log("在当前文档列表中找到chunk", "ID: " + chunkId, AiAppLogEnums.Debug);
                }

                // 从数据库查询该chunk的完整信息（获取partno等字段）
                AiflowChunkInfo currentChunk = chunkInfoDao.findById(chunkId);
                if (currentChunk == null) {
                    context.log("数据库中未找到chunk，跳过", "ID: " + chunkId, AiAppLogEnums.Debug);
                    continue;
                }

                appId = currentChunk.getAppid();
                fileId = currentChunk.getFileid();
                currentPartNo = currentChunk.getPartno();

                // 计算需要加载的相邻chunk的partno范围
                int startPartNo = Math.max(1, currentPartNo - backwardCount);
                int endPartNo = currentPartNo + forwardCount;

                context.log("加载相邻chunks",
                        String.format("当前chunk partno=%d, 加载范围[%d, %d]",
                                currentPartNo, startPartNo, endPartNo),
                        AiAppLogEnums.Debug);

                // 查询相邻的chunks
                List<AiflowChunkInfo> adjacentChunks = chunkInfoDao.find(
                        DBRuleList.getInstance()
                                .add(new DBRule("APPID", appId, "="))
                                .add(new DBRule("FILEID", fileId, "="))
                                .add(new DBRule("PARTNO", startPartNo, ">="))
                                .add(new DBRule("PARTNO", endPartNo, "<="))
                                .toList());

                context.log("查询到的相邻chunks数量", String.valueOf(adjacentChunks.size()), AiAppLogEnums.Debug);

                // 转换为SkcChunkIndexDoc并添加到结果中
                for (AiflowChunkInfo chunk : adjacentChunks) {
                    // 跳过已经存在的chunk
                    if (addedIds.contains(chunk.getId()) || docMap.containsKey(chunk.getId())) {
                        context.log("跳过已存在的chunk", "ID: " + chunk.getId(), AiAppLogEnums.Debug);
                        continue;
                    }

                    SkcChunkIndexDoc doc = convertToIndexDoc(chunk);
                    injectedDocs.add(doc);
                    addedIds.add(chunk.getId());
                    context.log("添加新chunk", "ID: " + chunk.getId() + ", partno: " + chunk.getPartno(), AiAppLogEnums.Debug);
                }

            } catch (Exception e) {
                context.log("加载相邻chunk失败", "chunkId: " + chunkId + ", 错误: " + e.getMessage(),
                        AiAppLogEnums.Warn);
            }
        }

        return injectedDocs;
    }

    /**
     * 将AiflowChunkInfo转换为SkcChunkIndexDoc
     */
    private SkcChunkIndexDoc convertToIndexDoc(AiflowChunkInfo chunkInfo) {
        SkcChunkIndexDoc doc = new SkcChunkIndexDoc();
        doc.setId(chunkInfo.getId());
        doc.setAppId(chunkInfo.getAppid());
        doc.setFileId(chunkInfo.getFileid());
        doc.setText(chunkInfo.getChunktext());
        doc.setTitle(chunkInfo.getApptitle());
        doc.setModel(chunkInfo.getAppmodel());
        doc.setEtime(chunkInfo.getCtime());
        // 注意：typeIds、typeTitles、tagKeys、tagTitles需要从其他地方获取，这里暂时留空
        doc.setTypeIds("");
        doc.setTypeTitles("");
        doc.setTagKeys("");
        doc.setTagTitles("");
        return doc;
    }

    /**
     * 合并原始文档和补充的文档，去重并保持顺序
     */
    private List<SkcChunkIndexDoc> mergeDocsWithInjection(List<SkcChunkIndexDoc> originalDocs,
                                                          List<SkcChunkIndexDoc> injectedDocs) {
        Set<String> existingIds = originalDocs.stream()
                .map(SkcChunkIndexDoc::getId)
                .collect(Collectors.toSet());

        List<SkcChunkIndexDoc> merged = new ArrayList<>(originalDocs);

        // 添加不重复的注入文档
        for (SkcChunkIndexDoc doc : injectedDocs) {
            if (!existingIds.contains(doc.getId())) {
                merged.add(doc);
                existingIds.add(doc.getId());
            }
        }

        return merged;
    }

    @Override
    public List<JsonParamFieldModel> getParams() {
        return List.of(
                JsonParamFieldModel.getInstance("llm_client_id", "推理模型客户端 ID", JsonParamFieldType.CHAT_MODEL_LLM, ""),
                JsonParamFieldModel.getInstance("max_check_chunks", "最大检查chunk数量", JsonParamFieldType.NUMBER, 10),
                JsonParamFieldModel.getInstance("forward_count", "向前补充chunk最大数量", JsonParamFieldType.NUMBER, 2),
                JsonParamFieldModel.getInstance("backward_count", "向后补充chunk最大数量", JsonParamFieldType.NUMBER, 2),
                JsonParamFieldModel.getInstance("sys_prompt", "系统提示词", JsonParamFieldType.TEXTAREA, """
                        你是一个专业的文本片段分析专家。你的任务是判断给定的文本片段是否需要补充上下文才能完整理解。
                        
                        请遵循以下规则：
                        1. 仔细分析每个文本片段的语义完整性
                        2. 如果片段内容不完整、缺少关键信息或存在明显的上下文依赖，标记为需要补充
                        3. 如果片段本身已经很完整，能够独立理解，则不需要补充
                        4. **重要**：你只能从【候选材料列表】中给出的ID中选择，不能编造或修改ID
                        5. 只返回需要补充上下文的片段ID列表
                        6. 输出必须是合法的 JSON 字符串数组格式，例如: ["019d000bbd1a726bb7729b009680a881"]
                        7. ID格式必须与候选材料中完全一致（不要添加任何前缀如"id"）
                        8. 禁止输出任何其他文字、解释、Markdown、注释等内容——只输出 JSON 数组
                        
                        【示例】
                        用户问题：这个项目的架构是怎样的？
                        候选材料：
                        - 019d000bbd1a726bb7729b009680a881: 本项目采用微服务架构...
                        - 019d0033d59570bd87013a5e302c028c: 主要包括以下几个核心模块...
                        - 019d000bbd1b7ab895ba33b813dc484b: 前端使用Vue.js框架...
                        
                        正确输出：
                        ["019d0033d59570bd87013a5e302c028c"]
                        （因为"主要包括以下几个核心模块..."这句话缺少主语，需要前文补充）
                        """),
                JsonParamFieldModel.getInstance("prompt", "用户提示词", JsonParamFieldType.TEXTAREA, """
                        【用户问题】
                        {{{MSG_FROM_USER}}}
                        
                        【候选材料列表】
                        {{{DOCS_CONTEXT_SYS}}}
                        
                        请分析以上材料，返回需要补充上下文的片段ID列表。
                        """, AiAppValsEnum.getHelpText())
        );
    }
}
