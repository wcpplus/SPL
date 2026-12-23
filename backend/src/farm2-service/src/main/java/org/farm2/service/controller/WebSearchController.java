package org.farm2.service.controller;

import org.farm2.search.lucene.result.DocumentResult;
import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.domain.FarmUserMin;
import org.farm2.service.dto.RelationTagKnowsDto;
import org.farm2.search.api.dto.SearchDto;
import org.farm2.service.impl.WebKnowDomService;
import org.farm2.service.impl.WebSearchService;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/search")
public class WebSearchController {
    @Autowired
    private WebSearchService webSearchService;
    @Autowired
    private WebKnowDomService webKnowDomService;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;

    @PostMapping("/user")
    public FarmResponseResult searchUser(@RequestBody SearchDto searchDto) {
        List<FarmUserMin> users = farmUserService.getUsersByLoginName(searchDto.getWord());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, users);
    }


    /**
     * 检索知识标题，用于检索页标题提示
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('search.title')")
    @PostMapping("/title")
    public FarmResponseResult searchTitle(@Valid @RequestBody SearchDto searchDto) {
        getSearchType(searchDto);
        DocumentResult result = webSearchService.searchTitle(searchDto.getWord(), searchDto.getPage());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    @PostMapping("/relationTagKnow")
    public FarmResponseResult tagKnow(@RequestBody RelationTagKnowsDto searchDto) {
        SkcTag tag = skcTagServiceImpl.getSkcTagById(searchDto.getTagId());
        DocumentResult result = webSearchService.searchRelationTagKnows(tag.getTagkey());
        Map<String, Object> data = new HashMap<>();
        data.put("tag", tag);
        data.put("num", skcTagServiceImpl.getTagKnowNumByKey(tag.getTagkey()));
        data.put("result", result);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * 全文检索知识
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('search.do')")
    @PostMapping
    public FarmResponseResult search(@Valid @RequestBody SearchDto searchDto) {
        String searchType = getSearchType(searchDto);
        if (searchType.equals("TEXTINDEX-ALL")) {
            DocumentResult snoResult = webSearchService.searchBySNO(searchDto.getWord());
            if (snoResult.getTotalSize() > 0) {
                //通过查询号查询
                return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, webKnowDomService.loadViewImg(snoResult));
            }
            //全文检索，标题正文
            DocumentResult result = webSearchService.searchByLunceneTextIndex(searchDto);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, webKnowDomService.loadViewImg(result));
        }
        if (FarmUserContextLoader.isLogin() && searchType.equals("MY")) {
            //我的知识
            DocumentResult result = webSearchService.getMyKnows(searchDto);
            webKnowDomService.loadViewImg(result);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
        if (searchType.equals("NEW")) {
            //最新知识
            DocumentResult result = webSearchService.getNewKnows(searchDto.getPage(), 10);
            webKnowDomService.loadViewImg(result);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, "无对应检索类型", new DocumentResult());
    }


    /**
     * 获得检索类型
     *
     * @param searchDto
     * @return
     */
    private String getSearchType(SearchDto searchDto) {
        // 防御：word 为 null/空时直接走全文检索分支，避免下面 trim() NPE
        // （历史上这里没做空保护，word 为 null 时第 119 行 getWord().trim() 必崩）
        if (searchDto == null || StringUtils.isBlank(searchDto.getWord())) {
            return "TEXTINDEX-ALL";
        }
        String type = "LUCENE-ALL";
        if (searchDto.getWord().trim().equals("SYS-我的知识")) {
            //查找我的知识
            type = "MY";
        } else if (searchDto.getWord().trim().equals("SYS-最新知识")) {
            //查找最新知识
            type = "NEW";
        } else {
            type = "TEXTINDEX-ALL";
        }
        return type;
    }

}
