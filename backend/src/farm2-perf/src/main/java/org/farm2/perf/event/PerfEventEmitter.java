package org.farm2.perf.event;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.domain.PerfAppeal;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.tools.i18n.I18n;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * F5 绩效事件发射收口（D-79/D-80）。
 *
 * <p>六个事件身份的唯一发射点：CYCLE.START/TERMINATE（审计级，各 1 条）、
 * CYCLE.WINDOW_OPEN（逐评价人）、TASK.WARN/TASK.CLOSE（逐评价人）、PERF_VALUE.INJECT（逐入池行）。
 *
 * <p>纪律：①每个发射点 try/catch 吞异常只记 error 日志——事件参数错配不能连累
 * 开窗/关窗/催办主事务（FLOW_TASK.WARN 同范式，事件规范：扫描器场景 build 抛异常=提醒静默丢失）；
 * ②逐人事件显式 objectOwner=raterKey，管理员配"对象作者"接收人即可精准送达本人；
 * ③匿名单元（ANONYMOUS=1）rater_name 参数少传（少传合法），content/参数禁带评价人姓名，
 * raterKey 仅作路由属主落库可溯；④NONE 占位票不发事件。
 *
 * @author farm2-perf
 */
@Component
@Slf4j
public class PerfEventEmitter {

    /** 系统占位票评价人（与 service.impl.PerfAnonymizer.SYSTEM_RATER 同值，event 层不反向依赖） */
    private static final String NONE_RATER = "NONE";

    /** ①周期启动（审计级，每次启动 1 条；与 perf_audit 永久轨双轨并存；P8-2 携带花名册名单） */
    public void emitCycleStart(PerfCycle cycle, String projectName, int rosterCount,
                               List<String> rosterKeys) {
        try {
            Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.START)
                    .subject(cycle.getName())
                    .content(I18n.msg("考核周期【?】已启动（项目：?，花名册 ? 人）",
                            cycle.getName(), projectName, String.valueOf(rosterCount)))
                    .text("proj_name", projectName)
                    .text("cycle_name", cycle.getName())
                    .number("roster_count", rosterCount)
                    .receiverKeys(rosterKeys)
                    .emit();
        } catch (Exception e) {
            log.error("F5 事件发射失败 PERF_CYCLE.START cycle={}", cycle.getId(), e);
        }
    }

    /** ②周期强停（审计级，每次强停 1 条；新造 TERMINATE 动作避免"流程终止"歧义；P8-2 携带花名册名单） */
    public void emitCycleTerminate(PerfCycle cycle, String reason, List<String> rosterKeys) {
        try {
            Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.TERMINATE)
                    .subject(cycle.getName())
                    .content(I18n.msg("考核周期【?】已强制终止，原因：?", cycle.getName(), reason))
                    .text("cycle_name", cycle.getName())
                    .text("reason", reason)
                    .receiverKeys(rosterKeys)
                    .emit();
        } catch (Exception e) {
            log.error("F5 事件发射失败 PERF_CYCLE.TERMINATE cycle={}", cycle.getId(), e);
        }
    }

    /**
     * ③开窗逐评价人（普通级）：从本单元物化的真人票按 raterKey 去重，一人一条；
     * NONE 占位不发；claim 0 的幂等路径在调用方提前返回，不会走到本方法。
     */
    /** 开窗来源（WINDOW_OPEN 事件 source 参数） */
    public static final String SOURCE_WINDOW_OPEN = "WINDOW_OPEN";
    /** 台账人工指派补派来源 */
    public static final String SOURCE_FAIL_ASSIGN = "FAIL_ASSIGN";
    /** 名单对账补建/重开补派来源 */
    public static final String SOURCE_RECONCILE = "RECONCILE";
    /** 任务纠错重开补派来源 */
    public static final String SOURCE_REOPEN = "REOPEN";
    /** P8-4 点评面谈自动建档来源 */
    public static final String INTERVIEW_SOURCE_GENERATE = "GENERATE";
    /** P8-4 点评面谈手工指派/补齐来源 */
    public static final String INTERVIEW_SOURCE_MANUAL = "MANUAL";
    /** P8-4 点评面谈重开来源（不换点评人，重新派活） */
    public static final String INTERVIEW_SOURCE_REOPEN = "REOPEN";

    /**
     * ③开窗（普通级，P8-3 起每单元 1 条）：从本单元物化的真人票按 raterKey 保序去重、排除 NONE，
     * 名单经 receiverKeys 携带，事件不再含评价人个人参数；空名单不发；source=WINDOW_OPEN。
     */
    public void emitWindowOpen(PerfCycle cycle, String groupName, String unitName,
                               PerfCycleWindow win, List<PerfEtask> realTasks) {
        List<String> raterKeys = distinctRaterKeys(realTasks);
        if (raterKeys.isEmpty()) {
            return;
        }
        try {
            Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.WINDOW_OPEN)
                    .subject(cycle.getName())
                    .content(I18n.msg("评价窗口已开：【?】评价单元，请于 ? 前完成评价",
                            unitName, win.getWinend()))
                    .text("cycle_name", cycle.getName())
                    .text("group_name", groupName)
                    .text("unit_name", unitName)
                    .date("win_begin", win.getWinbegin())
                    .date("win_end", win.getWinend())
                    .text("source", SOURCE_WINDOW_OPEN)
                    .receiverKeys(raterKeys)
                    .emit();
        } catch (Exception e) {
            log.error("F5 事件发射失败 PERF_CYCLE.WINDOW_OPEN cycle={} unit={}",
                    cycle.getId(), unitName, e);
        }
    }

    /**
     * ③-b 补派评价任务（P8-3）：台账指派/名单对账/纠错重开三条路径复用 WINDOW_OPEN 身份，
     * source 区分来源，管理员一条规则全覆盖；空名单不发，winEnd 可空（少传合法）。
     */
    public void emitWindowSupplement(PerfCycle cycle, String groupName, String unitName,
                                     String winEnd, List<String> raterKeys, String source) {
        if (raterKeys == null || raterKeys.isEmpty()) {
            return;
        }
        try {
            var builder = Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.WINDOW_OPEN)
                    .subject(cycle.getName())
                    .content(I18n.msg("您有新的评价任务：【?】评价单元，请及时完成评价", unitName))
                    .text("cycle_name", cycle.getName())
                    .text("group_name", groupName)
                    .text("unit_name", unitName)
                    .text("source", source)
                    .receiverKeys(raterKeys);
            if (winEnd != null && !winEnd.isBlank()) {
                builder.date("win_end", winEnd);
            }
            builder.emit();
        } catch (Exception e) {
            log.error("补派评价任务事件失败 source={} cycle={} unit={}", source, cycle.getId(), unitName, e);
        }
    }

    /** 从任务列表收集保序去重、排除 NONE/空白的评价人键 */
    private List<String> distinctRaterKeys(List<PerfEtask> tasks) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        if (tasks != null) {
            for (PerfEtask t : tasks) {
                if (t == null || t.getRaterkey() == null
                        || NONE_RATER.equals(t.getRaterkey()) || t.getRaterkey().isBlank()) {
                    continue;
                }
                keys.add(t.getRaterkey());
            }
        }
        return List.copyOf(keys);
    }

    /**
     * ④催办（普通级，P8-3 起每窗口聚合 1 条）：扫描器保留逐行 WARNED 条件认领防重，
     * 认领成功的评价人收齐后一次发射；shared=true 为共评组文案（窗口级标志，同窗口一致）。
     */
    public void emitTaskWarn(PerfCycle cycle, String groupName, String unitName,
                             String winEnd, List<String> raterKeys, boolean shared) {
        if (raterKeys == null || raterKeys.isEmpty()) {
            return;
        }
        try {
            String content = shared
                    ? I18n.msg("您有共评任务待填写：【?】评价单元，窗口将关闭，截止 ?", unitName, winEnd)
                    : I18n.msg("您有评价任务待提交：【?】评价单元，截止 ?", unitName, winEnd);
            Farm2Events.builder(F2EObjectT.PERF_TASK, cycle.getId(), F2EActionT.WARN)
                    .subject(cycle.getName())
                    .content(content)
                    .text("cycle_name", cycle.getName())
                    .text("group_name", groupName)
                    .text("unit_name", unitName)
                    .date("win_end", winEnd)
                    .receiverKeys(raterKeys)
                    .emit();
        } catch (Exception e) {
            log.error("F5 事件发射失败 PERF_TASK.WARN cycle={} unit={}", cycle.getId(), unitName, e);
        }
    }

    /**
     * ⑤未交关闭（普通级，P8-3 起每单元聚合 1 条）：关窗定格 1→4 的真人票评价人名单在 UPDATE 前取，
     * NONE 占位已在查询侧排除；空名单不发。
     */
    public void emitTaskClose(PerfCycle cycle, String unitName, String winEnd,
                              List<String> raterKeys) {
        if (raterKeys == null || raterKeys.isEmpty()) {
            return;
        }
        try {
            Farm2Events.builder(F2EObjectT.PERF_TASK, cycle.getId(), F2EActionT.CLOSE)
                    .subject(cycle.getName())
                    .content(I18n.msg("评价任务已关闭：【?】周期 ? 单元截止 ? 未提交",
                            cycle.getName(), unitName, winEnd))
                    .text("cycle_name", cycle.getName())
                    .text("unit_name", unitName)
                    .date("win_end", winEnd)
                    .receiverKeys(raterKeys)
                    .emit();
        } catch (Exception e) {
            log.error("F5 事件发射失败 PERF_TASK.CLOSE cycle={} unit={}", cycle.getId(), unitName, e);
        }
    }

    /**
     * ⑥外部数据注入事件（F6-2 挂牌、F6-3 Handle 消费）。
     *
     * <p>业务参数与 EventDefinitionRegistry 的 PERF_VALUE.INJECT 五参同版钉死（全 TEXT，
     * value 按 A11 走字符串）；另带内部 pool_emitted=1 出站标记，Handle 只记录不再次消费。
     * 定位只认 regKey，objectId 取主体键（公司级=NONE），逐主体可追溯。
     * 发射异常只记日志，不影响入池主事务（事件不承担刷新触发，A6 刷新走独立 Async bean）。
     */
    public void emitValueInject(PerfPushLine line, String regName) {
        try {
            Farm2Events.builder(F2EObjectT.PERF_VALUE, line.getSubjectKey(), F2EActionT.INJECT)
                    .subject(regName)
                    .content(I18n.msg("注册数据【?】接收到主体【?】的指标值", regName, line.getSubjectKey()))
                    .text("regname", regName)
                    .text("regkey", line.getRegKey())
                    .text("occur_date", line.getOccurDate())
                    .text("subjectkey", line.getSubjectKey())
                    .text("value", line.getValue())
                    .text(PerfDataConstants.EVENT_PARAM_POOL_EMITTED, "1")
                    .emit();
        } catch (Exception e) {
            log.error("F6-2 事件发射失败 PERF_VALUE.INJECT reg={} subject={}",
                    regName, line.getSubjectKey(), e);
        }
    }

    /*================ P5-R3 申诉五身份（R3a 落 SUBMIT/PROXY/TERMINATE 三身份） ================*/

    /**
     * ⑦申诉提交（本人提单，1 条；P8-5 起 receiverKeys 携带被考核人，撤 obj_name 人名参数）。
     * 事件参数与 EventDefinitionRegistry 的 PERF_APPEAL.SUBMIT 三参同版钉死。
     */
    @SuppressWarnings("deprecation") //F2EActionT.SUBMIT 的 @Deprecated 仅针对原答卷发送点，申诉语义正当复用
    public void emitAppealSubmit(PerfAppeal appeal, String cycleName) {
        if (appeal.getObjkey() == null || appeal.getObjkey().isBlank()) {
            return;
        }
        try {
            var builder = Farm2Events.builder(F2EObjectT.PERF_APPEAL, appeal.getId(), F2EActionT.SUBMIT)
                    .subject(cycleName)
                    .content(I18n.msg("您的申诉已提交，受理截止 ?", appeal.getDeadline()))
                    .receiverKeys(List.of(appeal.getObjkey()))
                    .text("cycle_name", cycleName)
                    .text("appeal_id", appeal.getId());
            if (appeal.getDeadline() != null && !appeal.getDeadline().isBlank()) {
                builder.date("deadline", appeal.getDeadline());
            }
            builder.emit();
        } catch (Exception e) {
            log.error("R3 事件发射失败 PERF_APPEAL.SUBMIT appeal={}", appeal.getId(), e);
        }
    }

    /**
     * ⑧受理台代登记（P8-5 起 receiverKeys 携带被考核人；代录事实由 PerfAppealLog 审计留痕，
     * 撤 obj_name/proxy_name 人名参数）。
     */
    public void emitAppealProxy(PerfAppeal appeal, String cycleName, String proxyName) {
        if (appeal.getObjkey() == null || appeal.getObjkey().isBlank()) {
            return;
        }
        try {
            var builder = Farm2Events.builder(F2EObjectT.PERF_APPEAL, appeal.getId(), F2EActionT.PROXY)
                    .subject(cycleName)
                    .content(I18n.msg("您的申诉已由受理台代为登记，受理截止 ?", appeal.getDeadline()))
                    .receiverKeys(List.of(appeal.getObjkey()))
                    .text("cycle_name", cycleName)
                    .text("contact_way", appeal.getContactway());
            if (appeal.getDeadline() != null && !appeal.getDeadline().isBlank()) {
                builder.date("deadline", appeal.getDeadline());
            }
            builder.emit();
        } catch (Exception e) {
            log.error("R3 事件发射失败 PERF_APPEAL.PROXY appeal={}", appeal.getId(), e);
        }
    }

    /**
     * ⑩申诉分派/改派（R3b；P8-5 起 receiverKeys 携带新处理人，撤人名参数）。
     * 分派与改派共用 ASSIGN 身份，reassigned=true 时文案区分改派；处理人键空白时不发。
     */
    public void emitAppealAssign(PerfAppeal appeal, String cycleName,
                                 String resolverName, boolean reassigned) {
        if (appeal.getResolverkey() == null || appeal.getResolverkey().isBlank()
                || PerfAppealConstants.NONE.equals(appeal.getResolverkey())) {
            return;
        }
        try {
            var builder = Farm2Events.builder(F2EObjectT.PERF_APPEAL, appeal.getId(), F2EActionT.ASSIGN)
                    .subject(cycleName)
                    .content(I18n.msg(reassigned
                                    ? "申诉改派通知：您有新的申诉工单需要处理"
                                    : "申诉分派通知：您有新的申诉工单需要处理",
                            cycleName))
                    .receiverKeys(List.of(appeal.getResolverkey()))
                    .text("cycle_name", cycleName)
                    .text("reassigned", reassigned ? "1" : "0");
            if (appeal.getDeadline() != null && !appeal.getDeadline().isBlank()) {
                builder.date("deadline", appeal.getDeadline());
            }
            builder.emit();
        } catch (Exception e) {
            log.error("R3 事件发射失败 PERF_APPEAL.ASSIGN appeal={}", appeal.getId(), e);
        }
    }

    /**
     * ⑨申诉终止（撤回 SELF/作废 DESK/强停 STOP 三渠道共用；R3a 落 SELF，R3b 落 DESK，STOP 待 R3d）。
     * 与 PERF_CYCLE.TERMINATE 刻意区分对象：本事件对象是申诉单，原因参数带终止来源；
     * P8-5 起 receiverKeys 携带被考核人，撤 obj_name 人名参数。
     */
    public void emitAppealTerminate(PerfAppeal appeal, String cycleName,
                                    String cancelSource, String reason) {
        if (appeal.getObjkey() == null || appeal.getObjkey().isBlank()) {
            return;
        }
        try {
            Farm2Events.builder(F2EObjectT.PERF_APPEAL, appeal.getId(), F2EActionT.TERMINATE)
                    .subject(cycleName)
                    .content(I18n.msg("您的申诉已终止（?）", cancelSource))
                    .receiverKeys(List.of(appeal.getObjkey()))
                    .text("cycle_name", cycleName)
                    .text("cancel_source", cancelSource)
                    .text("reason", reason == null ? "" : reason)
                    .emit();
        } catch (Exception e) {
            log.error("R3 事件发射失败 PERF_APPEAL.TERMINATE appeal={} source={}",
                    appeal.getId(), cancelSource, e);
        }
    }

    /**
     * ⑪申诉办结（R3c，第五身份；P8-5 起 1+N 合并为 1 条聚合事件）：
     * 名单=被考核人 union 被动受影响人，保序去重剔空白，经 receiverKeys 一次送达；空名单不发。
     * 纪律（详设 §20.7）：参数只带周期/工单号/办结时刻，不带他人申诉理由与处理意见；
     * 发射异常只记 error 不连累办结主事务；受影响人列表由内核联动明细（实际变化人）去重得来，可为空。
     */
    public void emitAppealFinish(PerfAppeal appeal, String cycleName, String finishTime,
                                 List<String> impactedObjkeys) {
        LinkedHashSet<String> roster = new LinkedHashSet<>();
        if (appeal.getObjkey() != null && !appeal.getObjkey().isBlank()) {
            roster.add(appeal.getObjkey());
        }
        if (impactedObjkeys != null) {
            for (String impacted : impactedObjkeys) {
                if (impacted != null && !impacted.isBlank()) {
                    roster.add(impacted);
                }
            }
        }
        if (roster.isEmpty()) {
            return;
        }
        try {
            Farm2Events.builder(F2EObjectT.PERF_APPEAL, appeal.getId(), F2EActionT.FINISH)
                    .subject(cycleName)
                    .content(I18n.msg("您的申诉已办结，考核结果已重算"))
                    .receiverKeys(List.copyOf(roster))
                    .text("cycle_name", cycleName)
                    .text("appeal_id", appeal.getId())
                    .date("finish_time", finishTime)
                    .emit();
        } catch (Exception e) {
            log.error("R3 事件发射失败 PERF_APPEAL.FINISH appeal={}", appeal.getId(), e);
        }
    }

    /** R3 终止来源中文展示（SELF/DESK/STOP 三码，单点翻译，禁止各处硬编码）。 */
    public static String cancelSourceName(String source) {
        if (PerfAppealConstants.CANCEL_SOURCE_SELF.equals(source)) {
            return "本人撤回";
        }
        if (PerfAppealConstants.CANCEL_SOURCE_DESK.equals(source)) {
            return "受理台作废";
        }
        if (PerfAppealConstants.CANCEL_SOURCE_STOP.equals(source)) {
            return "周期强停";
        }
        return "";
    }

    /*================================= P8-4 确认任务与点评面谈 =================================*/

    /**
     * 目标确认任务派活（普通级）：仅需确认项目启动时 1 条；
     * rosterKeys 由调用方完成员工+双签经理 union、剔 NONE/空白、去重；deadline 为空少传。
     */
    public void emitConfirmTask(PerfCycle cycle, List<String> rosterKeys, String confirmDeadline) {
        if (rosterKeys == null || rosterKeys.isEmpty()) {
            return;
        }
        try {
            var builder = Farm2Events.builder(F2EObjectT.PERF_CYCLE, cycle.getId(), F2EActionT.CONFIRM_TASK)
                    .subject(cycle.getName())
                    .content(I18n.msg("您有目标确认任务：【?】周期，请及时确认目标", cycle.getName()))
                    .text("cycle_name", cycle.getName())
                    .receiverKeys(rosterKeys);
            if (confirmDeadline != null && !confirmDeadline.isBlank()) {
                builder.date("confirm_deadline", confirmDeadline);
            }
            builder.emit();
        } catch (Exception e) {
            log.error("P8-4 事件发射失败 PERF_CYCLE.CONFIRM_TASK cycle={}", cycle.getId(), e);
        }
    }

    /**
     * 点评面谈派活（普通级）：自动建档/手工指派/重开三来源共用；
     * interviewerKeys 为本次实际有有效点评人的去重名单，全 missing 时空名单不发。
     */
    public void emitInterviewAssign(PerfCycle cycle, List<String> interviewerKeys, String source) {
        if (interviewerKeys == null || interviewerKeys.isEmpty()) {
            return;
        }
        try {
            Farm2Events.builder(F2EObjectT.PERF_INTERVIEW, cycle.getId(), F2EActionT.ASSIGN)
                    .subject(cycle.getName())
                    .content(I18n.msg("您有点评面谈任务：【?】周期，请及时完成点评", cycle.getName()))
                    .text("cycle_name", cycle.getName())
                    .text("source", source)
                    .receiverKeys(interviewerKeys)
                    .emit();
        } catch (Exception e) {
            log.error("P8-4 事件发射失败 PERF_INTERVIEW.ASSIGN source={} cycle={}", source, cycle.getId(), e);
        }
    }

    /**
     * 点评面谈完成（普通级）：告知被点评人结果窗可查看；intervieweeKey 为空白不发。
     */
    public void emitInterviewFinish(PerfCycle cycle, String intervieweeKey) {
        if (intervieweeKey == null || intervieweeKey.isBlank()) {
            return;
        }
        try {
            Farm2Events.builder(F2EObjectT.PERF_INTERVIEW, cycle.getId(), F2EActionT.FINISH)
                    .subject(cycle.getName())
                    .content(I18n.msg("您的点评面谈已完成：【?】周期，可在考核结果中查看", cycle.getName()))
                    .text("cycle_name", cycle.getName())
                    .receiverKeys(List.of(intervieweeKey))
                    .emit();
        } catch (Exception e) {
            log.error("P8-4 事件发射失败 PERF_INTERVIEW.FINISH cycle={}", cycle.getId(), e);
        }
    }
}
