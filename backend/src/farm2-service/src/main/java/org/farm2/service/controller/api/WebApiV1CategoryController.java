package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.luser.domain.LocalUser;
import org.farm2.service.dto.api.ApiCategoryQueryDto;
import org.farm2.service.dto.api.ApiCategorySaveDto;
import org.farm2.service.dto.api.ApiDeleteResultDto;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.skc.domain.SkcTagCategory;
import org.farm2.skc.service.SkcTagCategoryServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 开放 API — 标签类别管理（写操作 + 列表查询）。
 * <p>
 * 标签类别是全局公共资源，用于把标签分组并标注知识标签分级（DOMAIN/ENTITY/SCENE/MANAGE）。
 * 本接口供外部智能体建立/维护标签类别，并在创建标签时拿到合法的 categoryId。
 * <p>
 * 鉴权：Bearer Token + IP 白名单。<br>
 * 开关：写操作受系统参数 {@code farm2.config.openapi.tag.able} 控制（与标签写接口共用开关）；
 * 列表查询不受开关影响。<br>
 * 权限：任意有效接口用户均可增删改。
 *
 * @author cbtg
 */
@RestController
@RequestMapping("/api/v1/category")
@Slf4j
public class WebApiV1CategoryController {

    private static final int MAX_PAGE_SIZE = 200;
    private static final int DEFAULT_PAGE_SIZE = 20;

    /**
     * 标签/类别写接口总开关。
     */
    private static final String TAG_API_ENABLED_KEY = "farm2.config.openapi.tag.able";

    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private SkcTagCategoryServiceInter skcTagCategoryServiceImpl;

    /**
     * 创建标签类别（按 name 幂等）。
     * <p>同名类别已存在时直接返回其 id；{@code updateIfExists}=true 时同时更新非空字段。
     */
    @PostMapping
    public FarmResponseResult<?> create(@Valid @RequestBody ApiCategorySaveDto request,
                                        HttpServletRequest httpRequest) {
        assertTagApiEnabled();
        authenticateAndLoad(httpRequest);
        try {
            String name = request.getName().trim();
            SkcTagCategory category = skcTagCategoryServiceImpl.findByName(name);
            boolean created = false;
            if (category == null) {
                SkcTagCategory entity = new SkcTagCategory();
                entity.setName(name);
                applyEditableFields(entity, request);
                if (StringUtils.isBlank(entity.getState())) {
                    entity.setState("1");
                }
                category = skcTagCategoryServiceImpl.insertSkcTagCategoryEntity(entity);
                created = true;
            } else if (Boolean.TRUE.equals(request.getUpdateIfExists())) {
                applyEditableFields(category, request);
                category = skcTagCategoryServiceImpl.editSkcTagCategoryEntity(category);
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, toItemDto(category, created));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 修改标签类别。
     */
    @PutMapping("/{id}")
    public FarmResponseResult<?> update(@PathVariable String id,
                                        @Valid @RequestBody ApiCategorySaveDto request,
                                        HttpServletRequest httpRequest) {
        assertTagApiEnabled();
        authenticateAndLoad(httpRequest);
        try {
            SkcTagCategory category = skcTagCategoryServiceImpl.getSkcTagCategoryById(id);
            if (category == null) {
                throw new RuntimeException("标签类别不存在:" + id);
            }
            if (StringUtils.isNotBlank(request.getName())) {
                category.setName(request.getName().trim());
            }
            applyEditableFields(category, request);
            SkcTagCategory saved = skcTagCategoryServiceImpl.editSkcTagCategoryEntity(category);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, toItemDto(saved, false));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 删除标签类别（级联删除该类别与标签的关联，不删除标签本身）。类别不直接挂知识，故 affectedKnowCount 恒为 0。
     */
    @DeleteMapping("/{id}")
    public FarmResponseResult<?> delete(@PathVariable String id, HttpServletRequest httpRequest) {
        assertTagApiEnabled();
        authenticateAndLoad(httpRequest);
        try {
            skcTagCategoryServiceImpl.delSkcTagCategory(id);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new ApiDeleteResultDto(id, 0));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 标签类别列表查询（分页），供智能体获取 categoryId。
     */
    @PostMapping("/list")
    public FarmResponseResult<?> list(@RequestBody ApiCategoryQueryDto request,
                                      HttpServletRequest httpRequest) {
        authenticateAndLoad(httpRequest);
        try {
            int page = request.getPage() == null || request.getPage() <= 0 ? 1 : request.getPage();
            int pageSize = request.getPagesize() == null || request.getPagesize() < 5
                    ? DEFAULT_PAGE_SIZE : Math.min(request.getPagesize(), MAX_PAGE_SIZE);
            boolean onlyEnabled = request.getOnlyEnabled() == null || request.getOnlyEnabled();

            DataQuery query = DataQuery.getInstance()
                    .setPage(page).setPageSize(pageSize)
                    .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
            if (StringUtils.isNotBlank(request.getWord())) {
                query.addRule(new DBRule("NAME", request.getWord(), "like"));
            }
            if (StringUtils.isNotBlank(request.getTaglevel())) {
                query.addRule(new DBRule("TAGLEVEL", request.getTaglevel(), "="));
            }
            if (onlyEnabled) {
                query.addRule(new DBRule("STATE", "1", "="));
            }
            DataResult result = skcTagCategoryServiceImpl.searchSkcTagCategory(query);
            List<Map<String, Object>> data = new ArrayList<>();
            for (Map<String, Object> row : result.getData()) {
                Map<String, Object> item = new LinkedHashMap<>(row);
                Object appmodel = item.get("APPMODEL");
                if (appmodel != null && StringUtils.isNotBlank(appmodel.toString())) {
                    item.put("APPMODELS", Arrays.stream(appmodel.toString().split(",")).toList());
                }
                data.add(item);
            }
            Map<String, Object> resp = new HashMap<>();
            resp.put("page", page);
            resp.put("pageSize", pageSize);
            resp.put("totalSize", result.getTotalSize());
            resp.put("totalPage", result.getTotalPage());
            resp.put("data", data);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, resp);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void applyEditableFields(SkcTagCategory category, ApiCategorySaveDto request) {
        if (request.getTaglevel() != null) {
            category.setTaglevel(StringUtils.trimToNull(request.getTaglevel()));
        }
        if (request.getSortcode() != null) {
            category.setSortcode(request.getSortcode());
        }
        if (request.getState() != null) {
            category.setState(request.getState().trim());
        }
        if (request.getNote() != null) {
            category.setNote(request.getNote());
        }
        if (request.getAppmodel() != null) {
            category.setAppmodel(request.getAppmodel().stream()
                    .filter(StringUtils::isNotBlank).map(String::trim).collect(Collectors.joining(",")));
        }
    }

    private Map<String, Object> toItemDto(SkcTagCategory c, boolean created) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", c.getId());
        item.put("name", c.getName());
        item.put("taglevel", c.getTaglevel());
        item.put("sortcode", c.getSortcode());
        item.put("state", c.getState());
        item.put("note", c.getNote());
        item.put("created", created);
        if (StringUtils.isNotBlank(c.getAppmodel())) {
            item.put("appmodel", Arrays.stream(c.getAppmodel().split(",")).toList());
        }
        return item;
    }

    private void assertTagApiEnabled() {
        if (!FarmParameter.getInstance().getBooleanParameter(TAG_API_ENABLED_KEY)) {
            throw new RuntimeException("标签开放接口未启用");
        }
    }

    private void authenticateAndLoad(HttpServletRequest httpRequest) {
        LocalUser apiUser = FarmSkcApiUtils.getApiUser(httpRequest);
        FarmUserContext userContext = farmUserService.getUserByLoginName(apiUser.getLoginname(), true);
        if (userContext == null) {
            throw new RuntimeException("Invalid apiUser:" + apiUser.getLoginname());
        }
        FarmUserContextLoader.put(userContext);
    }
}
