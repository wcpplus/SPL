package org.farm2.hr.domain;

import lombok.Data;

/**
 * 职级（挂在岗位序列下，映射到一个职等；如 管理序列-M3→职等8）
 * 对应表 hr_job_level。
 *
 * @author farm2-hr
 */
@Data
public class HrJobLevel {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String name;
    private String code;
    private String seriesid;
    private String gradeid;
    private Integer sortcode;
}
