package org.farm2.flow.controller;

import org.farm2.flow.dto.FlowAppendAssigneeDto;
import org.farm2.flow.dto.FlowInstanceBatchDto;
import org.farm2.flow.dto.FlowInstanceIdDto;
import org.farm2.flow.dto.FlowTaskCompleteDto;
import org.farm2.flow.dto.RefNamesQueryDto;
import org.farm2.flow.service.FlowInstanceServiceInter;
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

/**
 * 实例管理中心（管理员全局视角）：全量实例查询/详情/变量/任务，
 * 停止（STATE=4 取消）、删除（仅非运行中，4 表物理删）、追加指派、代位办理。
 * 均排除 DEBUG 试运行实例（试运行由设计器试运行为独立清理）。
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/flowinstance")
public class FlowInstanceController {

    @Autowired
    private FlowInstanceServiceInter flowInstanceService;
    @Autowired
    private FlowTaskServiceInter flowTaskService;

    /**
     * 全量实例分页查询（排除 DEBUG）。
     *
     * @param categoryid 非空按分类（含子孙）过滤
     * @param state      非空按实例状态精确过滤；前端开关默认传 "1"=仅运行中，不传=全部状态
     */
    @PreAuthorize("@farmAction.has('flowInstance.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody DataQueryDto query,
                                    @RequestParam(required = false) String categoryid,
                                    @RequestParam(required = false) String state,
                                    @RequestParam(required = false) String portalType) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        //搜索框 default 规则 → 实例标题模糊
        dataQuery.setRuleAsSql("default", "and (TITLE like ?)", FarmDbLikeModel.ALL);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.queryAdmin(dataQuery, categoryid, state, portalType));
    }

    /**
     * 引用名称批量解析（登录态即可，无需管理权限）：供表单只读回显把人员登录名/岗位编码
     * 解析为可读名称。解析不到的键不返回（前端回退显示原始标识）。
     */
    @PostMapping("/refnames")
    public FarmResponseResult refnames(@RequestBody RefNamesQueryDto query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.loadRefNames(query.getUserkeys(),
                        query.getPositioncodes(), query.getOrgids()));
    }

    /**
     * 用户只读详情（登录态即可，无管理权限）：人工表单「用户详情」字段弹窗数据源。
     * 返回基础信息 + 当前任职 + 员工档案（不含完整履历）；用户不存在时 data 为 null。
     */
    @GetMapping("/userdetail")
    public FarmResponseResult userdetail(@RequestParam String loginname) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getUserDetail(loginname));
    }

    /** 实例详情（基础信息 + 留痕时间线，节点名/操作人名已翻译） */
    @PreAuthorize("@farmAction.has('flowInstance.query')")
    @GetMapping("/detail")
    public FarmResponseResult detail(@RequestParam String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getAdminDetail(id));
    }

    /** 实例上下文变量（vkey/vtype/vvalue，按 key 排序） */
    @PreAuthorize("@farmAction.has('flowInstance.query')")
    @GetMapping("/variables")
    public FarmResponseResult variables(@RequestParam String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getAdminVariables(id));
    }

    /** 实例任务列表（节点/执行人/状态/时间） */
    @PreAuthorize("@farmAction.has('flowInstance.query')")
    @GetMapping("/tasks")
    public FarmResponseResult tasks(@RequestParam String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowTaskService.getInstanceTasks(id));
    }

    /** 任务办理快照（任务 tab 行内懒拉；历史任务/转交返回空） */
    @PreAuthorize("@farmAction.has('flowInstance.query')")
    @GetMapping("/tasksnapshot")
    public FarmResponseResult taskSnapshot(@RequestParam String taskid) {
        String snapshot = flowTaskService.getAdminTaskSnapshot(taskid);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                java.util.Map.of("snapshot", snapshot == null ? "" : snapshot));
    }

    /** AI 执行快照懒拉（AI 节点行内；权限 flowInstance.query，无归属校验） */
    @PreAuthorize("@farmAction.has('flowInstance.query')")
    @GetMapping("/aisnapshot")
    public FarmResponseResult aiSnapshot(@RequestParam String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getAdminAiSnapshot(id));
    }

    /** 停止实例（STATE=4 取消终态 + 待办作废 + CANCEL 留痕 + 通知发起人） */
    @PreAuthorize("@farmAction.has('flowInstance.stop')")
    @PostMapping("/stop")
    public FarmResponseResult stop(@RequestBody FlowInstanceIdDto dto) {
        flowInstanceService.stopInstance(dto.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 删除实例（仅非运行中；任务/变量/留痕/实例 4 表物理删） */
    @PreAuthorize("@farmAction.has('flowInstance.del')")
    @PostMapping("/del")
    public FarmResponseResult del(@RequestBody FlowInstanceIdDto dto) {
        flowInstanceService.deleteInstance(dto.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 批量停止（跳过并汇报：{success, skipped:[{id,reason}]}） */
    @PreAuthorize("@farmAction.has('flowInstance.stop')")
    @PostMapping("/stop/batch")
    public FarmResponseResult batchStop(@RequestBody FlowInstanceBatchDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.batchStop(dto.getIds()));
    }

    /** 批量删除（跳过并汇报：{success, skipped:[{id,reason}]}） */
    @PreAuthorize("@farmAction.has('flowInstance.del')")
    @PostMapping("/del/batch")
    public FarmResponseResult batchDel(@RequestBody FlowInstanceBatchDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.batchDelete(dto.getIds()));
    }

    /** 追加指派（当前节点增加执行人，原执行人保留；APPEND 留痕 + 通知） */
    @PreAuthorize("@farmAction.has('flowInstance.append')")
    @PostMapping("/append")
    public FarmResponseResult append(@RequestBody FlowAppendAssigneeDto dto) {
        flowTaskService.appendAssignee(dto.getTaskid(), dto.getUserkeys());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 代位办理·办理窗装配（无归属校验） */
    @PreAuthorize("@farmAction.has('flowInstance.proxy')")
    @GetMapping("/taskform")
    public FarmResponseResult taskform(@RequestParam String taskid) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowTaskService.getTaskFormOnBehalf(taskid));
    }

    /** 代位办理·提交（留痕 SUBMIT 记管理员 + 【管理员代位】备注） */
    @PreAuthorize("@farmAction.has('flowInstance.proxy')")
    @PostMapping("/proxy")
    public FarmResponseResult proxy(@RequestBody FlowTaskCompleteDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowTaskService.completeOnBehalf(dto));
    }
}
