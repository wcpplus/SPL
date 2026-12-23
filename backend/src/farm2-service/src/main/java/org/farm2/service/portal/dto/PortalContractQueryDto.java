package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 门户合同到期列表弹窗入参（POST /api/portal/hr/contracts）。
 * 委托合同台账共源查询 searchContract，口径与驾驶舱合同徽章同源。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalContractQueryDto {

    /** 到期状态档：仅放开 2=30 天内 / 3=60 天内；空或非法兜底 [2,3] */
    private List<String> expireStatuses;
    /** 员工状态码 0/1/2/3/4；门户固定传 [1,2] 在职（与徽章 activeSet 同源），空兜底 [1,2] */
    private List<String> hrStatus;
    /** 姓名 / 登录名 / 合同编号模糊 */
    private String keyword;
    private Integer page;
    private Integer pageSize;
}
