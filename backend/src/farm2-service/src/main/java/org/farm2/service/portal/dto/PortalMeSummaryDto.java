package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;
import org.farm2.hr.dto.profile.ProfileMergeResultDto;

/**
 * 员工自助聚合（POST /api/portal/me/summary 出参）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalMeSummaryDto {

    private PortalMeProfileDto profile;
    private PortalMeCountsDto counts;
    /** 档案完成度（percent/percentAll）；档案模板未发布时为 null */
    private ProfileMergeResultDto profileCompletion;
    /** 当前有效合同；无有效未解除合同时为 null */
    private PortalCurrentContractDto currentContract;
}
