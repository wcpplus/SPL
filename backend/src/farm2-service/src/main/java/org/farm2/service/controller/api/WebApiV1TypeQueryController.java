package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.luser.domain.LocalUser;
import org.farm2.service.dto.api.ApiTypeItemDto;
import org.farm2.service.dto.api.ApiTypeQueryDto;
import org.farm2.service.dto.api.ApiTypeQueryResultDto;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 开放 API — 知识分类查询
 * <p>
 * 供外部 AI 系统在调用 /api/v1/know/upload 前查询合法的分类 id。
 * <p>
 * 鉴权：Bearer Token + IP 白名单（与其他 /api/v1 接口一致）。<br>
 * 权限过滤：结果一律用 {@code getUserReadTypeids} 白名单收口，无权限分类不出现在返回中。
 */
@RestController
@RequestMapping("/api/v1/type/query")
@Slf4j
public class WebApiV1TypeQueryController {

    /**
     * 分页每页最大条数（超出被截断），防止外部误传超大值把 DB 打满
     */
    private static final int MAX_PAGE_SIZE = 200;

    /**
     * 分页默认每页条数（当调用方传的 pagesize < 5 时按此值处理）
     */
    private static final int DEFAULT_PAGE_SIZE = 20;

    /**
     * 树形模式下最多返回的可读分类总数（用于防止分类树规模异常时把响应拉爆）
     */
    private static final int MAX_TREE_NODES = 5000;

    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;

    /**
     * 分类查询
     * <p>
     * 默认返回<b>扁平分页列表</b>；传 {@code returnTree=true} 时返回<b>完整树</b>（不分页，仅返回接口用户可读的分类）。
     * <p>
     * 权限过滤策略：先从 {@link SkcPermissionServiceInter#getUserReadTypeids} 拿到接口用户可读的
     * 分类 id 白名单；随后按 word/parentId/onlyEnabled 过滤，最后按白名单裁剪。
     * 因此，即便某分类通过条件命中，若接口用户无阅读权限也不会出现在返回中。
     *
     * @param request     查询条件
     * @param httpRequest http 请求
     * @return {@link ApiTypeQueryResultDto}
     */
    @PostMapping
    public FarmResponseResult<?> query(@RequestBody ApiTypeQueryDto request,
                                       HttpServletRequest httpRequest) {
        FarmUserContext userContext = authenticate(httpRequest);
        FarmUserContextLoader.put(userContext);
        try {
            Set<String> readableIds = skcPermissionServiceImpl.getUserReadTypeids(userContext.getLoginname(), true);
            if (readableIds == null || readableIds.isEmpty()) {
                return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, emptyResult(request));
            }

            boolean returnTree = Boolean.TRUE.equals(request.getReturnTree());
            boolean onlyEnabled = request.getOnlyEnabled() == null || request.getOnlyEnabled();

            if (returnTree) {
                return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                        buildTreeResult(request, readableIds, onlyEnabled));
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                    buildFlatResult(request, readableIds, onlyEnabled));
        } finally {
            // 与其他 /api/v1 Controller 一致：清理线程上下文，避免污染后续请求
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 扁平分页模式：仅命中"当前页"所需的一段结果 —— 通过 DataQuery 的 page/pageSize 直接分页。
     * <p>
     * 注意：由于白名单是应用层过滤，理论上单页可能被过滤后凑不满 pageSize；此处不做二次填充，
     * 语义上"该页 = SQL 命中的第 N 页里被授权可读的部分"，与内部 tree 接口保持相同风格。
     */
    private ApiTypeQueryResultDto buildFlatResult(ApiTypeQueryDto request,
                                                  Set<String> readableIds,
                                                  boolean onlyEnabled) {
        int page = request.getPage() == null || request.getPage() <= 0 ? 1 : request.getPage();
        int pageSize = request.getPagesize() == null || request.getPagesize() < 5
                ? DEFAULT_PAGE_SIZE : Math.min(request.getPagesize(), MAX_PAGE_SIZE);

        DataQuery query = DataQuery.getInstance()
                .setPage(page)
                .setPageSize(pageSize)
                .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        // 用白名单强制收口 —— SQL 层就把无权限的分类排除掉，避免"整页命中全无权限 → 返回空"的极端情况
        query.addRule(new WhereInRule("ID", readableIds));
        if (StringUtils.isNotBlank(request.getWord())) {
            query.addRule(new DBRule("NAME", request.getWord(), "like"));
        }
        if (StringUtils.isNotBlank(request.getParentId())) {
            query.addRule(new DBRule("PARENTID", request.getParentId(), "="));
        }
        if (onlyEnabled) {
            query.addRule(new DBRule("STATE", "1", "="));
        }

        List<SkcType> types = skcTypeServiceImpl.getSkcTypes(query);
        int total = skcTypeServiceImpl.getNum(query);

        ApiTypeQueryResultDto resp = new ApiTypeQueryResultDto();
        resp.setReturnMode("flat");
        resp.setPage(page);
        resp.setPageSize(pageSize);
        resp.setTotalSize(total);
        resp.setTotalPage(total == 0 ? 0 : (int) Math.ceil(total * 1.0 / pageSize));
        for (SkcType t : types) {
            resp.getData().add(toItemDto(t));
        }
        return resp;
    }

    /**
     * 树形模式：一次性拉出接口用户可读的全部分类，在内存中按 parentid 组装成森林。
     * <p>
     * 只保留祖先-后代链中所有节点都可读的路径（缺失的父节点视为森林的根，本身成为顶层节点，
     * 不做"虚拟父节点填充"—— 未授权父节点直接切断，与已有 tree 接口的展现思路一致）。
     * <p>
     * onlyEnabled/word/parentId 的语义：
     * <ul>
     *   <li>onlyEnabled=true：在 SQL 层过滤掉 state != "1" 的节点；</li>
     *   <li>word/parentId：在 SQL 层过滤，命中的节点作为返回森林的"起点集合"，其后代不会自动展开
     *       （因为后代同样受 SQL 过滤）；调用方如果需要"命中某节点后连同其全部子孙返回"，
     *       建议改用 typeknows 或分别请求。</li>
     * </ul>
     */
    private ApiTypeQueryResultDto buildTreeResult(ApiTypeQueryDto request,
                                                  Set<String> readableIds,
                                                  boolean onlyEnabled) {
        DataQuery query = DataQuery.getInstance()
                .setPageSize(MAX_TREE_NODES)
                .setCount(false)
                .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        query.addRule(new WhereInRule("ID", readableIds));
        if (StringUtils.isNotBlank(request.getWord())) {
            query.addRule(new DBRule("NAME", request.getWord(), "like"));
        }
        if (StringUtils.isNotBlank(request.getParentId())) {
            query.addRule(new DBRule("PARENTID", request.getParentId(), "="));
        }
        if (onlyEnabled) {
            query.addRule(new DBRule("STATE", "1", "="));
        }

        List<SkcType> nodes = skcTypeServiceImpl.getSkcTypes(query);
        // idx: id -> dto，用来在组装 children 时 O(1) 挂父子
        Map<String, ApiTypeItemDto> idx = new LinkedHashMap<>();
        for (SkcType t : nodes) {
            idx.put(t.getId(), toItemDto(t));
        }
        List<ApiTypeItemDto> roots = new ArrayList<>();
        for (ApiTypeItemDto item : idx.values()) {
            ApiTypeItemDto parent = item.getParentId() == null ? null : idx.get(item.getParentId());
            if (parent == null) {
                // 父节点缺失（可能是根 "NONE"，也可能是父节点未通过条件/权限）—— 都当作顶层节点
                roots.add(item);
            } else {
                parent.getChildren().add(item);
            }
        }

        ApiTypeQueryResultDto resp = new ApiTypeQueryResultDto();
        resp.setReturnMode("tree");
        resp.setPage(1);
        resp.setPageSize(nodes.size());
        resp.setTotalSize(nodes.size());
        resp.setTotalPage(nodes.isEmpty() ? 0 : 1);
        resp.setData(roots);
        return resp;
    }

    /**
     * 权限白名单为空时的空返回；仍需回带调用方传入的分页参数，避免前端拿到 pageSize=0 无法渲染。
     */
    private ApiTypeQueryResultDto emptyResult(ApiTypeQueryDto request) {
        ApiTypeQueryResultDto empty = new ApiTypeQueryResultDto();
        boolean returnTree = Boolean.TRUE.equals(request.getReturnTree());
        empty.setReturnMode(returnTree ? "tree" : "flat");
        int page = request.getPage() == null || request.getPage() <= 0 ? 1 : request.getPage();
        int pageSize = request.getPagesize() == null || request.getPagesize() < 5
                ? DEFAULT_PAGE_SIZE : Math.min(request.getPagesize(), MAX_PAGE_SIZE);
        empty.setPage(page);
        empty.setPageSize(pageSize);
        empty.setTotalSize(0);
        empty.setTotalPage(0);
        empty.setData(Collections.emptyList());
        return empty;
    }

    /**
     * SkcType -> ApiTypeItemDto；level 由 treecode 长度 / 32 得出（treecode 每级 32 字符）。
     */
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
     * 校验接口用户身份（token、IP 白名单）并加载权限过滤所需的 FarmUserContext。
     * <p>与 {@link WebApiV1KnowQueryController} 保持一致语义。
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
