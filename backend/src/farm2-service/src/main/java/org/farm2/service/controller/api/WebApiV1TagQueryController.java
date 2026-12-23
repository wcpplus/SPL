package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.luser.domain.LocalUser;
import org.farm2.service.dto.api.ApiTagItemDto;
import org.farm2.service.dto.api.ApiTagQueryDto;
import org.farm2.service.dto.api.ApiTagQueryResultDto;
import org.farm2.service.impl.WebPermissionService;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.skc.domain.SkcTagCategory;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.service.SkcTagCategoryServiceInter;
import org.farm2.skc.service.SkcTagCategoryRelServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 开放 API — 系统标签查询
 * <p>
 * 供外部 AI 系统在调用 /api/v1/know/upload 前查询合法的 tagkey。
 * <p>
 * 支持的查询条件：
 * <ul>
 *   <li>word          —— 标签名称模糊匹配（不直接匹配 tagkey；tagkey 精确校验请用 tagKeys）</li>
 *   <li>taglevel      —— 标签等级 DOMAIN/ENTITY/SCENE/MANAGE（对应 SkcTagCategory.taglevel）</li>
 *   <li>categoryIds   —— 精确类别 id 列表（多个之间 OR）</li>
 *   <li>categoryNames —— 类别名称列表（模糊匹配，多个之间 OR）</li>
 *   <li>tagKeys       —— 精确 tagkey 列表（多个之间 OR）</li>
 *   <li>onlyEnabled   —— 是否仅返回启用（默认 true）</li>
 * </ul>
 * <p>
 * 权限过滤：{@link WebPermissionService#isUserUseTag} —— 若标签未挂任何分类则视为公共标签，
 * 否则要求接口用户在标签绑定的至少一个分类上有<b>写</b>权限（与内部标签选择器保持一致）。
 * <p>
 * 返回策略：一个标签可能挂在 N 个类别下 —— 采用"扁平返回 + 类别信息内嵌"，同一 tagkey 若归属 N 个
 * 命中类别就返回 N 条（categoryId/categoryName/taglevel 不同）。调用方按 tagkey 去重即可，
 * 也方便按类别筛选。
 */
@RestController
@RequestMapping("/api/v1/tag/query")
@Slf4j
public class WebApiV1TagQueryController {

    /**
     * 分页每页最大条数（超出被截断），防止外部误传超大值把 DB 打满
     */
    private static final int MAX_PAGE_SIZE = 200;

    /**
     * 分页默认每页条数（当调用方传的 pagesize < 5 时按此值处理）
     */
    private static final int DEFAULT_PAGE_SIZE = 20;

    /**
     * 类别过滤后单次拉取"类别下标签关联"的上限，超出被截断（防止极端类别下万级标签把内存打爆）
     */
    private static final int MAX_TAGS_PER_CATEGORY = 5000;

    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcTagCategoryServiceInter skcTagCategoryServiceImpl;
    @Autowired
    private SkcTagCategoryRelServiceInter skcTagCategoryRelServiceImpl;
    @Autowired
    private WebPermissionService webPermissionService;

    /**
     * 标签查询主入口
     */
    @PostMapping
    public FarmResponseResult<?> query(@RequestBody ApiTagQueryDto request,
                                       HttpServletRequest httpRequest) {
        FarmUserContext userContext = authenticate(httpRequest);
        FarmUserContextLoader.put(userContext);
        try {
            int page = request.getPage() == null || request.getPage() <= 0 ? 1 : request.getPage();
            int pageSize = request.getPagesize() == null || request.getPagesize() < 5
                    ? DEFAULT_PAGE_SIZE : Math.min(request.getPagesize(), MAX_PAGE_SIZE);
            boolean onlyEnabled = request.getOnlyEnabled() == null || request.getOnlyEnabled();

            // 1. 先算类别过滤：由 taglevel + categoryIds + categoryNames 组合出<b>命中类别集合</b>。
            //    传了任一"类别相关"条件 -> categoryFilterActive=true，命中类别集合可以为空（=> 无结果）。
            //    什么条件都没传 -> categoryFilterActive=false，走"直接查标签表"的快路径。
            List<SkcTagCategory> hitCategories = null;
            boolean categoryFilterActive = StringUtils.isNotBlank(request.getTaglevel())
                    || (request.getCategoryIds() != null && !request.getCategoryIds().isEmpty())
                    || (request.getCategoryNames() != null && !request.getCategoryNames().isEmpty());
            if (categoryFilterActive) {
                hitCategories = queryHitCategories(request);
                if (hitCategories.isEmpty()) {
                    return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                            emptyResult(page, pageSize));
                }
            }

            // 2. 根据是否有类别过滤走两条路径：
            //    (a) 无类别过滤 -> 直接查 SkcTag 表分页 + word/tagKeys/onlyEnabled
            //    (b) 有类别过滤 -> 从关联表拿命中类别下的 tagid 集合，再查标签、生成 (tag × 命中类别) 扁平对
            List<ApiTagItemDto> allItems = categoryFilterActive
                    ? loadByCategories(hitCategories, request, onlyEnabled)
                    : loadTagsFlat(request, onlyEnabled);

            // 3. 应用标签级权限过滤：webPermissionService.isUserUseTag
            //    该方法内部读线程上下文 (FarmUserContextLoader.getCurrentUserKey())，
            //    上面已 FarmUserContextLoader.put(userContext)，保证语义正确。
            List<ApiTagItemDto> filtered = new ArrayList<>();
            for (ApiTagItemDto item : allItems) {
                if (webPermissionService.isUserUseTag(item.getTagkey())) {
                    filtered.add(item);
                }
            }

            // 4. 分页 —— 内存分页，因权限/类别过滤是应用层过滤，SQL 分页会导致某页凑不满
            int total = filtered.size();
            int fromIdx = Math.min((page - 1) * pageSize, total);
            int toIdx = Math.min(fromIdx + pageSize, total);
            List<ApiTagItemDto> pageData = filtered.subList(fromIdx, toIdx);

            ApiTagQueryResultDto resp = new ApiTagQueryResultDto();
            resp.setPage(page);
            resp.setPageSize(pageSize);
            resp.setTotalSize(total);
            resp.setTotalPage(total == 0 ? 0 : (int) Math.ceil(total * 1.0 / pageSize));
            resp.setData(new ArrayList<>(pageData));
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, resp);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 计算"命中类别集合"—— 三个"类别相关"条件之间是 AND：
     * <ul>
     *   <li>taglevel 命中：SkcTagCategory.taglevel = 值</li>
     *   <li>categoryIds：SkcTagCategory.id IN 传入集合</li>
     *   <li>categoryNames：任一名称模糊命中 —— 逐个查询后合并（DataQuery 的 rule 不方便表达"多个 like 的 OR"）</li>
     * </ul>
     */
    private List<SkcTagCategory> queryHitCategories(ApiTagQueryDto request) {
        // 起点集合：先按 taglevel + categoryIds 走一次 SQL
        DataQuery query = DataQuery.getInstance().setPageSizeAll().setCount(false)
                .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        if (StringUtils.isNotBlank(request.getTaglevel())) {
            query.addRule(new DBRule("TAGLEVEL", request.getTaglevel(), "="));
        }
        if (request.getCategoryIds() != null && !request.getCategoryIds().isEmpty()) {
            query.addRule(new WhereInRule("ID", new HashSet<>(request.getCategoryIds())));
        }
        List<SkcTagCategory> base = skcTagCategoryServiceImpl.getSkcTagCategorys(query);

        // 若还有 categoryNames，则再按名称模糊过滤（AND）
        if (request.getCategoryNames() != null && !request.getCategoryNames().isEmpty()) {
            List<String> names = request.getCategoryNames().stream()
                    .filter(StringUtils::isNotBlank)
                    .collect(Collectors.toList());
            if (!names.isEmpty()) {
                base = base.stream().filter(c -> {
                    if (c.getName() == null) return false;
                    for (String n : names) {
                        if (c.getName().contains(n)) return true;
                    }
                    return false;
                }).collect(Collectors.toList());
            }
        }
        return base;
    }

    /**
     * 类别过滤路径：把 (类别, 标签) 展平成一条条 ApiTagItemDto。
     * <p>
     * 同一 tag 命中多个类别时会返回多条（每条 categoryId 不同）。这是有意为之：
     * 调用方看得到"某 tag 来自哪个类别"，也保留了按标签等级过滤后仍能区分类别的能力。
     */
    private List<ApiTagItemDto> loadByCategories(List<SkcTagCategory> hitCategories,
                                                 ApiTagQueryDto request,
                                                 boolean onlyEnabled) {
        // 1. 汇总所有命中类别下的 tagid，同时记录 tagid -> 归属类别列表
        Map<String, List<SkcTagCategory>> tagIdToCats = new LinkedHashMap<>();
        for (SkcTagCategory cat : hitCategories) {
            Set<String> tagIds = skcTagCategoryRelServiceImpl.getCategoryTagIds(cat.getId(), MAX_TAGS_PER_CATEGORY);
            for (String tagId : tagIds) {
                tagIdToCats.computeIfAbsent(tagId, k -> new ArrayList<>()).add(cat);
            }
        }
        if (tagIdToCats.isEmpty()) {
            return Collections.emptyList();
        }

        // 2. 按 tagid 集合 + word + tagKeys + onlyEnabled 查 SkcTag 表
        DataQuery tagQuery = DataQuery.getInstance().setPageSizeAll().setCount(false)
                .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                .addRule(new WhereInRule("ID", tagIdToCats.keySet()));
        applyTagLevelFilters(tagQuery, request, onlyEnabled);
        List<SkcTag> tags = skcTagServiceImpl.getSkcTags(tagQuery);

        // 3. 展平：每个 tag × 其归属的每个命中类别 -> 一条 item
        List<ApiTagItemDto> items = new ArrayList<>();
        for (SkcTag tag : tags) {
            List<SkcTagCategory> cats = tagIdToCats.get(tag.getId());
            if (cats == null || cats.isEmpty()) {
                // 理论不会到这里（tagQuery 用 tagIdToCats.keySet 收口），保底走无类别路径
                items.add(toItemDto(tag, null));
                continue;
            }
            for (SkcTagCategory cat : cats) {
                items.add(toItemDto(tag, cat));
            }
        }
        return items;
    }

    /**
     * 无类别过滤路径：直接查 SkcTag 表。此时返回的 categoryId/categoryName/taglevel 都为 null。
     */
    private List<ApiTagItemDto> loadTagsFlat(ApiTagQueryDto request, boolean onlyEnabled) {
        DataQuery tagQuery = DataQuery.getInstance().setPageSizeAll().setCount(false)
                .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        applyTagLevelFilters(tagQuery, request, onlyEnabled);
        List<SkcTag> tags = skcTagServiceImpl.getSkcTags(tagQuery);
        List<ApiTagItemDto> items = new ArrayList<>();
        for (SkcTag tag : tags) {
            items.add(toItemDto(tag, null));
        }
        return items;
    }

    /**
     * 将 word / tagKeys / onlyEnabled 追加到标签表的查询条件上（无类别过滤路径与有类别过滤路径共用）。
     */
    private void applyTagLevelFilters(DataQuery tagQuery, ApiTagQueryDto request, boolean onlyEnabled) {
        if (StringUtils.isNotBlank(request.getWord())) {
            // NAME like 是最常用模糊过滤；tagkey 模糊命中率靠 word 语义覆盖
            tagQuery.addRule(new DBRule("NAME", request.getWord(), "like"));
        }
        if (request.getTagKeys() != null && !request.getTagKeys().isEmpty()) {
            Set<String> keys = request.getTagKeys().stream()
                    .filter(Objects::nonNull).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
            if (!keys.isEmpty()) {
                tagQuery.addRule(new WhereInRule("TAGKEY", keys));
            }
        }
        if (onlyEnabled) {
            tagQuery.addRule(new DBRule("STATE", "1", "="));
        }
    }

    /**
     * SkcTag + SkcTagCategory -> ApiTagItemDto；category 为 null 表示未挂类别或无类别过滤时的展平返回。
     */
    private ApiTagItemDto toItemDto(SkcTag tag, SkcTagCategory cat) {
        ApiTagItemDto item = new ApiTagItemDto();
        item.setTagkey(tag.getTagkey());
        item.setName(tag.getName());
        item.setSortcode(tag.getSortcode());
        item.setState(tag.getState());
        item.setNote(tag.getNote());
        if (cat != null) {
            item.setCategoryId(cat.getId());
            item.setCategoryName(cat.getName());
            item.setTaglevel(cat.getTaglevel());
        }
        return item;
    }

    /**
     * 权限白名单/条件命中为空时返回的空结构，保留分页参数便于前端渲染。
     */
    private ApiTagQueryResultDto emptyResult(int page, int pageSize) {
        ApiTagQueryResultDto empty = new ApiTagQueryResultDto();
        empty.setPage(page);
        empty.setPageSize(pageSize);
        empty.setTotalSize(0);
        empty.setTotalPage(0);
        empty.setData(Collections.emptyList());
        return empty;
    }

    /**
     * 校验接口用户身份（token、IP 白名单）并加载权限过滤所需的 FarmUserContext。
     */
    private FarmUserContext authenticate(HttpServletRequest httpRequest) {
        LocalUser apiUser = FarmSkcApiUtils.getApiUser(httpRequest);
        FarmUserContext userContext = farmUserService.getUserByLoginName(apiUser.getLoginname(), true);
        if (userContext == null) {
            throw new RuntimeException("Invalid apiUser:" + apiUser.getLoginname());
        }
        return userContext;
    }
}
