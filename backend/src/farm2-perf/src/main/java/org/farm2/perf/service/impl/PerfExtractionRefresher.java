package org.farm2.perf.service.impl;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.farm2.perf.dto.rater.SheetUnitKey;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * F6-4 入池异步刷新 bean：替换 F6-2 的 noop 接缝，批次落账后按 sheet 合并重取
 * 在途周期的 7 型单元系统票。F6-5 起同时承接池行作废/注册行停用删除后的主动刷新（M2 拍板甲案）。
 *
 * <p>定位口径（双审查 L4，禁止 SQL LIKE 扫快照）：指标坐标（indid+valuekey）→在途周期（CSTATE 2/3/4）
 * →CONFJSON 内存匹配 EVALREF v3 引用同坐标的 7 型单元。
 *
 * <p>守卫：①只刷已开窗考核表（SSTATE≥3）；②定格系统票（FROZEN=1）整单元跳过；
 * ③有界队列 AbortPolicy，拒绝/异常自身 catch 落审计，绝不污染已提交的主事务；
 * ④重算按 sheet 合并去重，复用 {@link PerfRecalcService} 的 REQUIRES_NEW 事务。
 *
 * <p>F6-5 M2：取数器 block/skip 撤掉旧系统票后本组件按 retracted&gt;0 触发重算；
 * skip 结局的 FAILTYPE=7 台账在本链持久化（与开窗链对齐，权重才会重分摊），
 * 数据恢复后同键 SYSTEM 自动跳过台账同步废弃，防陈旧跳过毒化引擎。
 *
 * @author farm2-perf
 */
@Slf4j
@Component
public class PerfExtractionRefresher implements PerfValueInjectCallback {

    /** 已开窗考核表状态下限（3=待评价/已开窗；1/2 尚未开窗不刷） */
    private static final int OPENED_SSTATE_MIN = 3;
    /** N5 修正：刷新事件属数据池域（objId 为批次号/触发标签），归 REGDATA 而非 SCORE，避免审计按对象聚合时悬空 */
    private static final String AUDIT_OBJTYPE = "REGDATA";
    static final String ACT_REFRESH_REJECTED = "EXTRACT_REFRESH_REJECTED";
    static final String ACT_REFRESH_FAIL = "EXTRACT_REFRESH_FAIL";

    private final java.util.concurrent.Executor executor;
    private final PerfCycleMapper cycleMapper;
    private final PerfSheetDao sheetDao;
    private final PerfScoreMapper scoreMapper;
    private final PerfDataRegisterDao registerDao;
    private final PerfResolveFailMapper resolveFailMapper;
    private final PerfRuntimeWriter runtimeWriter;
    private final CycleSchemeAssembler cycleSchemeAssembler;
    private final ExtractionResolver extractionResolver;
    private final SharedExtractionWriter sharedExtractionWriter;
    private final PerfRecalcService recalcService;
    private final PerfAuditServiceInter auditService;

    /** 经 Spring 代理开启每轮刷新的周期锁事务；测试无代理时回退当前实例。 */
    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.context.annotation.Lazy
    private PerfExtractionRefresher self;

    @Autowired
    public PerfExtractionRefresher(PerfCycleMapper cycleMapper,
                                   PerfSheetDao sheetDao,
                                   PerfScoreMapper scoreMapper,
                                   PerfDataRegisterDao registerDao,
                                   PerfResolveFailMapper resolveFailMapper,
                                   PerfRuntimeWriter runtimeWriter,
                                   CycleSchemeAssembler cycleSchemeAssembler,
                                   ExtractionResolver extractionResolver,
                                   SharedExtractionWriter sharedExtractionWriter,
                                   PerfRecalcService recalcService,
                                   PerfAuditServiceInter auditService,
                                   @Value("${perf.extract.refresh.queueCapacity:200}") int queueCapacity) {
        this(cycleMapper, sheetDao, scoreMapper, registerDao, resolveFailMapper, runtimeWriter,
                cycleSchemeAssembler, extractionResolver, sharedExtractionWriter, recalcService, auditService,
                buildExecutor(queueCapacity));
    }

    /** 测试缝：注入自定义执行器（同步执行器/饱和拒绝器），生产走 {@link #buildExecutor} */
    PerfExtractionRefresher(PerfCycleMapper cycleMapper,
                            PerfSheetDao sheetDao,
                            PerfScoreMapper scoreMapper,
                            PerfDataRegisterDao registerDao,
                            PerfResolveFailMapper resolveFailMapper,
                            PerfRuntimeWriter runtimeWriter,
                            CycleSchemeAssembler cycleSchemeAssembler,
                            ExtractionResolver extractionResolver,
                            SharedExtractionWriter sharedExtractionWriter,
                            PerfRecalcService recalcService,
                            PerfAuditServiceInter auditService,
                            java.util.concurrent.Executor executor) {
        this.cycleMapper = cycleMapper;
        this.sheetDao = sheetDao;
        this.scoreMapper = scoreMapper;
        this.registerDao = registerDao;
        this.resolveFailMapper = resolveFailMapper;
        this.runtimeWriter = runtimeWriter;
        this.cycleSchemeAssembler = cycleSchemeAssembler;
        this.extractionResolver = extractionResolver;
        this.sharedExtractionWriter = sharedExtractionWriter;
        this.recalcService = recalcService;
        this.auditService = auditService;
        this.executor = executor;
    }

    private static ThreadPoolExecutor buildExecutor(int queueCapacity) {
        ThreadFactory factory = new ThreadFactory() {
            private final AtomicInteger seq = new AtomicInteger();

            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "perf-extract-refresh-" + seq.incrementAndGet());
                t.setDaemon(true);
                return t;
            }
        };
        //单核心双最大+有界队列：入池高峰削峰，拒绝走审计补偿，不阻塞推送返回
        return new ThreadPoolExecutor(1, 2, 60, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(queueCapacity), factory,
                new ThreadPoolExecutor.AbortPolicy());
    }

    @PreDestroy
    void shutdown() {
        //只发 shutdown 不 await：关停瞬间在跑的刷新可能被截断且无单独审计，
        //靠下轮池行推送或管理员手动重采自愈（刷新本身幂等，重跑无副作用）
        if (executor instanceof ThreadPoolExecutor pool) {
            pool.shutdown();
        }
    }

    @Override
    public void afterValuesCommitted(PerfPushCommand command, PerfReceiveResult result) {
        if (result == null || result.getSuccess() == 0 || command.getLines() == null) {
            return;
        }
        Set<String> regKeys = new LinkedHashSet<>();
        for (PerfPushLine line : command.getLines()) {
            if (StringUtils.isNotBlank(line.getRegKey())) {
                regKeys.add(line.getRegKey());
            }
        }
        if (regKeys.isEmpty()) {
            return;
        }
        //regKey→受影响指标坐标在入队前解析（停用/删除注册行自然过滤），异步任务只认坐标
        Set<Coord> coords = new LinkedHashSet<>();
        for (String regKey : regKeys) {
            PerfDataRegister reg = registerDao.findEnabledByRegKey(regKey);
            if (reg != null) {
                coords.add(new Coord(reg.getIndid(), reg.getValuekey()));
            }
        }
        submitCoordRefresh(coords, command.getBatchId());
    }

    /**
     * F6-5 M2 坐标刷新入口：池行作废/注册行停用删除/手动重采等非推送场景按指标坐标派单。
     * 坐标由调用方在主事务内构造（实体已读在手），afterCommit 后入队，不依赖注册行是否仍启用。
     *
     * @param triggerTag 审计 objId 标签（批次号或触发场景标识），仅用于拒绝/失败审计追溯
     */
    public void submitCoordRefresh(Set<Coord> coords, String triggerTag) {
        if (coords == null || coords.isEmpty()) {
            return;
        }
        try {
            executor.execute(() -> safeRefresh(coords, triggerTag));
        } catch (RejectedExecutionException e) {
            //队列饱和：显式审计，等下个批次或管理员手动重采补偿
            log.warn("F6 提取刷新队列饱和，触发 {} 入队被拒（坐标数 {}）", triggerTag, coords.size());
            safeAudit(ACT_REFRESH_REJECTED, triggerTag,
                    Map.of("coordCount", coords.size()), "刷新队列饱和:" + e.getMessage());
        }
    }

    private void safeRefresh(Set<Coord> coords, String triggerTag) {
        try {
            //异步线程无登录上下文：仿 F5 扫描器合成 SYSTEM(type=9)，台账写入/审计戳记才有归属
            FarmUserContext synth = new FarmUserContext();
            synth.setLoginname(PerfProcessConstants.SYSTEM_LOGIN);
            synth.setName(PerfProcessConstants.SYSTEM_NAME);
            synth.setType(PerfProcessConstants.SYSTEM_TYPE);
            FarmUserContextLoader.put(synth);
            try {
                (self == null ? this : self).doRefresh(coords);
            } finally {
                SecurityContextHolder.clearContext();
            }
        } catch (Exception e) {
            log.error("F6 提取异步刷新失败 trigger={}", triggerTag, e);
            safeAudit(ACT_REFRESH_FAIL, triggerTag, Map.of("coordCount", coords.size()), e.getMessage());
        }
    }

    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public void doRefresh(Set<Coord> affected) {
        //在途周期快照内存匹配，零 LIKE 扫描
        List<PerfCycle> cycles = cycleMapper.listInFlightCycles();
        for (PerfCycle candidate : cycles) {
            //候选不是写许可：系统票/台账写前锁周期并当前读，收口后整批迟到输出丢弃。
            PerfCycle cycle = cycleMapper.lockById(candidate.getId());
            if (cycle == null || !Set.of("2", "3", "4").contains(cycle.getCstate())) {
                continue;
            }
            Scheme scheme = cycleSchemeAssembler.assemble(cycle, Set.of());
            List<Scheme.Unit> matchedUnits = scheme.getUnits() == null ? List.of()
                    : scheme.getUnits().stream()
                    .filter(u -> "7".equals(u.getEvaltype()) && unitTouches(u, scheme, affected))
                    .toList();
            if (matchedUnits.isEmpty()) {
                continue;
            }
            //一轮一查：周期内现存 FSTATE=3 跳过台账的 考核表|单元 键（含人工/系统跳过），
            //供 skip 落账防重与数据恢复后的 SYSTEM 自动跳过废弃
            Set<String> skippedKeys = loadSkippedKeys(cycle.getId());
            Set<String> recalcSheetIds = new LinkedHashSet<>();
            List<SheetUnitKey> recoveredKeys = new ArrayList<>();
            for (PerfSheet sheet : sheetDao.listByCycle(cycle.getId())) {
                if (sheet.getSstate() == null || Integer.parseInt(sheet.getSstate()) < OPENED_SSTATE_MIN) {
                    continue;
                }
                boolean touched = false;
                for (Scheme.Unit unit : matchedUnits) {
                    Scheme.Group host = scheme.groupById.get(unit.getGroupId());
                    if (host != null && org.farm2.perf.constant.PerfGroupType.isShared(host.getGrouptype())) {
                        //F7-S4：共评 7 型写共填当前值表；定格守卫由写入器按行 FROZEN 内部处理，
                        //不产 etask/失败台账，skip 在定义层已禁（防御按 block 撤系统槽）
                        SharedExtractionWriter.SharedExtractResult sr =
                                sharedExtractionWriter.write(cycle, sheet, unit, scheme);
                        if (sr.touched()) {
                            touched = true;
                        }
                        continue;
                    }
                    //定格守卫：关窗后该单元系统票不再被池变更刷新
                    if (scoreMapper.countFrozenSystemTickets(sheet.getId(), unit.getId()) > 0) {
                        continue;
                    }
                    ExtractionResolver.ExtractResult er =
                            extractionResolver.resolve(cycle, sheet, unit, scheme);
                    String pairKey = sheet.getId() + "|" + unit.getId();
                    if (er.skipped()) {
                        //M2：skip 台账在刷新链持久化（开窗链同源口径），已存在跳过键不重复写
                        if (!skippedKeys.contains(pairKey) && !er.skipFails().isEmpty()) {
                            runtimeWriter.insertResolveFails(new ArrayList<>(er.skipFails()),
                                    FarmUserContextLoader.getCurrentUser());
                            touched = true;
                        }
                        if (er.retracted() > 0) {
                            touched = true;
                        }
                    } else if (skippedKeys.contains(pairKey)) {
                        //数据恢复/策略离开 SKIP：废弃同键 SYSTEM 自动跳过行（SQL 自带 HANDLERKEY='SYSTEM'，
                        //人工跳过行不受影响），引擎 skippedUnitIds 才不会继续吞这个单元
                        recoveredKeys.add(SheetUnitKey.of(sheet.getId(), unit.getId()));
                        touched = true;
                    }
                    if (!er.tickets().isEmpty() || er.retracted() > 0) {
                        touched = true;
                    }
                }
                if (touched) {
                    recalcSheetIds.add(sheet.getId());
                }
            }
            if (!recoveredKeys.isEmpty()) {
                String now = org.farm2.tools.time.FarmTimeTool.getTimeDate14();
                resolveFailMapper.discardAutoSkippedByKeys(recoveredKeys, now,
                        PerfEtaskReconcileService.SYSTEM_HANDLER);
            }
            //按 sheet 合并重算：必须等本事务提交并释放周期锁后，REQUIRES_NEW 才能读到新票。
            recalcSheetIds.forEach(this::registerRecalcAfterCommit);
        }
    }

    /** 提交后重算；测试无事务同步上下文时保留同步直调。 */
    private void registerRecalcAfterCommit(String sheetId) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            recalcService.recalc(sheetId);
                        }
                    });
        } else {
            recalcService.recalc(sheetId);
        }
    }

    /** 周期内 FSTATE=3 台账的 考核表|单元 键集（listSkippedReasons 只返三列窄行） */
    private Set<String> loadSkippedKeys(String cycleId) {
        Set<String> keys = new HashSet<>();
        for (Map<String, Object> row : resolveFailMapper.listSkippedReasons(cycleId)) {
            Object sid = row.get("SID");
            Object uid = row.get("UID");
            if (sid != null && uid != null) {
                keys.add(sid + "|" + uid);
            }
        }
        return keys;
    }

    /** 单元 EVALREF v3 是否接管了受影响坐标的任一值 */
    private boolean unitTouches(Scheme.Unit unit, Scheme scheme, Set<Coord> affected) {
        Set<String> gitemIds = PerfEvalRefUtils.extractGitemIdsTolerant(unit.getEvalref());
        if (gitemIds.isEmpty() || scheme.gitemById == null) {
            return false;
        }
        for (String gitemId : gitemIds) {
            Scheme.Gitem gitem = scheme.gitemById.get(gitemId);
            if (gitem == null) {
                continue;
            }
            PerfExtractConfig config = PerfEvalRefUtils.parseExtractQuietly(unit.getEvalref());
            if (config == null) {
                continue;
            }
            for (String valuekey : config.valuesOf(gitemId).keySet()) {
                if (affected.contains(new Coord(gitem.getIndid(), valuekey))) {
                    return true;
                }
            }
        }
        return false;
    }

    private void safeAudit(String action, String objId, Map<String, Object> after, String reason) {
        try {
            auditService.append(AUDIT_OBJTYPE, objId, action, null, after, reason);
        } catch (Exception ex) {
            log.error("F6 提取刷新补偿审计本身失败 action={}", action, ex);
        }
    }

    /** 指标坐标（indid+valuekey），注册行停用/删除后仍可凭坐标定位引用单元 */
    public record Coord(String indid, String valuekey) {
    }
}
