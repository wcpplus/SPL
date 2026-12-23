package org.farm2.service.controller;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmRole;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.service.impl.WebMyService;
import org.farm2.service.impl.WebSearchService;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/nums")
@Slf4j
public class WebNumsController {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private WebMyService webMyService;
    @Autowired
    private WebSearchService webSearchService;

    /**
     * 我的知识数量
     *
     * @return
     */
    @PostMapping("/myknows")
    public FarmResponseResult myknows() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, webMyService.getMyKnowNum(true));
    }

    @PostMapping("/jointags")
    public FarmResponseResult jointags() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, webMyService.getMyJoinNum(F2EObjectT.TAG, true));
    }

    @PostMapping("/visitknows")
    public FarmResponseResult visitknows() {
        int num = webSearchService.getMyRecentVisitKnows(10,true).size();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, num);
    }
}
