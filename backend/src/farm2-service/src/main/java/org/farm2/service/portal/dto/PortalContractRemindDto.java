package org.farm2.service.portal.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 合同到期提醒摘要。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PortalContractRemindDto {

    /** 30 天窗口内最早到期日 yyyyMMdd；窗口内无合同为 null */
    private String nearestEnd;
}
