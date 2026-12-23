package org.farm2.service.controller;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.base.domain.FarmRole;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.FarmRamLogs;
import org.farm2.service.impl.WebEventService;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/wevent")
@Slf4j
public class WebEventController {
    @Autowired
    private EventLogServiceInter eventLogServiceImpl;
    @Autowired
    private WebEventService webEventService;

    /**
     * 返回当前待审核任务
     *
     * @return
     */
    @PostMapping("/todayNums")
    public FarmResponseResult todayNums() {
        Map<String, Integer> nums = eventLogServiceImpl.getTodayNums(false);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, nums);
    }

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('eventLog.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NOTE like ?)", FarmDbLikeModel.ALL);
        DataResult result = eventLogServiceImpl.searchEventLog(dataQuery);
        result.runDataHandle((row) -> {
            String objId = (String) row.get("OBJID");
            String objType = (String) row.get("OBJTYPE");
            if (objId != null && FarmRamLogs.hasLogs(objId)) {
                row.put("RAMLOG", true);
            }
            row.put("OBJ_ALT", webEventService.getObjTitle(objType, objId));
            //P8-2：事件对象/动作类型枚举码转中文（原英文码列保留，新列单独展示）
            row.put("OBJTYPE_ALT", webEventService.getObjectTypeTitle(objType));
            row.put("ACTIONTYPE_ALT",
                    webEventService.getActionTypeTitle((String) row.get("ACTIONTYPE")));
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

}
