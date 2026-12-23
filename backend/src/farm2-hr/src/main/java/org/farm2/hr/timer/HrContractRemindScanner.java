package org.farm2.hr.timer;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.dao.HrContractDao;
import org.farm2.hr.service.HrContractRemindServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 合同到期提醒扫描器（farm2-hr 首个 @Scheduled，照 FlowTimerScanner 模式）：
 * 每轮取"有效+未解除+有到期日且到期日落在 (today, today+60]"的合同行（LIMIT 批次），
 * ∩ 在职集合（试用+正式；未入职/离职/退休不发），按档位判缺补插提醒并发出 CONTRACT.EXPIRE 事件。
 * <p>
 * 档位判定（定稿口径）：剩余 days∈(30,60] → 仅 T60；days∈(0,30] → T60 与 T30 各自独立判缺
 * （中途入库/改期后的迟到补发，两档可能同轮齐发）；已到期（days≤0）不处理（候选 SQL 已排除）。
 * <p>
 * 多服务器部署每台都跑无副作用（互斥由 uk(CONTRACTID,TIER) + 条件 UPDATE 认领保证）。
 * 扫描器线程无请求上下文，统一建立 SYSTEM 合成身份供留痕/审计；逐行 try/catch 隔离
 * （单行异常不影响后续，本行下次扫描还会捞到）。
 *
 * @author farm2-hr
 */
@Component
public class HrContractRemindScanner {
    private static final Logger log = LoggerFactory.getLogger(HrContractRemindScanner.class);

    private static final String SYSTEM_KEY = "SYSTEM";
    private static final String SYSTEM_NAME = "系统";

    /** 扫描批次上限（防大表慢查；千人行级远达不到） */
    private static final int SCAN_BATCH = 200;

    /** 档位 */
    private static final String TIER_60 = "60";
    private static final String TIER_30 = "30";

    /** 档位分界：剩余天数 ≤30 时双档判缺（T60 迟到补发） */
    private static final long DUAL_TIER_BOUND = 30;

    @Autowired
    private HrContractDao hrContractDao;
    @Autowired
    private HrContractRemindServiceInter hrContractRemindService;
    @Autowired
    private HrEmpStatusClassifier hrEmpStatusClassifier;

    @Scheduled(fixedDelayString = "${hr.contract.scanDelayMs:3600000}")
    public void scan() {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(SYSTEM_KEY);
        synth.setName(SYSTEM_NAME);
        synth.setType("9");//接口/系统触发
        FarmUserContextLoader.put(synth);
        try {
            String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
            String day60 = LocalDate.now().plusDays(60).format(DateTimeFormatter.BASIC_ISO_DATE);
            //在职集合（试用 1 + 正式 2；未入职/离职/退休不发提醒）
            Set<String> onDuty = hrEmpStatusClassifier.load()
                    .userkeysByStatuses(Set.of(
                            HrEmpStatusClassifier.STATUS_PROBATION, HrEmpStatusClassifier.STATUS_REGULAR));
            List<Map<String, Object>> candidates = hrContractDao.findExpiringCandidates(today, day60, SCAN_BATCH);
            for (Map<String, Object> row : candidates) {
                try {
                    String userkey = String.valueOf(row.get("USERKEY"));
                    if (!onDuty.contains(userkey)) {
                        continue;
                    }
                    long days = ChronoUnit.DAYS.between(LocalDate.now(),
                            LocalDate.parse(String.valueOf(row.get("CTEND")), DateTimeFormatter.BASIC_ISO_DATE));
                    hrContractRemindService.ensureAndFire(row, TIER_60);
                    if (days <= DUAL_TIER_BOUND) {
                        hrContractRemindService.ensureAndFire(row, TIER_30);
                    }
                } catch (Exception e) {
                    //单行异常隔离：不影响后续合同提醒（本行下次扫描还会捞到）
                    log.warn("[合同提醒] 单行处理异常，留待下次扫描: contract={} {}",
                            row.get("ID"), e.getMessage());
                }
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
