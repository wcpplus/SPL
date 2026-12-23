package org.farm2.flow.controller;

import org.farm2.flow.dto.FlowDraftDto;
import org.farm2.flow.dto.FlowStartDto;
import org.farm2.flow.dto.TestActionDecisionDto;
import org.farm2.flow.service.FlowCategoryServiceInter;
import org.farm2.flow.service.FlowInstanceServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 发起中心（我可发起的流程 / 启动表单 / 发起）。
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/flowstart")
public class FlowStartController {

    @Autowired
    private FlowInstanceServiceInter flowInstanceService;
    @Autowired
    private FlowCategoryServiceInter flowCategoryService;

    /** 全量有效分类（发起中心左侧分类树：累计计数/子树筛选的结构数据） */
    @PreAuthorize("@farmAction.has('flowStart.query')")
    @GetMapping("/categories")
    public FarmResponseResult categories() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowCategoryService.getAll());
    }

    /** 我可发起的流程清单（卡片：flowkey/name/icon/scopetype/note/categoryid；已按发起范围+任职状态与发布态过滤，无权项不返回） */
    @PreAuthorize("@farmAction.has('flowStart.query')")
    @GetMapping("/myflows")
    public FarmResponseResult myflows() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getStartableFlows());
    }

    /**
     * 门户直启：按业务类型取当前用户可发起的流程卡片（onboard/regular/leave）；
     * 无匹配（未配置/越范围/未发布）data 为 null，前端回退发起中心。
     */
    @PreAuthorize("@farmAction.has('flowStart.query')")
    @GetMapping("/startable")
    public FarmResponseResult startable(@RequestParam String portalType) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getStartableFlowByPortalType(portalType));
    }

    /** 启动节点发布表单树（发起弹窗渲染；越范围拒） */
    @PreAuthorize("@farmAction.has('flowStart.query')")
    @GetMapping("/startform")
    public FarmResponseResult startform(@RequestParam String flowkey) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getStartForm(flowkey));
    }

    /** 发起前介绍数据（STARTINTRO 开关 + 名称/分类/描述/发布时间/发布版图；越范围拒） */
    @PreAuthorize("@farmAction.has('flowStart.query')")
    @GetMapping("/intro")
    public FarmResponseResult intro(@RequestParam String flowkey) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getStartIntro(flowkey));
    }

    /** 发起流程 */
    @PreAuthorize("@farmAction.has('flowStart.start')")
    @PostMapping("/start")
    public FarmResponseResult start(@RequestBody FlowStartDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.start(dto));
    }

    /** 试运行·准备（body=当前画布图）：建测试快照，返回启动表单 */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @PostMapping("/test/prepare")
    public FarmResponseResult prepareTest(@RequestParam String defineid,
                                          @RequestBody FlowDraftDto draft) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.prepareTest(defineid, draft));
    }

    /** 试运行·启动（body={snapshotId, formData}）：建 DEBUG 实例并推进 */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @PostMapping("/test/start")
    public FarmResponseResult startTest(@RequestBody Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        Map<String, Object> formData = (Map<String, Object>) body.get("formData");
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.startTest((String) body.get("snapshotId"), formData));
    }

    /** 放弃准备阶段的测试快照（取消启动表单时调用） */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @PostMapping("/test/discard")
    public FarmResponseResult discardTest(@RequestBody Map<String, String> body) {
        flowInstanceService.discardTestSnapshot(body.get("snapshotId"));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /** 结束并清理试运行（物理删除该 DEBUG 实例及其测试快照数据） */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @PostMapping("/test/cleanup")
    public FarmResponseResult cleanupTest(@RequestBody Map<String, String> body) {
        flowInstanceService.cleanupTest(body.get("instanceId"));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /** 试运行状态（节点进度 + 当前待办 taskId + 待决业务动作 awaitingAction） */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @GetMapping("/test/status")
    public FarmResponseResult testStatus(@RequestParam String instanceId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getTestStatus(instanceId));
    }

    /** 试运行·业务动作决策（对暂停节点指示：模拟成功回写 / 模拟失败 / 直接通过） */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @PostMapping("/test/action-decision")
    public FarmResponseResult testActionDecision(@RequestBody TestActionDecisionDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.decideTestAction(dto));
    }

    /** 试运行·流程上下文变量（vkey/vtype/vvalue；仅 DEBUG 实例可查） */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @GetMapping("/test/variables")
    public FarmResponseResult testVariables(@RequestParam String instanceId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInstanceService.getTestVariables(instanceId));
    }
}
