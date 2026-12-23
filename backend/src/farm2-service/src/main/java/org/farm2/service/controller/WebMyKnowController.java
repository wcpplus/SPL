package org.farm2.service.controller;

import org.farm2.search.lucene.result.DocumentResult;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.search.api.dto.SearchDto;
import org.farm2.service.impl.*;
import org.farm2.skc.dto.UserKnowQueryDto;
import org.farm2.skc.service.*;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.farm2.wdap.service.WdapTaskServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

/**
 * 我的知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/myknow")
public class WebMyKnowController {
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
    private WebMyService webMyService;
    @Autowired
    private WebKnowDomService webKnowDomService;
    @Autowired
    private WebSearchService webSearchService;
    /**
     * 条件查询 我的知识
     *
     * @param query
     * @return
     */
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody UserKnowQueryDto query) {
        if (!FarmUserContextLoader.isLogin()) {
            throw new RuntimeException("当前用户未登录");
        }
        DocumentResult result = new DocumentResult();
        if (FarmUserContextLoader.isLogin() && query.getTypeModel().equals("MY_KNOW")) {
            SearchDto searchDto = new SearchDto();
            searchDto.setWord(query.getWord());
            searchDto.setPage(query.getPage());
            result = webSearchService.getMyKnows(searchDto);
            // webKnowDomService.loadViewImg(result);
        }
        if (FarmUserContextLoader.isLogin() && query.getTypeModel().equals("MY_JOIN_KNOW")) {
            result = webSearchService.getMyJoinKnows(query);
            //  webKnowDomService.loadViewImg(result);
        }
        if (FarmUserContextLoader.isLogin() && query.getTypeModel().equals("MY_JOIN_TAG")) {
            result = webSearchService.getMyJoinTags(query, 50);
            //  webKnowDomService.loadViewImg(result);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }


    /**
     * 我的快捷知识（8个收藏标签， 6个最近浏览的知识）
     *
     * @return
     */
    @PostMapping("/quickknow")
    public FarmResponseResult quickknow() {
        Map<String, Object> data = new HashMap<>();
        {
            UserKnowQueryDto query = new UserKnowQueryDto();
            query.setPage(1);
            data.put("tags", webSearchService.getMyJoinTags(query, 8).getData());
        }
        data.put("knows", webSearchService.getMyRecentVisitKnows(8, true));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * 我的各板块数量
     *
     * @return
     */
    @PostMapping("/myNums")
    public FarmResponseResult myNums() {
        if (!FarmUserContextLoader.isLogin()) {
            throw new RuntimeException("当前用户未登录");
        }
//        DataResult myNum = questionServiceImpl .searchQuestion(
//                DataQuery.getInstance().setDistinct(true, "A.ID")
//                        .addRule(new DBRule("CUSERKEY", FarmUserContextLoader.getCurrentUserKey(), "="))
//                , true);
        Map<String, Integer> nums = new HashMap<>();
        nums.put("MY_KNOW", webMyService.getMyKnowNum(true));
        nums.put("MY_JOIN_TAG", webMyService.getMyJoinNum(F2EObjectT.TAG, true));
        nums.put("MY_JOIN_KNOW", webMyService.getMyJoinNum(F2EObjectT.KNOW, true));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, nums);
    }

}
