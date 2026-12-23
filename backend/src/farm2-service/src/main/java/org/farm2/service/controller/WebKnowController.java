package org.farm2.service.controller;

import org.farm2.search.lucene.result.DocumentResult;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.base.domain.FarmRole;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.F2EAction;
import org.farm2.base.event.F2EObject;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.search.api.IndexEngine;
import org.farm2.search.api.SearchEngineManager;
import org.farm2.service.domain.SortKnow;
import org.farm2.service.dto.AuditKnowDto;
import org.farm2.service.dto.FileKnowDto;
import org.farm2.service.dto.KnowByEditDto;
import org.farm2.search.api.dto.SearchDto;
import org.farm2.search.api.dto.SearchLimitDto;
import org.farm2.service.impl.*;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;
import org.farm2.service.lucene.doc.enums.IndexModelEnum;
import org.farm2.skc.domain.SkcKnowVersion;
import org.farm2.skc.dto.SkcKnowDto;
import org.farm2.skc.dto.SkcKnowVersionDto;
import org.farm2.skc.dto.web.WebKnowDto;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.social.domain.SocialInfo;
import org.farm2.social.domain.SocialShare;
import org.farm2.social.dto.SocialInfoDto;
import org.farm2.social.service.SocialInfoServiceInter;
import org.farm2.social.service.SocialShareServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdDto;
import org.farm2.tools.web.dto.IdsDto;
import org.jsoup.Jsoup;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@Slf4j
@RestController
@RequestMapping("/api/wknow")
public class WebKnowController {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private WebIconService webIconService;
    @Autowired
    private SocialInfoServiceInter socialInfoServiceImpl;
    @Autowired
    private WebKnowDomService webKnowDomService;
    @Autowired
    private SocialShareServiceInter socialShareServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private WebPermissionService webPermissionService;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private WebKnowTypeService webKnowTypeService;
    @Autowired
    private WebSearchService webSearchService;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private EventLogServiceInter eventLogServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private SearchEngineManager searchEngineManager;

    private IndexEngine mainIndex() {
        return searchEngineManager.getIndexEngine(SearchEngineManager.INDEX_MAIN);
    }

    /**
     * 获得分类下的常用知识
     *
     * @return
     */
    @PostMapping("/commonTypeKnows")
    public FarmResponseResult commonTypeKnows(@RequestBody IdsDto types) {
        List<String> knowIds = skcKnowServiceImpl.getKnowIdsByTypes(types.getIds());
        knowIds = eventLogServiceImpl.getHotVisits(knowIds, F2EActionT.VISITE, F2EObjectT.KNOW, 10);
        List<SkcKnowDto> result = knowIds.stream().map(node -> skcKnowServiceImpl.getSkcKnowById(node, true)).map(node -> FarmBeanUtils.copyProperties(node, new SkcKnowDto())).collect(Collectors.toList());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 根据知识ID查询同类知识列表（同一分类下的其他知识）
     *
     * @param id 知识ID
     * @return 同类知识列表，排除自身，按访问热bao度排序
     */
    @PostMapping("/sameTypeKnows")
    public FarmResponseResult sameTypeKnows(@RequestBody IdDto id) {
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(id.getId());
        if (know == null) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Collections.emptyList());
        }
        // 检查权限
        webPermissionService.checkKnowPermissionByRead(know.getId());

        // 获取知识的所有分类ID
        List<WebTypeDto> types = skcTypeServiceImpl.getKnowViewTypes(know.getId(), true, true);
        List<String> typeIds = new ArrayList<>();
        for (WebTypeDto type : types) {
            typeIds.add(type.getId());
        }

        if (typeIds.isEmpty()) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Collections.emptyList());
        }

        // 获取该分类下所有知识ID
        List<String> knowIds = skcKnowServiceImpl.getKnowIdsByTypes(typeIds);
        // 移除自身
        knowIds = knowIds.stream().filter(knowId -> !knowId.equals(id.getId())).collect(Collectors.toList());

        if (knowIds.isEmpty()) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Collections.emptyList());
        }

        // 按访问热度排序，取指定数量条，默认10条
        int limit = id.getNum() != null && id.getNum() > 0 ? id.getNum() : 10;
        knowIds = eventLogServiceImpl.getHotVisits(knowIds, F2EActionT.VISITE, F2EObjectT.KNOW, limit);

        // 转换为DTO，并对每个知识做读权限校验
        List<SkcKnowDto> result = knowIds.stream()
                .filter(knowId -> {
                    try {
                        webPermissionService.checkKnowPermissionByRead(knowId);
                        return true;
                    } catch (Exception e) {
                        return false;
                    }
                })
                .map(node -> skcKnowServiceImpl.getSkcKnowById(node, true))
                .filter(Objects::nonNull)
                .map(node -> FarmBeanUtils.copyProperties(node, new SkcKnowDto()))
                .collect(Collectors.toList());

        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 根据知识ID查询同标签知识列表（共享至少一个标签的其他知识）
     *
     * @param id 知识ID
     * @return 同标签知识列表，排除自身，按访问热度排序，最多返回10条
     */
    @PostMapping("/sameTagKnows")
    public FarmResponseResult sameTagKnows(@RequestBody IdDto id) {
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(id.getId());
        if (know == null) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Collections.emptyList());
        }
        // 检查权限
        webPermissionService.checkKnowPermissionByRead(know.getId());

        // 获取知识的所有标签key
        List<WebTagDto> tags = skcKnowServiceImpl.getKnowTagDtos(know, true);
        List<String> tagKeys = tags.stream()
                .map(WebTagDto::getTagkey)
                .filter(StringUtils::isNotBlank)
                .map(String::toLowerCase)
                .collect(Collectors.toList());

        if (tagKeys.isEmpty()) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Collections.emptyList());
        }

        // 使用Lucene全文检索直接过滤标签条件，更高效
        // 权限过滤已经在searchByLunceneTextIndex内部处理了
        SearchDto searchDto = new SearchDto();
        searchDto.setWord("");
        searchDto.setPage(1);
        searchDto.setPagesize(50); // 取足够多的结果再过滤
        searchDto.setModel(IndexModelEnum.KNOW_DOC.name());
        searchDto.setLimits(List.of(new SearchLimitDto("TAGS", tagKeys)));

        DocumentResult result = webSearchService.searchByLunceneTextIndex(searchDto);

        // 从检索结果提取知识ID，排除自身，保持Lucene相关性排序
        // searchByLunceneTextIndex 内部已经通过 initPopFilter 做了权限过滤，只返回可读知识
        List<SkcKnowDto> resultDto = new ArrayList<>();
        int limit = id.getNum() != null && id.getNum() > 0 ? id.getNum() : 10;
        for (Map<String, Object> row : result.getData()) {
            String knowId = (String) row.get(DocumentTitleEnum.knowId.name());
            if (knowId == null || knowId.equals(id.getId()) || resultDto.size() >= limit) {
                continue;
            }
            SkcKnow knowItem = skcKnowServiceImpl.getSkcKnowById(knowId, true);
            if (knowItem != null) {
                SkcKnowDto dto = new SkcKnowDto();
                FarmBeanUtils.copyProperties(knowItem, dto);
                resultDto.add(dto);
            }
            if (resultDto.size() >= limit) {
                break;
            }
        }

        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, resultDto);
    }

    /**
     * 根据知识ID推荐语义相似的知识（内容最相关，用户最可能感兴趣）
     * 基于标题+简述的全文关键词检索，全库范围匹配，按 Lucene 相关性排序。
     *
     * <p><b>历史注记</b>：本方法曾以 "先向量后全文" 的混合检索为设计意图，但独立 embedding 索引在 2026-07
     * 随 ADR-0011 一并废弃 —— 此前混合路径其实一直只跑降级分支（EMBEDDING model 在主索引里不存在），
     * 因此改为直接走全文检索，语义与旧行为等价，仅移除死代码。
     * 未来如需真正的语义相似度，走 farm2-ai 的 RAG 索引，另起 ADR。</p>
     *
     * @param id 知识ID
     * @return 相似知识列表，排除自身，按内容相似度降序，最多返回10条
     */
    @PostMapping("/similarKnows")
    public FarmResponseResult similarKnows(@RequestBody IdDto id) {
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(id.getId());
        if (know == null) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Collections.emptyList());
        }
        // 检查权限
        webPermissionService.checkKnowPermissionByRead(know.getId());

        // 拼接知识标题+简述作为检索文本
        String searchText = know.getTitle();
        if (StringUtils.isNotBlank(know.getDocdescribe())) {
            searchText += " " + Farm2HtmlUtils.getTextByHtml(know.getDocdescribe());
        }
        // 截取过长文本
        if (searchText.length() > 500) {
            searchText = searchText.substring(0, 500);
        }

        SearchDto searchDto = new SearchDto();
        searchDto.setWord(searchText);
        searchDto.setPage(1);
        if (id.getNum() == null) {
            id.setNum(10);
        }
        searchDto.setPagesize(id.getNum() + 1);
        searchDto.setModel(IndexModelEnum.KNOW_DOC.name());

        DocumentResult result = webSearchService.searchByLunceneTextIndex(searchDto);

        // 提取结果，排除自身，保持排序（RRF混合排序/全文检索排序已经在Lucene检索层完成）
        List<SkcKnowDto> resultDto = new ArrayList<>();
        int limit = id.getNum() != null && id.getNum() > 0 ? id.getNum() : 10;
        for (Map<String, Object> row : result.getData()) {
            String knowId = (String) row.get(DocumentTitleEnum.knowId.name());
            if (knowId == null || knowId.equals(id.getId()) || resultDto.size() >= limit) {
                continue;
            }
            SkcKnow knowItem = skcKnowServiceImpl.getSkcKnowById(knowId, true);
            if (knowItem != null) {
                SkcKnowDto dto = new SkcKnowDto();
                FarmBeanUtils.copyProperties(knowItem, dto);
                resultDto.add(dto);
            }
            if (resultDto.size() >= limit) {
                break;
            }
        }

        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, resultDto);
    }

    /**
     * 前端通过极简方式创建一个附件知识
     *
     * @param fileKnows
     * @return
     */
    @PreAuthorize("@farmAction.has('wknow.add','SYS.login')")
    @PostMapping("/fileCreatKnow")
    public FarmResponseResult fileCreatKnow(@RequestBody FileKnowDto fileKnows) {
        try {
            // 权限边界：单条上传（isBatch=false，默认）走分类写权限校验；
            // 批量上传（isBatch=true）由前端批量页面统一传 true，限制仅 super admin 可调用。
            // 此处仅拦截"批量但非 admin"的情形，单条无 admin 限制（由 342 行 checkKnowPermissionByWrite 兜底）。
            if (fileKnows.isBatch() && !FarmUserContextLoader.isAdmin()) {
                throw new RuntimeException("批量创建附件知识需超级管理员权限");
            }
            // 4.至少有一个分类供权限检查
            if (fileKnows.getTypeIds() == null || fileKnows.getTypeIds().isEmpty()) {
                return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "至少需要指定一个分类");
            }
            // 将 typeIds 转为 WebTypeDto 列表
            List<WebTypeDto> types = fileKnows.getTypeIds().stream().map(typeId -> {
                WebTypeDto dto = new WebTypeDto();
                dto.setId(typeId);
                return dto;
            }).collect(Collectors.toList());
            // 3.检查当前用户是否有分类下知识创建权限
            webPermissionService.checkKnowPermissionByWrite(types, null);
            // 1.根据 fileId 查询附件，获取文件名（附件的 title 即为文件名）
            ResourceFile resourceFile = resourceFileServiceImpl.getResourceFileById(fileKnows.getFileId(), true);
            if (resourceFile == null) {
                return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "附件不存在：" + fileKnows.getFileId());
            }
            String fileName = resourceFile.getTitle();
            // 构建正文 HTML（附件展示片段；前后留空段落便于编辑器在附件块前后定位光标）
            String text = "<p></p>" + "<div class=\"skc-file\" style=\"text-align: center;\" fileid=\"" + fileKnows.getFileId() + "\">" + "<img src=\"/icon/file.png\">" + "<div style=\"text-align: center;\">" + fileName + "</div>" + "</div>" + "<p></p>";
            // 2.组装 WebKnowDto，分类/标签/标题使用 fileKnows 中的参数
            WebKnowDto webKnowDto = new WebKnowDto();
            webKnowDto.setTitle(fileKnows.getTitle());
            webKnowDto.setText(text);
            webKnowDto.setTypes(types);
            // 处理标签（与 addSubmit 逻辑一致，无标签时设置空列表避免 NPE）
            List<WebTagDto> tags = new ArrayList<>();
            if (fileKnows.getTagKeys() != null && !fileKnows.getTagKeys().isEmpty()) {
                tags = fileKnows.getTagKeys().stream().map(tagKey -> {
                    WebTagDto tagDto = new WebTagDto();
                    tagDto.setTagkey(tagKey);
                    tagDto.init(skcTagServiceImpl.getTagByNameOrKey(tagKey));
                    return tagDto;
                }).collect(Collectors.toList());
            }
            webKnowDto.setTags(tags);
            // 审批模块已移除，知识直接发布无需审核
            boolean isNeedAudit = false;
            // 创建知识
            SkcKnow know = skcKnowServiceImpl.creatKnow(webKnowDto, isNeedAudit);

            // 生成检索号
            skcKnowServiceImpl.initSNO(know);
            AuditKnowDto auditKnow = new AuditKnowDto();
            auditKnow.setId(know.getId());
            auditKnow.setAudit(isNeedAudit);
            auditKnow.setVersionId(know.getVersionid());
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, auditKnow);
        } catch (Exception e) {
            // 日志带上 fileId/title 方便定位；透传原异常（new RuntimeException(msg, e)）让前端能直接看到真实原因（如"批量创建附件知识需超级管理员权限"、"标签 xxx 不存在"等）
            log.error("fileCreatKnow failed, fileId={}, title={}",
                    fileKnows != null ? fileKnows.getFileId() : null,
                    fileKnows != null ? fileKnows.getTitle() : null, e);
            throw new RuntimeException("附件知识创建遇到错误：" + e.getMessage(), e);
        }
    }

    /**
     * 近期常用知识
     *
     * @return
     */
    @PostMapping("/commonKnows")
    public FarmResponseResult commonKnows(@RequestBody(required = false) SearchDto searchDto) {
        if (searchDto == null) {
            searchDto = new SearchDto();
        }
        if (searchDto.getPagesize() <= 0 || searchDto.getPagesize() > 50) {
            searchDto.setPagesize(8);
        }
        List<SortKnow> knows = webSearchService.getMyMostVisitedKnows(searchDto.getPagesize());
        DataResult result = new DataResult(knows.stream().map(node -> {
            Map<String, Object> bnode = new HashMap();
            //model,knowId,id,title,userName，etime，text
            bnode.put("model", "KNOW_DOC");
            bnode.put("knowId", node.getId());
            bnode.put("id", node.getId());
            bnode.put("title", node.getTitle());
            SocialInfo info = socialInfoServiceImpl.loadInfo(F2EObjectT.KNOW, node.getId(), true);
            if (info != null) {
                bnode.put("Visitnum", info.getVisitnum());
            }
            SkcKnow know = skcKnowServiceImpl.getSkcKnowById(node.getId(), true);
            if (know != null) {
                bnode.put("etime", know.getEtime());
            }
            List<WebTagDto> tags = skcKnowServiceImpl.getKnowTagDtos(node.getId(), true);
            bnode.put("tags", tags);
            return bnode;
        }).toList(), knows.size());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 查找知识版本
     *
     * @param id
     * @return
     */
    @PostMapping("/versions")
    public FarmResponseResult versions(@RequestBody IdDto id) {
        List<SkcKnowVersionDto> versions = skcKnowServiceImpl.getKnowVersions(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, versions);
    }


    /**
     * 获得最新知识
     *
     * @return
     */
    @PostMapping("/news")
    public FarmResponseResult newknows(@RequestBody SearchDto searchDto) {
        //最新知识
        DocumentResult result = webSearchService.getNewKnows(1, searchDto.getPagesize());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result.getData());
    }

    /**
     * 通过检索关键字获取知识（列表，没有分页）
     *
     * @return
     */
    @PostMapping("/search")
    public FarmResponseResult recommends(@RequestBody SearchDto searchDto) {
        DocumentResult result = webSearchService.searchByLunceneTextIndex(searchDto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result.getData());
    }


    /**
     * 获得版本和知识信息
     *
     * @param versionId
     * @return
     */
    @PostMapping("/vknow")
    public FarmResponseResult vKnow(@RequestBody IdDto versionId) {
        SkcKnowVersion version = skcKnowServiceImpl.getKnowVersion(versionId.getId());
        if (version == null) {
            throw new RuntimeException("知识版本不存在：" + versionId.getId());
        }
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(version.getKnowid());
        Map<String, Object> data = new HashMap<>();
        data.put("version", version);
        data.put("know", know);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }


    /**
     * 加载知识内容(分享知识访问)
     *
     * @param id
     * @return
     */
    @PostMapping("/share")
    public FarmResponseResult shareView(@RequestBody IdDto id) {
        String key = id.getId();
        String secret = id.getId();
        if (id.getId().indexOf(",") > 0 && id.getId().split(",").length == 2) {
            key = id.getId().split(",")[0];
            secret = id.getId().split(",")[1];
        }
        SocialShare share = socialShareServiceImpl.visitShare(key, secret);
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(share.getAppid());
        String text = skcKnowServiceImpl.getKnowHtml(know);
        //加载附件图标
        text = webIconService.loadFileViewIcon(text);
        //如果内容中仅有一个内置文件,且已经生成了imgs预览
        String resourceFileId = webKnowDomService.getOnlyInnerFile(text);
        //加载缩略图(懒加载初始化)
        text = webIconService.loadImgThumbnail(text, true);
        WebKnowDto dto = new WebKnowDto();
        FarmBeanUtils.copyProperties(know, dto);
        dto.setFullFileId(resourceFileId);
        dto.setText(text);
        // 分享 = 让渡：按"分享人当前权限"计算 pop，让前端在分享场景据此决定下载/预览按钮是否展示。
        // 修复"无 fileDownload 权用户给自己分享一条知识即可绕过下载校验"的漏洞：分享人自己没有的权限，无法通过分享让渡出去。
        // 使用实时权限（非分享创建时快照），因此分享人被撤权后立即生效，符合"权限收回即生效"的一般安全直觉。
        FarmUserContext sharer = farmUserService.getUserByLoginName(share.getCuserkey());
        dto.setSharePops(webPermissionService.getKnowPermissionsByUser(know.getId(), sharer));
        Farm2Events.builder(F2EObjectT.KNOW, know.getId(), F2EActionT.VISITE).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dto);
    }

    /**
     * 加载知识内容
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('wknow.view')")
    @PostMapping("/view")
    public FarmResponseResult view(@RequestBody IdDto id) {
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(id.getId());
        if (know == null) {
            // 知识不存在时自愈：清理可能残留的索引文档（走注入的主索引写入引擎）
            mainIndex().deleteIndex(List.of(id.getId()));
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "知识不存在：" + id.getId(), null);
        }
        webPermissionService.checkKnowPermissionByRead(know.getId());
        String text = skcKnowServiceImpl.getKnowHtml(know);
        //加载附件图标
        text = webIconService.loadFileViewIcon(text);
        //如果内容中仅有一个内置文件,且已经生成了imgs预览
        String resourceFileId = webKnowDomService.getOnlyInnerFile(text);
        //加载缩略图(懒加载初始化)
        text = webIconService.loadImgThumbnail(text, true);
        WebKnowDto dto = new WebKnowDto();
        FarmBeanUtils.copyProperties(know, dto);
        dto.setInfo(FarmBeanUtils.copyProperties(socialInfoServiceImpl.loadInfo(F2EObjectT.KNOW, know.getId(), true), new SocialInfoDto()));
        dto.setFullFileId(resourceFileId);
        dto.setText(text);
        dto.setTags(skcKnowServiceImpl.getKnowTagDtos(know, id.getCacheAble()));
        dto.setTypes(webKnowTypeService.getUserKnowViewTypes(know.getId(), true, id.getCacheAble()));
        Farm2Events.builder(F2EObjectT.KNOW, know.getId(), F2EActionT.VISITE).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dto);
    }

    /**
     * 加载知识版本内容（展示版本）
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('wknow.view')")
    @PostMapping("/version")
    public FarmResponseResult version(@RequestBody IdDto id) {
        SkcKnow know = skcKnowServiceImpl.getSkcKnowByVersionId(id.getId());
        SkcKnowVersion version = skcKnowServiceImpl.getKnowVersion(id.getId());
        webPermissionService.checkKnowPermissionByRead(know.getId());
        if (know == null) {
            // 知识不存在时自愈：清理可能残留的索引文档（走注入的主索引写入引擎）
            mainIndex().deleteIndex(List.of(id.getId()));
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "知识不存在：" + id.getId(), null);
        }
        String text = skcKnowServiceImpl.getKnowHtml(know, id.getId());
        //加载附件图标
        text = webIconService.loadFileViewIcon(text);
        //如果内容中仅有一个内置文件,且已经生成了imgs预览
        String resourceFileId = webKnowDomService.getOnlyInnerFile(text);
        //加载缩略图(懒加载初始化)
        text = webIconService.loadImgThumbnail(text, id.getIsLazyload() == null || id.getIsLazyload());
        WebKnowDto dto = new WebKnowDto();
        FarmBeanUtils.copyProperties(know, dto);
        dto.setFullFileId(resourceFileId);
        dto.setTitle(version.getTitle());
        dto.setAuthor(version.getCusername());
        dto.setValiditys(version.getValiditys());
        dto.setValiditye(version.getValiditye());
        dto.setEtime(version.getCtime());
        dto.setVersion(version);
        dto.setDocdescribe(version.getDocdescribe());
        dto.setText(text);
        if (version.getTagkeys() != null) {
            dto.setTags(skcKnowServiceImpl.getKnowTagDtos(Arrays.stream(version.getTagkeys().split(",")).toList()));
        }
        if (version.getTypeids() != null) {
            dto.setTypes(skcTypeServiceImpl.getKnowViewTypes(Arrays.stream(version.getTypeids().split(",")).toList(), true));
        }
        Farm2Events.builder(F2EObjectT.KNOW, know.getId(), F2EActionT.VISITE).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dto);
    }

    /**
     * 加载知识版本内容（用于页面内容更新）
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('wknow.view')")
    @PostMapping("/versionByEdit")
    public FarmResponseResult versionByEdit(@RequestBody IdDto id) {
        SkcKnow know = skcKnowServiceImpl.getSkcKnowByVersionId(id.getId());
        SkcKnowVersion version = skcKnowServiceImpl.getKnowVersion(id.getId());
        webPermissionService.checkKnowPermissionByRead(know.getId());
        if (know == null) {
            // 知识不存在时自愈：清理可能残留的索引文档（走注入的主索引写入引擎）
            mainIndex().deleteIndex(List.of(id.getId()));
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "知识不存在：" + id.getId(), null);
        }
        String text = skcKnowServiceImpl.getKnowHtml(know, id.getId());
        WebKnowDto dto = new WebKnowDto();
        FarmBeanUtils.copyProperties(know, dto);
        dto.setTitle(version.getTitle());
        dto.setAuthor(version.getCusername());
        dto.setValiditys(version.getValiditys());
        dto.setValiditye(version.getValiditye());
        dto.setEtime(version.getCtime());
        dto.setVersion(version);
        dto.setDocdescribe(version.getDocdescribe());
        dto.setText(text);
        if (version.getTagkeys() != null) {
            dto.setTags(skcKnowServiceImpl.getKnowTagDtos(Arrays.stream(version.getTagkeys().split(",")).toList()));
        }
        if (version.getTypeids() != null) {
            dto.setTypes(skcTypeServiceImpl.getKnowViewTypes(Arrays.stream(version.getTypeids().split(",")).toList(), true));
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dto);
    }

    /**
     * 加载知识内容(用于编辑知识)
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('wknow.view')")
    @PostMapping("/eview")
    public FarmResponseResult viewByEdit(@RequestBody KnowByEditDto id) {
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(id.getId());
        webPermissionService.checkKnowPermissionByRead(know.getId());
        if (know == null) {
            // 知识不存在时自愈：清理可能残留的索引文档（走注入的主索引写入引擎）
            mainIndex().deleteIndex(List.of(id.getId()));
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "知识不存在：" + id.getId(), null);
        }
        String text = null;
        if (StringUtils.isNotBlank(id.getVersionid())) {
            //传入versionid，表示从版本恢复知识
            text = skcKnowServiceImpl.getKnowHtml(know, id.getVersionid());
        } else {
            text = skcKnowServiceImpl.getKnowText(know, false);
        }
        WebKnowDto dto = new WebKnowDto();
        FarmBeanUtils.copyProperties(know, dto);
        dto.setText(Farm2HtmlUtils.formatSkcHtml(Jsoup.parse(text)).getElementsByTag("body").html());
        dto.setTags(skcKnowServiceImpl.getKnowTagDtos(know, false));
        dto.setTypes(skcTypeServiceImpl.getKnowViewTypes(know.getId(), false, false));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dto);
    }


    @PostMapping("/pop")
    public FarmResponseResult loaduserPop(@RequestBody IdDto id) {
        Set<String> pops = webPermissionService.getUserKnowPermissions(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, pops);
    }

    @PreAuthorize("@farmAction.has('wknow.del')")
    @DeleteMapping
    public FarmResponseResult delKnow(@RequestBody IdDto id) {
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(id.getId());
        if (FarmUserContextLoader.getCurrentUser() == null) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "无操作权限");
        }


        if (!know.getCuserkey().equals(FarmUserContextLoader.getCurrentUserKey()) && //
                (!FarmUserContextLoader.getCurrentUser().getType().equals("3"))) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "无操作权限");
        }
        skcKnowServiceImpl.delSkcKnowByLogic(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }


    /**
     * 创建知识||更新知识||修改知识
     *
     * @param webKnowDto
     * @return
     */
    @PreAuthorize("@farmAction.has('wknow.add','SYS.login')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody WebKnowDto webKnowDto) {
        if (webKnowDto.getTags() != null) {
            //格式化标签
            for (WebTagDto tag : webKnowDto.getTags()) {
                tag.init(skcTagServiceImpl.getTagByNameOrKey(tag.getTagkey()));
            }
        }
        SkcKnow know = null;
        webPermissionService.checkKnowPermissionByWrite(webKnowDto.getTypes(), webKnowDto.getId());
        //审批模块已移除，知识直接发布无需审核
        boolean isNeedAudit = false;
        if (!webPermissionService.isHashAllTypeCreatPop(webKnowDto.getTypes().stream().map(WebTypeDto::getId).collect(Collectors.toSet()))) {
            throw new RuntimeException("用户无分类下的一个或多个知识创建权限");
        }
        if (StringUtils.isBlank(webKnowDto.getId())) {
            know = skcKnowServiceImpl.creatKnow(webKnowDto, isNeedAudit);
        } else {
            if (!webPermissionService.getUserKnowPermissions(webKnowDto.getId()).contains("DELETE")) {
                //用户没有删除权限就去点分类和编辑权限信息
                webKnowDto.setTypes(null);
                webKnowDto.setEditPop(null);
            }
            if (webKnowDto.getText().equals("NO_CHANGE")) {
                if (isNeedAudit) {
                    //如果这个知识有新的待审核分类
                    throw new RuntimeException("通过编辑属性，无法设置需要审核的分类！");
                }
                //需要审核的知识不会显示该菜单
                know = skcKnowServiceImpl.editKnowAttrs(webKnowDto);
                //editKnowAttrs 不再内部 emit（避免与 editKnow 重复），仅改属性的入口在此发送事件
                Farm2Events.builder(F2EObjectT.KNOW, know.getId(), F2EActionT.UPDATE)
                        .objectOwner(know.getCuserkey()).emit();
            } else {
                know = skcKnowServiceImpl.editKnow(webKnowDto, isNeedAudit);
            }
        }
        AuditKnowDto auditKnow = new AuditKnowDto();
        auditKnow.setId(know.getId());
        auditKnow.setAudit(isNeedAudit);
        auditKnow.setVersionId(know.getVersionid());
        //生成检索号
        skcKnowServiceImpl.initSNO(know);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, auditKnow);
    }

}
