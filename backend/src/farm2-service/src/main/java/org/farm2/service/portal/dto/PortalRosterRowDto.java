package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门户人员列表一行（员工管理共源查询，小驼峰）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalRosterRowDto {

    private String loginname;
    private String name;
    private String orgName;
    private String positionName;
    private String seriesName;
    /** 0 未入职 / 1 试用 / 2 正式 / 3 离职 / 4 退休；未入职为 null */
    private String statusCode;
    private String statusName;
    /** yyyyMMdd，无入职事件为 null */
    private String entryDate;
}
