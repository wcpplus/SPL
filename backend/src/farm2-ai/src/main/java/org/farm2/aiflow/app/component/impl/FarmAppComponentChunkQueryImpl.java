package org.farm2.aiflow.app.component.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.enums.AiAppMsgTypeEnum;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.component.inter.FarmAppComponentInter;
import org.farm2.aiflow.app.component.utils.AppComponentAiClients;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.model.SkcChunkFieldEnum;
import org.farm2.aiflow.app.model.SkcChunkIndexDoc;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.app.paras.model.JsonParamOption;
import org.farm2.aiflow.app.paras.utils.JsonParamVarUtils;
import org.farm2.aiflow.app.search.model.RagQuery;
import org.farm2.aiflow.service.FarmChunkIndexInter;
import org.farm2.aiflow.service.impl.FarmChunkIndexImpl;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.aiflow.app.face.ChunkKnowFace;
import org.farm2.aiflow.app.face.FaceTag;
import org.farm2.tools.base.FarmStringUtils;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
public class FarmAppComponentChunkQueryImpl implements FarmAppComponentInter {

    @Override
    public String getTitle() {
        return "知识切片检索";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-SEARCH-CHUNK";
    }

    @Override
    public String getDescription() {
        return "从知识切片中召回知识，支持向量和全文混合检索";
    }

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        try {
            context.log(getTitle(), "---组件开始---", AiAppLogEnums.Debug);

            // 检查是否需要执行检索
            if (!shouldPerformSearch(context)) {
                context.log(getTitle(), "---组件跳过（无需检索）---\n\n\n", AiAppLogEnums.Info);
                return;
            }

            // 参数校验与提取
            SearchParams searchParams = validateAndExtractParams(params);

            // 构建查询对象
            RagQuery query = buildRagQuery(searchParams, context);

            // 执行检索
            FarmChunkIndexInter indexService = getChunkIndexService();
            List<SkcChunkIndexDoc> docs = indexService.search(query);
            // 按所选装载字段去重（先去重再截断，避免 quoteSize 内出现重复内容）
            docs = dedupByFields(docs, searchParams.quoteFields);
            if (docs.size() > searchParams.quoteSize) {
                docs = docs.subList(0, searchParams.quoteSize);
            }
            // 为 TAG 切片补充标签等级（实时判定走缓存，等级变更即时生效、无需重建索引）
            fillTagLevels(docs);
            // 处理结果并更新上下文
            handleSearchResults(docs, searchParams, context, query);

            context.log(getTitle(), "---组件结束---\n\n\n", AiAppLogEnums.Debug);

        } catch (Exception e) {
            if (AppComponentUtils.isClientAbort(e)) {
                // 客户端已断开（关闭/跳转/停止）：正常路径，不打 ERROR 也不再向死连接发失败消息
                log.debug("客户端中止切片检索流（正常）：{}", e.getMessage());
                return;
            }
            log.error("组件执行异常: {}", e.getMessage(), e);
            context.log(getModelKey(), e.getMessage(), AiAppLogEnums.Error);
            context.sendToClientMsg("智能组件执行失败: " + getModelKey(), AiAppMsgTypeEnum.SYS_MSG);
            //上抛由引擎统一标记节点失败并结束流程（组件不再直接关闭连接）
            throw new RuntimeException("智能组件执行失败: " + getModelKey() + "：" + e.getMessage(), e);
        }
    }

    //region ———————— 内部辅助方法 ————————

    private boolean shouldPerformSearch(AiAppRunnerContext context) {
        return context.getParasBoolean(AiAppValsEnum.SEARCH_NEED_IS.getKey(), true);
    }

    private FarmChunkIndexInter getChunkIndexService() {
        return (FarmChunkIndexInter) Farm2BeanFactory.getBean(FarmChunkIndexImpl.class);
    }

    /**
     * 校验并提取运行所需参数
     */
    private SearchParams validateAndExtractParams(Map<String, Object> params) {
        Object textSizeObj = params.get("text_size");
        Object quoteSizeObj = params.get("quote_size");
        Object clientIdObj = params.get("llm_client_id");
        Object searchIndexWordVarKeyObj = params.get("SEARCH_INDEX_WORD");
        Object searchVectorWordVarKeyObj = params.get("SEARCH_VECTOR_WORD");
        Object docModels = params.get("rule_model");
        Object quoteFieldsObj = params.get("quote_fields");
        Object knowTypesObj = params.get("know_types");
        Object knowTagsObj = params.get("know_tags");

        // 必填字段检查
        if (textSizeObj == null || quoteSizeObj == null ||
                searchIndexWordVarKeyObj == null || searchVectorWordVarKeyObj == null) {
            throw new IllegalArgumentException(
                    "缺少必需参数：'text_size', 'quote_size', 'SEARCH_INDEX_WORD', 'SEARCH_VECTOR_WORD' 必须提供。"
            );
        }

        int textLength = parsePositiveInt(textSizeObj, "text_size");
        int quoteSize = parsePositiveInt(quoteSizeObj, "quote_size");

        String clientId = JsonParamFieldModel.isBlank(clientIdObj) ? null : clientIdObj.toString();

        Set<String> modelSet = null;
        if (docModels != null) {
            modelSet = new HashSet<>(JsonParamVarUtils.getStringList(docModels));
        }

        // 解析装载字段（多选）；为空时退化为默认装载字段集（保持原有行为：标题+内容+ID+APPID+更新时间）
        LinkedHashSet<SkcChunkFieldEnum> quoteFields = new LinkedHashSet<>();
        if (quoteFieldsObj != null) {
            for (String name : JsonParamVarUtils.getStringList(quoteFieldsObj)) {
                SkcChunkFieldEnum f = SkcChunkFieldEnum.safeOf(name);
                if (f != null) {
                    quoteFields.add(f);
                }
            }
        }
        if (quoteFields.isEmpty()) {
            quoteFields.addAll(List.of(
                    SkcChunkFieldEnum.title,
                    SkcChunkFieldEnum.id,
                    SkcChunkFieldEnum.appId,
                    SkcChunkFieldEnum.text,
                    SkcChunkFieldEnum.etime
            ));
        }

        // 解析参数级的"分类/标签"限制（多选）；空集表示不限制范围
        Set<String> typeIdSet = toStringSet(knowTypesObj);
        Set<String> tagKeySet = toStringSet(knowTagsObj);

        return new SearchParams(
                textLength,
                quoteSize,
                clientId,
                modelSet,
                searchIndexWordVarKeyObj.toString(),
                searchVectorWordVarKeyObj.toString(),
                quoteFields,
                typeIdSet,
                tagKeySet
        );
    }

    /**
     * 将 CHECKBOX/多选参数原始值统一转为字符串集合；为空返回空集（语义=不限制）。
     */
    private static Set<String> toStringSet(Object raw) {
        if (raw == null) {
            return Collections.emptySet();
        }
        List<String> list = JsonParamVarUtils.getStringList(raw);
        if (list.isEmpty()) {
            return Collections.emptySet();
        }
        return new LinkedHashSet<>(list);
    }

    private int parsePositiveInt(Object obj, String paramName) {
        try {
            int value = Integer.parseInt(obj.toString());
            if (value <= 0) {
                throw new IllegalArgumentException("'" + paramName + "' 必须大于 0。");
            }
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + paramName + "' 必须为正整数。", e);
        }
    }

    /**
     * 构建 RagQuery 对象
     */
    private RagQuery buildRagQuery(SearchParams params, AiAppRunnerContext context) {
        String fullTextKeyword = context.getParaString(params.searchIndexWordVarKey);
        String vectorKeyword = !JsonParamFieldModel.isBlank(params.searchVectorWordVarKey)
                ? FarmStringUtils.subString(context.getParaString(params.searchVectorWordVarKey), params.textLength)
                : fullTextKeyword;

        RagQuery query = RagQuery.getInstance(
                vectorKeyword,
                fullTextKeyword,
                AppComponentAiClients.getEmbClientId(params.clientId),
                params.modelSet
        );

        applyScopeRules(query, params, context);
        return query;
    }

    /**
     * 合并组件参数与上下文变量中的 appId/分类/标签限制，二者取并集；空集语义=不限制。
     * <ul>
     *   <li>{@code SEARCH_LIMIT_APP_IDS} 仅来自上下文变量；</li>
     *   <li>{@code know_types} (参数) ∪ {@code SEARCH_LIMIT_TYPE_IDS} (上下文) → typeids；</li>
     *   <li>{@code know_tags} (参数) ∪ {@code SEARCH_LIMIT_TAG_KEYS} (上下文) → tagkeys。</li>
     * </ul>
     */
    private static void applyScopeRules(RagQuery query, SearchParams params, AiAppRunnerContext context) {
        String appIds = context.getParaString(AiAppValsEnum.SEARCH_LIMIT_APP_IDS.name());
        String tagKeys = context.getParaString(AiAppValsEnum.SEARCH_LIMIT_TAG_KEYS.name());
        String typeIds = context.getParaString(AiAppValsEnum.SEARCH_LIMIT_TYPE_IDS.name());

        query.setAppids(FarmStringUtils.splitToSet(appIds));

        Set<String> typeIdSet = new LinkedHashSet<>(params.knowTypes);
        Set<String> ctxTypeIds = FarmStringUtils.splitToSet(typeIds);
        if (ctxTypeIds != null) {
            typeIdSet.addAll(ctxTypeIds);
        }
        query.setTypeids(typeIdSet.isEmpty() ? null : typeIdSet);

        Set<String> tagKeySet = new LinkedHashSet<>(params.knowTags);
        Set<String> ctxTagKeys = FarmStringUtils.splitToSet(tagKeys);
        if (ctxTagKeys != null) {
            tagKeySet.addAll(ctxTagKeys);
        }
        query.setTagkeys(tagKeySet.isEmpty() ? null : tagKeySet);
    }

    /**
     * 处理检索结果：日志、通知、更新上下文
     */
    private void handleSearchResults(List<SkcChunkIndexDoc> docs, SearchParams searchParams, AiAppRunnerContext context, RagQuery query) {
        //流程测试-执行轨迹：上报节点摘要与召回切片明细（明细含切片内容，仅走runTrace接口，不进SSE帧）
        context.setNodeSummary("召回 " + docs.size() + " 条切片");
        context.setNodeRecallDocs(SkcChunkIndexDoc.getListMap(docs));
        if (docs.isEmpty()) {
            return;
        }

        // 发送客户端消息.quoteSize
        String msg = StringUtils.isNotBlank(searchParams.clientId) && query.getEmbeddingClientId() != null
                ? "混合检索资料,返回 " + docs.size() + " 条....\n"
                : "全文检索资料,返回 " + docs.size() + " 条....\n";
        context.sendToClientMsg(msg, AiAppMsgTypeEnum.SYS_MSG);

        // 记录日志
        context.log("检索结果", docs.size() + "条", AiAppLogEnums.Info);
        context.log(
                "检索结果详情",
                docs.stream().map(SkcChunkIndexDoc::getTitle).collect(Collectors.joining("\n")),
                AiAppLogEnums.Debug
        );

        // 更新上下文中的引用文档
        int actualSize = Math.min(searchParams.quoteSize, docs.size());
        List<SkcChunkIndexDoc> existingDocs = context.getParaQuoteDocs(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey());
        if (existingDocs == null || existingDocs.size() <= 0) {
            existingDocs = new ArrayList<>();
        }
        existingDocs.addAll(docs.subList(0, actualSize));
        context.setParas(AiAppValsEnum.DOCS_CONTEXT_SYS.getKey(), existingDocs);

        // 同步装载字段集合到上下文，供后续 prompt 组装时按字段拼接
        List<String> quoteFieldNames = searchParams.quoteFields.stream()
                .map(Enum::name)
                .collect(Collectors.toList());
        context.setParas(AiAppValsEnum.DOCS_QUOTE_FIELDS.getKey(), quoteFieldNames);
    }

    /**
     * 为 TAG 模型的切片补充标签等级（领域/实体/场景/管理 中文名），写入非索引字段
     * {@link SkcChunkIndexDoc#getTagLevel()}，供装载字段 tagLevel 进 prompt（如 AI 推荐标签时按等级推荐）。
     * <p>
     * 判定走 {@code ChunkKnowFace#resolveTagLevelTitle}（know 模块实现，带缓存，与标签分级判定/标签配色同源）；
     * 实时解析而非索引时写入——类别分级变更不会触发标签分块重建，索引内等级会陈旧，实时读缓存天然免疫。
     * TAG 分块的 appId 是 tagkey（见 FarmReChunkFaceImpl#getAppChunkByTag），需先反查标签。
     */
    private static void fillTagLevels(List<SkcChunkIndexDoc> docs) {
        if (docs == null || docs.isEmpty()) {
            return;
        }
        ChunkKnowFace knowFace = null;
        for (SkcChunkIndexDoc doc : docs) {
            if (doc == null || !F2EObjectT.TAG.name().equals(doc.getModel()) || StringUtils.isBlank(doc.getAppId())) {
                continue;
            }
            if (knowFace == null) {
                knowFace = (ChunkKnowFace) Farm2BeanFactory.getBean(ChunkKnowFace.class);
            }
            FaceTag tag = knowFace.getTagByKey(doc.getAppId());
            if (tag == null) {
                continue;
            }
            // 未分级留空（渲染时空值自动跳过，不会出现"标签等级："空行）
            doc.setTagLevel(knowFace.resolveTagLevelTitle(tag.getId()));
        }
    }

    /**
     * 按所选装载字段拼接成签名后去重，保留首次出现顺序。
     * 当未选任何字段时退化为按文档 id 去重。
     */
    private static List<SkcChunkIndexDoc> dedupByFields(List<SkcChunkIndexDoc> docs,
                                                        LinkedHashSet<SkcChunkFieldEnum> quoteFields) {
        if (docs == null || docs.isEmpty()) {
            return docs;
        }
        Set<String> seen = new HashSet<>(docs.size() * 2);
        List<SkcChunkIndexDoc> result = new ArrayList<>(docs.size());
        for (SkcChunkIndexDoc doc : docs) {
            String signature = buildFieldSignature(doc, quoteFields);
            if (seen.add(signature)) {
                result.add(doc);
            }
        }
        return result;
    }

    private static String buildFieldSignature(SkcChunkIndexDoc doc, LinkedHashSet<SkcChunkFieldEnum> quoteFields) {
        if (quoteFields == null || quoteFields.isEmpty()) {
            return doc.getId() == null ? "" : doc.getId();
        }
        StringBuilder sb = new StringBuilder();
        for (SkcChunkFieldEnum f : quoteFields) {
            // 用不可见分隔符避免不同字段值拼接发生粘连冲突
            sb.append(f.name()).append('=').append(f.extract(doc)).append('\u001F');
        }
        return sb.toString();
    }

    //endregion

    //region ———————— 参数封装类 ————————

    private static class SearchParams {
        final int textLength;
        final int quoteSize;
        final String clientId;
        final Set<String> modelSet;
        final String searchIndexWordVarKey;
        final String searchVectorWordVarKey;
        final LinkedHashSet<SkcChunkFieldEnum> quoteFields;
        final Set<String> knowTypes;
        final Set<String> knowTags;

        SearchParams(int textLength, int quoteSize, String clientId, Set<String> modelSet,
                     String searchIndexWordVarKey, String searchVectorWordVarKey,
                     LinkedHashSet<SkcChunkFieldEnum> quoteFields,
                     Set<String> knowTypes, Set<String> knowTags) {
            this.textLength = textLength;
            this.quoteSize = quoteSize;
            this.clientId = clientId;
            this.modelSet = modelSet;
            this.searchIndexWordVarKey = searchIndexWordVarKey;
            this.searchVectorWordVarKey = searchVectorWordVarKey;
            this.quoteFields = quoteFields;
            this.knowTypes = knowTypes;
            this.knowTags = knowTags;
        }
    }

    //endregion

    @Override
    public List<JsonParamFieldModel> getParams() {
        List<JsonParamOption> chunkFieldOptions = Arrays.stream(SkcChunkFieldEnum.values())
                .map(f -> new JsonParamOption(f.getTitle(), f.name()))
                .collect(Collectors.toList());
        return List.of(
                JsonParamFieldModel.getInstance(
                        "llm_client_id", "向量模型客户端 ID", JsonParamFieldType.EMBEDDING_MODEL_LLM, ""
                ),
                JsonParamFieldModel.getInstance(
                        "text_size", "嵌入最大字符数", JsonParamFieldType.NUMBER, 500
                ),
                JsonParamFieldModel.getInstance(
                        "quote_size", "最大召回数量", JsonParamFieldType.NUMBER, 20
                ),
                JsonParamFieldModel.getInstance(
                        "rule_model", "检索内容类型", JsonParamFieldType.CHECKBOX, "KNOW",
                        List.of(
                                new JsonParamOption("知识", F2EObjectT.KNOW.name()),
                                new JsonParamOption("标签", F2EObjectT.TAG.name()),
                                new JsonParamOption("分类", F2EObjectT.TYPE.name())
                        )
                ),
                //在内存中不控制加载字段，只有装载到上下文时才控制材料字段
                JsonParamFieldModel.getInstance(
                        "quote_fields", "装载参考资料字段", JsonParamFieldType.CHECKBOX,
                        SkcChunkFieldEnum.id.name() + "," +
                                SkcChunkFieldEnum.appId.name() + "," +
                                SkcChunkFieldEnum.fileId.name() + "," +
                                SkcChunkFieldEnum.text.name() + "," +
                                SkcChunkFieldEnum.title.name() + "," +
                                SkcChunkFieldEnum.model.name() + "," +
                                SkcChunkFieldEnum.typeIds.name() + "," +
                                SkcChunkFieldEnum.typeTitles.name() + "," +
                                SkcChunkFieldEnum.tagKeys.name() + "," +
                                SkcChunkFieldEnum.tagTitles.name() + "," +
                                SkcChunkFieldEnum.etime.name(),
                        chunkFieldOptions
                ),
                JsonParamFieldModel.getInstance(
                        "know_types", "限定知识分类（默认不限制）", JsonParamFieldType.KNOW_TYPES, ""
                ).addRequired(false),
                JsonParamFieldModel.getInstance(
                        "know_tags", "限定知识标签（默认不限制）", JsonParamFieldType.KNOW_TAGS, ""
                ).addRequired(false),
                JsonParamFieldModel.getInstance(
                        "SEARCH_INDEX_WORD", "全文检索关键字", JsonParamFieldType.SELECT, "",
                        AppComponentUtils.getAppContextVals()
                ),
                JsonParamFieldModel.getInstance(
                        "SEARCH_VECTOR_WORD", "向量检索关键字", JsonParamFieldType.SELECT, "",
                        AppComponentUtils.getAppContextVals()
                )
        );
    }
}