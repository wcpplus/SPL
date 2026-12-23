package org.farm2.flow.controller;

import org.farm2.flow.dto.FlowTaskCompleteDto;
import org.farm2.flow.dto.FlowTransferDto;
import org.farm2.flow.service.FlowTaskServiceInter;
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

import java.util.Map;

/**
 * 任务中心（待办列表 / 已办列表 / 办理表单 / 办理 / 转交 / 已办快照）。
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/flowtask")
public class FlowTaskController {

    @Autowired
    private FlowTaskServiceInter flowTaskService;

    /** 当前用户待办分页查询（行含 instancetitle/flowname/nodename/ctime） */
    @PreAuthorize("@farmAction.has('flowTask.query')")
    @PostMapping("/todo/query")
    public FarmResponseResult todo(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.DESC));
        //搜索框 default 规则 → 实例标题模糊（join 别名 B）
        dataQuery.setRuleAsSql("default", "and (B.TITLE like ?)", FarmDbLikeModel.ALL);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowTaskService.getTodo(dataQuery));
    }

    /** 当前用户已办分页查询（行含 instancetitle/flowname/nodename/donetime/decision/comment） */
    @PreAuthorize("@farmAction.has('flowTask.query')")
    @PostMapping("/done/query")
    public FarmResponseResult done(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("A.DONETIME", DBSort.SORT_TYPE.DESC));
        //搜索框 default 规则 → 实例标题模糊（join 别名 B）
        dataQuery.setRuleAsSql("default", "and (B.TITLE like ?)", FarmDbLikeModel.ALL);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowTaskService.getDone(dataQuery));
    }

    /** 办理窗装配（发布表单树 + 预填模型 + 办理按钮 + 转交标记） */
    @PreAuthorize("@farmAction.has('flowTask.query')")
    @GetMapping("/taskform")
    public FarmResponseResult taskform(@RequestParam String taskid) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowTaskService.getTaskForm(taskid));
    }

    /** 办理完成（actionValue=所点按钮 value） */
    @PreAuthorize("@farmAction.has('flowTask.complete')")
    @PostMapping("/complete")
    public FarmResponseResult complete(@RequestBody FlowTaskCompleteDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowTaskService.complete(dto));
    }

    /** 转交待办 */
    @PreAuthorize("@farmAction.has('flowTask.transfer')")
    @PostMapping("/transfer")
    public FarmResponseResult transfer(@RequestBody FlowTransferDto dto) {
        flowTaskService.transfer(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 我已办的·任务快照（大字段不随列表行走，点开懒拉） */
    @PreAuthorize("@farmAction.has('flowTask.query')")
    @GetMapping("/done/snapshot")
    public FarmResponseResult doneSnapshot(@RequestParam String taskid) {
        String snapshot = flowTaskService.getDoneSnapshot(taskid);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                Map.of("snapshot", snapshot == null ? "" : snapshot));
    }
}
