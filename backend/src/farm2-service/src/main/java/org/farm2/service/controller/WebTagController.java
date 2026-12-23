package org.farm2.service.controller;

import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.service.domain.SortKnow;
import org.farm2.service.dto.CategoryTagsQueryDto;
import org.farm2.service.dto.TagTreeNodeDto;
import org.farm2.service.impl.WebKnowLoaderService;
import org.farm2.service.impl.WebKnowTagService;
import org.farm2.service.impl.WebPermissionService;
import org.farm2.service.impl.WebSearchService;
import org.farm2.skc.domain.SkcTagCategory;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.SkcTagCategoryDto;
import org.farm2.skc.dto.SkcTagDto;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.service.*;
import org.farm2.tools.base.FarmCollectionUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.*;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdDto;
import org.farm2.tools.web.dto.IdsDto;
import org.farm2.tools.web.dto.SearchKeyDto;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.farm2.wdap.service.WdapTaskServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/wtag")
public class WebTagController {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private WdapTaskServiceInter wdapTaskServiceImpl;
    @Autowired
    private SkcKnowTagServiceInter skcKnowTagServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private WebKnowLoaderService webKnowLoaderService;
    @Autowired
    private WebKnowTagService webKnowTagService;
    @Autowired
    private WebSearchService webSearchService;
    @Autowired
    private WebPermissionService webPermissionService;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private SkcTagCategoryServiceInter skcTagCategoryServiceImpl;

    @PostMapping("/loadAppModelTags")
    public FarmResponseResult loadAppModelTags(@RequestBody IdsDto keys) {
        if (keys.getIds().isEmpty()) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, List.of());
        }
        List<SkcTagCategory> categorys = skcTagCategoryServiceImpl.getSkcTagCategorys(DataQuery.getInstance().setCount(false)
                .addRule(new SqlRule("AND (" + FarmSqls.getOrLikes(keys.getIds()) + ")", keys.getIds().stream().map(node -> "%" + node + "%").toList()))
                .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC)));
        List<SkcTagCategoryDto> categoryDtos = categorys.stream()
                .map(node -> {
                    SkcTagCategoryDto catgoryDto = FarmBeanUtils.copyProperties(node, new SkcTagCategoryDto());
                    catgoryDto.setTags(skcTagServiceImpl.getCategoryTags(node.getId()));
                    return catgoryDto;
                }).toList();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, categoryDtos);
    }

    /**
     * 根据标签类别的业务类别查询全部标签
     *
     * @param key 标签类别的业务类别
     * @return
     */
    @PostMapping("/loadTagByCategoryModel")
    public FarmResponseResult loadTagByCategoryModel(@RequestBody IdDto key) {
        //先查出类别
        List<SkcTagCategory> categories = skcTagCategoryServiceImpl.getSkcTagCategorys(DataQuery.getInstance()
                .addRule(new DBRule("APPMODEL", key.getId(), "like")));
        //在查出标签
        List<SkcTagDto> tags = skcTagServiceImpl.getTagByCategorys(categories.stream().map(SkcTagCategory::getId).toList());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, tags);
    }


    /**
     * 获得当前用户最近浏览过知识的标签
     *
     * @return
     */
    @PostMapping("/categorys")
    public FarmResponseResult categorys(@RequestBody SearchKeyDto key) {
        DataQuery query = DataQuery.getInstance()
                .addSort(new DBSort("CTIME", DBSort.SORT_TYPE.ASC)).setPageSize(20);
        if (StringUtils.isNotBlank(key.getKey())) {
            query.addRule(new DBRule("NAME", key.getKey(), "like"));
        }
        List<SkcTagCategory> categorys = skcTagCategoryServiceImpl
                .getSkcTagCategorys(query);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, categorys);
    }


    /**
     * 按标签分级(taglevel)加载标签类别及其下的标签
     * <p>
     * 入参 {@link CategoryTagsQueryDto}：
     * <ul>
     *   <li>key      ：标签名模糊过滤（在类别下的标签集合中过滤），可空</li>
     *   <li>taglevel ：标签分级枚举名 DOMAIN/ENTITY/SCENE/MANAGE，空表示"全部"</li>
     *   <li>appmodels：业务模型 APPMODEL key 列表；仅在 taglevel 为空("全部"tab)时生效。
     *                  <b>不做过滤</b>：命中的类别单独作为"业务相关"分组返回 (appmodelGroups)。</li>
     *   <li>typeids  ：当前知识所属分类 id 列表；仅在 taglevel 为空("全部"tab)时生效。
     *                  <b>不做过滤</b>：命中的标签按类别聚合后作为"分类相关"分组返回 (typeGroups)。</li>
     * </ul>
     * 出参对象：
     * <ul>
     *   <li>categories ：主列表 List&lt;SkcTagCategoryDto&gt;（所有 taglevel 非空且过滤后非空的类别，SORTCODE 升序）</li>
     *   <li>appmodelGroups：命中 appmodels 的类别及其标签（仅"全部"tab 有值；否则为空数组）</li>
     *   <li>typeGroups   ：命中 typeids 的类别（tagdtos 仅保留命中标签；仅"全部"tab 有值；否则为空数组）</li>
     * </ul>
     * 前端负责在渲染 categories 时对 appmodelGroups/typeGroups 已出现过的 tagkey 做向下去重。
     */
    @PostMapping("/categoryTags")
    public FarmResponseResult categoryTags(@RequestBody CategoryTagsQueryDto req) {
        boolean isAllTab = StringUtils.isBlank(req.getTaglevel());
        // pageSize=30：弹窗需要覆盖所有分级，DataQuery 默认 10 会截断"全部"tab；30 足以覆盖当前类别规模
        DataQuery query = DataQuery.getInstance().setCount(false).setPageSize(30)
                .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        if (!isAllTab) {
            // 指定分级
            query.addRule(new DBRule("TAGLEVEL", req.getTaglevel(), "="));
        } else {
            // "全部" tab：仅返回已设分级的类别（taglevel 非空）；appmodels/typeids 不再作为过滤条件
            query.addRule(new SqlRule("AND TAGLEVEL IS NOT NULL AND TAGLEVEL <> ''", java.util.Collections.emptyList()));
        }
        List<SkcTagCategory> categories = skcTagCategoryServiceImpl.getSkcTagCategorys(query);
        String nameKey = StringUtils.isBlank(req.getKey()) ? null : req.getKey().trim().toLowerCase();
        // "全部" tab 才计算 hit 集合
        Set<String> typeTagKeys = null;
        List<String> appmodels = null;
        if (isAllTab) {
            if (req.getTypeids() != null && !req.getTypeids().isEmpty()) {
                List<String> typeids = req.getTypeids().stream()
                        .filter(StringUtils::isNotBlank).map(String::trim).toList();
                if (!typeids.isEmpty()) {
                    typeTagKeys = skcTypeServiceImpl.getTypeTags(typeids).stream()
                            .map(WebTagDto::getTagkey)
                            .filter(StringUtils::isNotBlank)
                            .collect(Collectors.toSet());
                    if (typeTagKeys.isEmpty()) {
                        typeTagKeys = null;
                    }
                }
            }
            if (req.getAppmodels() != null && !req.getAppmodels().isEmpty()) {
                appmodels = req.getAppmodels().stream()
                        .filter(StringUtils::isNotBlank).map(String::trim).toList();
                if (appmodels.isEmpty()) {
                    appmodels = null;
                }
            }
        }
        // ---- 主列表 ----
        List<SkcTagCategoryDto> categoryDtos = new ArrayList<>();
        // 缓存每个 category → 过滤后 tagdtos，用于后续聚合，避免重复过滤
        Map<String, List<WebTagDto>> categoryTagsMap = new LinkedHashMap<>();
        Map<String, SkcTagCategory> categoryMap = new LinkedHashMap<>();
        for (SkcTagCategory category : categories) {
            List<WebTagDto> tags = skcTagCategoryServiceImpl.getCategoryTags(category.getId());
            tags = tags.stream()
                    .filter(t -> t != null && StringUtils.isNotBlank(t.getTagkey()))
                    .filter(t -> webPermissionService.isUserUseTag(t.getTagkey()))
                    .filter(t -> nameKey == null
                            || (t.getName() != null && t.getName().toLowerCase().contains(nameKey)))
                    .collect(Collectors.toList());
            if (tags.isEmpty()) {
                continue;
            }
            SkcTagCategoryDto dto = FarmBeanUtils.copyProperties(category, new SkcTagCategoryDto());
            dto.setTagdtos(tags);
            categoryDtos.add(dto);
            categoryTagsMap.put(category.getId(), tags);
            categoryMap.put(category.getId(), category);
        }
        // ---- 业务相关分组：命中 appmodels 的类别整体前置（含全量 tagdtos）----
        List<SkcTagCategoryDto> appmodelGroups = new ArrayList<>();
        if (appmodels != null) {
            final List<String> appmodelsFinal = appmodels;
            for (Map.Entry<String, SkcTagCategory> entry : categoryMap.entrySet()) {
                SkcTagCategory cat = entry.getValue();
                String appmodel = cat.getAppmodel();
                if (StringUtils.isBlank(appmodel)) continue;
                boolean hit = appmodelsFinal.stream().anyMatch(appmodel::contains);
                if (hit) {
                    SkcTagCategoryDto dto = FarmBeanUtils.copyProperties(cat, new SkcTagCategoryDto());
                    dto.setTagdtos(categoryTagsMap.get(entry.getKey()));
                    appmodelGroups.add(dto);
                }
            }
        }
        // ---- 分类相关分组：命中 typeids 的标签按类别聚合（每类别仅保留命中标签）----
        List<SkcTagCategoryDto> typeGroups = new ArrayList<>();
        if (typeTagKeys != null) {
            final Set<String> hitKeys = typeTagKeys;
            for (Map.Entry<String, List<WebTagDto>> entry : categoryTagsMap.entrySet()) {
                List<WebTagDto> hitTags = entry.getValue().stream()
                        .filter(t -> hitKeys.contains(t.getTagkey()))
                        .toList();
                if (hitTags.isEmpty()) continue;
                SkcTagCategory cat = categoryMap.get(entry.getKey());
                SkcTagCategoryDto dto = FarmBeanUtils.copyProperties(cat, new SkcTagCategoryDto());
                dto.setTagdtos(hitTags);
                typeGroups.add(dto);
            }
        }
        // ---- 自定义标签候选（type=3）：仅"全部"tab 生效 ----
        // 触发条件全部满足才下发：
        //   1) isAllTab（分级 tab 属于系统内置概念，与自定义标签不匹配）
        //   2) req.key 非空 && trim 后非空
        //   3) trim 后长度 < 24（沿用旧版 /api/wtag/search 里的上限，防止用户把大段文本当标签）
        //   4) farm2.config.permission.cdtag.able == true（系统允许自定义标签）
        //   5) 输入不与 categoryDtos / appmodelGroups / typeGroups 中任一标签的 name 精确相等
        //      —— 已有系统标签就走系统标签，不再冗余展示自定义候选
        // 满足则下发 WebTagDto{tagkey=name=key.trim(), type="3"}；否则不 put 该键，前端就不渲染。
        WebTagDto customTag = null;
        if (isAllTab && StringUtils.isNotBlank(req.getKey())) {
            String customKey = req.getKey().trim();
            if (!customKey.isEmpty() && customKey.length() < 24
                    && FarmParameter.getInstance().getBooleanParameter("farm2.config.permission.cdtag.able")) {
                Set<String> existingNames = new HashSet<>();
                for (SkcTagCategoryDto dto : categoryDtos) {
                    collectTagNames(dto, existingNames);
                }
                for (SkcTagCategoryDto dto : appmodelGroups) {
                    collectTagNames(dto, existingNames);
                }
                for (SkcTagCategoryDto dto : typeGroups) {
                    collectTagNames(dto, existingNames);
                }
                if (!existingNames.contains(customKey)) {
                    customTag = new WebTagDto();
                    customTag.setTagkey(customKey);
                    customTag.setName(customKey);
                    customTag.setType("3");
                }
            }
        }
        Map<String, Object> body = new HashMap<>();
        body.put("categories", categoryDtos);
        body.put("appmodelGroups", appmodelGroups);
        body.put("typeGroups", typeGroups);
        // customTag 允许为 null；前端按 falsy 判断是否渲染
        body.put("customTag", customTag);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, body);
    }

    /**
     * 把 SkcTagCategoryDto.tagdtos 里所有非空 name 收集到 set 中，供"自定义标签候选"判重使用。
     * 说明：仅比较 name，因为自定义标签 tagkey=name（沿用旧版 /api/wtag/search 规则），
     *      系统标签的 tagkey 与 name 通常不同，用 name 做相等判断可覆盖两类。
     */
    private void collectTagNames(SkcTagCategoryDto dto, Set<String> sink) {
        if (dto == null || dto.getTagdtos() == null) {
            return;
        }
        for (WebTagDto tag : dto.getTagdtos()) {
            if (tag != null && StringUtils.isNotBlank(tag.getName())) {
                sink.add(tag.getName());
            }
        }
    }


    /**
     * 获得当前用户最近浏览过知识的标签
     *
     * @return
     */
    @PostMapping("/recently")
    public FarmResponseResult recentlyTag() {
        if (!FarmUserContextLoader.isLogin()) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, List.of());
        }
        List<SortKnow> knows = webSearchService.getMyRecentVisitKnows(5, true);
        List<WebTagDto> tags = new ArrayList<>();
        Set<String> tagkeys = new HashSet<>();
        for (SortKnow know : knows) {
            List<WebTagDto> knowtags = skcKnowServiceImpl.getKnowTagDtos(know.getId(), true);
            for (WebTagDto tag : knowtags) {
                if (!tagkeys.contains(tag.getTagkey())) {
                    tagkeys.add(tag.getTagkey());
                    tags.add(tag);
                }
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, tags);
    }


    /**
     * 查询标签下的知识（返回tree结构）
     *
     * @param key
     * @return
     */
    @PreAuthorize("@farmAction.has('wtag.knows')")
    @PostMapping("/knows")
    public FarmResponseResult knows(@RequestBody SearchKeyDto key) {
        List<TagTreeNodeDto> typeknows = new ArrayList<>();
        SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(key.getKey());
        if (tag == null) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, typeknows);
        }
        List<SortKnow> knows = webKnowLoaderService.getTagKnows(tag);
        List<TagTreeNodeDto> treeKnows = webKnowTagService.loadTreeKnows(tag, knows);
        Farm2Events.builder(F2EObjectT.TAG, tag.getId(), F2EActionT.VISITE).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, treeKnows);
    }

    /**
     * 查询标签下的知识（返回tree结构）
     *
     * @param key
     * @return
     */
    @PreAuthorize("@farmAction.has('wtag.types')")
    @PostMapping("/types")
    public FarmResponseResult types(@RequestBody SearchKeyDto key) {
        List<TagTreeNodeDto> typeknows = new ArrayList<>();
        SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(key.getKey());
        if (tag == null) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, typeknows);
        }
        List<TagTreeNodeDto> treeKnows = webKnowTagService.loadTreeKnows(tag, new ArrayList<>());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, treeKnows);
    }


    /**
     * 判断用户是否有标签的管理权限
     *
     * @param key
     * @return
     */
    @PostMapping("/mngpop")
    public FarmResponseResult mngpop(@RequestBody WebTagDto key) {
        Set<String> tagTypes = skcTagServiceImpl.getTagTypeids(key.getTagkey(), true);
        boolean isHas = webPermissionService.isHashTypeManagerPop(tagTypes);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, isHas);
    }


    @PostMapping("/info")
    public FarmResponseResult info(@RequestBody IdDto key) {
        SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(key.getId());
        int num = 0;
        if (tag == null) {
            num = skcTagServiceImpl.getTagKnowNumByTitle(key.getId());
        } else {
            num = skcTagServiceImpl.getTagKnowNumByKey(tag.getTagkey());
        }
        Map<String, Object> info = new HashMap<>();
        info.put("num", num);
        info.put("tag", tag);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, info);
    }

    @PostMapping("/tag")
    public FarmResponseResult tag(@RequestBody IdDto key) {
        SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(key.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, tag);
    }

    @PostMapping("/tags")
    public FarmResponseResult tags(@RequestBody IdsDto keys) {
        List<WebTagDto> tags = skcTagServiceImpl.getWebTags(String.join(",", keys.getIds()));
        // 本接口用于"选标签"场景的回填：AI 选标签(tag_form.vue) 与智能应用参数表单(param_Fields_form.vue) 均只调这里。
        // 当参数关闭"允许自定义标签"时，过滤掉库外的自定义标签(type=3)——
        // 避免 LLM 编造 tagkey 或历史遗留自定义 key 被当作候选带入"选标签"流程。
        // 边界：本过滤仅对 Controller 层生效；SkcTagServiceInter#getWebTags 底层仍保留 type=3 回填能力，
        //      供各展示路径(知识/课程/题目/学习计划等 30+ 处调用)读取历史自定义标签时不丢数据。
        if (!FarmParameter.getInstance().getBooleanParameter("farm2.config.permission.cdtag.able")) {
            tags = tags.stream().filter(t -> !"3".equals(t.getType())).toList();
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, tags);
    }
}
