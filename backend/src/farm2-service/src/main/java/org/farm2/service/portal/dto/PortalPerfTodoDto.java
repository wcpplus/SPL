package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 门户 E1：员工绩效待办聚合（POST /api/portal/me/perf-todos）。
 * 登录即可、零入参、服务端强制当前登录人；三个计数各算各的，条目带直达开窗定位键。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalPerfTodoDto {

    /** 待我本人确认数（OBJKEY=我且本人未签） */
    private int selfConfirmCount;
    /** 待我上级复核数（MGRKEY=我且上级未复核） */
    private int mgrConfirmCount;
    /** 待评价票数（RATERKEY=我且 TSTATE=1） */
    private int etaskCount;
    /** 待我点评面谈数（INTERVIEWERKEY=我且 FINISHTIME 为空，P6-9） */
    private int interviewCount;

    /** 待确认明细（self/mgr 拆分后） */
    private List<PortalPerfConfirmItemDto> confirmItems = new ArrayList<>();
    /** 待评价明细 */
    private List<PortalPerfEtaskItemDto> etaskItems = new ArrayList<>();
    /** 待点评面谈明细（P6-9） */
    private List<PortalPerfInterviewItemDto> interviewItems = new ArrayList<>();
}
