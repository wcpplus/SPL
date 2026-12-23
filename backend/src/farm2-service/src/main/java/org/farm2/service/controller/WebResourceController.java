package org.farm2.service.controller;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/wresource")
@Slf4j
public class WebResourceController {
    @Autowired
    private EventLogServiceInter eventLogServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;

    /**
     * 获得我的资源
     *
     * @return
     */
    @PostMapping("/myResourceNum")
    public FarmResponseResult resourceNum() {
        Map<String, Integer> nums = new HashMap<>();
        String userKey = FarmUserContextLoader.getCurrentUserKey();
        nums.put("KNOW", skcKnowServiceImpl.getNum(DataQuery.getInstance()
                .addRule(new DBRule("CUSERKEY", userKey, "="))
                .addRule(new SqlRule("AND (STATE='1' OR STATE='3')"))
        ));
        //课程学习数量（学习模块已移除，固定为0）
        nums.put("COURSE", 0);
        //答题卡数量（考试模块已移除，固定为0）
        nums.put("CARD", 0);
        //问答回答数量（问答模块已移除，固定为0）
        nums.put("ANSWER", 0);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, nums);
    }

}
