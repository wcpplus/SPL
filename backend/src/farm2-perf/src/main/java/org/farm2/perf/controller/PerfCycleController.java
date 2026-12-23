package org.farm2.perf.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dto.confirm.ConfirmDeadlineDto;
import org.farm2.perf.dto.cycle.PerfCycleDetailView;
import org.farm2.perf.dto.cycle.PerfCycleForcePublishDto;
import org.farm2.perf.dto.cycle.PerfCyclePrepareView;
import org.farm2.perf.dto.cycle.PerfCycleStartDto;
import org.farm2.perf.dto.cycle.PerfCycleStartResult;
import org.farm2.perf.service.PerfConfirmServiceInter;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfFailHandleServiceInter;

import java.util.List;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考核周期（P4-F1，菜单 028）。
 * F1-4：启动预览 prepare / 正式启动 start / 列表 query；
 * F1-5：详情四区 detail / 强停 stop / 手动建窗 window / 失败台账分页 fails；
 * F2a-2：advance 开窗执行（条件认领+七型解析物化；强制确认归 F1b）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfcycle")
public class PerfCycleController {

    private final PerfCycleServiceInter perfCycleServiceImpl;
    /** F2a-3 失败台账人工处置（指派/跳过/恢复），与周期查询服务分列保持单职责 */
    private final PerfFailHandleServiceInter perfFailHandleService;
    /** F1b 目标确认改期/周期级强制推进 */
    private final PerfConfirmServiceInter perfConfirmService;

    public PerfCycleController(PerfCycleServiceInter perfCycleServiceImpl,
                               PerfFailHandleServiceInter perfFailHandleService,
                               PerfConfirmServiceInter perfConfirmService) {
        this.perfCycleServiceImpl = perfCycleServiceImpl;
        this.perfFailHandleService = perfFailHandleService;
        this.perfConfirmService = perfConfirmService;
    }

    /**
     * 周期列表（不含 CONFJSON 大字段；默认 CTIME DESC）。
     */
    @PreAuthorize("@farmAction.has('perfCycle.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        boolean hasArchiveScope = dataQuery.getRules().stream()
                .anyMatch(rule -> rule instanceof DBRule db && "ARCHSTATE".equals(db.getKey()));
        if (!hasArchiveScope) {
            //旧调用与主列表默认都只看非归档；归档档由页面显式传 ARCHSTATE=1。
            dataQuery.addRule(new DBRule("ARCHSTATE", "0", "="));
        }
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        //关键字按周期名模糊（Data_querys default 规则）
        dataQuery.setRuleAsSql("default", "and NAME like ?", FarmDbLikeModel.ALL);
        DataResult result = perfCycleServiceImpl.searchCycle(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * R48 导航徽标：项目 ID → 有效周期数（一次 GROUP BY；无周期项目缺省由前端按 0 显）。
     */
    @PreAuthorize("@farmAction.has('perfCycle.query')")
    @GetMapping("/navstats")
    public FarmResponseResult navStats(@org.springframework.web.bind.annotation.RequestParam(
            value = "archiveScope", required = false, defaultValue = "0") String archiveScope) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCycleServiceImpl.cycleNavStats(archiveScope));
    }

    /**
     * 周期详情四区视图（F1-5）：概要/进度/窗口/360 名单分布/台账统计 + 冻结组名映射。
     */
    @PreAuthorize("@farmAction.has('perfCycle.query')")
    @GetMapping("/{id}")
    public FarmResponseResult detail(@PathVariable("id") String id) {
        PerfCycleDetailView view = perfCycleServiceImpl.detail(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    /**
     * R3d 刀3 发布闸只读视图（详设 §6.4/§10.1）：双期限到期标志、未办结申诉分档计数与
     * 等待明细（工单/被考核人/状态/停留天数）、前三道闸综合放行。只读不发布，点码沿用
     * perfCycle.query（078），发布按钮与点码 125 留 R4。
     */
    @PreAuthorize("@farmAction.has('perfCycle.query')")
    @GetMapping("/{id}/publish-gate")
    public FarmResponseResult publishGate(@PathVariable("id") String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCycleServiceImpl.publishGate(id));
    }

    /**
     * R4a 正式发布（点码 125 perfCycle.publish）：四闸锁内重查，周期 6→7、普通考核表 6→7，
     * 结果定格。手动入口与自动发布扫描器共用同一服务事务模板，窄 CAS 保证并发只发布一次。
     * 返回 {@code data.id} 为周期主键（IdResult 包装，禁裸 String）。
     */
    @PreAuthorize("@farmAction.has('perfCycle.publish')")
    @PostMapping("/{id}/publish")
    public FarmResponseResult publish(@PathVariable("id") String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCycleServiceImpl.publish(id));
    }

    /**
     * 强制发布（独立点码 138）：只跳过公示/申诉双期限，零未办结与结果完整性仍在锁内硬校；
     * 原因必填并进入 FORCE_PUBLISH 审计，复用普通发布的规则生成与提交后派发主链。
     */
    @PreAuthorize("@farmAction.has('perfCycle.forcePublish')")
    @PostMapping("/{id}/force-publish")
    public FarmResponseResult forcePublish(@PathVariable("id") String id,
                                           @RequestBody PerfCycleForcePublishDto request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCycleServiceImpl.forcePublish(id, request == null ? null : request.getReason()));
    }

    /**
     * R49 删除周期（仅待启动 1/已停止 8）：状态闸后先级联清本周期过程审计，再物理清除
     * 九张关联表+主表，末尾仅保留 CYCLE.DELETE 追责行。
     */
    @PreAuthorize("@farmAction.has('perfCycle.delete')")
    @org.springframework.web.bind.annotation.DeleteMapping("/{id}")
    public FarmResponseResult delete(@PathVariable("id") String id) {
        perfCycleServiceImpl.deleteCycle(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 启动向导预览（只读）：默认期间名/校验报告/花名册/360 规模/窗口/两级闸。
     * 预览是启动动作的一部分，归 perfCycle.start 点码（含全员名单，不下放给查询权）。
     */
    @PreAuthorize("@farmAction.has('perfCycle.start')")
    @PostMapping("/prepare")
    public FarmResponseResult prepare(@RequestBody PrepareRequest request) {
        PerfCyclePrepareView view = perfCycleServiceImpl.prepare(
                request.getProjectid(), request.getAddedLogins(), request.getRemovedLogins());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    /**
     * 正式启动（单事务）。
     */
    @PreAuthorize("@farmAction.has('perfCycle.start')")
    @PostMapping("/start")
    public FarmResponseResult start(@RequestBody PerfCycleStartDto dto) {
        PerfCycleStartResult result = perfCycleServiceImpl.start(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 强停（F1-5，单事务）：必填原因；未交任务→4、窗口→3、台账→4、ACTIVEGUARD 置 NULL、
     * ISLATEST 保留；数据不清只封流程，重启=新周期。
     */
    @PreAuthorize("@farmAction.has('perfCycle.stop')")
    @PostMapping("/stop")
    public FarmResponseResult stop(@RequestBody StopRequest request) {
        perfCycleServiceImpl.stop(request.getCycleid(), request.getReason());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 手动建窗（F1-5）：无 WINDJSON 评价组手输起止建待开行（WSTATE=1，D8 入参归一化
     * 当天 000000/235959）；开窗执行（认领→物化任务）归 F2a，点码沿用 perfCycle.advance。
     */
    @PreAuthorize("@farmAction.has('perfCycle.advance')")
    @PostMapping("/window")
    public FarmResponseResult window(@RequestBody WindowRequest request) {
        perfCycleServiceImpl.createManualWindow(request.getCycleid(), request.getUnitid(),
                request.getWinbegin(), request.getWinend());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 批量手动建窗（M4 优化轮）：多单元共用一组起止日期，逐单元独立事务，
     * 部分失败不连坐，PerfBatchResult 逐单元回传成功/失败原因。点码同单建窗 perfCycle.advance。
     */
    @PreAuthorize("@farmAction.has('perfCycle.advance')")
    @PostMapping("/window/batch")
    public FarmResponseResult windowBatch(@RequestBody BatchWindowRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCycleServiceImpl.batchCreateWindows(request.getCycleid(), request.getUnitids(),
                        request.getWinbegin(), request.getWinend()));
    }

    /**
     * 窗口改期：仅待开（1）/已开（2）行可改起止，已关定格（3）与无行硬拒；不改状态、不动物化任务。
     * F3 评分面填写门禁、F5 到点自动关窗将按新时间生效。点码沿用 perfCycle.advance（083）。
     */
    @PreAuthorize("@farmAction.has('perfCycle.advance')")
    @PostMapping("/window/reschedule")
    public FarmResponseResult rescheduleWindow(@RequestBody WindowRequest request) {
        perfCycleServiceImpl.rescheduleWindow(request.getCycleid(), request.getUnitid(),
                request.getWinbegin(), request.getWinend());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 批量窗口改期（M4 优化轮）：多单元共用一组起止日期，逐单元独立事务，
     * 部分失败不连坐，PerfBatchResult 逐单元回传。入参与批量建窗同构，复用 BatchWindowRequest。
     */
    @PreAuthorize("@farmAction.has('perfCycle.advance')")
    @PostMapping("/window/reschedule/batch")
    public FarmResponseResult rescheduleWindowBatch(@RequestBody BatchWindowRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCycleServiceImpl.batchRescheduleWindows(request.getCycleid(), request.getUnitids(),
                        request.getWinbegin(), request.getWinend()));
    }

    /**
     * 开窗执行（F2a-2）：条件认领窗口行 1→2，七型解析评价人并物化任务，
     * FAILSAFE 处置失败单元；窗口已开时幂等返回不重复物化。点码 perfCycle.advance（083）。
     */
    @PreAuthorize("@farmAction.has('perfCycle.advance')")
    @PostMapping("/advance")
    public FarmResponseResult advance(@RequestBody AdvanceRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCycleServiceImpl.openWindow(request.getCycleid(), request.getUnitid()));
    }

    /**
     * 批量开窗执行（M4 优化轮）：逐单元独立事务调开窗逻辑，部分失败不连坐；
     * 每单元带回开窗计数（物化/跳过/转人工）或失败原因。点码 perfCycle.advance（083）。
     */
    @PreAuthorize("@farmAction.has('perfCycle.advance')")
    @PostMapping("/advance/batch")
    public FarmResponseResult advanceBatch(@RequestBody BatchAdvanceRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCycleServiceImpl.batchOpenWindows(request.getCycleid(), request.getUnitids()));
    }

    /**
     * 关窗定格（F2a-3 B 刀）：条件认领窗口行 2→3，未交任务 1→4，活跃台账（FSTATE 1/2）
     * 补 NONE 占位后按系统跳过收口，系统票 FROZEN=1，考核表 4→5 条件推进；
     * 窗口已关时 closed=false 幂等返回。点码沿用 perfCycle.advance（083），与建窗/开窗同点。
     */
    @PreAuthorize("@farmAction.has('perfCycle.advance')")
    @PostMapping("/window/close")
    public FarmResponseResult closeWindow(@RequestBody WindowCloseRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCycleServiceImpl.closeWindow(request.getCycleid(), request.getUnitid()));
    }

    /**
     * 失败台账分页（F1-5 只读；联表带出被考核人名）：强制 CYCLEID 作用域 + 可选 FSTATE，
     * 处置（指派/跳过）归 F2a。
     */
    @PreAuthorize("@farmAction.has('perfCycle.query')")
    @PostMapping("/fails")
    public FarmResponseResult fails(@RequestBody FailQueryRequest request) {
        if (request.getCycleid() == null || request.getCycleid().isBlank()) {
            throw new RuntimeException("周期不能为空");
        }
        DataQuery dataQuery = DataQuery.getInstance();
        dataQuery.addRule(new SqlRule(" and A.CYCLEID = ?", request.getCycleid().trim()));
        if (request.getFstate() != null && !request.getFstate().isBlank()) {
            //显式状态筛选优先：精确看某一态（含已废弃），结案开关不参与
            dataQuery.addRule(new SqlRule(" and A.FSTATE = ?", request.getFstate().trim()));
        } else if (!Boolean.TRUE.equals(request.getIncludeClosed())) {
            //默认活跃视图：待处理/已指派 + 可恢复的人工跳过；系统自动跳过与已废弃为结案态，默认隐藏
            dataQuery.addRule(new SqlRule(
                    " and (A.FSTATE IN ('1','2') OR (A.FSTATE = '3' AND A.HANDLERKEY <> 'SYSTEM'))"));
        }
        if (request.getPage() != null && request.getPage() > 0) {
            dataQuery.setPage(request.getPage());
        }
        if (request.getPagesize() != null && request.getPagesize() > 0) {
            dataQuery.setPageSize(request.getPagesize());
        }
        dataQuery.addDefaultSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.DESC));
        DataResult result = perfCycleServiceImpl.searchFails(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 台账处置·指派（F2a-3）：FSTATE 1/2→2，逐人建评价任务（多人/追加均可），
     * 仅开窗中评价组可操作；点码 perfEtask.handle（086）。
     */
    @PreAuthorize("@farmAction.has('perfEtask.handle')")
    @PostMapping("/fails/assign")
    public FarmResponseResult assignFail(@RequestBody FailAssignRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfFailHandleService.assign(request.getFailid(), request.getRaterkeys()));
    }

    /**
     * 台账处置·人工跳过（F2a-3）：FSTATE 1/2→3，撤未交真人任务并补 NONE 占位，
     * 已交任务硬拦；系统自动跳过行不在此入口（其态已是 3）。
     */
    @PreAuthorize("@farmAction.has('perfEtask.handle')")
    @PostMapping("/fails/skip")
    public FarmResponseResult skipFail(@RequestBody FailHandleRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfFailHandleService.skip(request.getFailid()));
    }

    /**
     * 台账处置·恢复（F2a-3）：人工跳过行 FSTATE 3→1 并撤 NONE 占位；
     * HANDLERKEY=SYSTEM 的系统自动行服务端硬拒（归对账引擎生命周期）。
     */
    @PreAuthorize("@farmAction.has('perfEtask.handle')")
    @PostMapping("/fails/revive")
    public FarmResponseResult reviveFail(@RequestBody FailHandleRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfFailHandleService.revive(request.getFailid()));
    }

    /*--------------------------------- F1b 目标确认（D-71/D-72） ---------------------------------*/

    /**
     * 确认截止日改期（点码 083 perfCycle.advance）：仅 CSTATE=2 可改、不得早于当天、
     * 只改本周期不回写项目模板，审计前后值。
     */
    @PreAuthorize("@farmAction.has('perfCycle.advance')")
    @PostMapping("/confirm-deadline")
    public FarmResponseResult confirmDeadline(@RequestBody ConfirmDeadlineDto dto) {
        perfConfirmService.changeDeadline(dto.getCycleId(), dto.getDeadline(),
                FarmUserContextLoader.getCurrentUserKey());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 周期级强制推进（点码 083）：全 9 态/零 sheet 等无签字事件死局的管理员拉幕人，
     * 把周期从确认中（2）强制推进到执行中（3）。
     */
    @PreAuthorize("@farmAction.has('perfCycle.advance')")
    @PostMapping("/confirm-advance")
    public FarmResponseResult confirmAdvance(@RequestBody ConfirmAdvanceRequest request) {
        perfConfirmService.forceAdvanceCycle(request.getCycleId(),
                FarmUserContextLoader.getCurrentUserKey());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** prepare 入参；added/removedLogins 用于按当前名单调整重取真实画像、规模和启动闸 */
    @lombok.Data
    public static class PrepareRequest {
        private String projectid;
        private List<String> addedLogins;
        private List<String> removedLogins;
    }

    /** F1b confirm-advance 入参 */
    @lombok.Data
    public static class ConfirmAdvanceRequest {
        private String cycleId;
    }

    /** stop 入参 */
    @lombok.Data
    public static class StopRequest {
        private String cycleid;
        /** 必填，≤512 字 */
        private String reason;
    }

    /** window / window/reschedule 入参（F2c-2：按评价人单元建窗/改期，同构四字段） */
    @lombok.Data
    public static class WindowRequest {
        private String cycleid;
        /** 评价人单元 ID（每单元一窗） */
        private String unitid;
        /** yyyyMMdd（建行归一化为起 000000/止 235959） */
        private String winbegin;
        private String winend;
    }

    /** fails 入参 */
    @lombok.Data
    public static class FailQueryRequest {
        private String cycleid;
        /** 可选：1待处理/2已指派/3已跳过/4已废弃；显式传入时以该状态精确过滤，忽略 includeClosed */
        private String fstate;
        /**
         * 是否包含已结案行（FSTATE=4 已废弃 + FSTATE=3/HANDLERKEY=SYSTEM 系统自动跳过）。
         * 默认 false：台账只展示活跃态（待处理/已指派/人工跳过），结案行走开关查看，降低默认视图干扰。
         */
        private Boolean includeClosed;
        private Integer page;
        private Integer pagesize;
    }

    /** fails/assign 入参（F2a-3） */
    @lombok.Data
    public static class FailAssignRequest {
        /** 失败台账行 ID */
        private String failid;
        /** 指派评价人 loginname 集合（去重保序；全员过启用账号闸） */
        private List<String> raterkeys;
    }

    /** fails/skip、fails/revive 入参（F2a-3） */
    @lombok.Data
    public static class FailHandleRequest {
        /** 失败台账行 ID */
        private String failid;
    }

    /** advance 入参（F2c-2：按评价人单元开窗） */
    @lombok.Data
    public static class AdvanceRequest {
        private String cycleid;
        /** 评价人单元 ID（每单元一窗） */
        private String unitid;
    }

    /** window/batch 入参（M4 优化轮：多单元共用一组起止日期建待开行） */
    @lombok.Data
    public static class BatchWindowRequest {
        private String cycleid;
        /** 评价人单元 ID 集合（去重保序由服务端兜底） */
        private java.util.List<String> unitids;
        /** yyyyMMdd（建行归一化为起 000000/止 235959） */
        private String winbegin;
        private String winend;
    }

    /** advance/batch 入参（M4 优化轮：多单元批量开窗） */
    @lombok.Data
    public static class BatchAdvanceRequest {
        private String cycleid;
        private java.util.List<String> unitids;
    }

    /** window/close 入参（F2c-2；与 AdvanceRequest 同构，独立类便于契约演化） */
    @lombok.Data
    public static class WindowCloseRequest {
        private String cycleid;
        /** 评价人单元 ID（每单元一窗） */
        private String unitid;
    }
}
