package org.farm2.perf.event;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSheet;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * P8-2 周期阶段进入事件发射器（阶段广播）。
 *
 * <p>职责边界（与同包 {@link PerfEventEmitter} 划清）：本类只发"进入活动阶段"的广播事件，
 * 全 NORMAL 级、携带周期花名册全员名单（receiverKeys，名单不入库）；
 * PerfEventEmitter 承担既有逐人任务事件与 START/TERMINATE 审计事件。
 *
 * <p>统一纪律：①名单取 perf_sheet（STATE='1'）全量 objkey，含特殊处理/冻结/离职人员不排除
 * （2026-12-02 拍板：分群由管理员消息规则侧处理，事件层不做业务筛选），空名单不阻断发射；
 * ②每个发射点 try/catch 吞异常只记 error，事件异常不连累阶段推进主事务（同 PerfEventEmitter 范式）；
 * ③DATETIME 参数先判 blank 再调 date()，null 入参会 NPE，少传合法（如不限期项目无确认截止日）；
 * ④subject 取周期名，content 给通用兜底文案，管理员可用消息模板全覆盖。
 *
 * @author farm2-perf
 */
@Slf4j
@Component
public class PerfCycleStageEmitter {

    private final PerfSheetDao perfSheetDao;

    public PerfCycleStageEmitter(PerfSheetDao perfSheetDao) {
        this.perfSheetDao = perfSheetDao;
    }

    /** 取周期花名册登录名（考核表 objkey）；查询异常或空表返回 null，按"未携带名单"处理。 */
    private List<String> loadRosterKeys(String cycleId) {
        try {
            List<PerfSheet> sheets = perfSheetDao.listByCycle(cycleId);
            if (sheets == null || sheets.isEmpty()) {
                return null;
            }
            return sheets.stream().map(PerfSheet::getObjkey).filter(StringUtils::isNotBlank).toList();
        } catch (Exception e) {
            log.error("阶段事件取花名册失败 cycle={}，按无名单发射", cycleId, e);
            return null;
        }
    }

    /** ①进入确认中（cstate=2，仅需确认项目；confirmdeadline 不限期时为 blank 少传） */
    public void emitConfirmEnter(PerfCycle cycle) {
        try {
            var builder = Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.CONFIRM_ENTER)
                    .subject(cycle.getName())
                    .content(org.farm2.tools.i18n.I18n.msg("考核周期【?】已进入目标确认阶段，请及时确认目标", cycle.getName()))
                    .text("cycle_name", cycle.getName())
                    .receiverKeys(loadRosterKeys(cycle.getId()));
            if (StringUtils.isNotBlank(cycle.getConfirmdeadline())) {
                builder.date("confirm_deadline", cycle.getConfirmdeadline());
            }
            builder.emit();
        } catch (Exception e) {
            log.error("阶段事件发射失败 CONFIRM_ENTER cycle={}", cycle.getId(), e);
        }
    }

    /** ②进入执行中（cstate=3，免确认启动直达或确认结束推进） */
    public void emitExecutionEnter(PerfCycle cycle) {
        try {
            Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.EXECUTION_ENTER)
                    .subject(cycle.getName())
                    .content(org.farm2.tools.i18n.I18n.msg("考核周期【?】已启动执行，请按目标开展工作", cycle.getName()))
                    .text("cycle_name", cycle.getName())
                    .text("begin_date", StringUtils.defaultString(cycle.getBegindate()))
                    .text("end_date", StringUtils.defaultString(cycle.getEnddate()))
                    .receiverKeys(loadRosterKeys(cycle.getId()))
                    .emit();
        } catch (Exception e) {
            log.error("阶段事件发射失败 EXECUTION_ENTER cycle={}", cycle.getId(), e);
        }
    }

    /** ③进入评价中（cstate=4，首次开窗条件推进成功才发） */
    public void emitEvalEnter(PerfCycle cycle) {
        try {
            Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.EVAL_ENTER)
                    .subject(cycle.getName())
                    .content(org.farm2.tools.i18n.I18n.msg("考核周期【?】已进入评价阶段", cycle.getName()))
                    .text("cycle_name", cycle.getName())
                    .receiverKeys(loadRosterKeys(cycle.getId()))
                    .emit();
        } catch (Exception e) {
            log.error("阶段事件发射失败 EVAL_ENTER cycle={}", cycle.getId(), e);
        }
    }

    /** ④进入校准中（cstate=5，评价收口生成基线成功才发；校准期成绩对员工保密，规则默认可不配） */
    public void emitCalibrationEnter(PerfCycle cycle) {
        try {
            Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.CALIBRATION_ENTER)
                    .subject(cycle.getName())
                    .content(org.farm2.tools.i18n.I18n.msg("考核周期【?】已进入校准阶段", cycle.getName()))
                    .text("cycle_name", cycle.getName())
                    .receiverKeys(loadRosterKeys(cycle.getId()))
                    .emit();
        } catch (Exception e) {
            log.error("阶段事件发射失败 CALIBRATION_ENTER cycle={}", cycle.getId(), e);
        }
    }

    /** ⑤进入公示中（cstate=6，兼申诉窗口开放广播；两期限为 14 位时间码） */
    public void emitPublicityEnter(PerfCycle cycle, String publicityEnd, String appealEnd) {
        try {
            var builder = Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.PUBLICITY_ENTER)
                    .subject(cycle.getName())
                    .content(org.farm2.tools.i18n.I18n.msg("考核周期【?】已进入公示阶段，申诉窗口同步开放", cycle.getName()))
                    .text("cycle_name", cycle.getName())
                    .receiverKeys(loadRosterKeys(cycle.getId()));
            if (StringUtils.isNotBlank(publicityEnd)) {
                builder.date("publicity_end", publicityEnd);
            }
            if (StringUtils.isNotBlank(appealEnd)) {
                builder.date("appeal_end", appealEnd);
            }
            builder.emit();
        } catch (Exception e) {
            log.error("阶段事件发射失败 PUBLICITY_ENTER cycle={}", cycle.getId(), e);
        }
    }

    /** ⑥周期发布（cstate=7，正式发布 afterCommit 回调内发；publishTime 为 14 位时间码） */
    public void emitCyclePublish(PerfCycle cycle, String publishTime) {
        try {
            var builder = Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.CYCLE_PUBLISH)
                    .subject(cycle.getName())
                    .content(org.farm2.tools.i18n.I18n.msg("考核周期【?】结果已正式发布，请登录查看", cycle.getName()))
                    .text("cycle_name", cycle.getName())
                    .receiverKeys(loadRosterKeys(cycle.getId()));
            if (StringUtils.isNotBlank(publishTime)) {
                builder.date("publish_time", publishTime);
            }
            builder.emit();
        } catch (Exception e) {
            log.error("阶段事件发射失败 CYCLE_PUBLISH cycle={}", cycle.getId(), e);
        }
    }
}
