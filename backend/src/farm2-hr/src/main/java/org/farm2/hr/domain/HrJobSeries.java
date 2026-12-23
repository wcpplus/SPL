package org.farm2.hr.domain;

import lombok.Data;

/**
 * 岗位序列（如：管理序列/专业序列/销售序列）
 * 对应表 hr_job_series；字段名小驼峰转大写即为列名（框架不做驼峰转下划线）。
 *
 * @author farm2-hr
 */
@Data
public class HrJobSeries {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String name;
    private String code;
    private Integer sortcode;
}
