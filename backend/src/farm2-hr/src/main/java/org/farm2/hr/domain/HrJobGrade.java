package org.farm2.hr.domain;

import lombok.Data;

/**
 * 职等（全局统一宽带，LEVELNUM 数值越大越高，用于跨序列比较）
 * 对应表 hr_job_grade。
 *
 * @author farm2-hr
 */
@Data
public class HrJobGrade {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String name;
    private String code;
    private Integer levelnum;
}
