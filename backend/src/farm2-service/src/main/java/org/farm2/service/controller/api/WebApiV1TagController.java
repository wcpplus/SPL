package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.luser.domain.LocalUser;
import org.farm2.service.dto.api.ApiDeleteResultDto;
import org.farm2.service.dto.api.ApiTagBatchDto;
import org.farm2.service.dto.api.ApiTagCreateDto;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.service.SkcTagCategoryRelServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 开放 API — 标签管理（写操作）。
 * <p>
 * 供外部智能体通过 Bearer Token 直接建立/维护系统标签，并绑定到标签类别。
 * 与只读接口 {@code /api/v1/tag/query} 配套。
 * <p>
 * 鉴权：Bearer Token + IP 白名单。<br>
 * 开关：系统参数 {@code farm2.config.openapi.tag.able} 为 false 时拒绝一切写操作。<br>
 * 权限：任意有效接口用户均可增删改标签。<br>
 * 注意：tagkey 由系统按名称拼音自动生成，修改标签名不会改变 tagkey（保持知识引用稳定）。
 *
 * @author cbtg
 */
@RestController
@RequestMapping("/api/v1/tag")
@Slf4j
public class WebApiV1TagController {

    private static final String TAG_API_ENABLED_KEY = "farm2.config.openapi.tag.able";

    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcTagCategoryRelServiceInter skcTagCategoryRelServiceImpl;

    /**
     * 创建标签（按 name 幂等）。
     * <p>同名标签已存在时直接返回其 tagkey/id；{@code updateIfExists}=true 时同时更新非空字段。
     * 传 categoryIds 时把标签绑定到这些类别（已绑定的幂等跳过）。
     */
    @PostMapping
    public FarmResponseResult<?> create(@Valid @RequestBody ApiTagCreateDto request,
                                        HttpServletRequest httpRequest) {
        assertTagApiEnabled();
        authenticateAndLoad(httpRequest);
        try {
            String name = request.getName().trim();
            // 判重：指定类别时在该类别下按 name 判重；未指定类别时全局判重。
            // 先判断是否已存在（决定 created 标记），再统一走 findOrCreateTag 复用/新建并补绑类别。
            List<String> categoryIds = request.getCategoryIds();
            boolean exists;
            if (categoryIds != null && categoryIds.stream().anyMatch(StringUtils::isNotBlank)) {
                exists = findTagNameInCategories(name, categoryIds);
            } else {
                exists = skcTagServiceImpl.getTagsByName(name) != null;
            }
            SkcTag tag = skcTagServiceImpl.findOrCreateTag(name, categoryIds);
            if (exists && Boolean.TRUE.equals(request.getUpdateIfExists())) {
                applyEditableFields(tag, request);
                tag = skcTagServiceImpl.editSkcTagEntity(tag);
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, toItemDto(tag, !exists));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 批量幂等创建标签；可统一绑定到一个类别。
     */
    @PostMapping("/batch")
    public FarmResponseResult<?> batchCreate(@Valid @RequestBody ApiTagBatchDto request,
                                             HttpServletRequest httpRequest) {
        assertTagApiEnabled();
        authenticateAndLoad(httpRequest);
        try {
            String categoryId = StringUtils.trimToNull(request.getCategoryId());
            List<SkcTag> tags = skcTagServiceImpl.batchCreateTags(request.getNames(), categoryId);
            List<Map<String, Object>> items = new ArrayList<>();
            for (SkcTag tag : tags) {
                items.add(toItemDto(tag, null));
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, items);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 修改标签（name/note/state/sortcode；不改 tagkey）。调整类别归属请用 /{id}/categories。
     */
    @PutMapping("/{id}")
    public FarmResponseResult<?> update(@PathVariable String id,
                                        @Valid @RequestBody ApiTagCreateDto request,
                                        HttpServletRequest httpRequest) {
        assertTagApiEnabled();
        authenticateAndLoad(httpRequest);
        try {
            SkcTag tag = skcTagServiceImpl.getSkcTagById(id);
            if (tag == null) {
                throw new RuntimeException("标签不存在:" + id);
            }
            if (StringUtils.isNotBlank(request.getName())) {
                tag.setName(request.getName().trim());
            }
            applyEditableFields(tag, request);
            SkcTag saved = skcTagServiceImpl.editSkcTagEntity(tag);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, toItemDto(saved, false));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 全量覆盖标签的类别归属：请求体为类别 id 列表，未在列表中的既有绑定会被解除。
     */
    @PostMapping("/{id}/categories")
    public FarmResponseResult<?> rebindCategories(@PathVariable String id,
                                                  @RequestBody List<String> categoryIds,
                                                  HttpServletRequest httpRequest) {
        assertTagApiEnabled();
        authenticateAndLoad(httpRequest);
        try {
            SkcTag tag = skcTagServiceImpl.getSkcTagById(id);
            if (tag == null) {
                throw new RuntimeException("标签不存在:" + id);
            }
            skcTagCategoryRelServiceImpl.rebindCategories(id, categoryIds);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, toItemDto(tag, false));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 删除标签。
     * <p>沿用后台既有级联行为：清除所有知识上的该标签关联（by tagkey）。
     * 返回 affectedKnowCount 告知本次清除了多少条知识-标签关联。
     */
    @DeleteMapping("/{id}")
    public FarmResponseResult<?> delete(@PathVariable String id, HttpServletRequest httpRequest) {
        assertTagApiEnabled();
        authenticateAndLoad(httpRequest);
        try {
            SkcTag tag = skcTagServiceImpl.getSkcTagById(id);
            if (tag == null) {
                throw new RuntimeException("标签不存在:" + id);
            }
            int affected = skcTagServiceImpl.countKnowTagRefs(tag.getTagkey());
            skcTagServiceImpl.delSkcTag(id);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new ApiDeleteResultDto(id, affected));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void applyEditableFields(SkcTag tag, ApiTagCreateDto request) {
        if (request.getNote() != null) {
            tag.setNote(request.getNote());
        }
        if (StringUtils.isNotBlank(request.getState())) {
            tag.setState(request.getState().trim());
        }
        if (request.getSortcode() != null) {
            tag.setSortcode(request.getSortcode());
        }
    }

    /**
     * 判断指定类别集合中是否已存在同名标签（任一类别命中即算存在）；未指定类别时按全局名称判断。
     */
    private boolean findTagNameInCategories(String name, List<String> categoryIds) {
        if (categoryIds == null) {
            return skcTagServiceImpl.getTagsByName(name) != null;
        }
        for (String cid : categoryIds) {
            if (StringUtils.isBlank(cid)) {
                continue;
            }
            for (SkcTag t : skcTagServiceImpl.getCategoryTags(cid.trim())) {
                if (t != null && name.equals(t.getName())) {
                    return true;
                }
            }
        }
        return false;
    }

    private Map<String, Object> toItemDto(SkcTag tag, Boolean created) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", tag.getId());
        item.put("name", tag.getName());
        item.put("tagkey", tag.getTagkey());
        item.put("sortcode", tag.getSortcode());
        item.put("state", tag.getState());
        item.put("note", tag.getNote());
        if (created != null) {
            item.put("created", created);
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
