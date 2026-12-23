package org.farm2.aiflow.app.chunker.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import com.farm2.llm.client.inter.Farm2EmbedClientInter;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import lombok.extern.slf4j.Slf4j;
import org.farm2.aiflow.app.chunker.inter.FarmChunkerInter;
import org.farm2.aiflow.app.component.utils.AppComponentAiClients;
import org.farm2.aiflow.app.flow.utils.FlowEmbeddingUtils;
import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.llm.service.impl.LlmClientServiceImpl;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * 加载向量数据
 */
@Slf4j
public class EmbeddingLoadChunker implements FarmChunkerInter {

    @Override
    public String getTitle() {
        return "嵌入向量";
    }

    @Override
    public String getModelKey() {
        return "EMBEDDING_STANDARD";
    }

    @Override
    public String getDescription() {
        return "为chunk生成语义向量，方便后期向量检索";
    }

    @Override
    public List<JsonParamFieldModel> getParams() {
        return List.of(
                JsonParamFieldModel.getInstance("llm_client_id", "向量模型客户端 ID", JsonParamFieldType.EMBEDDING_MODEL_LLM, ""),
                JsonParamFieldModel.getInstance("text_size", "嵌入最大字符数", JsonParamFieldType.NUMBER, 500)
        );
    }

    @Override
    public List<SkcChunk> run(String text, Map<String, Object> params, List<SkcChunk> SkcChunks, FarmProcessKey processkey) {
        // 客户端/配置获取阶段的处理策略：
        // - 若系统里根本没有可用的向量模型（funckey=EMB 且 state=1 的客户端一个都没有），
        //   说明用户未启用向量能力，属于正常状态，静默跳过。
        //   判定方式与 FarmComputeParameterService.getAiAble() 一致：getAutoClient != null 即"系统有"。
        // - 若系统里有可用向量模型，但本次未配置 llm_client_id（典型：流程加了"嵌入向量"节点
        //   但未指定客户端），属于配置错误，向上抛让 runFlow 失败、运维必看。
        //   注：用户配了具体 id 但 id 错/被删/下线，会被下面 client==null 分支抛 "未找到 LLM 客户端：xxx"。
        // - 若 llmClient 加载成功但 client 仍为 null，是更严重的配置问题，向上抛。
        String originalId = (String) params.get("llm_client_id");
        String llmClientId = AppComponentAiClients.getEmbClientId(originalId);
        LlmClientServiceInter llmClientService = (LlmClientServiceInter) Farm2BeanFactory.getBean(LlmClientServiceImpl.class);
        if (llmClientId == null || llmClientId.isEmpty()) {
            // getAutoClient 内部走 FarmCaches 缓存，命中时几乎免费
            if (llmClientService.getAutoClient(LlmFuncKeyEnum.EMB, true) == null) {
                return SkcChunks;
            }
            throw new IllegalArgumentException(
                    "未配置向量模型客户端 ID（llm_client_id 为空），但系统存在可用 EMB 客户端，请检查流程节点配置");
        }
        LlmClient llmClient = llmClientService.getLlmClientById(llmClientId);
        Farm2EmbedClientInter client = llmClientService.getEmbeddingClient(llmClientId);
        if (client == null) {
            throw new IllegalArgumentException("未找到 LLM 客户端：" + llmClientId);
        }
        // 单 chunk 嵌入失败（如 Ollama 连接异常、模型报错）属于"次要失败"——文本切片是核心、
        // 向量化是增强。失败时仅丢向量、保留 chunk 文本，让全文检索不受影响；其他 chunk 继续处理。
        // 维度 >1024 的 chunk 仍走原"警告:向量维度大于1024"分支，便于和"嵌入失败"区分。
        for (SkcChunk chunk : SkcChunks) {
            // 仅滤空白切片；不能用 length()>2 之类的阈值——TAG 切片文本可能仅是 2 字符标签名
            // （如"物流"），阈值过滤会让短标签静默丢向量（与 AppComponentUtils 召回过滤策略对齐）
            if (chunk.getContent() != null && !chunk.getContent().trim().isEmpty()) {
                try {
                    float[] floatEmbedding = client.getEmbedding(chunk.getContent());
                    if (floatEmbedding != null) {
                        if (floatEmbedding.length <= 1024) {
                            // 2. 转换为 byte[]
                            byte[] byteEmbedding = FlowEmbeddingUtils.convertFloatArrayToByteArray(floatEmbedding);
                            // 3. 设置回对象
                            chunk.setEmbedding(byteEmbedding);
                            chunk.setEmbModel(llmClient.getModelkey());
                        } else {
                            chunk.setEmbModel("警告:向量维度大于1024");
                        }
                    }
                } catch (Exception e) {
                    // 单 chunk 嵌入失败：log.warn 留全量异常堆栈；embModel 仅记"为什么"以备 DB 排查。
                    // ⚠ 列宽限制：aiflow_chunk_info.embmodel = varchar(64)（见 v1.1.3-v1.1.4.sql），
                    // 超过 64 字符会被 MySQL/Kingbase 截断报错，故此处显式截断（class 名通常 ≤30 字、
                    // message 头再补 30 字，整体落在 64 内；最后一道 64 字符保险防极端 case）。
                    String errClass = e.getClass().getSimpleName();
                    String msg = e.getMessage();
                    StringBuilder label = new StringBuilder("警告:嵌入失败: ").append(errClass);
                    if (msg != null && !msg.isEmpty()) {
                        label.append(": ");
                        if (msg.length() > 30) {
                            label.append(msg, 0, 30).append("...");
                        } else {
                            label.append(msg);
                        }
                    }
                    if (label.length() > 64) {
                        label.setLength(61);
                        label.append("...");
                    }
                    String finalLabel = label.toString();
                    log.warn("chunk 嵌入失败，跳过该 chunk 的向量生成（文本保留）: {}", finalLabel, e);
                    chunk.setEmbModel(finalLabel);
                }
            }
        }
        return SkcChunks;
    }
}