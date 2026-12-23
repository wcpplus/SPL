package org.farm2.hr.domain;

import lombok.Data;

/**
 * 职务（管理头衔；可挂一个管理职等，用于汇报对象推导；专业岗通常无职务，岗位 DUTYID 填 NONE）
 * 对应表 hr_duty。
 *
 * @author farm2-hr
 */
@Data
public class HrDuty {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String name;
    private String code;
    /** 该职务对应的管理职等 hr_job_grade.ID；NONE=未指定，推导汇报对象时回退岗位职级职等 */
    private String gradeid;
}
