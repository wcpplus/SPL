package org.farm2.perf.treview.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dto.TreviewCellKeyDto;
import org.farm2.perf.treview.dto.TreviewIdDto;
import org.farm2.perf.treview.dto.TreviewMemberKeyDto;
import org.farm2.perf.treview.dto.TreviewMoveDto;
import org.farm2.perf.treview.dto.TreviewRecalcDto;
import org.farm2.perf.treview.service.PerfTreviewCellServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 盘点校准端点（P6-1 第二刀）：挪格/安置/恢复/重算/留痕查询。
 * 点码 perftreview.calibrate（挪格恢复）、perftreview.edit（重算）、perftreview.query（留痕只读）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perftreview")
public class PerfTreviewCellController {

    private final PerfTreviewCellServiceInter cellService;

    public PerfTreviewCellController(PerfTreviewCellServiceInter cellService) {
        this.cellService = cellService;
    }

    /** 13. 挪格/安置（行级 CAS + MOVE/PLACE 留痕），返回更新后格位 */
    @PreAuthorize("@farmAction.has('perftreview.calibrate')")
    @PostMapping("/cell/move")
    public FarmResponseResult move(@RequestBody TreviewMoveDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) cellService.move(dto, currentLogin()));
    }

    /** 14. 一键恢复自动定位 */
    @PreAuthorize("@farmAction.has('perftreview.calibrate')")
    @PostMapping("/cell/restore")
    public FarmResponseResult restore(@RequestBody TreviewCellKeyDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) cellService.restore(dto, currentLogin()));
    }

    /** 15. 重新落格（keep 保留人工 / force 全部重算） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.EDIT + "')")
    @PostMapping("/recalc")
    public FarmResponseResult recalc(@RequestBody TreviewRecalcDto dto) {
        cellService.recalc(dto, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) "ok");
    }

    /** 20. 全场调整流水 */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @PostMapping("/audit/query")
    public FarmResponseResult auditQuery(@RequestBody TreviewIdDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) cellService.listAudit(dto.getTreviewId()));
    }

    /** 21. 个人移动轨迹 */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @PostMapping("/audit/person")
    public FarmResponseResult personAudit(@RequestBody TreviewMemberKeyDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) cellService.personAudit(dto.getTreviewId(), dto.getMemberKey()));
    }

    private static String currentLogin() {
        String login = FarmUserContextLoader.getCurrentUserKey();
        if (login == null || login.isBlank()) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        return login.trim();
    }
}
