package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.engine.PerfScoreEngine;
import org.farm2.perf.engine.TicketNormalizer;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 人工票重算服务（F3-1 M3，P4-详设 §7.6/§20.8-6）。
 *
 * <p>并发模型：32 桶 {@link ReentrantLock} 做单机合并优化（同 sheet 重算串行、跨 sheet 并行）；
 * 跨实例正确性靠 perf_sheet.REVISION CAS（{@link PerfSheetMapper#casUpdateTotal}）兜底，
 * 冲突重读重试一轮。无 guava 依赖，裸 JDK 锁（先例 TpTokenCache）。
 *
 * <p>事务：afterCommit 已脱离提交事务，本方法标 REQUIRES_NEW 独立 bean 代理开新事务
 * （同类自调不生效，触发方必须跨 bean 调用）；手动 /recalc 端点同走本方法。
 *
 * <p>失败兜底（D-27）：任何异常 try-catch 不外抛，记 RECALC_FAIL 审计+error 日志，
 * 主事务（票落库/任务表态）不受影响；管理员可走手动重算端点补算。失败队列自动重试挂 F5。
 *
 * <p>票级 perf_score.SCORE 投影：当前全库无读取方，M3 仅回写 sheet.TOTALSCORE，
 * 票级投影待出现消费方时在本类同事务补接（ItemScoreDetail 需按输入票序 join raterKey）。
 *
 * @author farm2-perf
 */
@Service
@Slf4j
public class PerfRecalcService {

    /** 32 分段桶（2 的幂便于位运算取模） */
    private static final int BUCKETS = 32;
    private static final ReentrantLock[] LOCKS = new ReentrantLock[BUCKETS];

    static {
        for (int i = 0; i < BUCKETS; i++) {
            LOCKS[i] = new ReentrantLock();
        }
    }

    private final PerfSheetDao sheetDao;
    private final PerfCycleDao cycleDao;
    private final PerfSheetMapper sheetMapper;
    private final PerfScoreMapper scoreMapper;
    private final PerfEtaskMapper etaskMapper;
    private final PerfResolveFailMapper resolveFailMapper;
    private final PerfKeyeventMapper keyeventMapper;
    private final HrEmpStatusClassifier hrStatusClassifier;
    /** F7-S2 共评当前值供给 */
    private final PerfSharedScoreDao sharedScoreDao;
    /** 动态行业务行序权威（跨单元回显按行序号对齐） */
    private final PerfDynitemMapper dynitemMapper;
    private final CycleSchemeAssembler schemeAssembler;
    private final SchemeSnapshotLoader schemeSnapshotLoader;
    private final PerfExternalFactResolver externalFactResolver;
    private final PerfAuditServiceInter auditService;
    /** F5 失败入队/成功清队（独立 REQUIRES_NEW 事务，不与本类重算事务互相收口） */
    private final org.farm2.perf.service.PerfRecalcRetryServiceInter retryService;

    private final PerfScoreEngine engine = new PerfScoreEngine();

    public PerfRecalcService(PerfSheetDao sheetDao, PerfCycleDao cycleDao,
                             PerfSheetMapper sheetMapper, PerfScoreMapper scoreMapper,
                             PerfEtaskMapper etaskMapper, PerfResolveFailMapper resolveFailMapper,
                             PerfKeyeventMapper keyeventMapper, HrEmpStatusClassifier hrStatusClassifier,
                             PerfSharedScoreDao sharedScoreDao, PerfDynitemMapper dynitemMapper,
                             CycleSchemeAssembler schemeAssembler, SchemeSnapshotLoader schemeSnapshotLoader,
                             PerfExternalFactResolver externalFactResolver, PerfAuditServiceInter auditService,
                             org.farm2.perf.service.PerfRecalcRetryServiceInter retryService) {
        this.sheetDao = sheetDao;
        this.cycleDao = cycleDao;
        this.sheetMapper = sheetMapper;
        this.scoreMapper = scoreMapper;
        this.etaskMapper = etaskMapper;
        this.resolveFailMapper = resolveFailMapper;
        this.keyeventMapper = keyeventMapper;
        this.hrStatusClassifier = hrStatusClassifier;
        this.sharedScoreDao = sharedScoreDao;
        this.dynitemMapper = dynitemMapper;
        this.schemeAssembler = schemeAssembler;
        this.schemeSnapshotLoader = schemeSnapshotLoader;
        this.externalFactResolver = externalFactResolver;
        this.auditService = auditService;
        this.retryService = retryService;
    }

    /** 旧单人重算入口的状态闸；手动端点调用，后台迟到重算仍由 doRecalc 静默丢弃。 */
    public void assertRecalcAllowed(String sheetId) {
        PerfSheet sheet = sheetDao.findById(sheetId);
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在");
        }
        PerfCycle cycle = cycleDao.findById(sheet.getCycleid());
        if (cycle == null || !Set.of("2", "3", "4").contains(cycle.getCstate())) {
            throw new RuntimeException("评价已收口，旧单人重算入口已关闭，请使用结果域全场重算");
        }
    }

    /**
     * 重算单张考核表综合得分。afterCommit 同步调用与手动重算端点共用。
     * 失败不外抛（D-27），仅留痕；返回 null 不代表失败，pending 时 TOTALSCORE 本就置空。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recalc(String sheetId) {
        ReentrantLock lock = LOCKS[Math.floorMod(sheetId.hashCode(), BUCKETS)];
        lock.lock();
        try {
            boolean completed = doRecalc(sheetId);
            if (!completed) {
                //CAS 冲突只允许从取数开始重来一次，禁止拿最新 REVISION 盲写旧输出。
                completed = doRecalc(sheetId);
            }
            if (completed) {
                //本轮成功或迟到输出被周期阶段安全吞掉，清活跃重试行，待人工历史行不触碰。
                retryService.clearOnSuccess(sheetId);
            }
        } catch (Exception e) {
            //D-27：重算失败不污染调用方（afterCommit 抛异常也无法回滚主事务），留痕待手动补算
            log.error("F3 重算失败 sheetId={}", sheetId, e);
            safeAudit(sheetId, e);
            safeEnqueue(sheetId, e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * F5 失败入队（D-82）：从考核表取 cycleId 供强停/删除按周期收口；
     * 表已删/停用则不入队。enqueue 自身已吞异常，这里再包一层防代理意外。
     */
    private void safeEnqueue(String sheetId, Exception e) {
        try {
            PerfSheet sheet = sheetDao.findById(sheetId);
            if (sheet != null && !"9".equals(sheet.getState())) {
                retryService.enqueue(sheetId, sheet.getCycleid(), String.valueOf(e.getMessage()));
            }
        } catch (Exception enqueueEx) {
            log.error("F5 重算失败入队兜底异常 sheetId={}", sheetId, enqueueEx);
        }
    }

    private boolean doRecalc(String sheetId) {
        PerfSheet sheet = sheetDao.findById(sheetId);
        if (sheet == null || "9".equals(sheet.getState())) {
            return true;
        }
        PerfCycle cycle = cycleDao.findById(sheet.getCycleid());
        if (cycle == null) {
            throw new RuntimeException("重算失败：周期不存在 " + sheet.getCycleid());
        }
        if (Set.of("5", "6", "7", "8").contains(cycle.getCstate())) {
            //迟到重算不写、不重试；结果阶段只能走 P5 全场计算。
            return true;
        }
        //取数令牌必须在方案、票、事件之前冻结。
        Integer expectedRevision = sheet.getRevision();
        if (expectedRevision == null) {
            throw new RuntimeException("重算失败：考核表版本号缺失 " + sheetId);
        }

        //①skipped 两源并集（etask TSTATE=3 ∪ resolve_fail FSTATE=3，含 FAILTYPE=7），
        //  直接查 Mapper 打破"Provider 构造需 Scheme、Scheme 装配需 skipped"的循环
        Set<String> skipped = new java.util.LinkedHashSet<>();
        skipped.addAll(etaskMapper.listSkippedUnitIds(cycle.getId()));
        skipped.addAll(resolveFailMapper.listSkippedUnitIds(cycle.getId()));
        Scheme scheme = schemeAssembler.assemble(cycle, skipped);

        //②正式侧 Provider：只解析本次重算人员的外部事实；CSTATE≥5 时 Resolver 改读冻结快照。
        PerfResultExternalFacts externalFacts = externalFactResolver.resolveForRuntime(
                cycle, scheme, List.of(sheet));
        CycleRuntimeDataProvider provider = new CycleRuntimeDataProvider(
                cycle.getId(), cycle.getCstate(), scheme, sheetDao, scoreMapper, etaskMapper,
                resolveFailMapper, keyeventMapper, hrStatusClassifier, sharedScoreDao, dynitemMapper,
                externalFacts);
        Map<String, Map<String, Set<String>>> universe = schemeSnapshotLoader.buildUniverse(scheme);
        //F7-S2：4 型组有效宇宙（通道 ratablejson 合并），供 N20 完整性闸
        Map<String, Map<String, Set<String>>> sharedUniverse =
                schemeSnapshotLoader.buildSharedUniverse(scheme, universe);

        //③定位该考核表对应的被评人（roster 来自 sheet 表，正常必中；防御性兜底）
        EngineInput.Person person = provider.roster().stream()
                .filter(p -> sheet.getObjkey().equals(p.getObjkey()))
                .findFirst()
                .orElseGet(() -> {
                    EngineInput.Person fallback = new EngineInput.Person();
                    fallback.setObjkey(sheet.getObjkey());
                    fallback.setCoef(BigDecimal.ONE);
                    return fallback;
                });

        //④规范化+求值（正式批算关留痕，零构串成本；refs 按本人实例时序供给）
        for (Scheme.RefLine line : scheme.getRefs() == null ? List.<Scheme.RefLine>of() : scheme.getRefs()) {
            line.setResolvedScores(provider.refScoresOf(person.getObjkey())
                    .getOrDefault(line.getProkey(), List.of()));
        }
        TicketNormalizer normalizer = new TicketNormalizer(scheme, universe);
        TicketNormalizer.Result normalized = normalizer.normalize(provider.votesOf(person.getObjkey()));
        EngineInput input = new EngineInput();
        input.setScheme(scheme);
        input.setPerson(person);
        input.setParamValues(provider.paramValues(person.getObjkey()));
        input.setVotes(normalized.votes());
        input.setDroppedTickets(normalized.dropped());
        input.setSharedTickets(provider.sharedVotesOf(person.getObjkey()));
        input.setSharedUniverse(sharedUniverse);
        input.setEvents(provider.eventsOf(person.getObjkey()));
        input.setTraceEnabled(false);
        EngineOutput output = engine.evaluate(input);

        //⑤原子 CAS 同句校验 REVISION 与 CSTATE<5；0 行=旧输出作废，调用方只能从头重试。
        String now = FarmTimeTool.getTimeDate14();
        int rows = sheetMapper.casUpdateTotal(sheetId, output.getTotalScore(), expectedRevision, now);
        if (rows == 0) {
            log.warn("TOTALSCORE CAS 或周期阶段已变化，丢弃旧输出 sheetId={} rev={}", sheetId, expectedRevision);
            return false;
        }
        return true;
    }

    private void safeAudit(String sheetId, Exception e) {
        try {
            auditService.append("SHEET", sheetId, "RECALC_FAIL",
                    null, Map.of("error", String.valueOf(e.getMessage())), "重算失败，待手动重算");
        } catch (Exception auditEx) {
            //审计失败只记日志，不再外抛
            log.error("RECALC_FAIL 审计留痕失败 sheetId={}", sheetId, auditEx);
        }
    }
}
