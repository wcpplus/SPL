package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * HR 驾驶舱 KPI 五卡。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalKpiDto {

    /** 在职员工总数 = 试用(1)+正式(2)，含无事件有主岗的正式推定 */
    private int activeTotal;
    /** 本月入职（lifecycle 事件流水，闭区间[月初,今天]） */
    private int entryThisMonth;
    /** 本月离职（含退休） */
    private int leaveThisMonth;
    /** 转正待处理：regular 业务类型在途申请单数（与待办组同源） */
    private int regularPending;
    /** 未来 30 天合同到期涉及人数（去重，状态试用/正式） */
    private int contractExpire30d;
}
