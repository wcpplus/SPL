package org.farm2.hr.domain;

import lombok.Data;

/**
 * 合同到期提醒队列（照 flow_timer 模式：条件 UPDATE 认领防重，多服务器安全）。
 * 对应表 hr_contract_remind；唯一锚 uk(CONTRACTID, TIER)——同一合同同一档位只提醒一次。
 * 状态口径（不在实体放常量：SuperDao 反射会把 public 常量误当表列）：
 * 0待发 / 1已发 / 9取消（解除/删除时置 9，解除撤销可复活为 0）。
 *
 * @author farm2-hr
 */
@Data
public class HrContractRemind {

    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String contractid;
    /** 档位：60/30（T-60/T-30） */
    private String tier;
    private String note;
}
