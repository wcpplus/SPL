package org.farm2.hr.service;

/**
 * 员工生日提醒执行单元（锚占位+条件认领+事件发出，同一次扫描多服务器安全）。
 *
 * @author farm2-hr
 */
public interface HrEmpBirthdayRemindServiceInter {

    /**
     * 确保 (员工, 生日年, 档位) 提醒存在并发出 USER.BIRTHDAY 事件（已占位任何状态均跳过）。
     *
     * @param userkey     员工登录名
     * @param empName     员工姓名（事件参数）
     * @param birthdayRaw 档案生日原值 yyyyMMdd
     * @param year        生日所在年份（跨年档记明年）
     * @param days        距生日天数
     * @param tier        档位 7/1
     */
    void ensureAndFire(String userkey, String empName, String birthdayRaw,
                       int year, int days, String tier);
}
