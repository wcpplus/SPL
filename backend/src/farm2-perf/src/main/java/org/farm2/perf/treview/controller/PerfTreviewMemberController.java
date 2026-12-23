package org.farm2.perf.treview.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dto.TreviewIdDto;
import org.farm2.perf.treview.dto.TreviewImportDto;
import org.farm2.perf.treview.dto.TreviewMemberSaveDto;
import org.farm2.perf.treview.dto.TreviewScopeResolveDto;
import org.farm2.perf.treview.service.PerfTreviewMemberServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 人才盘点成员端点（P6-1 第一刀）：四圈法解析、名单落库、成员列表、周期导入。
 * 点码 perftreview.member（解析/落库/导入）、perftreview.query（列表）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perftreview")
public class PerfTreviewMemberController {

    private final PerfTreviewMemberServiceInter memberService;

    public PerfTreviewMemberController(PerfTreviewMemberServiceInter memberService) {
        this.memberService = memberService;
    }

    /** 7. 四圈法解析预览（不落库） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.MEMBER + "')")
    @PostMapping("/member/resolve")
    public FarmResponseResult resolve(@RequestBody TreviewScopeResolveDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) memberService.resolveScope(dto.getScopeJson()));
    }

    /** 8. 圈人结果落库 */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.MEMBER + "')")
    @PostMapping("/member/save")
    public FarmResponseResult save(@RequestBody TreviewMemberSaveDto dto) {
        int affected = memberService.saveMembers(dto, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) affected);
    }

    /** 9. 在名单成员列表 */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @PostMapping("/member/query")
    public FarmResponseResult queryMembers(@RequestBody TreviewIdDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) memberService.listMembers(dto.getTreviewId()));
    }

    /** 10. 周期导入（交集/并集，正式参与人直导，只增不删） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.MEMBER + "')")
    @PostMapping("/participants/import")
    public FarmResponseResult importParticipants(@RequestBody TreviewImportDto dto) {
        int added = memberService.importParticipants(dto, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) added);
    }

    /** 9b. 移除成员（草稿态软删，可重新加入复活） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.MEMBER + "')")
    @PostMapping("/member/remove")
    public FarmResponseResult removeMember(@RequestBody org.farm2.perf.treview.dto.TreviewMemberKeyDto dto) {
        memberService.removeMember(dto.getTreviewId(), dto.getMemberKey(), currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) "ok");
    }

    /** 9c. 批量移除成员（多选删除） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.MEMBER + "')")
    @PostMapping("/member/batch-remove")
    public FarmResponseResult batchRemoveMembers(@RequestBody TreviewMemberSaveDto dto) {
        int affected = memberService.batchRemoveMembers(dto, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) affected);
    }

    private static String currentLogin() {
        String login = FarmUserContextLoader.getCurrentUserKey();
        if (login == null || login.isBlank()) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        return login.trim();
    }
}
