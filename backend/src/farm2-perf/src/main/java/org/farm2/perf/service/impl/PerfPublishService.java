package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.utils.FarmEmojiUtils;
import org.farm2.perf.constant.PerfR4Constants;
import org.farm2.perf.dao.PerfAppealDao;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfInterviewServiceInter;
import org.farm2.perf.utils.PerfPublishGateRules;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 正式发布服务（P5-R4a，详设 §8.1）。
 *
 * <p>把考核周期从「公示中」(CSTATE=6) 推进到「已发布」(CSTATE=7)，结果永久定格。
 * 事务模板照抄 {@link PublicityTransitionService}：周期行 FOR UPDATE → 锁内当前读 → 四道闸重查 →
 * 窄 CAS 翻周期态 → 批量翻考核表态 → 审计，全 rollbackFor。
 *
 * <p>四道闸（全部在周期 X 锁内重查，不信页面打开时的旧状态）：
 * ①公示展示到期（now &gt; PUBLISHEND，严格大于）；②申诉受理到期（now &gt; APPEALEND）；
 * ③未办结申诉为 0；④结果完整性（{@link PerfResultCompleteness} 三入口共用装配，逐人点名）。
 * 强制发布使用独立入口，仅跳过①②；③④与周期态、锁序、规则生成、提交后派发完全复用，原因写 FORCE_PUBLISH 审计。
 *
 * <p>并发安全：手动入口与 {@link org.farm2.perf.timer.PerfPublishScanner} 自动入口、多实例并发，
 * 都靠周期行 X 锁 + publishCycle 窄 CAS（CSTATE='6' 谓词）保证只进一次 7，败者拿锁后读得 7 走重复发布拒绝、
 * 或 CAS 返 0 抛冲突。发布只拿周期锁，全仓写口均先拿周期锁，不引入锁序反转（1213 教训不触发）。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfPublishService {

    private final PerfCycleDao cycleDao;
    private final PerfCycleMapper cycleMapper;
    private final PerfSheetMapper sheetMapper;
    private final PerfAppealDao appealDao;
    private final PerfResultCompleteness resultCompleteness;
    private final PerfAuditServiceInter auditService;
    /**
     * R4b 结果规则求值：publishCycle 之后同事务逐人翻历史、命中落 perf_rrun（RSTATE=0 待发射）。
     * 单向依赖（规则服务不反向依赖本类），无构造器循环。
     */
    private final PerfRuleRunService ruleRunService;
    /**
     * R4c 结果事件派发：字段注入避构造器膨胀。仅在发布事务的 afterCommit 回调里触发，
     * 回调无活动事务，符合 emitWithReceipt 的事务断言；异常不外抛，残留记录由巡检转人工兜底。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private PerfRrunDispatchService rrunDispatchService;
    /** R4F：发布主事务内按冻结配置自动建点评面谈记录；缺人不阻断，系统内部批量身份。 */
    @Autowired
    private PerfInterviewServiceInter interviewService;
    /**
     * P8-2 周期发布阶段广播。字段注入避构造器膨胀；afterCommit 回调内发射，
     * 与 rrun 派发各包独立 try/catch 互不短路。
     */
    @Autowired
    private org.farm2.perf.event.PerfCycleStageEmitter stageEmitter;

    /**
     * 扫描器逐行经 Spring 代理调用本服务，保证每个周期独立事务、单行失败不连坐。
     * {@code @Lazy} 拆自注入的启动期循环依赖；测试由 ReflectionTestUtils 注入自身或 mock。
     */
    @Autowired
    @Lazy
    private PerfPublishService self;

    public PerfPublishService(PerfCycleDao cycleDao, PerfCycleMapper cycleMapper,
                              PerfSheetMapper sheetMapper, PerfAppealDao appealDao,
                              PerfResultCompleteness resultCompleteness,
                              PerfAuditServiceInter auditService,
                              PerfRuleRunService ruleRunService) {
        this.cycleDao = cycleDao;
        this.cycleMapper = cycleMapper;
        this.sheetMapper = sheetMapper;
        this.appealDao = appealDao;
        this.resultCompleteness = resultCompleteness;
        this.auditService = auditService;
        this.ruleRunService = ruleRunService;
    }

    /**
     * 正式发布（手动入口与扫描器共用）。任一前置不满足或 CAS 返 0 均抛异常，随事务整体回滚。
     */
    @Transactional(rollbackFor = Exception.class)
    public IdResult publish(String cycleId) {
        return publishInternal(cycleId, null);
    }

    /**
     * 强制发布只越过双期限。forceReason 非空即强制通道；未办结申诉、结果完整性、周期态与并发保护
     * 全部复用普通发布主链，扫描器只调 publish，永远不会进入本入口。
     */
    @Transactional(rollbackFor = Exception.class)
    public IdResult forcePublish(String cycleId, String reason) {
        String cleaned = FarmEmojiUtils.removeEmoji(reason == null ? "" : reason).trim();
        if (cleaned.isEmpty()) {
            throw new RuntimeException("强制发布原因不能为空");
        }
        if (cleaned.length() > 512) {
            throw new RuntimeException("强制发布原因不能超过 512 字");
        }
        return publishInternal(cycleId, cleaned);
    }

    private IdResult publishInternal(String cycleId, String forceReason) {
        //周期行 FOR UPDATE：后续所有闸都在锁内当前读，串行化手动/扫描/申诉办结的并发
        PerfCycle cycle = cycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        String cstate = cycle.getCstate();
        if (PerfR4Constants.CSTATE_PUBLISHED.equals(cstate)) {
            //并发对撞的败者会走到这里：友好拒绝而非报 500，扫描器靠候选谓词下轮不再捞
            throw new RuntimeException("该周期已正式发布，请勿重复操作");
        }
        if (PerfR4Constants.CSTATE_STOPPED.equals(cstate)) {
            throw new RuntimeException("已停止的周期不能正式发布");
        }
        if (!PerfR4Constants.CSTATE_PUBLICITY.equals(cstate)) {
            throw new RuntimeException("仅公示中的周期可以正式发布（当前周期状态码 " + cstate + "）");
        }

        String now = FarmTimeTool.getTimeDate14();
        //第①②③闸锁内重查（口径一字不改地复用纯函数），任一不过给精准"在等什么"文案
        String blockReason = gateBlockReason(cycle, now, forceReason != null);
        if (blockReason != null) {
            throw new RuntimeException("发布条件尚未满足：" + blockReason);
        }
        //第④闸结果完整性：不过则逐人点名抛错整笔回滚（D-R4-1 只硬拦截不补救，代补票不立项）
        resultCompleteness.assertCompleteByCycle(cycleId);

        String editor = currentEditor();
        //窄 CAS 一条语句翻 7 并写 PUBLISHTIME、清 ACTIVEGUARD=NULL（专用 SET NULL，通用 update 跳 null 列）
        if (cycleMapper.publishCycle(cycleId, now, editor) != 1) {
            throw new RuntimeException("周期状态已变化，正式发布失败，请刷新后重试");
        }
        //普通表 6→7，特殊处理 9 态由 SSTATE='6' 谓词自然排除；0 行合法（全场皆特殊处理）
        int migrated = sheetMapper.publishSheets(cycleId, now, editor);

        //R4b：发布同事务按 ConfSnapshot.rrules 逐人翻同项目已发布历史、求值命中落 perf_rrun（RSTATE=0 待发射）。
        //同事务保证发布成功必有执行记录、失败整体回滚；重复发布在锁内读得 7 已被前置拦截，EXECKEY uk 再兜底幂等。
        int ruleRunCount = ruleRunService.generateForCycle(cycle);
        Map<String, Integer> interviewStats = interviewService.generateForCycle(cycle);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("cstate", PerfR4Constants.CSTATE_PUBLISHED);
        after.put("publishtime", now);
        after.put("migratedCount", migrated);
        after.put("ruleRunCount", ruleRunCount);
        after.put("interviewCreated", interviewStats.get("created"));
        after.put("interviewMissing", interviewStats.get("missing"));
        boolean forced = forceReason != null;
        if (forced) {
            after.put("force", true);
            after.put("skippedPublishDeadline", !PerfPublishGateRules.isExpired(cycle.getPublishend(), now));
            after.put("skippedAppealDeadline", !PerfPublishGateRules.isExpired(cycle.getAppealend(), now));
        }
        auditService.append("CYCLE", cycleId,
                forced ? PerfR4Constants.AUDIT_FORCE_PUBLISH : PerfR4Constants.AUDIT_PUBLISH,
                Map.of("cstate", PerfR4Constants.CSTATE_PUBLICITY), after,
                forced ? forceReason : "正式发布，考核结果定格");

        //R4c：事务提交后才派发结果事件（afterCommit 回调内无活动事务，满足 emitWithReceipt 断言）。
        //回调异常不外抛（事务已提交），未派发出的 0 态记录由 PerfRrunDispatchScanner 巡检宽限后转人工兜底。
        final String publishedCycleId = cycleId;
        final PerfCycle publishedCycle = cycle;
        final String publishTime = now;
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        //审查 L2：rrun 派发与阶段广播各包独立 try/catch，互不短路（rrun 有巡检兜底，阶段事件无补偿）
                        try {
                            rrunDispatchService.dispatchCyclePending(publishedCycleId);
                        } catch (Exception e) {
                            log.error("R4c afterCommit 结果事件派发异常 cycleId={}，留待巡检兜底",
                                    publishedCycleId, e);
                        }
                        try {
                            stageEmitter.emitCyclePublish(publishedCycle, publishTime);
                        } catch (Exception e) {
                            log.error("P8-2 afterCommit 周期发布阶段事件异常 cycleId={}", publishedCycleId, e);
                        }
                    }
                });
        return new IdResult(cycleId);
    }

    /**
     * 自动发布扫描一轮（无类级事务）：捞双期限到期的公示周期，逐行经代理调 {@link #publish} 独立事务。
     * 单行 try/catch 隔离——未到期边界、未办结申诉、完整性不过的候选被服务挡回，本行下轮再捞，不影响其余。
     * 返本轮实际发布数，供扫描器日志观察。
     */
    public int scanDuePublishes() {
        String now = FarmTimeTool.getTimeDate14();
        List<PerfCycle> due = cycleMapper.listPublishDueCycles(now);
        int published = 0;
        for (PerfCycle cycle : due) {
            try {
                self.publish(cycle.getId());
                published++;
            } catch (Exception e) {
                log.warn("R4a 自动发布周期 {} 本轮跳过，留待下轮: {}", cycle.getId(), e.getMessage());
            }
        }
        return published;
    }

    /**
     * 第①②③闸的人话拦截原因；skipDeadlines=true 只跳①②，③永远重查。全满足返 null。
     */
    private String gateBlockReason(PerfCycle cycle, String now, boolean skipDeadlines) {
        List<String> waiting = new ArrayList<>(3);
        if (!skipDeadlines && !PerfPublishGateRules.isExpired(cycle.getPublishend(), now)) {
            waiting.add("公示展示尚未到期（公示截止 " + deadlineHint(cycle.getPublishend()) + "）");
        }
        if (!skipDeadlines && !PerfPublishGateRules.isExpired(cycle.getAppealend(), now)) {
            waiting.add("申诉受理尚未到期（申诉截止 " + deadlineHint(cycle.getAppealend()) + "）");
        }
        int openAppeals = appealDao.listOpenByCycle(cycle.getId()).size();
        if (!PerfPublishGateRules.appealGateOpen(openAppeals)) {
            waiting.add("仍有 " + openAppeals + " 条申诉未办结");
        }
        return waiting.isEmpty() ? null : String.join("；", waiting);
    }

    private static String deadlineHint(String deadline14) {
        return (deadline14 == null || deadline14.isBlank()) ? "未进入公示" : deadline14;
    }

    private String currentEditor() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (user == null || user.getLoginname() == null || user.getLoginname().isBlank()) {
            return "NONE";
        }
        return user.getLoginname();
    }
}
