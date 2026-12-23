package org.farm2.hr.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 员工档案值（一字段一行；多值/多附件用 SEQ 分行）
 * 对应表 hr_emp_profile_value。
 *
 * @author SPL
 */
@Data
public class HrEmpProfileValue {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String userkey;
    private String templateid;
    private String fieldkey;
    private Integer seq;
    /** 文本/日期yyyyMMdd/字典项KEYID/附件fileid */
    private String value;
    /** 数字字段冗余，统计排序用 */
    private BigDecimal numval;
}
