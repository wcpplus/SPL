package org.farm2.hr.service;

import java.util.Map;

/**
 * 合同到期提醒执行单元（单事务：锚判缺插行 → 条件 UPDATE 认领 → 事务内发 CONTRACT.EXPIRE 事件）。
 *
 * @author farm2-hr
 */
public interface HrContractRemindServiceInter {

    /**
     * 确保某合同某档位已提醒（幂等）：锚 (CONTRACTID,TIER) 已存在（任何状态）直接返回；
     * 否则插 STATE=0 → 条件 UPDATE 认领 0→1（多服务器互斥，uk 兜底）→ 认领成功后发事件
     * （Farm2Events 事务内注册 afterCommit，回滚不发）。
     *
     * @param contractRow 候选行（键：ID/USERKEY/CTNO/CTEND/EMPNAME）
     * @param tier        档位 "60"/"30"
     */
    void ensureAndFire(Map<String, Object> contractRow, String tier);
}
