package org.farm2.perf.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.dto.etask.EtagResult;
import org.farm2.perf.dto.etask.EtaskAdminQueryDto;
import org.farm2.perf.dto.etask.MyTaskQuery;
import org.farm2.perf.dto.etask.SchemeView;
import org.farm2.perf.dto.etask.TicketView;
import org.farm2.perf.service.PerfEtaskServiceInter;
import org.farm2.tools.db.DataResult;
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
 * 人工票评分面（F3-1/F3-2a，菜单 029 我的评价；M3c-5 HTTP 接线）。
 * 16 端点：mine/ticket/scheme 员工读路径（点码 087 perfEtask.mine，scheme 为评分窗方案定义面）；
 * admin/ticket、admin/scheme 管理员只读查看（点码 093，跳过属主硬条，F3-4）；
 * query 管理员任务查询（点码 093 perfEtask.query，D-41，不做属主过滤）；
 * draft/submit/withdraw 员工写路径（点码 088 perfEtask.submit，含存草稿与本人撤回）；
 * return 管理员退回（089 perfEtask.return）；force-prereq 护栏强制放行（091 perfEtask.forcePrereq）；
 * unit-raters/assign 管理员指定改派评价人（086 perfEtask.handle，D-50）；
 * F3-4 任务纠错三件套 reopen/reassign/close（点码 090 perfEtask.correct，统一重开/任务改派/人工关闭）。
 * 本类只做 HTTP 胶水：登录人取自 FarmUserContextLoader 线程上下文后显式下传，
 * 属主硬条/窗口谓词/护栏/锁/校验全部在服务层（单测覆盖），控制器不写业务分支。
 * 手动重算端点（092 perfSheet.recalc）落 PerfSheetController，与点码归属一致。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfetask")
public class PerfEtaskController {

    private final PerfEtaskServiceInter perfEtaskService;

    public PerfEtaskController(PerfEtaskServiceInter perfEtaskService) {
        this.perfEtaskService = perfEtaskService;
    }

    /**
     * 我的评价任务分页（强制 RATERKEY=当前登录人属主过滤，点码层拦不住横向越权）。
     * 默认仅待评 TSTATE=1；scope=all 含已交历史只读；行=perf_etask 大写列 DataResult。
     */
    @PreAuthorize("@farmAction.has('perfEtask.mine')")
    @PostMapping("/mine")
    public FarmResponseResult mine(@RequestBody(required = false) MyTaskQuery query) {
        DataResult result = perfEtaskService.mine(query, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 取票（评分大窗全量视图，实体 JSON 小驼峰）；属主硬校在服务层，非本人任务拒绝。
     */
    @PreAuthorize("@farmAction.has('perfEtask.mine')")
    @GetMapping("/{id}/ticket")
    public FarmResponseResult ticket(@PathVariable("id") String id) {
        TicketView view = perfEtaskService.getTicket(id, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    /**
     * F3-4 管理员只读查看取票（点码 093 perfEtask.query，与评价任务列表同权限）：
     * 跳过属主硬条按属主视角装配，供 028 列表"查看"他人票内容；服务层零写入，前端强制只读。
     */
    @PreAuthorize("@farmAction.has('perfEtask.query')")
    @GetMapping("/admin/{id}/ticket")
    public FarmResponseResult adminTicket(@PathVariable("id") String id) {
        TicketView view = perfEtaskService.getTicketForAdmin(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    /**
     * 管理员任务查询（F3-2a M4，点码 093 perfEtask.query，D-41）：DataQuery 分页看全量，
     * 不做属主过滤（与 /mine 本质区别）；093 挂菜单 028 且不授 ROLE-EMP，横向越权在点码层拦。
     */
    @PreAuthorize("@farmAction.has('perfEtask.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody(required = false) EtaskAdminQueryDto query) {
        //D-45：人名关键字（被评人/评价人）在服务层翻译为安全规则；null 体由服务层兜底空查询
        DataResult result = perfEtaskService.adminQuery(query);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 评分窗方案定义（F3-2a M2，D-39）：本组挂接指标/当前单元配置/前排回显，
     * 快照权威+活表补展示件；属主硬校在服务层，非本人任务拒绝。
     */
    @PreAuthorize("@farmAction.has('perfEtask.mine')")
    @GetMapping("/{id}/scheme")
    public FarmResponseResult scheme(@PathVariable("id") String id) {
        SchemeView view = perfEtaskService.getScheme(id, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    /**
     * F3-4 管理员只读查看方案面（点码 093）：与 adminTicket 配对，跳过属主硬条。
     */
    @PreAuthorize("@farmAction.has('perfEtask.query')")
    @GetMapping("/admin/{id}/scheme")
    public FarmResponseResult adminScheme(@PathVariable("id") String id) {
        SchemeView view = perfEtaskService.getSchemeForAdmin(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    /**
     * 存草稿（全量覆盖；不推任务态、不重算），返回新版本 etag。
     */
    @PreAuthorize("@farmAction.has('perfEtask.submit')")
    @PostMapping("/draft")
    public FarmResponseResult draft(@RequestBody DraftSaveDto dto) {
        return etagResult(perfEtaskService.saveDraft(dto, currentLoginname()));
    }

    /**
     * 提交（D-30 开窗/重开谓词+D-26 护栏+四校验，状态翻转后事务提交触发重算），返回新版本 etag。
     */
    @PreAuthorize("@farmAction.has('perfEtask.submit')")
    @PostMapping("/submit")
    public FarmResponseResult submit(@RequestBody DraftSaveDto dto) {
        return etagResult(perfEtaskService.submit(dto, currentLoginname()));
    }

    /**
     * 本人撤回（仅开窗期 WSTATE=2；票行/动态行转回草稿，考核表表态不回退），返回新版本 etag。
     */
    @PreAuthorize("@farmAction.has('perfEtask.submit')")
    @PostMapping("/withdraw")
    public FarmResponseResult withdraw(@RequestBody EtaskIdRequest request) {
        return etagResult(perfEtaskService.withdraw(requiredId(request), currentLoginname()));
    }

    /**
     * 管理员退回（原因必填≤512 字，服务层 trim+长度校验；仅开窗期；关窗后退票走 F3-4 重开通道）。
     */
    @PreAuthorize("@farmAction.has('perfEtask.return')")
    @PostMapping("/return")
    public FarmResponseResult ticketReturn(@RequestBody TicketReturnRequest request) {
        if (request == null) {
            throw new RuntimeException("请求体不能为空");
        }
        perfEtaskService.ticketReturn(requiredId(request.getId()), request.getReason(), currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 护栏强制放行（D-37：仅待评态幂等置 FORCEFLAG=1，按任务一次性，提交成功清 0；不推态不重算）。
     */
    @PreAuthorize("@farmAction.has('perfEtask.forcePrereq')")
    @PostMapping("/force-prereq")
    public FarmResponseResult forcePrereq(@RequestBody EtaskIdRequest request) {
        perfEtaskService.forcePrereq(requiredId(request), currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 单元当前评价人回显（D-50 指定/改派小窗，点码 086 perfEtask.handle）：
     * 按锚点票定位（考核表,单元）键，返回在评真人票（待评/已交）；管理处置显真名不过匿名器。
     */
    @PreAuthorize("@farmAction.has('perfEtask.handle')")
    @GetMapping("/unit-raters")
    public FarmResponseResult unitRaters(@org.springframework.web.bind.annotation.RequestParam("id") String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfEtaskService.listUnitRaters(requiredId(id)));
    }

    /**
     * 指定/改派评价人（D-50，点码 086 perfEtask.handle）：集合编辑式差量提交，
     * 仅开窗中单元；撤票/建票/重开/台账联动单事务整笔成败，已交票移除由服务层硬拦。
     */
    @PreAuthorize("@farmAction.has('perfEtask.handle')")
    @PostMapping("/assign")
    public FarmResponseResult assign(@RequestBody AssignRatersRequest request) {
        if (request == null) {
            throw new RuntimeException("请求体不能为空");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfEtaskService.assignUnitRaters(requiredId(request.getId()),
                        request.getRaterkeys(), currentLoginname()));
    }

    /**
     * F3-4 统一重开（点码 090 perfEtask.correct）：已交(2)/已关(4) → 待评(1) 并打特许标记，
     * 原因可选（空白服务端置 NULL 清旧 NOTE）；关窗后员工凭 REOPENFLAG 仍可交票。
     */
    @PreAuthorize("@farmAction.has('perfEtask.correct')")
    @PostMapping("/reopen")
    public FarmResponseResult reopen(@RequestBody ReopenRequest request) {
        if (request == null) {
            throw new RuntimeException("请求体不能为空");
        }
        perfEtaskService.reopen(requiredId(request.getId()), request.getReason(), currentLoginname(),
                request.getNewWinEnd());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * F3-4 任务改派（点码 090）：任务连同票/动态行整体过户给新评价人并归一待评态，
     * 不录原因；撞键/兄弟任务/账号闸由服务层点名。共评组（4 型）任务被服务端拒绝，
     * 改走 /shared-assign 单人过户。
     */
    @PreAuthorize("@farmAction.has('perfEtask.correct')")
    @PostMapping("/reassign")
    public FarmResponseResult reassign(@RequestBody ReassignRequest request) {
        if (request == null) {
            throw new RuntimeException("请求体不能为空");
        }
        perfEtaskService.reassign(requiredId(request.getId()), request.getTargetRaterKey(),
                currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * F7-S3 刀5b 共评单人指派（复用点码 086 perfEtask.handle，不新增点码）：
     * 仅共评组待评任务、窗口开放期受理，只过户 etask 责任人，不动共评值/动态行；
     * 入参与 /reassign 同构（id+targetRaterKey）。
     */
    @PreAuthorize("@farmAction.has('perfEtask.handle')")
    @PostMapping("/shared-assign")
    public FarmResponseResult sharedAssign(@RequestBody ReassignRequest request) {
        if (request == null) {
            throw new RuntimeException("请求体不能为空");
        }
        perfEtaskService.assignSharedRater(requiredId(request.getId()),
                request.getTargetRaterKey(), currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * F3-4 人工关闭（点码 090）：待评(1) → 已关(4)，CLOSESOURCE=2 与关窗定格区分，
     * 原因可选；自动通道永不恢复人工关闭票，只能由本纠错套件的 /reopen 救回。
     */
    @PreAuthorize("@farmAction.has('perfEtask.correct')")
    @PostMapping("/close")
    public FarmResponseResult manualClose(@RequestBody ManualCloseRequest request) {
        if (request == null) {
            throw new RuntimeException("请求体不能为空");
        }
        perfEtaskService.manualClose(requiredId(request.getId()), request.getReason(), currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /*--------------------------------- 私有辅助 ---------------------------------*/

    private FarmResponseResult etagResult(String etag) {
        //独立对象包装：裸 String 会命中 FarmResponseResult 的字符串重载，data 被吞成 null
        EtagResult result = new EtagResult();
        result.setEtag(etag);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    private static String currentLoginname() {
        return FarmUserContextLoader.getCurrentUserKey();
    }

    private static String requiredId(EtaskIdRequest request) {
        if (request == null) {
            throw new RuntimeException("评价任务 ID 不能为空");
        }
        return requiredId(request.getId());
    }

    private static String requiredId(String id) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("评价任务 ID 不能为空");
        }
        return id.trim();
    }

    /** 仅含任务 ID 的写操作入参（撤回/强制放行） */
    @lombok.Data
    public static class EtaskIdRequest {
        private String id;
    }

    /** 管理员退回入参（原因必填，≤512 字） */
    @lombok.Data
    public static class TicketReturnRequest {
        private String id;
        /** 退回原因（必填，≤512 字，纯人类文本，落 etask.NOTE） */
        private String reason;
    }

    /** D-50 指定/改派评价人入参（raterkeys=调整后的完整评价人集合，非增量） */
    @lombok.Data
    public static class AssignRatersRequest {
        /** 锚点票 ID（同单元任意票行均可） */
        private String id;
        /** 评价人 loginname 集合（去重保序由服务端兜底；空集合服务端报错） */
        private java.util.List<String> raterkeys;
    }

    /** F3-4 统一重开入参（原因可选，trim 后空白=清空 NOTE） */
    @lombok.Data
    public static class ReopenRequest {
        /** 评价任务 ID */
        private String id;
        /** 重开说明（可选，≤512 字，纯人类文本落 etask.NOTE） */
        private String reason;
        /**
         * F7-S3 刀5b：共评组窗口新截止日（yyyyMMdd，须晚于今天）。
         * 关窗态重开必填；开窗态留空=不动窗口、给值=顺带调整本单元窗口截止日；
         * 非共评组任务传非空值会被服务端拒绝。
         */
        private String newWinEnd;
    }

    /** F3-4 任务改派入参（D-59：不录原因，只选人） */
    @lombok.Data
    public static class ReassignRequest {
        /** 评价任务 ID */
        private String id;
        /** 新评价人 loginname（启用非接口账号，不能与当前评价人相同） */
        private String targetRaterKey;
    }

    /** F3-4 人工关闭入参（原因可选，trim 后空白=清空 NOTE） */
    @lombok.Data
    public static class ManualCloseRequest {
        /** 评价任务 ID */
        private String id;
        /** 关闭原因（可选，≤512 字，纯人类文本落 etask.NOTE） */
        private String reason;
    }
}
