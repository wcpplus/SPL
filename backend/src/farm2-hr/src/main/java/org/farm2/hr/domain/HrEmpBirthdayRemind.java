package org.farm2.hr.domain;

import lombok.Data;

/**
 * 员工生日提醒队列（照 hr_contract_remind 模式：条件 UPDATE 认领防重，多服务器安全）。
 * 对应表 hr_emp_birthday_remind；唯一锚 uk(USERKEY, YEAR, TIER)——同一员工同一年同一档位只提醒一次。
 * 状态口径：0待发 / 1已发（不做取消语义——生日不会"撤销"，离职员工由扫描器在职集合过滤，存量待发不发）。
 *
 * @author farm2-hr
 */
@Data
public class HrEmpBirthdayRemind {

    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    /** 员工登录名 */
    private String userkey;
    /** 生日所在年份（跨年：12 月生日的明年档记明年） */
    private String year;
    /** 档位：7/1（T-7/T-1） */
    private String tier;
    private String note;
}
