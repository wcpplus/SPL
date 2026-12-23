package org.farm2.perf.controller;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dto.appeal.AppealVersionView;
import org.farm2.perf.dto.appeal.HandlerAppealView;
import org.farm2.perf.dto.appeal.HandlerCandidateView;
import org.farm2.perf.dto.appeal.HandlerTaskPageResult;
import org.farm2.perf.dto.appeal.MineAppealView;
import org.farm2.perf.dto.appeal.PerfAppealAssignRequest;
import org.farm2.perf.dto.appeal.PerfAppealBatchPurgeRequest;
import org.farm2.perf.dto.appeal.PerfAppealBatchVoidRequest;
import org.farm2.perf.dto.appeal.PerfAppealCreateRequest;
import org.farm2.perf.dto.appeal.PerfAppealDraftRequest;
import org.farm2.perf.dto.appeal.PerfAppealDraftView;
import org.farm2.perf.dto.appeal.PerfAppealFinishRequest;
import org.farm2.perf.dto.appeal.PerfAppealFinishView;
import org.farm2.perf.dto.appeal.PerfAppealPreviewView;
import org.farm2.perf.dto.appeal.PerfAppealProxyRequest;
import org.farm2.perf.dto.appeal.PerfAppealRestoreRequest;
import org.farm2.perf.dto.appeal.PerfAppealRestoreView;
import org.farm2.perf.dto.appeal.PerfAppealReturnRequest;
import org.farm2.perf.dto.appeal.PerfAppealVoidRequest;
import org.farm2.perf.dto.appeal.ReceiptDetailView;
import org.farm2.perf.dto.appeal.ReceiptPageResult;
import org.farm2.perf.dto.cycle.PerfBatchResult;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.service.PerfAppealServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 申诉工单域（P5-R3），基础路径 /api/perfappeal。
 * R3a 交付端点 1~5（本人提单/代登记/我的申诉/撤回/证据上传）；
 * R3b 交付端点 6~10（总台分页/总台详情/候选人/分派改派/作废）；
 * R3c 交付端点 11~18（任务列表/办案视图/草稿保存/草稿预览/版本列表/历史恢复/退回受理/办结）。
 * 登录名只从安全上下文取，不接受请求参数指定他人。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfappeal")
public class PerfAppealController {

    private final PerfAppealServiceInter appealService;

    public PerfAppealController(PerfAppealServiceInter appealService) {
        this.appealService = appealService;
    }

    /** 端点 1：本人提交申诉（点码 128 perfAppeal.mine）。 */
    @PreAuthorize("@farmAction.has('perfAppeal.mine')")
    @PostMapping
    public FarmResponseResult create(@RequestBody PerfAppealCreateRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) appealService.createMine(request, currentLogin()));
    }

    /** 端点 2：受理台代登记（点码 129 perfAppeal.receive；界面 R3b 交付，端点随 R3a 地基先建）。 */
    @PreAuthorize("@farmAction.has('perfAppeal.receive')")
    @PostMapping("/proxy")
    public FarmResponseResult proxy(@RequestBody PerfAppealProxyRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) appealService.proxy(request, currentLogin()));
    }

    /**
     * 端点 3：本人列表/详情单端点（128）。appealId 为空=列表（cycleId 可空=跨周期）；
     * 带 appealId=详情（属主硬条，含时间线与证据明细）。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.mine')")
    @GetMapping("/mine")
    public FarmResponseResult mine(@RequestParam(required = false) String cycleId,
                                   @RequestParam(required = false) String appealId) {
        String login = currentLogin();
        if (appealId != null && !appealId.isBlank()) {
            MineAppealView detail = appealService.mineDetail(appealId.trim(), login);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) detail);
        }
        List<MineAppealView> list = appealService.mineList(login, cycleId);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) list);
    }

    /** 端点 4：本人撤回（点码 128；仅 1 态、SOURCE=1、本人三谓词条件 UPDATE）。 */
    @PreAuthorize("@farmAction.has('perfAppeal.mine')")
    @PostMapping("/{id}/withdraw")
    public FarmResponseResult withdraw(@PathVariable("id") String id) {
        appealService.withdraw(id, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 端点 5：申诉附件统一上传（128 本人证据/131 处理人改附件型指标两场景，服务内分流注册类型；
     * R3a 仅本人证据线，处理人线 R3c 接通）。只落临时文件，注册归属在提单事务内完成。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.mine','perfAppeal.handle')")
    @PostMapping("/attachment/upload")
    public FarmResponseResult upload(@RequestParam("file") MultipartFile file) {
        AttachmentView view = appealService.uploadEvidence(file);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) view);
    }

    /**
     * 端点 6：受理总台分页（点码 129）。GET 参数翻译为参数化 SqlRule，服务端补骨架闸与默认排序；
     * scope=pending（默认）只看 1 态待受理，all=全部状态。响应带实时 handlerCount/zeroHandler。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.receive')")
    @GetMapping("/receipts")
    public FarmResponseResult receipts(@RequestParam(required = false) String scope,
                                       @RequestParam(required = false) String cycleId,
                                       @RequestParam(required = false) String objname,
                                       @RequestParam(required = false) String resolverName,
                                       @RequestParam(required = false) String ctimeFrom,
                                       @RequestParam(required = false) String ctimeTo,
                                       @RequestParam(defaultValue = "1") Integer page,
                                       @RequestParam(required = false) Integer pagesize) {
        DataQuery query = DataQuery.getInstance();
        if (!"all".equalsIgnoreCase(StringUtils.trimToEmpty(scope))) {
            query.addRule(new SqlRule(" and A.ASTATE = ?", PerfAppealConstants.ASTATE_PENDING));
        }
        if (StringUtils.isNotBlank(cycleId)) {
            query.addRule(new SqlRule(" and A.CYCLEID = ?", cycleId.trim()));
        }
        if (StringUtils.isNotBlank(objname)) {
            query.addRule(new SqlRule(" and A.OBJNAME like ?", "%" + objname.trim() + "%"));
        }
        if (StringUtils.isNotBlank(resolverName)) {
            query.addRule(new SqlRule(" and A.RESOLVERNAME like ?", "%" + resolverName.trim() + "%"));
        }
        if (StringUtils.isNotBlank(ctimeFrom)) {
            query.addRule(new SqlRule(" and A.CTIME >= ?", ctimeFrom.trim()));
        }
        if (StringUtils.isNotBlank(ctimeTo)) {
            query.addRule(new SqlRule(" and A.CTIME <= ?", ctimeTo.trim()));
        }
        if (page != null && page > 0) {
            query.setPage(page);
        }
        if (pagesize != null && pagesize > 0) {
            query.setPageSize(pagesize);
        }
        ReceiptPageResult result = appealService.receipts(query);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) result);
    }

    /** 端点 7：总台全过程详情（129；1~5 态全覆盖，全日志与草稿快照授权面）。 */
    @PreAuthorize("@farmAction.has('perfAppeal.receive')")
    @GetMapping("/{id}/receipt-view")
    public FarmResponseResult receiptView(@PathVariable("id") String id) {
        ReceiptDetailView view = appealService.receiptView(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) view);
    }

    /** 端点 8：处理候选人（130；启用＋持 perfAppeal.handle，空列表前端红色告警）。 */
    @PreAuthorize("@farmAction.has('perfAppeal.assign')")
    @GetMapping("/handler-candidates")
    public FarmResponseResult handlerCandidates() {
        List<HandlerCandidateView> candidates = appealService.handlerCandidates();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) candidates);
    }

    /** 端点 9：分派/改派（130；锁内重查持权，WORKGUARD 唯一索引冲突给中文提示）。 */
    @PreAuthorize("@farmAction.has('perfAppeal.assign')")
    @PostMapping("/{id}/assign")
    public FarmResponseResult assign(@PathVariable("id") String id,
                                     @RequestBody PerfAppealAssignRequest request) {
        appealService.assign(id, request, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 端点 10：单笔作废（132；原因必填，1/2/3 态可作，三渠道共用 ASTATE=5+CANCELSOURCE=DESK）。 */
    @PreAuthorize("@farmAction.has('perfAppeal.void')")
    @PostMapping("/{id}/void")
    public FarmResponseResult voidAppeal(@PathVariable("id") String id,
                                         @RequestBody PerfAppealVoidRequest request) {
        appealService.voidAppeal(id, request, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 批量作废（132；统一原因，逐单独立事务，部分失败不连坐，回传每单成败）。 */
    @PreAuthorize("@farmAction.has('perfAppeal.void')")
    @PostMapping("/batch-void")
    public FarmResponseResult batchVoid(@RequestBody PerfAppealBatchVoidRequest request) {
        PerfBatchResult<Void> result = appealService.batchVoid(request, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) result);
    }

    /** 批量物理删除（133；仅 1/5 态，级联日志/快照块/附件归属，不可恢复；逐单独立事务）。 */
    @PreAuthorize("@farmAction.has('perfAppeal.purge')")
    @PostMapping("/batch-purge")
    public FarmResponseResult batchPurge(@RequestBody PerfAppealBatchPurgeRequest request) {
        PerfBatchResult<Void> result = appealService.batchPurge(request, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) result);
    }

    /**
     * 端点 11：当前处理人任务分页（点码 131，与受理台 receipts 同套 DataQuery 分页）。
     * scope=todo（默认，2/3 态）/done（4 已办结＋5 已终止同档，靠状态列标签区分）；
     * GET 参数翻译为参数化 SqlRule，属主硬条与骨架闸由服务端补，撤权/停用直调服务层拒绝。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.handle')")
    @GetMapping("/tasks")
    public FarmResponseResult tasks(@RequestParam(defaultValue = "todo") String scope,
                                    @RequestParam(required = false) String cycleId,
                                    @RequestParam(required = false) String objname,
                                    @RequestParam(required = false) String ctimeFrom,
                                    @RequestParam(required = false) String ctimeTo,
                                    @RequestParam(defaultValue = "1") Integer page,
                                    @RequestParam(required = false) Integer pagesize) {
        DataQuery query = DataQuery.getInstance();
        Set<String> astates;
        try {
            astates = PerfAppealConstants.taskScopeAstates(scope);
        } catch (IllegalArgumentException e) {
            throw new RuntimeException(e.getMessage());
        }
        String placeholders = astates.stream().map(ignored -> "?").collect(java.util.stream.Collectors.joining(","));
        query.addRule(new SqlRule(" and A.ASTATE in (" + placeholders + ")", new ArrayList<>(astates)));
        if (StringUtils.isNotBlank(cycleId)) {
            query.addRule(new SqlRule(" and A.CYCLEID = ?", cycleId.trim()));
        }
        if (StringUtils.isNotBlank(objname)) {
            query.addRule(new SqlRule(" and A.OBJNAME like ?", "%" + objname.trim() + "%"));
        }
        if (StringUtils.isNotBlank(ctimeFrom)) {
            query.addRule(new SqlRule(" and A.CTIME >= ?", ctimeFrom.trim()));
        }
        if (StringUtils.isNotBlank(ctimeTo)) {
            query.addRule(new SqlRule(" and A.CTIME <= ?", ctimeTo.trim()));
        }
        if (page != null && page > 0) {
            query.setPage(page);
        }
        if (pagesize != null && pagesize > 0) {
            query.setPageSize(pagesize);
        }
        HandlerTaskPageResult result = appealService.tasks(query, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) result);
    }

    /**
     * 端点 12：处理人办案视图（点码 131）。当前处理人硬条，覆盖工单 2~5 态与周期 6/7/8；
     * 内嵌与校准 sheet 同构的工作台数据（匿名脱敏单点），writable=false 时前端整窗只读。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.handle')")
    @GetMapping("/{id}/handle-view")
    public FarmResponseResult handleView(@PathVariable("id") String id) {
        HandlerAppealView view = appealService.handleView(id, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) view);
    }

    /**
     * 端点 13：保存处理草稿（点码 131）。写口四步硬校＋条件 UPDATE（RESOLVERKEY/ASTATE/DRAFTEDITREV
     * 同句，0 行中文冲突）；DRAFTREV 每次续命为当前全场 RESULTREV，首存工单 2→3；大草稿分块＋旧块作用域 GC。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.handle')")
    @PutMapping("/{id}/draft")
    public FarmResponseResult draft(@PathVariable("id") String id,
                                    @RequestBody PerfAppealDraftRequest request) {
        PerfAppealDraftView view = appealService.saveDraft(id, request, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) view);
    }

    /**
     * 端点 14：草稿试算预览（点码 131）。不落库不翻状态；复用校准计算器给目标人开留痕，
     * 返全场影响、完整性预检与版本过期警告（RESULTREV 过期只警告不硬拒）。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.handle')")
    @PostMapping("/{id}/preview")
    public FarmResponseResult preview(@PathVariable("id") String id,
                                      @RequestBody PerfAppealDraftRequest request) {
        PerfAppealPreviewView view = appealService.previewDraft(id, request, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) view);
    }

    /**
     * 端点 15：本考核表可恢复版本列表（点码 131）。写口硬校同草稿（当前处理人＋2/3 态＋周期 6），
     * 只回本 sheet 主版本白名单字段，不下发快照定位等内部列。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.handle')")
    @GetMapping("/{id}/versions")
    public FarmResponseResult versions(@PathVariable("id") String id) {
        List<AppealVersionView> versions = appealService.restoreVersions(id, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) versions);
    }

    /**
     * 端点 16：历史版本恢复进当前草稿（点码 131）。服务端从版本 AFTERINPUT 与当前票行 diff
     * 产出变更清单，动态行按真实 DYNID 重建、人员系数不恢复；覆盖草稿＋RESTORE 日志＋EDITREV+1。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.handle')")
    @PostMapping("/{id}/restore")
    public FarmResponseResult restore(@PathVariable("id") String id,
                                      @RequestBody PerfAppealRestoreRequest request) {
        PerfAppealRestoreView view = appealService.restore(id, request, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) view);
    }

    /**
     * 端点 17：退回受理（点码 131）。退回原因必填；草稿转日志留档后工单回 1 态、
     * RESOLVERKEY=NONE、WORKGUARD 释放、EDITREV+1；正式输入与结果不动，不发事件不出版本。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.handle')")
    @PostMapping("/{id}/return")
    public FarmResponseResult returnAppeal(@PathVariable("id") String id,
                                           @RequestBody PerfAppealReturnRequest request) {
        appealService.returnAppeal(id, request, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 端点 18：办结（点码 131）。锁序 周期→sheet→appeal→原始值行→其他 sheet；委托公共内核重算落账
     * （6 态写口、SOURCE=2 唯一版本、零修改也出"维持原值"版本、全场完整性内存闸），工单 2/3→4 收口，
     * 发 FINISH 事件（被考核人＋被动受影响人逐人，参数不带他人申诉内容）。
     */
    @PreAuthorize("@farmAction.has('perfAppeal.handle')")
    @PostMapping("/{id}/finish")
    public FarmResponseResult finish(@PathVariable("id") String id,
                                     @RequestBody PerfAppealFinishRequest request) {
        PerfAppealFinishView view = appealService.finish(id, request, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) view);
    }

    private String currentLogin() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return user == null ? null : user.getLoginname();
    }
}
