package org.farm2.hr.service.impl;

import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.hr.dao.HrContractRemindDao;
import org.farm2.hr.domain.HrContractRemind;
import org.farm2.hr.service.HrContractRemindServiceInter;
import org.farm2.tools.i18n.I18n;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Map;

/**
 * 合同到期提醒执行单元。
 * <p>
 * 崩溃窗口口径（S9 论证，见实施计划 D6）：认领 UPDATE 提交后、事件 afterCommit 入队前进程崩溃，
 * 则该档位提醒永久丢失——概率极小、提醒非资金业务、可对账发现（remind STATE=1 行数 vs
 * 事件日志 CONTRACT.EXPIRE 行数），接受该窗口不加补偿。
 *
 * @author farm2-hr
 */
@Service
public class HrContractRemindServiceImpl implements HrContractRemindServiceInter {

    /** 扫描器合成身份（无请求上下文时事件的动作人） */
    private static final String SYSTEM_KEY = "SYSTEM";

    /** 提醒行状态：待发（认领 0→1；解除取消 0→9；解除撤销复活 9→0） */
    private static final String STATE_PENDING = "0";

    private final HrContractRemindDao hrContractRemindDao;

    public HrContractRemindServiceImpl(HrContractRemindDao hrContractRemindDao) {
        this.hrContractRemindDao = hrContractRemindDao;
    }

    @Override
    @Transactional
    public void ensureAndFire(Map<String, Object> contractRow, String tier) {
        String contractId = String.valueOf(contractRow.get("ID"));
        //锚占位（0 待发/1 已发/9 取消均算）：同一合同同一档位只提醒一次
        if (hrContractRemindDao.findByContractAndTier(contractId, tier) != null) {
            return;
        }
        HrContractRemind remind = new HrContractRemind();
        remind.setState(STATE_PENDING);
        remind.setContractid(contractId);
        remind.setTier(tier);
        remind.setNote(I18n.msg("T-?天到期提醒", tier));
        FarmDbFields.initInsertBean(remind, FarmUserContextLoader.getCurrentUser());
        hrContractRemindDao.insert(remind);
        //条件 UPDATE 认领：0→1，多服务器互斥（0 行=他人已认领/行非待发态）
        if (hrContractRemindDao.claim(remind.getId()) != 1) {
            return;
        }
        emitExpireEvent(contractRow, tier);
    }

    /** 发 CONTRACT.EXPIRE 事件（参数类型与 EventDefinitionRegistry 规格同版钉死；事务内 afterCommit 派发） */
    private void emitExpireEvent(Map<String, Object> contractRow, String tier) {
        String userkey = String.valueOf(contractRow.get("USERKEY"));
        String empName = String.valueOf(contractRow.get("EMPNAME"));
        String ctNo = String.valueOf(contractRow.get("CTNO"));
        String ctEnd = String.valueOf(contractRow.get("CTEND"));
        long days = ChronoUnit.DAYS.between(LocalDate.now(),
                LocalDate.parse(ctEnd, DateTimeFormatter.BASIC_ISO_DATE));
        Farm2Events.builder(F2EObjectT.CONTRACT, String.valueOf(contractRow.get("ID")), F2EActionT.EXPIRE)
                .subject(I18n.msg("合同到期提醒（T-?）", tier))
                .content(I18n.msg("员工?的合同?将于?到期（剩余?天），请及时安排续签或终止",
                        empName, ctNo, ctEnd, days))
                .text("emp_name", empName)
                .text("ct_no", ctNo)
                .date("end_date", ctEnd + "000000")
                .number("days", (int) days)
                .text("tier", tier)
                .operatorLoginName(SYSTEM_KEY)
                .objectOwner(userkey)
                .emit();
    }
}
