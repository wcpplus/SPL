package org.farm2.service.impl;

import org.farm2.search.lucene.result.DocumentResult;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.search.api.DocFilter;
import org.farm2.search.api.DocFilters;
import org.farm2.search.api.request.HighlightOptions;
import org.farm2.search.api.query.MatchOperator;
import org.farm2.search.api.request.PageRequest;
import org.farm2.search.api.SearchEngineManager;
import org.farm2.search.api.request.SearchRequest;
import org.farm2.search.api.response.SearchResponse;
import org.farm2.search.api.query.MultiMatchClause;
import org.farm2.search.api.query.PhraseClause;
import org.farm2.search.api.query.QueryClause;
import org.farm2.search.api.query.RangeClause;
import org.farm2.search.api.query.TermClause;
import org.farm2.search.api.query.TermsClause;
import org.farm2.auth.service.ActionsServiceInter;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.base.utils.FarmResultUtils;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.service.domain.SortKnow;
import org.farm2.search.api.dto.SearchDto;
import org.farm2.search.api.dto.SearchLimitDto;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;
import org.farm2.service.lucene.doc.enums.IndexModelEnum;
import org.farm2.service.utils.FarmSearchAnalysisUtils;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.UserKnowQueryDto;
import org.farm2.skc.enums.FarmPermModelEnum;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.social.service.SocialJoinServiceInter;
import org.farm2.tools.base.FarmCollectionUtils;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.db.commons.*;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 检索服务类，封装各种检索
 */
@Component
@Slf4j
public class WebSearchService {
    @Autowired
    private WebKnowLoaderService webKnowLoaderService;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private ActionsServiceInter actionsServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private LlmClientServiceInter llmClientServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SocialJoinServiceInter socialJoinServiceImpl;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private EventLogServiceInter eventLogServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private WebPermissionService webPermissionService;
    @Autowired
    private SearchEngineManager searchEngineManager;

    /**
     * 全文检索。
     *
     * <p>核心修复（相对旧实现）：
     * <ul>
     *   <li>召回：所有搜索词放进<b>一个</b> {@link MultiMatchClause}（默认 OR，即宽松模式），
     *       不再"每词一个 rule 再 MUST 组合"导致强制 AND；精确模式改用 {@link PhraseClause}。</li>
     *   <li>分类/标签：改为结构化 {@link TermsClause} 精确匹配多值 KEYWORD 字段，
     *       不再在 word 里拼 "TAG-/TYPE-" 关键字再解析。顶层 tagKeys/typeIds 优先，limits 兜底兼容。</li>
     *   <li>totalSize：由引擎按 collector 真实计数（后置权限过滤后按候选计数，超窗口标 GTE）。</li>
     * </ul>
     */
    public DocumentResult searchByLunceneTextIndex(@Valid SearchDto searchDto) {
        return searchByLunceneTextIndex(searchDto, null);
    }

    /**
     * 全文检索，并允许调用方显式限定多个索引模型。
     *
     * <p>{@code models} 非空时优先于 {@link SearchDto#getModel()}，用于 Agent 这类
     * 需要同时召回知识主文档（KNOW_DOC）与附件文本（FILE）的场景；为空时保持原单模型逻辑，
     * 不影响既有页面/开放接口。权限后置过滤与高亮口径完全复用。
     */
    public DocumentResult searchByLunceneTextIndex(SearchDto searchDto, List<String> models) {
        // 防御：word/typeIds/tagKeys/limits 四类下推条件全空时才返回空结果。
        // 历史原因：List.of(searchDto.getWord()) 与下游高亮/match 都会因 null 抛 NPE；
        // 但不能简单按 word 为空就 return——视图/标签关联知识等场景需要能正常召回：
        //   - WebKnowController#searchByTagKeys 只设 tagKeys
        //   - WebViewController#search（/api/wview/search）走 WebSearchViewService.getSearchConfig，
        //     只把视图的 types/tags/vword 塞到 limits（SearchLimitDto），不设顶层 typeIds/tagKeys
        // 所以判断必须把 limits 也算进去；任一非空就正常检索，全空才返空。
        if (searchDto == null || !hasAnyFilter(searchDto)) {
            return new DocumentResult();
        }
        float titleBoost = FarmParameter.getInstance().getIntParameter("farm2.config.lucene.boost.title");
        float tagBoost = FarmParameter.getInstance().getIntParameter("farm2.config.lucene.boost.tag");

        int pageSize = searchDto.getPagesize() >= 5 ? searchDto.getPagesize() : 10;
        int page = searchDto.getPage() <= 0 ? 1 : searchDto.getPage();

        SearchRequest.Builder builder = SearchRequest.builder(SearchEngineManager.INDEX_MAIN)
                .page(new PageRequest(page, pageSize))
                .aggregateTags(DocumentTitleEnum.tagTitles.name(), DocumentTitleEnum.tagKeys.name())
                .highlight(HighlightOptions.of(
                        List.of(DocumentTitleEnum.title.name(),
                                DocumentTitleEnum.userName.name(),
                                DocumentTitleEnum.tagTitles.name(),
                                // 分类(typeTitles)参与高亮：让结果项里的分类 chip 与标签 chip 一样能展示
                                // 关键词高亮；前端 type_path_popover 内部已 v-html，无需额外处理。
                                DocumentTitleEnum.typeTitles.name(),
                                DocumentTitleEnum.text.name()),
                        // 摘要片段长度（字符）：Lucene SimpleFragmenter 与 ES fragmentSize 共用。
                        // 300 字约 4 行，配合前端 .result-text 的 line-clamp:4 展示；过小上下文不足，过大则列表臃肿。
                        300,
                        // 无检索词（按分类/标签/视图等结构化过滤浏览，如课程首页）时 queryTerms 传空列表：
                        // List.of(null) 会触发 Objects.requireNonNull 抛 NPE；此时也没有自由文本 term 需要高亮。
                        StringUtils.isNotBlank(searchDto.getWord())
                                ? List.of(searchDto.getWord())
                                : List.of()));

        //模型过滤：调用方显式多模型优先；否则沿用原来的单模型/all 口径
        List<String> allowedModels = models == null ? List.of() : cleanVals(models);
        if (!allowedModels.isEmpty()) {
            builder.clause(new TermsClause(DocumentTitleEnum.model.name(), allowedModels));
        } else if (searchDto.getModel() != null && !searchDto.getModel().equals("all")) {
            builder.clause(new TermClause(DocumentTitleEnum.model.name(), searchDto.getModel()));
        }

        //检索模式：精确("2") 用短语；其余（含旧"自动0/宽松1"）统一为单个 MultiMatchClause(OR)。
        String accurate = FarmSearchAnalysisUtils.getAccurate(searchDto);
        List<String> textFields = List.of(
                DocumentTitleEnum.title.name(),
                DocumentTitleEnum.userName.name(),
                DocumentTitleEnum.tagTitles.name(),
                DocumentTitleEnum.text.name());
        Map<String, Float> boosts = Map.of(
                DocumentTitleEnum.title.name(), titleBoost,
                DocumentTitleEnum.tagTitles.name(), tagBoost);
        String word = FarmStringUtils.formatSearchTag(searchDto.getWord());
        if (StringUtils.isNotBlank(word)) {
            if ("2".equals(StringUtils.trimToEmpty(accurate))) {
                builder.clause(new PhraseClause(textFields, word, 0));
            } else {
                builder.clause(new MultiMatchClause(textFields, word, boosts, MatchOperator.OR));
            }
        }

        //高级/结构化条件（时间范围、WORD 精确短语、分类、标签）
        appendQueryLimits(builder, searchDto);

        //权限后置兜底（复杂/动态 ACL 无法整体下推时的第三层）
        builder.postFilter(buildPermissionFilter());

        SearchResponse response = searchEngineManager.main().search(builder.build());
        return new DocumentResult(response).disHighLight(
                DocumentTitleEnum.etime.name(),
                DocumentTitleEnum.userName.name(),
                DocumentTitleEnum.knowId.name(),
                DocumentTitleEnum.fileId.name()
        );
    }

    /**
     * 构造后置权限过滤器。入参是引擎无关的字段 Map（typeIds 可能是 List，多值 KEYWORD）。
     *
     * <p>分层策略：model/分类/标签等已能下推为 FILTER 的条件由调用方用 QueryClause 表达；
     * 这里只保留需要按当前用户多维度权限集逐行判定的兜底逻辑。
     */
    private DocFilter buildPermissionFilter() {
        String currentUserkey = FarmUserContextLoader.isLogin() ? FarmUserContextLoader.getCurrentUserKey() : "NONE";
        Set<String> myKnowIds = skcPermissionServiceImpl.getUserReadKnowids(FarmUserContextLoader.getCurrentUserKey(), true);
        //withFields 声明判定读取的字段：引擎在候选过滤阶段只加载这几个字段，
        //避免对窗口内每条候选全字段加载（正文大字段反序列化开销）。改动判定逻辑时必须同步维护该清单。
        return DocFilters.withFields(doc -> {
            List<String> typeIds = toStringList(doc.get(DocumentTitleEnum.typeIds.name()));
            if (typeIds.isEmpty()) {
                String userKey = (String) doc.get(DocumentTitleEnum.userKey.name());
                return userKey != null && userKey.equals(currentUserkey);
            }
            //知识
            return myKnowIds.contains(doc.get(DocumentTitleEnum.knowId.name()));
        }, Set.of(
                DocumentTitleEnum.typeIds.name(),
                DocumentTitleEnum.userKey.name(),
                DocumentTitleEnum.model.name(),
                DocumentTitleEnum.knowId.name()));
    }

    /** 字段值归一化为字符串列表：单值 String 包成单元素，多值 List 逐个转。 */
    private List<String> toStringList(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?>) {
            return ((List<?>) value).stream()
                    .filter(Objects::nonNull)
                    .map(String::valueOf)
                    .filter(s -> !s.isBlank())
                    .collect(Collectors.toList());
        }
        String s = value.toString();
        return s.isBlank() ? List.of() : List.of(s);
    }

    /**
     * 把高级查询条件翻译为 QueryClause（FILTER 语义，顶层 AND 组合）。
     *
     * <p>结构化 tagKeys/typeIds 优先；旧 limits（DATE/WORD/TYPES/TAGS/ACCURATE）保留兼容：
     * <ul>
     *   <li>DATE → etime 字符串范围（14 位时间串字典序即时间序）；</li>
     *   <li>WORD / ACCURATE=2 → title+text 短语；</li>
     *   <li>TYPES/TAGS → typeIds/tagKeys TermsClause（tagKeys 统一小写）。</li>
     * </ul>
     */
    private void appendQueryLimits(SearchRequest.Builder builder, SearchDto searchDto) {
        //顶层结构化条件优先
        if (searchDto.getTypeIds() != null && !searchDto.getTypeIds().isEmpty()) {
            builder.clause(new TermsClause(DocumentTitleEnum.typeIds.name(), cleanVals(searchDto.getTypeIds())));
        }
        if (searchDto.getTagKeys() != null && !searchDto.getTagKeys().isEmpty()) {
            builder.clause(new TermsClause(DocumentTitleEnum.tagKeys.name(), lowerVals(searchDto.getTagKeys())));
        }
        if (searchDto.getLimits() == null) {
            return;
        }
        boolean exactPhraseAdded = "2".equals(StringUtils.trimToEmpty(FarmSearchAnalysisUtils.getAccurate(searchDto)));
        boolean hasTopTypes = searchDto.getTypeIds() != null && !searchDto.getTypeIds().isEmpty();
        boolean hasTopTags = searchDto.getTagKeys() != null && !searchDto.getTagKeys().isEmpty();
        for (SearchLimitDto node : searchDto.getLimits()) {
            if (node.getModel() == null) {
                continue;
            }
            switch (node.getModel()) {
                case "DATE" -> {
                    String startDate = node.getVal() != null && node.getVal().size() > 0
                            && StringUtils.isNotBlank(node.getVal().get(0)) ? node.getVal().get(0) : null;
                    String endDate = node.getVal() != null && node.getVal().size() > 1
                            && StringUtils.isNotBlank(node.getVal().get(1)) ? node.getVal().get(1) : null;
                    builder.clause(new RangeClause(DocumentTitleEnum.etime.name(),
                            StringUtils.substring(startDate + "00000000000000", 0, 14),
                            StringUtils.substring(endDate + "00000000000000", 0, 14),
                            true, true));
                }
                case "WORD" -> {
                    if (node.getVal() != null && !node.getVal().isEmpty() && StringUtils.isNotBlank(node.getVal().get(0))) {
                        builder.clause(new PhraseClause(
                                List.of(DocumentTitleEnum.title.name(), DocumentTitleEnum.text.name()),
                                node.getVal().get(0), 0));
                    }
                }
                case "TYPES" -> {
                    if (!hasTopTypes && node.getVal() != null && !node.getVal().isEmpty()) {
                        builder.clause(new TermsClause(DocumentTitleEnum.typeIds.name(), cleanVals(node.getVal())));
                    }
                }
                case "TAGS" -> {
                    if (!hasTopTags && node.getVal() != null && !node.getVal().isEmpty()) {
                        builder.clause(new TermsClause(DocumentTitleEnum.tagKeys.name(), lowerVals(node.getVal())));
                    }
                }
                case "ACCURATE" -> {
                    if (!exactPhraseAdded && node.getVal() != null && !node.getVal().isEmpty()
                            && "2".equals(node.getVal().get(0)) && StringUtils.isNotBlank(searchDto.getWord())) {
                        builder.clause(new PhraseClause(
                                List.of(DocumentTitleEnum.title.name(), DocumentTitleEnum.text.name()),
                                searchDto.getWord(), 0));
                    }
                }
                default -> { /* 忽略未知条件 */ }
            }
        }
    }

    private List<String> cleanVals(List<String> vals) {
        return vals.stream().filter(Objects::nonNull).map(String::trim)
                .filter(s -> !s.isEmpty()).distinct().collect(Collectors.toList());
    }

    private List<String> lowerVals(List<String> vals) {
        return cleanVals(vals).stream().map(String::toLowerCase).collect(Collectors.toList());
    }

    /**
     * 判断 searchDto 是否包含任意可下推的过滤条件。
     *
     * <p>四类条件任一非空即视为"有筛选"，调用方应正常进入检索引擎：
     * <ul>
     *   <li>word：标题/正文/标签/分类/用户名的全文匹配关键词</li>
     *   <li>typeIds：结构化分类 id 精确过滤（KEYWORD）</li>
     *   <li>tagKeys：结构化标签 key 精确过滤（KEYWORD）</li>
     *   <li>limits：老接口/视图场景下的过滤条件（TYPES/TAGS/WORD/DATE/ACCURATE），
     *       其中 val 非空才算"有值"（model=ACCURATE 等 val 为空仅控制语义开关，不应被算作筛选条件）</li>
     * </ul>
     *
     * <p>用于 searchByLunceneTextIndex 入口的"全空防御"——避免 List.of(null) 等下游 NPE，
     * 同时不误伤"只传 typeIds/tagKeys/limits 不传 word"的场景（视图、标签关联知识等）。
     */
    private boolean hasAnyFilter(SearchDto searchDto) {
        if (StringUtils.isNotBlank(searchDto.getWord())) {
            return true;
        }
        if (searchDto.getTypeIds() != null && !searchDto.getTypeIds().isEmpty()) {
            return true;
        }
        if (searchDto.getTagKeys() != null && !searchDto.getTagKeys().isEmpty()) {
            return true;
        }
        if (searchDto.getLimits() != null) {
            for (SearchLimitDto limit : searchDto.getLimits()) {
                if (limit != null && limit.getVal() != null && !limit.getVal().isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }


    /**
     * 我的知识
     *
     * @param searchDto
     * @return
     */
    public DocumentResult getMyKnows(@Valid SearchDto searchDto) {
        DataQuery query = DataQuery.getInstance().setDistinct(true, "A.ID")//
                .addRule(new DBRule("CUSERKEY", FarmUserContextLoader.getCurrentUserKey(), "="))//
                .addRule(new DBRule("A.STATE", "1", "="))//
                .addSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC)).setPage(searchDto.getPage()).setPageSize(10);
        if (StringUtils.isNotBlank(searchDto.getWord())) {
            if (searchDto.getWord().trim().indexOf("SYS-") < 0) {
                query.addRule(new DBRule("A.TITLE", searchDto.getWord(), "like"));
            }
        }
        DataResult result = skcKnowServiceImpl.searchSkcKnow(query);
        DocumentResult myresult = new DocumentResult(result, getKnowToIndexDic());
        myresult = loadKnow(myresult);
        myresult.setSearchTitle("我的知识");
        return myresult;
    }

    /**
     * 最新知识(不直接做缓存，在子方法做缓存)
     *
     * @param page 当前页
     * @return
     */
    public DocumentResult getNewKnows(int page, int pageSize) {
        //获得1000条最新知识id
        List<String> knowids = webKnowLoaderService.getNewKnowids(1000, true);
        //通过权限过滤
        Set<String> userKnowids = skcPermissionServiceImpl.getUserReadKnowids(FarmUserContextLoader.getCurrentUserKey(), true);
        knowids = knowids.stream().filter(userKnowids::contains).collect(Collectors.toList());
        //分页
        if (pageSize <= 0 || pageSize > 100) {
            pageSize = 10;
        }
        List<String> currentKnowIds = FarmResultUtils.getListByPage(knowids, page, pageSize);
        List<Map<String, Object>> data = currentKnowIds.stream().map(knowid -> {
            Map<String, Object> node = new HashMap<>();
            node.put("ID", knowid);
            return node;
        }).toList();
        DataResult result = new DataResult(data, page, pageSize, knowids.size());
        //组装知识
        DocumentResult myresult = new DocumentResult(result, getKnowToIndexDic());
        myresult = loadKnow(myresult);
        myresult.setSearchTitle("最新知识");
        return myresult;
    }

    /**
     * ID,TITLE,ETIME,CUSERKEY,EUSERNAME,
     *
     * @return
     */
    private Map<String, String> getKnowToIndexDic() {
        Map<String, String> knowToIndexDic = new HashMap<>();
//                    fileId, //附件id
        knowToIndexDic.put("NONE", DocumentTitleEnum.fileId.name());
//                    id,//id
        // knowToIndexDic.put("ID", DocumentTitleEnum.id.name());
//                    knowId,//知识id
        knowToIndexDic.put("ID", DocumentTitleEnum.knowId.name());
//                    model,//被索引对象类型
        //  knowToIndexDic.put("ID", DocumentTitleEnum.model.name());
//                    text,//正文
//                    title,//标题
        knowToIndexDic.put("TITLE", DocumentTitleEnum.title.name());
        knowToIndexDic.put("ETIME", DocumentTitleEnum.etime.name());
//                    //-------
//                    tagTitles,//标签名称
//                    tagKeys,//标签id
//                    //------
//                    userKey,//作者编号
        knowToIndexDic.put("CUSERKEY", DocumentTitleEnum.userKey.name());
//                    userName,//作者姓名
        knowToIndexDic.put("EUSERNAME", DocumentTitleEnum.userName.name());
        return knowToIndexDic;
    }

    private DocumentResult loadKnow(DocumentResult myresult) {
        myresult.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("id", row.get("knowId"));
                row.put(DocumentTitleEnum.model.name(), IndexModelEnum.KNOW_DOC.name());
                String knowid = (String) row.get("knowId");
                if (StringUtils.isNotBlank(knowid)) {
                    SkcKnow know = skcKnowServiceImpl.getSkcKnowById(knowid, true);
                    if (know != null) {
                        if (StringUtils.isNotBlank(know.getDocdescribe())) {
                            row.put(DocumentTitleEnum.text.name(), Farm2HtmlUtils.getTextByHtml(know.getDocdescribe(), 128, false));
                        } else {
                            row.put(DocumentTitleEnum.text.name(), Farm2HtmlUtils.getTextByHtml(skcKnowServiceImpl.getKnowText(know, true), 128, false));
                        }
                        row.put(DocumentTitleEnum.tagTitles.name(), skcKnowServiceImpl.getKnowIndexTags(know, true).getTitles());
                        row.put(DocumentTitleEnum.title.name(), know.getTitle());
                        row.put(DocumentTitleEnum.etime.name(), know.getEtime());
                        row.put(DocumentTitleEnum.userName.name(), know.getEusername());
                    }
                }
            }
        });
        return myresult;
    }


    /**
     * 检索我的收藏知识
     *
     * @param query
     * @return
     */
    public DocumentResult getMyJoinKnows(UserKnowQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance().setDistinct(true, "C.ID")
                .setPage(query.getPage()).setPageSize(10);

        dataQuery.addSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.DESC));

        if (StringUtils.isNotBlank(query.getWord())) {
            dataQuery.addRule(new DBRule("C.TITLE", query.getWord(), "like"));
        }
        dataQuery.addRule(new DBRule("A.CUSERKEY", FarmUserContextLoader.getCurrentUserKey(), "="));
        DataResult result = socialJoinServiceImpl.searchJoinKnow(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("EUSERNAME", farmUserService.getUserNameByLoginName((String) row.get("CUSERKEY")));
                if (row.get("ID") == null) {
                    row.put("ID", row.get("APPID"));
                    row.put("TITLE", "[该知识不存在]");
                }
            }
        });
        DocumentResult myresult = new DocumentResult(result, getKnowToIndexDic());
        myresult = loadKnow(myresult);
        myresult.setSearchTitle("收藏知识");
        myresult.setSearchType("JOIN_KNOW");
        myresult.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                if (row.get("TITLE") == null) {
                    row.put("TITLE", "[该知识不存在]");
                }
                if (row.get("id") == null) {
                    row.put("id", "NONE");
                }
            }
        });
        return myresult;
    }

    public DocumentResult getMyJoinTags(UserKnowQueryDto query, int pagesize) {
        DataQuery dataQuery = DataQuery.getInstance().setDistinct(true, "C.ID")
                .addSort(new DBSort("C.NAME", DBSort.SORT_TYPE.ASC)).setPage(query.getPage()).setPageSize(pagesize);
        if (StringUtils.isNotBlank(query.getWord())) {
            dataQuery.addRule(new DBRule("C.NAME", query.getWord(), "like"));
        }
        dataQuery.addRule(new DBRule("A.CUSERKEY", FarmUserContextLoader.getCurrentUserKey(), "="));
        DataResult result = socialJoinServiceImpl.searchJoinTag(dataQuery);
        DocumentResult myresult = new DocumentResult(result, getKnowToIndexDic());
        // myresult = loadKnow(myresult);
        myresult.setSearchTitle("收藏标签");
        myresult.setSearchType("JOIN_TAG");
        return myresult;
    }

    /**
     * 我最近访问过的知识
     *
     * @param pagesize
     * @return
     */
    public List<SortKnow> getMyRecentVisitKnows(int pagesize, boolean isCache) {
        String currentUserKey = FarmUserContextLoader.getCurrentUserKey();
        DataResult result = getEventByUserKnow(currentUserKey, isCache);
        List<String> knowIds = new ArrayList<>();
        List<SortKnow> knows = new ArrayList<>();
        Set<String> myKnowids = skcPermissionServiceImpl.getUserReadKnowids(FarmUserContextLoader.getCurrentUserKey(), isCache);
        Set<String> existKnowIds = new HashSet<>();
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                if (!knowIds.contains(row.get("OBJID").toString()) && knowIds.size() < pagesize && myKnowids.contains(row.get("OBJID").toString())) {
                    knowIds.add(row.get("OBJID").toString());
                    SortKnow know = webKnowLoaderService.getKnow(row.get("OBJID").toString());
                    if (know != null && !existKnowIds.contains(know.getId())) {
                        knows.add(know);
                        existKnowIds.add(know.getId());
                    }
                }
            }
        });
        return knows;
    }


    private DataResult getEventByUserKnow(String userKey, boolean isCache) {
        return FarmCaches.getInstance().getCacheData(FarmCaches.getKey(userKey), FarmCacheKeys.EVENT_USER_KNOW_VISIT
                , new FarmCachesCreator() {
                    @Override
                    public Object handle(String key) {
                        return eventLogServiceImpl.searchEventLog(
                                DataQuery.getInstance()
                                        .setDistinct(false) // 不去重，我们要计数！
                                        .setCount(false)
                                        .addSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC))//
                                        .addRule(new DBRule("OBJTYPE", "KNOW", "="))
                                        .addRule(new DBRule("ACTIONTYPE", "VISITE", "="))
                                        .addRule(new DBRule("USERKEY", userKey, "="), StringUtils.isNotBlank(userKey))
                                        // 注意：这里不设 setPageSize，或设一个较大的值（如 10000）
                                        // 如果系统强制分页，请用循环分页读取全部
                                        .setPageSize(100) // 假设单次最多查 1w 条，根据业务调整
                        );
                    }
                }, isCache);
    }


    /**
     * 我访问次数最多的知识（Top N）
     * 优先展示用户个人常用知识，后展示公共常用知识
     *
     * @param pagesize 最多返回多少条
     * @return 按访问次数降序排列的知识列表
     */
    public List<SortKnow> getMyMostVisitedKnows(int pagesize) {
        String currentUserKey = FarmUserContextLoader.getCurrentUserKey();
        // 获取用户有权限阅读的所有知识 ID（用于后续过滤）
        Set<String> readableKnowIds = skcPermissionServiceImpl.getUserReadKnowids(currentUserKey, true);

        // 分别统计个人和公共访问次数
        Map<String, Integer> personalVisitMap = new HashMap<>();
        Map<String, Integer> publicVisitMap = new HashMap<>();

        // 1. 统计个人访问日志
        DataResult personalResult = getEventByUserKnow(currentUserKey, true);
        if (personalResult != null && personalResult.getData() != null) {
            personalResult.runDataHandle(new ResultDataHandle() {
                @Override
                public void handle(Map<String, Object> row) {
                    Object objIdObj = row.get("OBJID");
                    if (objIdObj == null) return;

                    String objId = objIdObj.toString();
                    if (readableKnowIds.contains(objId)) {
                        personalVisitMap.merge(objId, 1, Integer::sum);
                    }
                }
            });
        }

        // 2. 统计公共访问日志
        DataResult publicResult = getEventByUserKnow(null, true);
        if (publicResult != null && publicResult.getData() != null) {
            publicResult.runDataHandle(new ResultDataHandle() {
                @Override
                public void handle(Map<String, Object> row) {
                    Object objIdObj = row.get("OBJID");
                    if (objIdObj == null) return;

                    String objId = objIdObj.toString();
                    if (readableKnowIds.contains(objId)) {
                        publicVisitMap.merge(objId, 1, Integer::sum);
                    }
                }
            });
        }

        // 3. 分别排序，优先取个人常用知识
        List<String> topKnowIds = new ArrayList<>();
        Set<String> addedKnowIds = new HashSet<>();

        // 3.1 先添加个人常用知识（按访问次数降序）
        List<String> personalTopIds = personalVisitMap.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());

        for (String knowId : personalTopIds) {
            if (topKnowIds.size() >= pagesize) break;
            if (!addedKnowIds.contains(knowId)) {
                topKnowIds.add(knowId);
                addedKnowIds.add(knowId);
            }
        }

        // 3.2 如果还没达到 pagesize，从公共常用知识中补充
        if (topKnowIds.size() < pagesize) {
            List<String> publicTopIds = publicVisitMap.entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toList());

            for (String knowId : publicTopIds) {
                if (topKnowIds.size() >= pagesize) break;
                if (!addedKnowIds.contains(knowId)) {
                    topKnowIds.add(knowId);
                    addedKnowIds.add(knowId);
                }
            }
        }

        // 4. 按排序后的顺序加载 SortKnow
        List<SortKnow> knows = new ArrayList<>();
        for (String knowId : topKnowIds) {
            SortKnow know = webKnowLoaderService.getKnow(knowId);
            if (know != null) {
                knows.add(know);
            }
        }
        return knows;
    }


    public int getNewKnowNum() {
        int num = 0;
        DocumentResult result = getNewKnows(1, 10);
        for (Map<String, Object> node : result.getData()) {
            String lastDay = FarmTimeTool.getTimeDate(FarmTimeTool.getDateAddHour(new Date(), -24), "yyyyMMddHHmmss");
            if (node.get("etime").toString().compareTo(lastDay) > 0) {
                num++;
            }
        }
        return num;
    }

    /**
     * 通过检索号检索知识
     *
     * @param word
     * @return
     */
    public DocumentResult searchBySNO(String word) {
        if (StringUtils.isNotBlank(word) && word.trim().length() == 6) {
            if (FarmStringUtils.isInt(word.trim())) {
                int sno = Integer.parseInt(word.trim());
                SkcKnow know = skcKnowServiceImpl.getknowBySno(sno);
                if (know != null) {
                    try {
                        webPermissionService.checkKnowPermissionByRead(know.getId());
                        List<Map<String, Object>> list = new ArrayList<>();
                        Map<String, Object> node = new HashMap<>();
                        //ID,TITLE,ETIME,CUSERKEY,EUSERNAME,
                        node.put("ID", know.getId());
                        node.put("TITLE", know.getTitle());
                        node.put("ETIME", know.getEtime());
                        node.put("CUSERKEY", know.getCuserkey());
                        node.put("EUSERNAME", know.getEusername());
                        list.add(node);
                        DataResult dataResult = new DataResult(list, 1);
                        DocumentResult result = new DocumentResult(dataResult, getKnowToIndexDic());
                        return result;
                    } catch (Exception e) {
                        return new DocumentResult();
                    }
                }
            }
        }
        return new DocumentResult();
    }

    /**
     * 获得分类下的一些知识
     *
     * @param typeId
     * @param maxNum
     * @return
     */
    /**
     * 标题提示检索：只在 title 字段做全文匹配，带权限兜底。
     */
    public DocumentResult searchTitle(String word, int page) {
        int safePage = page <= 0 ? 1 : page;
        SearchRequest request = SearchRequest.builder(SearchEngineManager.INDEX_MAIN)
                .page(new PageRequest(safePage, 10))
                .clause(new MultiMatchClause(
                        List.of(DocumentTitleEnum.title.name()), word, Map.of(), MatchOperator.OR))
                .postFilter(buildPermissionFilter())
                .build();
        return new DocumentResult(searchEngineManager.main().search(request));
    }

    /**
     * 标签关联知识：返回打了指定标签的 KNOW_DOC（精确匹配 tagKeys），带权限兜底。
     */
    public DocumentResult searchRelationTagKnows(String tagKey) {
        SearchRequest request = SearchRequest.builder(SearchEngineManager.INDEX_MAIN)
                .page(new PageRequest(1, 5))
                .clause(new TermClause(DocumentTitleEnum.model.name(), IndexModelEnum.KNOW_DOC.name()))
                .clause(new TermsClause(DocumentTitleEnum.tagKeys.name(), List.of(tagKey.toLowerCase())))
                .postFilter(buildPermissionFilter())
                .build();
        return new DocumentResult(searchEngineManager.main().search(request));
    }

    public List<Map<String, Object>> getTypeKnows(String typeId, int maxNum) {
        SearchRequest request = SearchRequest.builder(SearchEngineManager.INDEX_MAIN)
                .page(new PageRequest(1, maxNum))
                .clause(new TermClause(DocumentTitleEnum.model.name(), IndexModelEnum.KNOW_DOC.name()))
                .clause(new TermsClause(DocumentTitleEnum.typeIds.name(), List.of(typeId)))
                .postFilter(buildPermissionFilter())
                .build();
        SearchResponse response = searchEngineManager.main().search(request);
        return response.hits().stream()
                .map(hit -> (Map<String, Object>) new HashMap<>(hit.fields()))
                .collect(Collectors.toList());
    }
}
