package org.farm2.hr.timer;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.dao.HrEmpProfileValueDao;
import org.farm2.hr.service.HrEmpBirthdayRemindServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.hr.service.impl.HrEmpBirthdaySource;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 员工生日提醒扫描器（照 HrContractRemindScanner 模式）：
 * 取档案生日来源（锚定链：发布模板首个 FIELDTYPE='20' 生日类型字段优先；无则回退首个 17 身份证
 * 类型字段，取证件号第 7~14 位 yyyyMMdd 派生生日；两者皆无则零处理）的有效值行，
 * ∩ 在职集合（试用+正式；未入职/离职/退休不发），按 MMdd 计算下一个生日，
 * 剩余 days∈(0,7] → T-7 档、days∈(0,1] → T-1 档各自判缺补插并发 USER.BIRTHDAY 事件。
 * 当天生日（days=0）不补发（祝福类消息按 T-7/T-1 拍板口径提前送达）。
 * <p>
 * 跨年：今年生日已过则下一个生日记明年（队列 YEAR 列记明年，12 月员工同一年可能先后收
 * 今年生日与明年生日两档提醒，属正确行为）。
 * 多服务器部署每台都跑无副作用（互斥由 uk(USERKEY,YEAR,TIER) + 条件 UPDATE 认领保证）。
 * 扫描器线程无请求上下文，统一建立 SYSTEM 合成身份；逐行 try/catch 隔离。
 *
 * @author farm2-hr
 */
@Component
public class HrEmpBirthdayRemindScanner {

    private static final Logger log = LoggerFactory.getLogger(HrEmpBirthdayRemindScanner.class);

    private static final String SYSTEM_KEY = "SYSTEM";
    private static final String SYSTEM_NAME = "系统";

    /** 档位 */
    private static final String TIER_7 = "7";
    private static final String TIER_1 = "1";

    @Autowired
    private HrEmpProfileValueDao profileValueDao;
    @Autowired
    private HrEmpBirthdayRemindServiceInter remindService;
    @Autowired
    private HrEmpStatusClassifier hrEmpStatusClassifier;
    @Autowired
    private LocalUserServiceInter localUserService;
    @Autowired
    private HrEmpBirthdaySource birthdaySource;

    @Scheduled(fixedDelayString = "${hr.birthday.scanDelayMs:3600000}")
    public void scan() {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(SYSTEM_KEY);
        synth.setName(SYSTEM_NAME);
        synth.setType("9");//接口/系统触发
        FarmUserContextLoader.put(synth);
        try {
            HrEmpBirthdaySource.Source source = birthdaySource.resolve();
            if (source == null) {
                return;//模板无生日/身份证字段：功能休眠，零处理零噪音
            }
            //在职集合（试用 1 + 正式 2；未入职/离职/退休不发提醒）
            Set<String> onDuty = hrEmpStatusClassifier.load()
                    .userkeysByStatuses(Set.of(
                            HrEmpStatusClassifier.STATUS_PROBATION, HrEmpStatusClassifier.STATUS_REGULAR));
            LocalDate today = LocalDate.now();
            List<Map<String, Object>> rows = profileValueDao.findActiveValuesByFieldkey(source.fieldkey());
            Set<String> seen = new java.util.HashSet<>();
            for (Map<String, Object> row : rows) {
                try {
                    String userkey = String.valueOf(row.get("USERKEY"));
                    //每员工只处理一次（多 SEQ 行场景容错；非法值行不占用名额，后行仍有机会）
                    if (seen.contains(userkey) || !onDuty.contains(userkey)) {
                        continue;
                    }
                    Object rawValue = row.get("VALUE");
                    if (rawValue == null) {
                        continue;
                    }
                    String birthday = HrEmpBirthdaySource.birthdayOf(source, String.valueOf(rawValue).trim());
                    Long days = HrEmpBirthdayCalendar.daysToNextBirthday(birthday, today);
                    if (days == null) {
                        continue;//非法生日串静默跳过（不占用去重名额）
                    }
                    seen.add(userkey);
                    if (days <= 0 || days > 7) {
                        continue;//当天生日不补发；超出 T-7 窗口
                    }
                    int year = HrEmpBirthdayCalendar.nextBirthdayYear(birthday, today);
                    String empName = empNameOf(userkey);
                    //T-7 必判（days∈(0,7] 已过滤）、T-1 条件判（days∈(0,1] 双档独立判缺，迟到补发）
                    remindService.ensureAndFire(userkey, empName, birthday, year, days.intValue(), TIER_7);
                    if (days <= 1) {
                        remindService.ensureAndFire(userkey, empName, birthday, year, days.intValue(), TIER_1);
                    }
                } catch (Exception e) {
                    //单行异常隔离：不影响后续员工提醒（本行下次扫描还会捞到）
                    log.warn("[生日提醒] 单行处理异常，留待下次扫描: userkey={} {}",
                            row.get("USERKEY"), e.getMessage());
                }
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** 员工姓名（缓存查询；查不到回退登录名） */
    private String empNameOf(String userkey) {
        LocalUser user = localUserService.getLocalUserByLoginName(userkey, true);
        return user == null || user.getName() == null || user.getName().isBlank()
                ? userkey : user.getName();
    }
}
