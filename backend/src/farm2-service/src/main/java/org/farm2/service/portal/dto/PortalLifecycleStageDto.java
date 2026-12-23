package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 生命周期泳道一个节点（未入职/试用/正式/离职当月/离职库）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalLifecycleStageDto {

    /** 节点标识：NOT_ONBOARD/PROBATION/REGULAR/LEAVE_THIS_MONTH/ARCHIVED */
    private String stage;
    /** 节点显示名 */
    private String stageName;
    /** 节点人数 */
    private int count;
    /** 深链员工管理的 HR_STATUS 码 */
    private List<String> statusCodes;
    /** 是否仅本月子集（离职/退休当月=true，是离职库的子集高亮） */
    private Boolean monthOnly;
}
