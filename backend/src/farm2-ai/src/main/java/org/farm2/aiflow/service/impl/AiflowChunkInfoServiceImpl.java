package org.farm2.aiflow.service.impl;

import com.farm2.llm.client.inter.Farm2EmbedClientInter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.flow.utils.FlowEmbeddingUtils;
import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.model.SkcChunkApp;
import org.farm2.aiflow.service.AiflowChunkerServiceInter;
import org.farm2.aiflow.service.FarmChunkIndexInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.aiflow.dao.AiflowChunkInfoDao;
import org.farm2.aiflow.domain.AiflowChunkInfo;
import org.farm2.aiflow.service.AiflowChunkInfoServiceInter;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * 素材切片信息
 *
 * @author cbtg自动生成  2026-3-6 11:56:23
 */
@Service
@Slf4j
public class AiflowChunkInfoServiceImpl implements AiflowChunkInfoServiceInter {

    @Autowired
    private AiflowChunkerServiceInter aiflowChunkerServiceImpl;
    @Autowired
    private AiflowChunkInfoDao aiflowChunkInfoDao;
    @Autowired
    private LlmClientServiceInter llmClientServiceImpl;
    @Autowired
    private FarmChunkIndexInter farmChunkIndexImpl;

    /** 单批写入 RAG 索引的切片数，避免一次性提交过大。 */
    private static final int INDEX_BATCH_SIZE = 100;
    /** 向量维度上限，与 EmbeddingLoadChunker 口径一致：超过则视为不可用向量。 */
    private static final int MAX_EMBEDDING_DIM = 1024;

    @Transactional
    @Override
    public AiflowChunkInfo insertAiflowChunkInfoEntity(AiflowChunkInfo aiflowChunkInfo) {
        FarmDbFields.initInsertBean(aiflowChunkInfo, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(aiflowChunkInfo.getType(), "1", aiflowChunkInfo::setType);
        aiflowChunkInfoDao.insert(aiflowChunkInfo);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return aiflowChunkInfo;
    }

    @Transactional
    @Override
    public AiflowChunkInfo editAiflowChunkInfoEntity(AiflowChunkInfo aiflowChunkInfo) {
        AiflowChunkInfo saveAiflowChunkInfo = getAiflowChunkInfoById(aiflowChunkInfo.getId());
        FarmExceptionUtils.throwNullEx(saveAiflowChunkInfo, I18n.msg("素材切片信息不存在:?", aiflowChunkInfo.getId()));
        saveAiflowChunkInfo.setId(aiflowChunkInfo.getId());
        saveAiflowChunkInfo.setCtime(aiflowChunkInfo.getCtime());
        saveAiflowChunkInfo.setCuserkey(aiflowChunkInfo.getCuserkey());
        saveAiflowChunkInfo.setState(aiflowChunkInfo.getState());
        saveAiflowChunkInfo.setNote(aiflowChunkInfo.getNote());
        saveAiflowChunkInfo.setAppmodel(aiflowChunkInfo.getAppmodel());
        saveAiflowChunkInfo.setAppid(aiflowChunkInfo.getAppid());
        saveAiflowChunkInfo.setFileid(aiflowChunkInfo.getFileid());
        saveAiflowChunkInfo.setApptitle(aiflowChunkInfo.getApptitle());
        saveAiflowChunkInfo.setApputime(aiflowChunkInfo.getApputime());
        saveAiflowChunkInfo.setPartno(aiflowChunkInfo.getPartno());
        saveAiflowChunkInfo.setPartall(aiflowChunkInfo.getPartall());
        saveAiflowChunkInfo.setFlowid(aiflowChunkInfo.getFlowid());
        saveAiflowChunkInfo.setChunktext(aiflowChunkInfo.getChunktext());
        saveAiflowChunkInfo.setIndexstate(aiflowChunkInfo.getIndexstate());
        FarmDbFields.initUpdateBean(saveAiflowChunkInfo, FarmUserContextLoader.getCurrentUser());
        aiflowChunkInfoDao.update(saveAiflowChunkInfo);
        return saveAiflowChunkInfo;
    }

    @Transactional
    @Override
    public AiflowChunkInfo getAiflowChunkInfoById(String id) {
        return aiflowChunkInfoDao.findById(id);
    }

    @Override
    public List<AiflowChunkInfo> getAiflowChunkInfos(DataQuery query) {
        return aiflowChunkInfoDao.queryData(query.setCount(false)).getData(AiflowChunkInfo.class);
    }


    @Transactional
    @Override
    public DataResult searchAiflowChunkInfo(DataQuery query) {
        DataResult result = aiflowChunkInfoDao.queryData(query);
        return result;
    }

    @Override
    public int getAiflowChunkInfoNum(DataQuery query) {
        return aiflowChunkInfoDao.countData(query);
    }


    @Transactional
    @Override
    public void delAiflowChunkInfo(String id) {
        /*[tree：树形结构使用]
        if ( aiflowChunkInfoDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        aiflowChunkInfoDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return aiflowChunkInfoDao.countData(query);
    }

    @Override
    public void deletes(String appid, String fileid) {
        aiflowChunkInfoDao.delete(DBRuleList.getInstance()
                .add(new DBRule("APPID", appid, "="))
                .add(new DBRule("FILEID", fileid, "="))
                .toList());
    }

    @Override
    public void deletes(String appid) {
        aiflowChunkInfoDao.delete(DBRuleList.getInstance()
                .add(new DBRule("APPID", appid, "="))
                .toList());
    }

    @Override
    public void deleteAllByModel(F2EObjectT f2EObjectT) {
        aiflowChunkInfoDao.delete(DBRuleList.getInstance()
                .add(new DBRule("APPMODEL", f2EObjectT.name(), "="))
                .toList());
    }

    /**
     * 为指定切片重新生成向量并写回数据库与 RAG 索引。
     * <p>每次都重新嵌入并覆盖已有向量（用户明确要求，不做"仅补未嵌入"的优化）。
     * <p>逐条独立提交（不加整体事务），与切片生成链路"允许部分丢失"的口径一致：单条失败不影响其它切片。
     * 进度按处理条数上报；每 {@value #INDEX_BATCH_SIZE} 条批量写一次 RAG 索引。
     */
    @Override
    public void embedChunks(List<String> ids, String llmClientId, FarmProcessKey processKey) {
        if (ids == null || ids.isEmpty()) {
            FarmProcessUtils.setProcessEnd(processKey, "没有需要嵌入的切片");
            return;
        }
        LlmClient llmClient = llmClientServiceImpl.getLlmClientById(llmClientId);
        FarmExceptionUtils.throwNullEx(llmClient, I18n.msg("未找到向量模型客户端:?", llmClientId));
        Farm2EmbedClientInter embedClient = llmClientServiceImpl.getEmbeddingClient(llmClientId);
        FarmExceptionUtils.throwNullEx(embedClient, I18n.msg("向量模型客户端不可用:?", llmClientId));

        int total = ids.size();
        int success = 0;
        int skipped = 0;
        int failed = 0;
        List<String> pendingIndexIds = new ArrayList<>();
        // 一次性批量加载全部切片（IN 查询），避免循环内逐条 findById 的 N 次 DB 往返；
        // 向量写回仍逐条 update（每条向量不同，且单条失败需独立隔离，见方法注释）
        Map<String, AiflowChunkInfo> infoMap = new HashMap<>();
        for (AiflowChunkInfo info : aiflowChunkInfoDao.find(
                DBRuleList.getInstance().add(new WhereInRule("ID", new HashSet<>(ids))).toList())) {
            infoMap.put(info.getId(), info);
        }
        FarmProcessUtils.setProcess(processKey, 0, "开始嵌入向量，共 " + total + " 条");
        for (int i = 0; i < total; i++) {
            String id = ids.get(i);
            try {
                AiflowChunkInfo info = infoMap.get(id);
                if (info == null) {
                    failed++;
                    log.warn("嵌入向量：切片不存在，已跳过 id={}", id);
                    continue;
                }
                String text = info.getChunktext();
                // 仅滤空白切片；不能用 length()<=2 之类的阈值——TAG 切片文本可能仅是 2 字符标签名
                // （如"物流"），阈值过滤会让短标签静默丢向量（与 EmbeddingLoadChunker 策略对齐）
                if (StringUtils.isBlank(text)) {
                    skipped++;
                    continue;
                }
                float[] vector = embedClient.getEmbedding(text);
                if (vector == null || vector.length == 0) {
                    failed++;
                    log.warn("嵌入向量：模型返回空向量 id={}", id);
                    continue;
                }
                if (vector.length > MAX_EMBEDDING_DIM) {
                    //维度超限不写库，仅标记警告，避免污染索引
                    info.setEmbmodel("警告:向量维度大于" + MAX_EMBEDDING_DIM);
                    aiflowChunkInfoDao.update(info);
                    failed++;
                    continue;
                }
                info.setEmbedding(FlowEmbeddingUtils.convertFloatArrayToByteArray(vector));
                //EMBSIZE 语义为向量维度(float 个数)；旧数据曾误存字节长度，这里统一纠正
                info.setEmbsize(vector.length);
                info.setEmbmodel(llmClient.getModelkey());
                aiflowChunkInfoDao.update(info);
                pendingIndexIds.add(id);
                success++;
            } catch (Exception e) {
                failed++;
                log.error("嵌入向量失败 id={}: {}", id, e.getMessage(), e);
            }
            if (pendingIndexIds.size() >= INDEX_BATCH_SIZE) {
                farmChunkIndexImpl.addIndexByIds(new ArrayList<>(pendingIndexIds));
                pendingIndexIds.clear();
            }
            FarmProcessUtils.setProcess(processKey, (i + 1) * 100 / total,
                    "正在嵌入向量 " + (i + 1) + "/" + total + "，成功" + success + " 跳过" + skipped + " 失败" + failed);
        }
        if (!pendingIndexIds.isEmpty()) {
            farmChunkIndexImpl.addIndexByIds(new ArrayList<>(pendingIndexIds));
            pendingIndexIds.clear();
        }
        FarmProcessUtils.setProcessEnd(processKey,
                "嵌入完成：共" + total + "，成功" + success + "，跳过" + skipped + "，失败" + failed);
    }


}
