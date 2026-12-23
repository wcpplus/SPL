package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.luser.domain.LocalUser;
import org.farm2.service.dto.api.ApiTypeCreateDto;
import org.farm2.service.dto.api.ApiTypeItemDto;
import org.farm2.service.dto.api.ApiTypeTreeCreateDto;
import org.farm2.service.dto.api.ApiTypeTreeNodeDto;
import org.farm2.service.dto.api.ApiDeleteResultDto;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.SkcTypeTreeNode;
import org.farm2.skc.service.SkcTypeServiceInter;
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
import java.util.List;

/**
 * 开放 API — 知识分类管理（写操作）。
 * <p>
 * 供外部智能体通过 Bearer Token 直接建立/维护知识分类体系，支持单节点增改删与整棵树幂等批量创建。
 * 与只读接口 {@code /api/v1/type/query} 配套。
 * <p>
 * 鉴权：Bearer Token + IP 白名单（与其他 /api/v1 接口一致）。<br>
 * 开关：系统参数 {@code farm2.config.openapi.type.able} 为 false 时拒绝一切写操作。<br>
 * 权限：任意有效接口用户均可增删改分类（分类权限由接口用户身份+开关统一收口，不再做 TYPE_MNG 校验）。
 *
 * @author cbtg
 */
@RestController
@RequestMapping("/api/v1/type")
@Slf4j
public class WebApiV1TypeController {

    /**
     * 分类写接口总开关（运行时系统参数，可在后台「系统参数-安全」中动态启停）。
     */
    private static final String TYPE_API_ENABLED_KEY = "farm2.config.openapi.type.able";

    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;

    /**
     * 创建单个分类（幂等）。
     * <p>同 parentId 下 name 已存在时直接返回其 id；{@code updateIfExists}=true 时同时更新非空字段。
     */
    @PostMapping
    public FarmResponseResult<?> create(@Valid @RequestBody ApiTypeCreateDto request,
                                        HttpServletRequest httpRequest) {
        assertTypeApiEnabled();
        FarmUserContext userContext = authenticate(httpRequest);
        FarmUserContextLoader.put(userContext);
        try {
            String parentId = StringUtils.isBlank(request.getParentId()) ? "NONE" : request.getParentId().trim();
            assertParentExists(parentId);
            String name = request.getName().trim();
            SkcType type = skcTypeServiceImpl.findSkcTypeByNameAndParent(name, parentId);
            if (type == null) {
                SkcType entity = new SkcType();
                entity.setName(name);
                entity.setParentid(parentId);
                applyEditableFields(entity, request);
                type = skcTypeServiceImpl.insertSkcTypeEntity(entity);
            } else if (Boolean.TRUE.equals(request.getUpdateIfExists())) {
                applyEditableFields(type, request);
                type.setParentid(parentId);
                type = skcTypeServiceImpl.editSkcTypeEntity(type);
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, toItemDto(type));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 批量幂等创建分类树。
     * <p>以 baseParentId（默认根 NONE）为根递归创建，同 parentId 下按 name 判重，已存在则复用。
     * 返回创建/复用的全部节点（含 id、parentId），便于调用方拿到每个分类的 id 后续绑定知识。
     */
    @PostMapping("/tree")
    public FarmResponseResult<?> createTree(@Valid @RequestBody ApiTypeTreeCreateDto request,
                                            HttpServletRequest httpRequest) {
        assertTypeApiEnabled();
        FarmUserContext userContext = authenticate(httpRequest);
        FarmUserContextLoader.put(userContext);
        try {
            String baseParentId = StringUtils.isBlank(request.getBaseParentId()) ? "NONE" : request.getBaseParentId().trim();
            assertParentExists(baseParentId);
            List<SkcTypeTreeNode> nodes = toTreeNodes(request.getNodes());
            List<SkcType> all = skcTypeServiceImpl.createTypeTree(baseParentId, nodes);
            List<ApiTypeItemDto> items = new ArrayList<>();
            for (SkcType t : all) {
                items.add(toItemDto(t));
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, items);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 修改分类（name/note/state/sortcode；parentId 传值即移动节点）。
     */
    @PutMapping("/{id}")
    public FarmResponseResult<?> update(@PathVariable String id,
                                        @Valid @RequestBody ApiTypeCreateDto request,
                                        HttpServletRequest httpRequest) {
        assertTypeApiEnabled();
        FarmUserContext userContext = authenticate(httpRequest);
        FarmUserContextLoader.put(userContext);
        try {
            SkcType type = skcTypeServiceImpl.getSkcTypeById(id);
            if (type == null) {
                throw new RuntimeException("分类不存在:" + id);
            }
            if (StringUtils.isNotBlank(request.getName())) {
                type.setName(request.getName().trim());
            }
            if (request.getNote() != null) {
                type.setNote(request.getNote());
            }
            if (request.getState() != null) {
                type.setState(request.getState().trim());
            }
            if (request.getSortcode() != null) {
                type.setSortcode(request.getSortcode());
            }
            SkcType saved = skcTypeServiceImpl.editSkcTypeEntity(type);

            // 改 parentId 即移动节点：须用 moveTreeNode 重建本节点及所有子孙的 treecode，
            // 不能直接 setParentid 后 update（会导致 treecode 与层级错位）。
            if (StringUtils.isNotBlank(request.getParentId())) {
                String newParentId = request.getParentId().trim();
                if (id.equals(newParentId)) {
                    throw new RuntimeException("不能将分类移动到自身下");
                }
                assertParentExists(newParentId);
                if (!newParentId.equals(type.getParentid())) {
                    skcTypeServiceImpl.moveTreeNode(List.of(id), newParentId);
                    saved = skcTypeServiceImpl.getSkcTypeById(id);
                }
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, toItemDto(saved));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 删除分类。
     * <p>沿用后台既有级联行为：解绑该分类下的知识-分类关联；若存在子节点则 service 会抛错（须先删子节点）。
     * 返回 affectedKnowCount 告知本次解绑了多少条知识关联。
     */
    @DeleteMapping("/{id}")
    public FarmResponseResult<?> delete(@PathVariable String id, HttpServletRequest httpRequest) {
        assertTypeApiEnabled();
        FarmUserContext userContext = authenticate(httpRequest);
        FarmUserContextLoader.put(userContext);
        try {
            int affected = skcTypeServiceImpl.countKnowTypeRefs(id);
            skcTypeServiceImpl.delSkcType(id);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new ApiDeleteResultDto(id, affected));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 把请求里的可编辑字段（note/state/sortcode）应用到实体；name/parentId 由调用方单独设置。
     */
    private void applyEditableFields(SkcType entity, ApiTypeCreateDto request) {
        if (request.getNote() != null) {
            entity.setNote(request.getNote());
        }
        if (StringUtils.isNotBlank(request.getState())) {
            entity.setState(request.getState().trim());
        } else if (entity.getState() == null) {
            entity.setState("1");
        }
        if (request.getSortcode() != null) {
            entity.setSortcode(request.getSortcode());
        }
    }

    private List<SkcTypeTreeNode> toTreeNodes(List<ApiTypeTreeNodeDto> dtos) {
        List<SkcTypeTreeNode> nodes = new ArrayList<>();
        if (dtos == null) {
            return nodes;
        }
        for (ApiTypeTreeNodeDto dto : dtos) {
            if (dto == null || StringUtils.isBlank(dto.getName())) {
                continue;
            }
            SkcTypeTreeNode node = new SkcTypeTreeNode();
            node.setName(dto.getName().trim());
            node.setNote(dto.getNote());
            node.setState(dto.getState());
            node.setSortcode(dto.getSortcode());
            node.setChildren(toTreeNodes(dto.getChildren()));
            nodes.add(node);
        }
        return nodes;
    }

    private ApiTypeItemDto toItemDto(SkcType t) {
        ApiTypeItemDto item = new ApiTypeItemDto();
        item.setId(t.getId());
        item.setName(t.getName());
        item.setParentId(t.getParentid());
        item.setTreecode(t.getTreecode());
        item.setLevel(t.getTreecode() == null ? 0 : t.getTreecode().length() / 32);
        item.setSortcode(t.getSortcode());
        item.setKnownum(t.getKnownum());
        item.setState(t.getState());
        item.setNote(t.getNote());
        return item;
    }

    /**
     * 父分类必须存在（根 "NONE" 除外），否则 service 拼 treecode 时会 NPE。
     */
    private void assertParentExists(String parentId) {
        if (StringUtils.isBlank(parentId) || "NONE".equals(parentId)) {
            return;
        }
        if (skcTypeServiceImpl.getSkcTypeById(parentId) == null) {
            throw new RuntimeException("父分类不存在:" + parentId);
        }
    }

    /**
     * 分类写接口开关：系统参数为 false 时直接拒绝。参数缺失时按"启用"处理（Boolean.valueOf 对缺失返回 false，
     * 但参数已在 farm2config.xml 中登记默认 true，正常环境不会缺失）。
     */
    private void assertTypeApiEnabled() {
        if (!FarmParameter.getInstance().getBooleanParameter(TYPE_API_ENABLED_KEY)) {
            throw new RuntimeException("分类开放接口未启用");
        }
    }

    private FarmUserContext authenticate(HttpServletRequest httpRequest) {
        LocalUser apiUser = FarmSkcApiUtils.getApiUser(httpRequest);
        FarmUserContext userContext = farmUserService.getUserByLoginName(apiUser.getLoginname(), true);
        if (userContext == null) {
            throw new RuntimeException("Invalid apiUser:" + apiUser.getLoginname());
        }
        return userContext;
    }
}
