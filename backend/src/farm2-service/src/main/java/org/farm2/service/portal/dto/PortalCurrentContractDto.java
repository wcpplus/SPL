package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 员工当前有效合同基本信息（无附件明细）。无有效未解除合同时整个对象不返回（null）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalCurrentContractDto {

    /** 合同类型字典名 */
    private String cttypeName;
    private String ctno;
    /** 签订/起始日 yyyyMMdd */
    private String ctstart;
    /** 到期日 yyyyMMdd；无固定期限为 "NONE"，前端显"无固定期限" */
    private String ctend;
    /** 解除/终止日；未解除为 "NONE" */
    private String ctterminate;
    /** 第几次有效合同：该员工全部 STATE=1 合同（含已解除历史）按 CTSTART/CTIME 升序的位序 */
    private int times;
}
