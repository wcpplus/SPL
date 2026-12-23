package org.farm2.llm.service;

import com.farm2.llm.client.inter.Farm2EmbedClientInter;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.TestLog;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 大模型接口
 *
 * @author cbtg自动生成  2025-2-13 22:00:30
 */
public interface LlmClientServiceInter {

    public LlmClient insertLlmClientEntity(LlmClient llmClient);

    public LlmClient editLlmClientEntity(LlmClient llmClient);

    public void delLlmClient(String id);

    public LlmClient getLlmClientById(String id);

    /**
     * 复制模型接口（含角色授权），副本默认禁用
     *
     * @param id 源接口id
     * @return 新接口id
     */
    public String copyLlmClient(String id);

    public List<LlmClient> getLlmClients(DataQuery query);

    /**
     * 自动选择一个模型客户端
     *
     * @param funcKey
     * @param isCache
     * @return
     */
    public LlmClient getAutoClient(LlmFuncKeyEnum funcKey, Boolean isCache);

    /**
     * 工具型客户端自动选型（M2 智能体节点专用）：只在"支持工具调用"（TOOLABLE=1）
     * 且 STATE=1 的对话（TALK）客户端中按 MODELLEVEL 取最高优先级；选型不到返回 null。
     * 缓存子键独立（funcKey+"_TOOLABLE"，不与 getAutoClient 共用缓存键互相污染）；
     * 失效走 EventCacheClearHandle 同区同清。
     */
    public LlmClient getAutoToolableClient(Boolean isCache);

    public DataResult searchLlmClient(DataQuery query);

    public int getLlmClientNum(DataQuery query);

    public int getNum(DataQuery query);

    public Farm2LlmClientInter getTalkClient(LlmCommandModelEnum appkey);

    public Farm2EmbedClientInter getEmbeddingClient(String llmClientId);

    public Farm2EmbedClientInter getEmbeddingClient();

    public Farm2EmbedClientInter getEmbeddingClient(String loginname, TestLog testLogs);

    public Farm2LlmClientInter getTalkClient(LlmCommandModelEnum appkey, String loginname, TestLog testLogs);

    public Farm2LlmClientInter getTalkClientById(String llmClientId);
}
