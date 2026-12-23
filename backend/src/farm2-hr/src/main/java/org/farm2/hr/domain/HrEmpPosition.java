package org.farm2.hr.domain;

import lombok.Data;

/**
 * 员工任职（只追加：变动=旧记录填 ENDDATE + 插入新记录；离职=结束在职记录，不插新行）
 * 对应表 hr_emp_position。
 *
 * @author farm2-hr
 */
@Data
public class HrEmpPosition {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String userkey;
    private String positionid;
    private String orgid;
    private String ismain;
    private String startdate;
    private String enddate;
    private String changetype;
    private String billid;
}
