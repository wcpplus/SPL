package org.farm2.flow.controller;

import org.farm2.flow.service.FlowInstanceServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 我发起的（实例列表 / 轻量详情）+ 我已办的实例详情（均基础信息 + 留痕时间线）。
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/flowmine")
public class FlowMineController {

    @Autowired
    private FlowInstanceServiceInter flowInstanceService;

    /** 我发起的实例分页查询 */
    @PreAuthorize("@farmAction.has('flowMine.query')")
    @PostMapping("/instances/query")
    public FarmResponseResult instances(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        //搜索框 default 规则 → 实例标题模糊
        dataQuery.setRuleAsSql("default", "and (TITLE like ?)", FarmDbLikeModel.ALL);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getMine(dataQuery));
    }

    /** 轻量详情（instance 实体 + timeline 留痕，节点名/操作人名已翻译） */
    @PreAuthorize("@farmAction.has('flowMine.query')")
    @GetMapping("/instance")
    public FarmResponseResult instance(@RequestParam String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getMineDetail(id));
    }

    /** 我已办的实例详情（归属=当前用户在该实例存在已完成任务；装配同 instance） */
    @PreAuthorize("@farmAction.has('flowMine.query')")
    @GetMapping("/done/detail")
    public FarmResponseResult doneDetail(@RequestParam String instanceid) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getDoneDetail(instanceid));
    }

    /** AI 执行快照懒拉（归属校验在 service：我发起/我办过） */
    @PreAuthorize("@farmAction.has('flowMine.query')")
    @GetMapping("/aisnapshot")
    public FarmResponseResult aiSnapshot(@RequestParam String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getMineAiSnapshot(id));
    }
}
