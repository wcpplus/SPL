package org.farm2.hr.domain;

import lombok.Data;

/**
 * 员工汇报关系（只追加：换上级=旧记录填 ENDDATE + 插入新记录，与任职变动解耦）
 * 对应表 hr_emp_manager。
 *
 * @author farm2-hr
 */
@Data
public class HrEmpManager {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String userkey;
    private String managerkey;
    /** 关系类型：1自动推导（跟随岗位级联调整）、2手工指定（人工例外，级联不触碰） */
    private String reltype;
    private String startdate;
    private String enddate;
}
