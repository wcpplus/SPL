package org.farm2.perf.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dto.confirm.ConfirmForceDto;
import org.farm2.perf.dto.confirm.ConfirmTodoQuery;
import org.farm2.perf.dto.rater.RaterAvoidDto;
import org.farm2.perf.dto.rater.RaterMatch;
import org.farm2.perf.dto.rater.RaterStateDto;
import org.farm2.perf.dto.rater.RaterTemplateDto;
import org.farm2.perf.dto.rater.RaterTemplateResult;
import org.farm2.perf.dto.sheet.PerfExtractCurrentQuery;
import org.farm2.perf.dto.sheet.PerfExtractCurrentView;
import org.farm2.perf.dto.sheet.PerfRefetchDto;
import org.farm2.perf.dto.sheet.PerfRefetchResult;
import org.farm2.perf.dto.sheet.PerfSheetCoefDto;
import org.farm2.perf.dto.sheet.PerfSheetCreateDto;
import org.farm2.perf.dto.sheet.PerfSheetCreateResult;
import org.farm2.perf.dto.sheet.PerfSheetFlagDto;
import org.farm2.perf.dto.sheet.PerfSheetRemoveDto;
import org.farm2.perf.service.PerfConfirmServiceInter;
import org.farm2.perf.service.PerfRaterPickServiceInter;
import org.farm2.perf.service.PerfSheetServiceInter;
import org.farm2.perf.service.impl.PerfRecalcService;
import org.farm2.perf.service.impl.PerfRefetchService;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考核表/花名册（P4-F1-5，周期详情四区·花名册区）。
 * 查询 query/raterlist；维护 coef/exempt/note/create/remove
 * （confirm/mgrconfirm/mine 归 F1b/F3）。
 * F2b 起圈定工作台四端点挂本控制器：rater/pick、rater/avoid、rater/template-preview、rater/apply-template。
 * F3-1 起 {id}/recalc 手动重算（点码 092，与票写 afterCommit 同一重算入口）。
 * F3-4 起 {id}/reclose 手动再关闭（点码 090 perfEtask.correct，清重开标记+原子推进 SSTATE 4→5）。
 * F6-5 起 /refetch 重新采集（点码 116 perfSheet.refetch，破冻结重取系统票+SCORE_REFETCH 审计）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfsheet")
public class PerfSheetController {

    private final PerfSheetServiceInter perfSheetServiceImpl;
    private final PerfRaterPickServiceInter perfRaterPickService;
    /**
     * F3-1 手动重算（点码 092 perfSheet.recalc）：具体类无接口是刻意设计——
     * REQUIRES_NEW 独立 Bean 代理开新事务，afterCommit 与本端点共用同一入口。
     */
    private final PerfRecalcService perfRecalcService;
    /** F6-5 重新采集（点码 116 perfSheet.refetch）：破冻结重取系统票，独立高风险点码 */
    private final PerfRefetchService perfRefetchService;
    /** F1b 目标确认（混排待办/两签/强制） */
    private final PerfConfirmServiceInter perfConfirmService;

    public PerfSheetController(PerfSheetServiceInter perfSheetServiceImpl,
                               PerfRaterPickServiceInter perfRaterPickService,
                               PerfRecalcService perfRecalcService,
                               PerfRefetchService perfRefetchService,
                               PerfConfirmServiceInter perfConfirmService) {
        this.perfSheetServiceImpl = perfSheetServiceImpl;
        this.perfRaterPickService = perfRaterPickService;
        this.perfRecalcService = perfRecalcService;
        this.perfRefetchService = perfRefetchService;
        this.perfConfirmService = perfConfirmService;
    }

    /**
     * 花名册分页（强制 CYCLEID 作用域；默认 CTIME ASC=启动顺序）。
     */
    @PreAuthorize("@farmAction.has('perfSheet.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody SheetQueryRequest request) {
        if (request.getCycleid() == null || request.getCycleid().isBlank()) {
            throw new RuntimeException("周期不能为空");
        }
        DataQuery dataQuery = DataQuery.getInstance();
        dataQuery.addRule(new SqlRule(" and A.CYCLEID = ?", request.getCycleid().trim()));
        if (request.getSstate() != null && !request.getSstate().isBlank()) {
            dataQuery.addRule(new SqlRule(" and A.SSTATE = ?", request.getSstate().trim()));
        }
        if (request.getExempt() != null && !request.getExempt().isBlank()) {
            //仅标记了特殊处理（任意类型）的行：无参占位，纯静态条件
            dataQuery.addRule(new SqlRule(" and A.EXEMPTTYPE <> '0'"));
        }
        //F1b 扩1：确认窗口下钻状态预设（白名单静态条件，与 countConfirmStats 四数严格同口径）
        if (request.getConfirmFilter() != null && !request.getConfirmFilter().isBlank()) {
            switch (request.getConfirmFilter().trim()) {
                case "due" ->
                    //应确认=正常表（不含特殊处理）
                    dataQuery.addRule(new SqlRule(" and A.EXEMPTTYPE = '0'"));
                case "done" ->
                    //已完成=双签齐的正常表（含已推进到执行中的）
                    dataQuery.addRule(new SqlRule(
                            " and A.EXEMPTTYPE = '0' AND A.SELFCONFIRM = '1' AND A.MGRCONFIRM = '1'"));
                case "pending" ->
                    //待确认=仍在待确认态（SSTATE=1）的正常表
                    dataQuery.addRule(new SqlRule(" and A.EXEMPTTYPE = '0' AND A.SSTATE = '1'"));
                case "exempt" ->
                    //特殊处理另计，不进胶囊分母
                    dataQuery.addRule(new SqlRule(" and A.EXEMPTTYPE <> '0'"));
                default -> { /*未知值静默忽略，避免外部传参拼出非预期 SQL 片段*/ }
            }
        }
        if (request.getKeyword() != null && !request.getKeyword().isBlank()) {
            String kw = request.getKeyword().trim();
            dataQuery.addRule(new SqlRule(" and (A.OBJNAME like ? or A.OBJKEY like ?)",
                    "%" + kw + "%", "%" + kw + "%"));
        }
        applyPaging(dataQuery, request.getPage(), request.getPagesize());
        dataQuery.addDefaultSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.ASC));
        DataResult result = perfSheetServiceImpl.searchSheet(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 圈定工作台名单分页（F2b 增强：账号状态/机构/来源/不足筛选 + 当页富化）。
     * 谓词拼装与全选匹配模式在服务端单点复用，保证批量作用域与界面所见一致。
     */
    @PreAuthorize("@farmAction.has('perfSheet.query')")
    @PostMapping("/raterlist")
    public FarmResponseResult raterlist(@RequestBody RaterMatch request) {
        if (request == null || request.getCycleid() == null || request.getCycleid().isBlank()) {
            throw new RuntimeException("周期不能为空");
        }
        DataResult result = perfRaterPickService.queryRaterPage(request, request.getPage(), request.getPagesize());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 圈定/取消圈定/撤销回避（F2b）：target=2 圈入、target=1 回待圈；
     * ids 模式按行 ID，match 模式按筛选条件全量命中。状态机纪律服务端硬校。
     */
    @PreAuthorize("@farmAction.has('perfEtask.pick')")
    @PostMapping("/rater/pick")
    public FarmResponseResult raterPick(@RequestBody RaterStateDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfRaterPickService.changeState(dto));
    }

    /**
     * 回避（F2b）：必填原因（≤512 字），批量共用同一原因；系统未中签行只读。
     */
    @PreAuthorize("@farmAction.has('perfEtask.pick')")
    @PostMapping("/rater/avoid")
    public FarmResponseResult raterAvoid(@RequestBody RaterAvoidDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfRaterPickService.avoid(dto));
    }

    /** 圈定模板应用预览（只读，不落库） */
    @PreAuthorize("@farmAction.has('perfEtask.pick')")
    @PostMapping("/rater/template-preview")
    public FarmResponseResult templatePreview(@RequestBody RaterTemplateDto dto) {
        RaterTemplateResult result = perfRaterPickService.previewTemplate(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /** 圈定模板覆盖对齐执行（回避行不动；仅 HR 圈定档） */
    @PreAuthorize("@farmAction.has('perfEtask.pick')")
    @PostMapping("/rater/apply-template")
    public FarmResponseResult applyTemplate(@RequestBody RaterTemplateDto dto) {
        RaterTemplateResult result = perfRaterPickService.applyTemplate(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 系数批量调整（行内单条/勾选多行同批；逐行审计，重算接线归 F3）。
     */
    @PreAuthorize("@farmAction.has('perfSheet.edit')")
    @PostMapping("/coef")
    public FarmResponseResult coef(@RequestBody PerfSheetCoefDto dto) {
        perfSheetServiceImpl.editCoef(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 特殊处理标记/取消（≠0→SSTATE=9；取消按周期态回流 1/2）。
     */
    @PreAuthorize("@farmAction.has('perfSheet.edit')")
    @PostMapping("/exempt")
    public FarmResponseResult exempt(@RequestBody PerfSheetFlagDto dto) {
        perfSheetServiceImpl.setExempt(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 个人说明（≤512 字，noteMap 录入口 F1-4 挂账 F1-5 补）。
     */
    @PreAuthorize("@farmAction.has('perfSheet.edit')")
    @PostMapping("/note")
    public FarmResponseResult note(@RequestBody PerfSheetFlagDto dto) {
        perfSheetServiceImpl.setNote(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 补建（画像现算快照；默认 EXEMPTTYPE=1 可改；360 名单仅同步未关窗组）。
     */
    @PreAuthorize("@farmAction.has('perfSheet.edit')")
    @PostMapping("/create")
    public FarmResponseResult create(@RequestBody PerfSheetCreateDto dto) {
        PerfSheetCreateResult result = perfSheetServiceImpl.createSheets(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 移除（仅 CSTATE≤3 且零 score；级联物理删七表）。
     */
    @PreAuthorize("@farmAction.has('perfSheet.edit')")
    @PostMapping("/remove")
    public FarmResponseResult remove(@RequestBody PerfSheetRemoveDto dto) {
        perfSheetServiceImpl.removeSheets(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 手动重算综合得分（F3-1，点码 092 perfSheet.recalc）。
     * 与票写路径 afterCommit 共用 PerfRecalcService.recalc 同一入口；
     * D-27 计算异常不外抛；P5 起 CSTATE≥5 旧入口由状态闸明确拒绝。
     */
    @PreAuthorize("@farmAction.has('perfSheet.recalc')")
    @PostMapping("/{id}/recalc")
    public FarmResponseResult recalc(@PathVariable("id") String id) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("考核表 ID 不能为空");
        }
        perfRecalcService.assertRecalcAllowed(id.trim());
        perfRecalcService.recalc(id.trim());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * F6-5 重新采集（点码 116 perfSheet.refetch，A9 独立高风险点码）。
     * 单考核表/可限单组：破冻结→按当前数据池重取系统票（含撤票/跳过台账）→afterCommit 重算，
     * 逐单元 SCORE_REFETCH 前后值审计。P5 起仅评价收口前可重采。
     */
    @PreAuthorize("@farmAction.has('perfSheet.refetch')")
    @PostMapping("/refetch")
    public FarmResponseResult refetch(@RequestBody PerfRefetchDto dto) {
        PerfRefetchResult result = perfRefetchService.refetch(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * F7-S4-6 「立即取数」弹窗当前值预览（只读）：回传单 7 型单元接管槽的列定义与每人
     * 当前槽值/来源四态（collected/defval/manual，缺采由前端按缺项推断）。数据源
     * perf_shared_score 的 VALUESJSON+MODJSON，与进度看板四态同尺；不落库、不破定格。
     */
    @PreAuthorize("@farmAction.has('perfSheet.refetch')")
    @PostMapping("/extract-current")
    public FarmResponseResult extractCurrent(@RequestBody PerfExtractCurrentQuery query) {
        PerfExtractCurrentView view = perfRefetchService.currentExtract(query);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    /**
     * F3-4 手动再关闭（点码 090 perfEtask.correct，与任务纠错套件同权限）。
     * 先清重开标记残留再原子推进 SSTATE 4→5；仍有待评任务时原子语句返 0，服务层点名不推进。
     */
    @PreAuthorize("@farmAction.has('perfEtask.correct')")
    @PostMapping("/{id}/reclose")
    public FarmResponseResult reclose(@PathVariable("id") String id) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("考核表 ID 不能为空");
        }
        perfSheetServiceImpl.reclose(id.trim(),
                org.farm2.base.domain.FarmUserContextLoader.getCurrentUserKey());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /*--------------------------------- F1b 目标确认（D-66~D-73） ---------------------------------*/

    /**
     * 我的绩效混排列表（096）：本人确认行+上级复核行一个列表。
     * scope=normal（未结束+已发布，默认）/stopped（已停止）；
     * 登录人由服务端从上下文取，前端无法伪造属主扩大作用域。
     */
    @PreAuthorize("@farmAction.has('perfSheet.confirmMine')")
    @PostMapping("/confirm-mine")
    public FarmResponseResult confirmMine(@RequestBody ConfirmTodoQuery request) {
        DataResult result = perfConfirmService.mineConfirm(request,
                FarmUserContextLoader.getCurrentUserKey());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /** 本人目标确认（097）：属主硬条在服务层，重复签/非待确认态给友好报错 */
    @PreAuthorize("@farmAction.has('perfSheet.selfConfirm')")
    @PostMapping("/{id}/confirm")
    public FarmResponseResult selfConfirm(@PathVariable("id") String id) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("考核表 ID 不能为空");
        }
        perfConfirmService.selfConfirm(id.trim(), FarmUserContextLoader.getCurrentUserKey());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 上级复核确认（098）：MGRKEY 硬条，NONE 无上级由服务层拒（仅管理员强制可救） */
    @PreAuthorize("@farmAction.has('perfSheet.mgrConfirm')")
    @PostMapping("/{id}/mgrconfirm")
    public FarmResponseResult mgrConfirm(@PathVariable("id") String id) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("考核表 ID 不能为空");
        }
        perfConfirmService.mgrConfirm(id.trim(), FarmUserContextLoader.getCurrentUserKey());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 管理员单/批强制确认（点码 083 perfCycle.advance，不授 ROLE-EMP）：
     * 逐人独立事务、部分失败不连坐，PerfBatchResult 回传每人成败；仅本人模式只代置本人位。
     */
    @PreAuthorize("@farmAction.has('perfCycle.advance')")
    @PostMapping("/force-confirm")
    public FarmResponseResult forceConfirm(@RequestBody ConfirmForceDto dto) {
        if (dto == null || dto.getIds() == null || dto.getIds().isEmpty()) {
            throw new RuntimeException("请先勾选要强制确认的考核对象");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfConfirmService.forceConfirm(dto.getIds(), dto.getReason(),
                        FarmUserContextLoader.getCurrentUserKey()));
    }

    /**
     * F1b 知情卡·员工/上级只读视图（点码 096 perfSheet.confirmMine）：
     * 属主硬条在服务层（OBJKEY 或 MGRKEY=登录人），横向越权拒绝；整卡零写入。
     */
    @PreAuthorize("@farmAction.has('perfSheet.confirmMine')")
    @GetMapping("/{id}/confirm-scheme")
    public FarmResponseResult confirmScheme(@PathVariable("id") String id) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("考核表 ID 不能为空");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfConfirmService.getConfirmScheme(id.trim(),
                        FarmUserContextLoader.getCurrentUserKey()));
    }

    /**
     * F1b 知情卡·管理员只读旁路（点码 081 perfSheet.query，不授 ROLE-EMP）：
     * 与员工端硬隔离——无属主条，横向越权在点码层拦，供周期详情下钻查看。
     */
    @PreAuthorize("@farmAction.has('perfSheet.query')")
    @GetMapping("/admin/{id}/confirm-scheme")
    public FarmResponseResult adminConfirmScheme(@PathVariable("id") String id) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("考核表 ID 不能为空");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfConfirmService.getConfirmSchemeForAdmin(id.trim()));
    }

    private void applyPaging(DataQuery dataQuery, Integer page, Integer pagesize) {
        if (page != null && page > 0) {
            dataQuery.setPage(page);
        }
        if (pagesize != null && pagesize > 0) {
            dataQuery.setPageSize(pagesize);
        }
    }

    /** 花名册查询入参 */
    @lombok.Data
    public static class SheetQueryRequest {
        private String cycleid;
        /** 可选表态过滤（1~9） */
        private String sstate;
        /** 非空=只看特殊处理（EXEMPTTYPE≠0） */
        private String exempt;
        /**
         * F1b 确认窗口下钻预设（扩1）：due=应确认正常表 / done=双签齐 / pending=待确认 /
         * exempt=特殊处理；白名单外的值忽略。与 ConfirmStatsView 四数同口径，空=不加确认维度条件。
         */
        private String confirmFilter;
        /** 姓名/登录名模糊 */
        private String keyword;
        private Integer page;
        private Integer pagesize;
    }

}
