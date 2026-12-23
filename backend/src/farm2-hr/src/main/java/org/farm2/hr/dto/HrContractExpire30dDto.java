package org.farm2.hr.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 合同 30 天到期聚合（HR 门户 KPI + 最近到期日，一趟 SQL）。
 * 口径：有效未解除（STATE='1' AND CTTERMINATE='NONE'）、有到期日（CTEND&lt;&gt;'NONE'）、
 * CTEND 落 (today, today+30]，员工限定在门户传入的在职状态集合内。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class HrContractExpire30dDto {

    /** 30 天窗口内涉及的去重员工数（COUNT DISTINCT USERKEY） */
    private int userCount;

    /** 窗口内最早到期日 yyyyMMdd；窗口内无合同时为 null */
    private String nearestEnd;
}
