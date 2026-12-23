package org.farm2.hr.service.impl;

import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.hr.dao.HrEmpBirthdayRemindDao;
import org.farm2.hr.domain.HrEmpBirthdayRemind;
import org.farm2.hr.service.HrEmpBirthdayRemindServiceInter;
import org.farm2.hr.timer.HrEmpBirthdayCalendar;
import org.farm2.tools.i18n.I18n;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * 员工生日提醒执行单元。
 *
 * <p>崩溃窗口口径（同合同到期提醒 S9）：认领 UPDATE 提交后、事件 afterCommit 入队前进程崩溃，
 * 该档位提醒永久丢失——概率极小、提醒非资金业务、可对账发现（remind STATE=1 行数 vs
 * 事件日志 USER.BIRTHDAY 行数），接受该窗口不加补偿。
 *
 * @author farm2-hr
 */
@Service
public class HrEmpBirthdayRemindServiceImpl implements HrEmpBirthdayRemindServiceInter {

    /** 扫描器合成身份（无请求上下文时事件的动作人） */
    private static final String SYSTEM_KEY = "SYSTEM";

    /** 提醒行状态：待发（认领 0→1） */
    private static final String STATE_PENDING = "0";

    private final HrEmpBirthdayRemindDao remindDao;

    public HrEmpBirthdayRemindServiceImpl(HrEmpBirthdayRemindDao remindDao) {
        this.remindDao = remindDao;
    }

    @Override
    @Transactional
    public void ensureAndFire(String userkey, String empName, String birthdayRaw,
                              int year, int days, String tier) {
        //锚占位（0 待发/1 已发均算）：同一员工同一年同一档位只提醒一次
        if (remindDao.findByUserYearTier(userkey, String.valueOf(year), tier) != null) {
            return;
        }
        HrEmpBirthdayRemind remind = new HrEmpBirthdayRemind();
        remind.setState(STATE_PENDING);
        remind.setUserkey(userkey);
        remind.setYear(String.valueOf(year));
        remind.setTier(tier);
        remind.setNote(I18n.msg("T-?天生日提醒", tier));
        FarmDbFields.initInsertBean(remind, FarmUserContextLoader.getCurrentUser());
        remindDao.insert(remind);
        //条件 UPDATE 认领：0→1，多服务器互斥（0 行=他人已认领/行非待发态）
        if (remindDao.claim(remind.getId()) != 1) {
            return;
        }
        emitBirthdayEvent(userkey, empName, birthdayRaw, days, tier);
    }

    /**
     * 发 USER.BIRTHDAY 事件（参数类型与 EventDefinitionRegistry 规格同版钉死；事务内 afterCommit 派发）。
     * 调用方须保证 birthdayRaw 为合法 yyyyMMdd（扫描器已过滤非法串）；非法时本档不发事件
     * （锚行已插占位，该年该档不重发——属防御分支，正常路径不可达，宁丢不污染参数）。
     */
    private void emitBirthdayEvent(String userkey, String empName, String birthdayRaw,
                                   int days, String tier) {
        String birthDate = HrEmpBirthdayCalendar.nextBirthdayDate(birthdayRaw, LocalDate.now());
        if (birthDate == null) {
            return;
        }
        Farm2Events.builder(F2EObjectT.USER, userkey, F2EActionT.BIRTHDAY)
                .subject(I18n.msg("员工生日提醒（T-?）", tier))
                .content(I18n.msg("员工?的生日（?）还有?天，请提前准备祝福或安排",
                        empName, birthDate, days))
                .text("emp_name", empName)
                .date("birth_date", birthDate + "000000")
                .number("days", days)
                .text("tier", tier)
                .operatorLoginName(SYSTEM_KEY)
                .objectOwner(userkey)
                .emit();
    }
}
