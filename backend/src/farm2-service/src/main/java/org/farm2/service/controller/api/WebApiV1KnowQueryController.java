package org.farm2.service.controller.api;

import org.farm2.search.lucene.result.DocumentResult;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.search.api.dto.SearchDto;
import org.farm2.search.api.dto.SearchLimitDto;
import org.farm2.service.dto.api.ApiFileInfoDto;
import org.farm2.service.dto.api.ApiKnowDetailDto;
import org.farm2.service.dto.api.ApiKnowDetailQueryDto;
import org.farm2.service.dto.api.ApiKnowItemDto;
import org.farm2.service.dto.api.ApiKnowSearchDto;
import org.farm2.service.dto.api.ApiKnowSearchResultDto;
import org.farm2.service.dto.api.ApiTypeKnowQueryDto;
import org.farm2.service.impl.WebSearchService;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;
import org.farm2.service.lucene.doc.enums.IndexModelEnum;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.dto.web.IndexTagsDto;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.enums.KnowFileTypeEnum;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.web.Farm2HtmlUtils;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/know/query")
@Slf4j
public class WebApiV1KnowQueryController {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private WebSearchService webSearchService;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;

    /**
     * 单次详情查询的最大知识数量上限，超出会被截断
     */
    private static final int MAX_DETAIL_BATCH = 50;

    /**
     * 全文检索知识列表
     * <p>
     * 通过 Bearer Token 验证接口用户身份，权限范围匹配到该接口用户可读知识；
     * 支持关键字检索（word），同时支持按日期/标签/分类等高级条件过滤；
     * 高级条件可空，关键字也可空（此时返回该用户权限范围内的所有匹配高级条件的知识）。
     * <p>
     * 当 {@code request.includeFiles=true} 时，会同时返回知识(KNOW_DOC)和附件文本(FILE)两类命中项；
     * 默认仅返回知识，保持向后兼容。
     *
     * @param request     检索条件
     * @param httpRequest http请求
     * @return 列表项含 model/id/knowId/fileId/title/summary/tagTitles/typeIds/typeTitles/etime（不含任何人员信息）
     */
    @PostMapping("/search")
    public FarmResponseResult<?> searchKnow(@RequestBody ApiKnowSearchDto request,
                                         HttpServletRequest httpRequest) {
        FarmUserContext userContext = authenticate(httpRequest);
        FarmUserContextLoader.put(userContext);
        try {
            SearchDto searchDto = new SearchDto();
            searchDto.setWord(request.getWord() == null ? "" : request.getWord());
            searchDto.setPage(request.getPage() <= 0 ? 1 : request.getPage());
            searchDto.setPagesize(request.getPagesize());
            searchDto.setLimits(request.getLimits());
            // - includeFiles=false：仅检索知识(KNOW_DOC)
            // - includeFiles=true ：传 "all"，同时命中知识与附件(FILE)；下面再过滤掉非知识/附件的命中项
            searchDto.setModel(request.isIncludeFiles() ? "all" : IndexModelEnum.KNOW_DOC.name());
            DocumentResult result = webSearchService.searchByLunceneTextIndex(searchDto);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, toApiResult(result, true));
        } finally {
            // 清理线程上下文，避免污染后续请求（线程池复用场景下尤其必要）
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 分类知识查询列表
     * <p>
     * 通过分类id获取该分类（含所有子孙分类）下的知识列表，支持分页；
     * 走与 /search 相同的权限过滤路径，确保只返回接口用户可读的知识。
     * <p>
     * 实现说明：分类id会被索引到知识文档的 typeIds 字段中（包含自身及父级路径），
     * 因此对父分类查询时其下所有子分类的知识也会被命中，无需在应用层做层级展开。
     *
     * @param request     分类查询条件
     * @param httpRequest http请求
     * @return 列表项含 model/id/knowId/fileId/title/summary/tagTitles/typeIds/typeTitles/etime（不含任何人员信息）
     */
    @PostMapping("/typeknows")
    public FarmResponseResult<?> loadKnowsByType(@RequestBody ApiTypeKnowQueryDto request,
                                                 HttpServletRequest httpRequest) {
        if (request.getTypeId() == null || request.getTypeId().isEmpty()) {
            throw new RuntimeException("typeId is required");
        }
        FarmUserContext userContext = authenticate(httpRequest);
        FarmUserContextLoader.put(userContext);
        try {
            // 1. 分类级权限前置校验：接口用户对该分类无阅读权限时，直接返回空列表（不走检索）
            //    与 WebKnowTypeController.loadKnowsByTypeId 行为一致
            Set<String> readTypes = skcPermissionServiceImpl.getUserReadTypeids(userContext.getLoginname(), true);
            if (!readTypes.contains(request.getTypeId())) {
                ApiKnowSearchResultDto empty = new ApiKnowSearchResultDto();
                empty.setPage(request.getPage() <= 0 ? 1 : request.getPage());
                empty.setPageSize(request.getPagesize());
                empty.setTotalSize(0);
                empty.setTotalPage(0);
                empty.setData(Collections.emptyList());
                return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, empty);
            }
            // 2. 复用全文检索：用 TYPES 高级条件按分类id精确过滤；不传 word 即"列出该分类下全部"
            //    注意：DocumentRuleByAccurate 对值做严格相等匹配，索引侧（KnowIndexDocument#setTypes）
            //    将 typeIds 全部转小写存储，这里也转小写以保证命中。
            //    Lucene 内部会再次按 getUserReadKnowids 过滤，确保未授权的子分类知识不会泄漏。
            SearchDto searchDto = new SearchDto();
            searchDto.setWord("");
            searchDto.setPage(request.getPage() <= 0 ? 1 : request.getPage());
            searchDto.setPagesize(request.getPagesize());
            searchDto.setLimits(List.of(new SearchLimitDto("TYPES", List.of(request.getTypeId().toLowerCase()))));
            searchDto.setModel(IndexModelEnum.KNOW_DOC.name());
            DocumentResult result = webSearchService.searchByLunceneTextIndex(searchDto);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, toApiResult(result, false));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 校验接口用户身份（token、IP白名单）并加载用于权限过滤的 FarmUserContext
     */
    private FarmUserContext authenticate(HttpServletRequest httpRequest) {
        LocalUser apiUser = FarmSkcApiUtils.getApiUser(httpRequest);
        FarmUserContext userContext = farmUserService.getUserByLoginName(apiUser.getLoginname(), true);
        if (userContext == null) {
            throw new RuntimeException("Invalid apiUser:" + apiUser.getLoginname());
        }
        return userContext;
    }

    /**
     * 把 Lucene 检索结果转换为对外的精简结构（不含任何人员信息）
     *
     * @param result      Lucene 检索结果
     * @param includeFiles 是否保留 FILE 命中（true：保留 KNOW_DOC + FILE；false：仅 KNOW_DOC）
     */
    private ApiKnowSearchResultDto toApiResult(DocumentResult result, boolean includeFiles) {
        ApiKnowSearchResultDto resp = new ApiKnowSearchResultDto();
        resp.setPage(result.getPage());
        resp.setPageSize(result.getPageSize());
        resp.setTotalSize(result.getTotalSize());
        resp.setTotalPage(result.getTotalPage());
        for (Map<String, Object> row : result.getData()) {
            String model = asString(row.get(DocumentTitleEnum.model.name()));
            // 仅保留知识（与可选附件）命中：all 模式下索引中可能含 FQA/PROJ_TASK 等其他模型
            if (!IndexModelEnum.KNOW_DOC.name().equals(model)
                    && !(includeFiles && IndexModelEnum.FILE.name().equals(model))) {
                continue;
            }
            ApiKnowItemDto item = new ApiKnowItemDto();
            item.setModel(model);
            item.setId(asString(row.get(DocumentTitleEnum.id.name())));
            item.setKnowId(asString(row.get(DocumentTitleEnum.knowId.name())));
            item.setFileId(asString(row.get(DocumentTitleEnum.fileId.name())));
            item.setTitle(stripTag(asString(row.get(DocumentTitleEnum.title.name()))));
            item.setSummary(stripTag(asString(row.get(DocumentTitleEnum.text.name()))));
            item.setTagTitles(stripTag(asString(row.get(DocumentTitleEnum.tagTitles.name()))));
            item.setTypeIds(asString(row.get(DocumentTitleEnum.typeIds.name())));
            item.setTypeTitles(stripTag(asString(row.get(DocumentTitleEnum.typeTitles.name()))));
            item.setEtime(asString(row.get(DocumentTitleEnum.etime.name())));
            resp.getData().add(item);
        }
        return resp;
    }

    private static String asString(Object v) {
        return v == null ? null : Objects.toString(v, null);
    }

    /**
     * 知识详情列表（含附件列表）
     * <p>
     * 通过一组知识id批量获取知识详情，一次最多 {@value #MAX_DETAIL_BATCH} 条；
     * 接口用户无阅读权限或知识不存在的条目会被静默跳过（不报错、不出现在返回中）。
     * <p>
     * 返回内容包括：知识标题、简述、正文HTML、当前版本id、创建/更新/发布时间、检索号、
     * 标签、分类、当前版本的附件id列表；不含任何人员相关字段。
     * <p>
     * 拿到 fileId 后，调用方可通过现有 /api/files/download/{fileId} 接口下载附件原文件。
     *
     * @param request     {@link ApiKnowDetailQueryDto}
     * @param httpRequest http请求
     * @return 详情列表
     */
    @PostMapping("/details")
    public FarmResponseResult<?> knowDetails(@RequestBody ApiKnowDetailQueryDto request,
                                             HttpServletRequest httpRequest) {
        if (request.getKnowIds() == null || request.getKnowIds().isEmpty()) {
            throw new RuntimeException("knowIds is required");
        }
        FarmUserContext userContext = authenticate(httpRequest);
        FarmUserContextLoader.put(userContext);
        try {
            // 去重 + 截断到上限
            List<String> knowIds = request.getKnowIds().stream()
                    .filter(Objects::nonNull)
                    .filter(s -> !s.isEmpty())
                    .distinct()
                    .limit(MAX_DETAIL_BATCH)
                    .collect(Collectors.toList());
            // 接口用户级权限：用 myKnowIds 做白名单过滤，未授权或不存在的条目静默跳过
            Set<String> myKnowIds = skcPermissionServiceImpl.getUserReadKnowids(userContext.getLoginname(), true);
            List<ApiKnowDetailDto> details = new ArrayList<>();
            for (String knowId : knowIds) {
                if (!myKnowIds.contains(knowId)) {
                    continue;
                }
                SkcKnow know = skcKnowServiceImpl.getSkcKnowById(knowId, true);
                if (know == null) {
                    continue;
                }
                details.add(toDetailDto(know));
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, details);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 把 SkcKnow 转换为对外的详情结构（不含任何人员信息）
     */
    private ApiKnowDetailDto toDetailDto(SkcKnow know) {
        ApiKnowDetailDto dto = new ApiKnowDetailDto();
        dto.setId(know.getId());
        dto.setTitle(know.getTitle());
        dto.setDocdescribe(know.getDocdescribe());
        // 渲染版正文（含附件 URL 等），与 web 端 /api/wknow/view 一致
        dto.setText(skcKnowServiceImpl.getKnowHtml(know));
        dto.setVersionId(know.getVersionid());
        dto.setSource(know.getSource());
        dto.setCtime(know.getCtime());
        dto.setEtime(know.getEtime());
        dto.setPubtime(know.getPubtime());
        dto.setSno(know.getSno());
        // 标签
        IndexTagsDto tags = skcKnowServiceImpl.getKnowIndexTags(know, true);
        if (tags != null) {
            dto.setTagKeys(tags.getKeys());
            dto.setTagTitles(tags.getTitles());
        }
        // 分类（取自身 + allPath，与 KnowIndexDocument#setTypes 同语义，保证 typeIds/typeTitles 字段口径一致）
        List<WebTypeDto> types = skcTypeServiceImpl.getKnowViewTypes(know.getId(), true, true);
        if (types != null && !types.isEmpty()) {
            Set<String> typeIds = new LinkedHashSet<>();
            List<String> typeTitles = new ArrayList<>();
            for (WebTypeDto type : types) {
                typeIds.add(type.getId());
                List<String> pathNames = new ArrayList<>();
                if (type.getAllPath() != null) {
                    for (WebTypeDto p : type.getAllPath()) {
                        typeIds.add(p.getId());
                        pathNames.add(p.getName());
                    }
                }
                if (!pathNames.isEmpty()) {
                    typeTitles.add(String.join("/", pathNames));
                } else {
                    typeTitles.add(type.getName());
                }
            }
            dto.setTypeIds(String.join(",", typeIds));
            dto.setTypeTitles(String.join(",", typeTitles));
        }
        // 当前版本的"附件类"文件 id 列表（type=KNOW_FILE，剔除内嵌图片/媒体/主文档）
        List<String> fileIds = skcKnowServiceImpl.getKnowFiles(know.getId(), KnowFileTypeEnum.KNOW_FILE.getKey());
        if (fileIds != null) {
            for (String fileId : fileIds) {
                ApiFileInfoDto fileInfo = toFileInfoDto(fileId);
                if (fileInfo != null) {
                    dto.getFiles().add(fileInfo);
                }
            }
        }
        return dto;
    }

    /**
     * 加载附件元数据，转为对外的精简结构（不含 cuserkey 等人员字段）
     */
    private ApiFileInfoDto toFileInfoDto(String fileId) {
        ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(fileId, true);
        if (rfile == null) {
            return null;
        }
        ApiFileInfoDto info = new ApiFileInfoDto();
        info.setFileId(rfile.getId());
        info.setTitle(rfile.getTitle());
        info.setFilename(rfile.getFilename());
        info.setExname(rfile.getExname());
        info.setFilesize(rfile.getFilesize());
        info.setCtime(rfile.getCtime());
        return info;
    }

    /**
     * 去掉检索结果中的高亮 html 标签（<span class='lucene_index'>）
     */
    private static String stripTag(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        return Farm2HtmlUtils.removeXmlTag(text);
    }
}
