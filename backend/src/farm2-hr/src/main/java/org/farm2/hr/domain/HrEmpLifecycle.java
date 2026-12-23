package org.farm2.hr.domain;

import lombok.Data;

/**
 * 员工生命周期台账（只追加：入职/转正/离职/退休各一条事件；
 * 纠错=旧记录 STATE='0' 作废 + 重开一条；调岗不入此表，任职台账是其事实源）
 * 对应表 hr_emp_lifecycle。
 *
 * @author farm2-hr
 */
@Data
public class HrEmpLifecycle {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String userkey;
    /** 生命周期事件：1入职、2转正、3离职、4退休 */
    private String event;
    /** 事件发生日 yyyyMMdd */
    private String eventdate;
    /** 来源单据ID（工作流办理时填单据ID），手工办理填 NONE */
    private String billid;
}
