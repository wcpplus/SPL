package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 门户人员列表弹窗入参（POST /api/portal/hr/roster）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalRosterQueryDto {

    /** 员工状态码 0/1/2/3/4；与 preset 同时给定时 preset 优先收敛 */
    private List<String> hrStatus;
    /** 预置：entryMonth 本月入职 / leaveMonth 本月离职 */
    private String preset;
    /** 姓名/登录名模糊 */
    private String keyword;
    private Integer page;
    private Integer pageSize;
}
