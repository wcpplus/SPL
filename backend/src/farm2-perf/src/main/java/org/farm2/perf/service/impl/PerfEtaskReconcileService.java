package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.rater.ReconcileSummary;
import org.farm2.perf.dto.rater.SheetUnitKey;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.resolve.RaterResolveResult;
import org.farm2.perf.service.resolve.PerfRaterResolver;
import org.farm2.perf.service.resolve.ResolveContext;
import org.farm2.perf.service.resolve.ResolveContextFactory;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 评价任务对账服务（F2b-2，详设 §6.3.2）：开窗（WSTATE=2）后名单/花名册变化时，
 * 按七型解析器重算"考核表×评分单元"的应然评价人，与存量 etask 集合 diff 并双向收敛，
 * 同步维护失败台账生命周期。独立 bean 放 service/impl（service/resolve 是纯只读包），
 * 跨 bean 调用保证 {@link Transactional} 代理生效，冲突抛异常即随外层事务整笔回滚。
 *
 * <p>并发闸：入口先 SELECT ... FOR UPDATE 锁相关开窗中窗口行，与开窗 claimForOpen
 * 抢同一把行锁串行化，杜绝开窗与圈定交错的 check-then-act 分叉。
 *
 * <p>统一前置闸：任何离开有效集合的评价人若已提交（TSTATE=2），全部冲突收集后一次性
 * 回滚并列名；TSTATE=4 关闭任务不删不重开（重新命中走 4→1 重新开启）；NONE 占位纳入双向 diff。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfEtaskReconcileService {

    /** 系统自动处置台账的处理人键 */
    public static final String SYSTEM_HANDLER = "SYSTEM";
    /** 转人工台账待处理（尚无处理人）的处理人键，对齐表 DEFAULT 'NONE' 与启动期待处理台账口径 */
    public static final String NONE_HANDLER = "NONE";
    /** 跳过占位评价人键 */
    public static final String NONE_RATER = "NONE";
    private static final int BATCH = 500;
    /** 冲突文案最多直列条数，其余折叠为"等 N 处" */
    private static final int CONFLICT_SHOW = 5;

    private final PerfEtaskMapper perfEtaskMapper;
    private final PerfCycleWindowMapper perfCycleWindowMapper;
    private final PerfResolveFailMapper perfResolveFailMapper;
    private final PerfSheetDao perfSheetDao;
    private final PerfRaterResolver raterResolver;
    private final ResolveContextFactory resolveContextFactory;
    private final PerfEtaskFactory etaskFactory;
    private final PerfRuntimeWriter runtimeWriter;
    private final PerfAuditServiceInter perfAuditService;
    private final PerfScoreMapper perfScoreMapper;
    private final PerfDynitemMapper perfDynitemMapper;
    /** F3-3 撤任务清草稿时的附件归属注销 */
    private final PerfAttachmentService attachmentService;
    /** F3-3 从冻结快照装配 Scheme，识别附件型值槽 */
    private final CycleSchemeAssembler cycleSchemeAssembler;
    /**
     * P8-3 对账补建/重开补派通知（WINDOW_OPEN/source=RECONCILE，按单元各发一条）。
     * 字段注入避免扩构造器，测试经 ReflectionTestUtils 塞 mock。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private org.farm2.perf.event.PerfEventEmitter eventEmitter;

    public PerfEtaskReconcileService(PerfEtaskMapper perfEtaskMapper,
                                     PerfCycleWindowMapper perfCycleWindowMapper,
                                     PerfResolveFailMapper perfResolveFailMapper,
                                     PerfSheetDao perfSheetDao,
                                     PerfRaterResolver raterResolver,
                                     ResolveContextFactory resolveContextFactory,
                                     PerfEtaskFactory etaskFactory,
                                     PerfRuntimeWriter runtimeWriter,
                                     PerfAuditServiceInter perfAuditService,
                                     PerfScoreMapper perfScoreMapper,
                                     PerfDynitemMapper perfDynitemMapper,
                                     PerfAttachmentService attachmentService,
                                     CycleSchemeAssembler cycleSchemeAssembler) {
        this.perfEtaskMapper = perfEtaskMapper;
        this.perfCycleWindowMapper = perfCycleWindowMapper;
        this.perfResolveFailMapper = perfResolveFailMapper;
        this.perfSheetDao = perfSheetDao;
        this.raterResolver = raterResolver;
        this.resolveContextFactory = resolveContextFactory;
        this.etaskFactory = etaskFactory;
        this.runtimeWriter = runtimeWriter;
        this.perfAuditService = perfAuditService;
        this.perfScoreMapper = perfScoreMapper;
        this.perfDynitemMapper = perfDynitemMapper;
        this.attachmentService = attachmentService;
        this.cycleSchemeAssembler = cycleSchemeAssembler;
    }

    /*--------------------------------- 入口一：圈定名单联动 ---------------------------------*/

    /**
     * 360 名单写操作后联动：对引用该 360 组的 6 型单元，仅重算本次变更行涉及的考核表
     * （不全周期 fan-out，防无关 sheet 的活体 HR 复核意外撤任务），只处理开窗中评价组。
     *
     * @param cycle             周期实体（含 CONFJSON）
     * @param snapshot          周期冻结快照
     * @param raterGroupId      被调整的 360 评价人组 ID
     * @param affectedSheetIds  本次名单变更行所属考核表 ID（distinct）
     * @param editor            操作人 loginname（NONE 哨兵已由调用方归一）
     */
    @Transactional
    public ReconcileSummary reconcileRaterGroup(PerfCycle cycle, ConfSnapshot snapshot,
                                                String raterGroupId,
                                                Collection<String> affectedSheetIds,
                                                String editor) {
        ReconcileSummary summary = new ReconcileSummary();
        if (affectedSheetIds == null || affectedSheetIds.isEmpty()) {
            return summary;
        }
        //引用该 360 组的全部 6 型单元（一个 360 组可被多个单元引用，须 fan-out）
        List<Scheme.Unit> refUnits = new ArrayList<>();
        if (snapshot.getUnits() != null) {
            for (Scheme.Unit u : snapshot.getUnits()) {
                if ("6".equals(u.getEvaltype())
                        && raterGroupId.equals(PerfEvalRefUtils.raterGroupIdOf(u.getEvalref()))) {
                    refUnits.add(u);
                }
            }
        }
        if (refUnits.isEmpty()) {
            return summary;
        }
        //F2c-2：锁开窗中【单元】窗口行（S2 硬口径）：待开单元跳过（开窗全量物化接管），
        //已关单元定格零触碰（冻结闸之外的防御）；同组他单元不受影响
        Set<String> openUnitIds = lockOpenUnitIds(cycle.getId(),
                refUnits.stream().map(Scheme.Unit::getId).toList());
        if (openUnitIds.isEmpty()) {
            return summary;
        }
        List<Scheme.Unit> openUnits = refUnits.stream()
                .filter(u -> openUnitIds.contains(u.getId())).toList();

        List<PerfSheet> sheets = loadAffectedSheets(cycle.getId(), affectedSheetIds);
        if (sheets.isEmpty()) {
            return summary;
        }
        runReconcile(cycle, snapshot, sheets, openUnits, editor, summary, "360 名单联动对账");
        return summary;
    }

    /*--------------------------------- 入口二：补建考核表任务物化 ---------------------------------*/

    /**
     * 花名册补建后任务补物化（F1-5 挂账并入）：新考核表 × 所有开窗中评价组的人工单元
     * （1~6 型；7 型提取留 F6）走同一对账主体。新表无存量任务，算法只补不删，
     * 不可能撞已交护栏；有真人任务的新表尾部推进 SSTATE 2→3（9 态特殊处理表 SQL 自身过滤）。
     */
    @Transactional
    public ReconcileSummary materializeForNewSheets(PerfCycle cycle, ConfSnapshot snapshot,
                                                    List<PerfSheet> newSheets, String editor) {
        ReconcileSummary summary = new ReconcileSummary();
        if (newSheets == null || newSheets.isEmpty()) {
            return summary;
        }
        //F2c-2：人工单元（1~6 型；7 型提取留 F6）先锁开窗中【单元】窗口行再过滤
        List<Scheme.Unit> allManualUnits = new ArrayList<>();
        if (snapshot.getUnits() != null) {
            for (Scheme.Unit u : snapshot.getUnits()) {
                if (u.getEvaltype() != null && !"7".equals(u.getEvaltype())) {
                    allManualUnits.add(u);
                }
            }
        }
        if (allManualUnits.isEmpty()) {
            return summary;
        }
        Set<String> openUnitIds = lockOpenUnitIds(cycle.getId(),
                allManualUnits.stream().map(Scheme.Unit::getId).toList());
        if (openUnitIds.isEmpty()) {
            return summary;
        }
        List<Scheme.Unit> manualUnits = allManualUnits.stream()
                .filter(u -> openUnitIds.contains(u.getId())).toList();
        if (manualUnits.isEmpty()) {
            return summary;
        }
        Set<String> buildSheetIds = new LinkedHashSet<>();
        runReconcile(cycle, snapshot, newSheets, manualUnits, editor, summary, "花名册补建任务物化",
                buildSheetIds);
        //与 openWindow 同口径：仅产生真人 BUILD 任务的考核表推进 2→3，空集合 Dao 层短路
        List<String> advanceIds = newSheets.stream().map(PerfSheet::getId)
                .filter(buildSheetIds::contains).toList();
        if (!advanceIds.isEmpty()) {
            perfSheetDao.advanceToPendingEval(advanceIds, FarmTimeTool.getTimeDate14());
        }
        return summary;
    }

    /*--------------------------------- 对账主体 ---------------------------------*/

    /** 入口一形态：不回传 BUILD 考核表集合 */
    private void runReconcile(PerfCycle cycle, ConfSnapshot snapshot, List<PerfSheet> sheets,
                              List<Scheme.Unit> units, String editor,
                              ReconcileSummary summary, String auditReason) {
        runReconcile(cycle, snapshot, sheets, units, editor, summary, auditReason, null);
    }

    /**
     * 逐 考核表×单元 重跑解析器并与存量 diff。冲突只收集不中断，全部跑完一次性抛
     * （批量模板应用可能跨几十张表，逐轮抛一个冲突会逼用户反复重试）。
     *
     * @param buildSheetIds 非空时记录产生真人 BUILD 任务的考核表 ID（补建推进用）
     */
    private void runReconcile(PerfCycle cycle, ConfSnapshot snapshot, List<PerfSheet> sheets,
                              List<Scheme.Unit> units, String editor,
                              ReconcileSummary summary, String auditReason,
                              Set<String> buildSheetIds) {
        String cycleId = cycle.getId();
        String now = FarmTimeTool.getTimeDate14();
        ResolveContext ctx = resolveContextFactory.create(cycleId, snapshot);
        //F3-3 附件平衡：从冻结快照识别附件型值槽，撤任务清草稿时随票注销文件归属（无附件指标时空集零调用）
        Set<String> fileValueKeys = attachmentService.collectFileValueKeys(
                cycleSchemeAssembler.assemble(snapshot, Set.of()));

        List<SheetUnitKey> pairs = new ArrayList<>();
        for (PerfSheet sheet : sheets) {
            for (Scheme.Unit unit : units) {
                pairs.add(SheetUnitKey.of(sheet.getId(), unit.getId()));
            }
        }
        Map<String, List<PerfEtask>> etaskIndex = loadEtaskIndex(cycleId, pairs);
        Map<String, List<PerfResolveFail>> failIndex = loadFailIndex(cycleId, pairs);

        List<PerfEtask> toInsert = new ArrayList<>();
        List<String> toDelete = new ArrayList<>();
        List<String> toReopen = new ArrayList<>();
        List<PerfResolveFail> failToInsert = new ArrayList<>();
        Set<SheetUnitKey> discardPending = new LinkedHashSet<>();
        Set<SheetUnitKey> discardAutoSkip = new LinkedHashSet<>();
        List<String> conflicts = new ArrayList<>();

        for (PerfSheet sheet : sheets) {
            for (Scheme.Unit unit : units) {
                SheetUnitKey key = SheetUnitKey.of(sheet.getId(), unit.getId());
                List<PerfEtask> existing = etaskIndex.getOrDefault(key.key(), List.of());
                List<PerfResolveFail> fails = failIndex.getOrDefault(key.key(), List.of());
                RaterResolveResult rr = raterResolver.resolve(unit, sheet, ctx);
                reconcileOne(sheet, unit, rr, existing, fails, key, now,
                        toInsert, toDelete, toReopen, failToInsert,
                        discardPending, discardAutoSkip, conflicts, summary, buildSheetIds);
            }
        }

        if (!conflicts.isEmpty()) {
            //统一前置闸收口：整笔回滚（名单改动随事务一并回滚），冲突一次性列全
            String shown = conflicts.stream().limit(CONFLICT_SHOW)
                    .collect(Collectors.joining("；"));
            String tail = conflicts.size() > CONFLICT_SHOW ? "；等 " + conflicts.size() + " 处" : "";
            throw new RuntimeException("以下评价任务已提交，不能撤回，请先走退回或调整本次名单操作（共 "
                    + conflicts.size() + " 处）：" + shown + tail);
        }

        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();
        //姓名批量装配后落库（NONE 占位固定文案）；空集不调 writer，杜绝无意义交互与空 foreach
        if (!toInsert.isEmpty()) {
            runtimeWriter.insertEtasks(etaskFactory.fillNames(toInsert), currentUser);
        }
        if (!failToInsert.isEmpty()) {
            runtimeWriter.insertResolveFails(failToInsert, currentUser);
        }
        //撤任务先清草稿票/动态行（审查二轮中4，详设 20.4 挂账）：被删的都是 TSTATE=1 未交任务，
        //其 score 恒为草稿；dynitem 仅在同组已无该评价人任务时保守清理
        Map<String, PerfEtask> etaskById = new LinkedHashMap<>();
        for (List<PerfEtask> all : etaskIndex.values()) {
            for (PerfEtask e : all) {
                etaskById.put(e.getId(), e);
            }
        }
        for (String id : toDelete) {
            PerfEtask victim = etaskById.get(id);
            if (victim == null) {
                continue;
            }
            //F3-3 删草稿前先注销附件归属（同事务先查后删，与 PerfDraftWriter 同口径）
            if (!fileValueKeys.isEmpty()) {
                List<PerfScore> victimDrafts = perfScoreMapper.listDraftByTask(
                        victim.getSheetid(), victim.getUnitid(), victim.getRaterkey());
                attachmentService.cancelByRows(victimDrafts, fileValueKeys);
            }
            perfScoreMapper.deleteDraftByTask(victim.getSheetid(), victim.getUnitid(), victim.getRaterkey());
        }
        //S1 行数对账：DELETE 带 TSTATE IN('1','3') 守卫，少删=快照后有任务并发提交/关闭，
        //整笔回滚（含名单改动），管理员重试时前置冲突闸给出点名，防已交任务被无声物理删除
        int deleted = 0;
        for (List<String> batch : partition(toDelete)) {
            deleted += perfEtaskMapper.deleteByIds(batch);
        }
        if (deleted != toDelete.size()) {
            throw new RuntimeException("评价任务状态在名单处理期间发生变化（可能已提交），请刷新名单后重试（预期删除 "
                    + toDelete.size() + " 个，实际 " + deleted + " 个）");
        }
        //etask 删除后再做 NOT EXISTS 保守清理（同组仍有该评价人其他任务时保留动态行）
        for (String id : toDelete) {
            PerfEtask victim = etaskById.get(id);
            if (victim == null) {
                continue;
            }
            perfDynitemMapper.deleteOwnerDraftWhenNoTask(cycleId, victim.getSheetid(),
                    victim.getGroupid(), victim.getRaterkey());
        }
        //F3-4 N8：reopenByIds 带 CLOSESOURCE='1' 过滤，人工关闭票不随名单对账自动恢复；
        //分批返行数累加对账，不符=混有人工关闭任务，点名整笔回滚防假成功
        int reopenedTotal = 0;
        for (List<String> batch : partition(toReopen)) {
            reopenedTotal += perfEtaskMapper.reopenByIds(batch, now, editor);
        }
        if (reopenedTotal != toReopen.size()) {
            throw new RuntimeException("存在人工关闭任务未自动恢复，请走任务纠错-重开（预期重开 "
                    + toReopen.size() + " 个，实际 " + reopenedTotal + " 个）");
        }
        for (List<SheetUnitKey> batch : partition(new ArrayList<>(discardPending))) {
            summary.setFailDiscarded(summary.getFailDiscarded()
                    + perfResolveFailMapper.discardPendingByKeys(batch, now, SYSTEM_HANDLER));
        }
        for (List<SheetUnitKey> batch : partition(new ArrayList<>(discardAutoSkip))) {
            summary.setFailDiscarded(summary.getFailDiscarded()
                    + perfResolveFailMapper.discardAutoSkippedByKeys(batch, now, SYSTEM_HANDLER));
        }

        if (!summary.isEmpty()) {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("added", summary.getAdded());
            after.put("removed", summary.getRemoved());
            after.put("placeholder_added", summary.getPlaceholderAdded());
            after.put("placeholder_removed", summary.getPlaceholderRemoved());
            after.put("reopened", summary.getReopened());
            after.put("fail_discarded", summary.getFailDiscarded());
            after.put("fail_added", summary.getFailAdded());
            after.put("sheet_count", sheets.size());
            after.put("unit_count", units.size());
            perfAuditService.append("CYCLE", cycleId, "ETASK_RECONCILE", null, after, auditReason);
        }
        //P8-3：本次补建/重开的真人评价人按单元各发一条补派事件（与开窗同身份，source=RECONCILE）
        emitReconcileSupplements(cycle, snapshot, toInsert, toReopen, etaskById);
    }

    /** 按单元聚合新增/重开任务的评价人，逐单元发补派事件；窗口已关则 winEnd 少传，空名单不发 */
    private void emitReconcileSupplements(PerfCycle cycle, ConfSnapshot snapshot,
                                          List<PerfEtask> toInsert, List<String> toReopen,
                                          Map<String, PerfEtask> etaskById) {
        Map<String, List<PerfEtask>> byUnit = new LinkedHashMap<>();
        for (PerfEtask t : toInsert) {
            byUnit.computeIfAbsent(t.getUnitid(), k -> new ArrayList<>()).add(t);
        }
        for (String id : toReopen) {
            PerfEtask t = etaskById.get(id);
            if (t != null) {
                byUnit.computeIfAbsent(t.getUnitid(), k -> new ArrayList<>()).add(t);
            }
        }
        for (Map.Entry<String, List<PerfEtask>> e : byUnit.entrySet()) {
            List<String> raters = e.getValue().stream()
                    .map(PerfEtask::getRaterkey)
                    .filter(k -> k != null && !k.isBlank() && !PerfEtaskFactory.NONE_RATER.equals(k))
                    .distinct()
                    .toList();
            if (raters.isEmpty()) {
                continue;
            }
            Scheme.Unit unit = findUnit(snapshot, e.getKey());
            String unitName = unit != null ? unit.getName() : e.getKey();
            String groupName = resolveGroupName(snapshot, unit);
            PerfCycleWindow win = perfCycleWindowMapper.findOpenWindow(cycle.getId(), e.getKey());
            String winEnd = win != null ? win.getWinend() : null;
            eventEmitter.emitWindowSupplement(cycle, groupName, unitName, winEnd, raters,
                    org.farm2.perf.event.PerfEventEmitter.SOURCE_RECONCILE);
        }
    }

    private Scheme.Unit findUnit(ConfSnapshot snapshot, String unitId) {
        if (snapshot.getUnits() != null) {
            for (Scheme.Unit u : snapshot.getUnits()) {
                if (unitId.equals(u.getId())) {
                    return u;
                }
            }
        }
        return null;
    }

    private String resolveGroupName(ConfSnapshot snapshot, Scheme.Unit unit) {
        if (unit == null || unit.getGroupId() == null || snapshot.getGroups() == null) {
            return unit == null ? null : unit.getGroupId();
        }
        for (Scheme.Group g : snapshot.getGroups()) {
            if (unit.getGroupId().equals(g.getId())) {
                return g.getName();
            }
        }
        return unit.getGroupId();
    }

    /**
     * 单单元矩阵：BUILD 补缺撤未交/占位双向转换；SKIP 撤真人补占位+系统台账；
     * MANUAL 撤任务补待处理台账；EXTRACT 不动。TSTATE=2 离集合=冲突，TSTATE=4 关闭任务保留。
     */
    private void reconcileOne(PerfSheet sheet, Scheme.Unit unit, RaterResolveResult rr,
                              List<PerfEtask> existing, List<PerfResolveFail> fails,
                              SheetUnitKey key, String now,
                              List<PerfEtask> toInsert, List<String> toDelete, List<String> toReopen,
                              List<PerfResolveFail> failToInsert,
                              Set<SheetUnitKey> discardPending, Set<SheetUnitKey> discardAutoSkip,
                              List<String> conflicts, ReconcileSummary summary,
                              Set<String> buildSheetIds) {
        List<PerfEtask> realTasks = new ArrayList<>();
        PerfEtask placeholder = null;
        for (PerfEtask t : existing) {
            if (NONE_RATER.equals(t.getRaterkey())) {
                placeholder = t;
            } else {
                realTasks.add(t);
            }
        }

        switch (rr.getAction()) {
            case BUILD -> {
                Set<String> wanted = new LinkedHashSet<>(rr.getRaterKeys());
                for (PerfEtask t : realTasks) {
                    boolean leave = !wanted.contains(t.getRaterkey());
                    if ("2".equals(t.getTstate()) && leave) {
                        conflicts.add(conflictLine(sheet, unit, t));
                        continue;
                    }
                    if ("4".equals(t.getTstate())) {
                        //关闭任务：仍在应然集合→4→1 重新开启；已离开→保留不删
                        if (!leave) {
                            toReopen.add(t.getId());
                            summary.setReopened(summary.getReopened() + 1);
                            wanted.remove(t.getRaterkey());
                        }
                        continue;
                    }
                    if (leave) {
                        toDelete.add(t.getId());
                        summary.setRemoved(summary.getRemoved() + 1);
                    } else {
                        wanted.remove(t.getRaterkey()); //已存在待评任务，幂等不重插
                    }
                }
                if (placeholder != null) {
                    toDelete.add(placeholder.getId());
                    summary.setPlaceholderRemoved(summary.getPlaceholderRemoved() + 1);
                }
                for (String raterKey : wanted) {
                    toInsert.add(etaskFactory.buildTask(sheet.getCycleid(), sheet, unit, raterKey));
                    summary.setAdded(summary.getAdded() + 1);
                }
                if (!wanted.isEmpty() && buildSheetIds != null) {
                    buildSheetIds.add(sheet.getId());
                }
                //BUILD 成功即失败事实消除：待处理行全废弃（含候选不足/停用两类型，拍板口径），
                //系统跳过行同步废弃，防 skippedUnitIds 毒化引擎；FSTATE=2 已指派 SQL 不碰
                discardPending.add(key);
                discardAutoSkip.add(key);
            }
            case SKIP -> {
                if (collectSubmittedConflict(sheet, unit, realTasks, conflicts)) {
                    return; //已有冲突入列，本单元不再落任何动作，最终整笔回滚
                }
                for (PerfEtask t : realTasks) {
                    if ("1".equals(t.getTstate())) {
                        toDelete.add(t.getId());
                        summary.setRemoved(summary.getRemoved() + 1);
                    }
                    //TSTATE=4 关闭任务保留
                }
                if (placeholder == null) {
                    toInsert.add(etaskFactory.buildPlaceholder(sheet.getCycleid(), sheet, unit));
                    summary.setPlaceholderAdded(summary.getPlaceholderAdded() + 1);
                    if (!hasFstate(fails, "3")) {
                        failToInsert.add(buildFail(sheet, unit, rr, now, true));
                        summary.setFailAdded(summary.getFailAdded() + 1);
                    }
                }
                //策略转跳过：旧待处理台账废弃；本键终态即跳过，不废弃 FSTATE=3
                discardPending.add(key);
            }
            case MANUAL -> {
                if (collectSubmittedConflict(sheet, unit, realTasks, conflicts)) {
                    return;
                }
                for (PerfEtask t : realTasks) {
                    if ("1".equals(t.getTstate())) {
                        toDelete.add(t.getId());
                        summary.setRemoved(summary.getRemoved() + 1);
                    }
                }
                if (placeholder != null) {
                    toDelete.add(placeholder.getId());
                    summary.setPlaceholderRemoved(summary.getPlaceholderRemoved() + 1);
                }
                //旧系统跳过行废弃（策略转人工）；已有待处理行保留防重（MANUAL→MANUAL 结果未变，
                //含补建同事务刚插入的 FSTATE=1——同事务读己写可见）
                discardAutoSkip.add(key);
                if (!hasFstate(fails, "1")) {
                    failToInsert.add(buildFail(sheet, unit, rr, now, false));
                    summary.setFailAdded(summary.getFailAdded() + 1);
                }
            }
            case EXTRACT -> {
                //7 型不建任务，对账无动作
            }
        }
    }

    /*--------------------------------- 台账/冲突装配 ---------------------------------*/

    private PerfResolveFail buildFail(PerfSheet sheet, Scheme.Unit unit, RaterResolveResult rr,
                                      String now, boolean autoSkip) {
        PerfResolveFail f = new PerfResolveFail();
        f.setState("1");
        f.setCycleid(sheet.getCycleid());
        f.setSheetid(sheet.getId());
        f.setGroupid(unit.getGroupId());
        f.setUnitid(unit.getId());
        f.setEvaltype(unit.getEvaltype());
        f.setFailtype(rr.getFailType());
        f.setReason(rr.getReason());
        f.setFailsafe(unit.getFailsafe());
        if (autoSkip) {
            f.setFstate("3");
            f.setHandlerkey(SYSTEM_HANDLER);
            f.setHandletime(now);
        } else {
            //转人工待处理：HANDLERKEY 显式落 NONE（mapper 显式插该列，null 撞 NOT NULL），HANDLETIME 留 null
            f.setFstate("1");
            f.setHandlerkey(NONE_HANDLER);
        }
        return f;
    }

    /** 真人任务中存在已提交（TSTATE=2）即登记冲突；匿名单元不露真名 */
    private boolean collectSubmittedConflict(PerfSheet sheet, Scheme.Unit unit,
                                             List<PerfEtask> realTasks, List<String> conflicts) {
        boolean found = false;
        for (PerfEtask t : realTasks) {
            if ("2".equals(t.getTstate())) {
                conflicts.add(conflictLine(sheet, unit, t));
                found = true;
            }
        }
        return found;
    }

    private String conflictLine(PerfSheet sheet, Scheme.Unit unit, PerfEtask t) {
        //匿名展示口径收口公共件（F3-2a M2）
        String raterDisplay = PerfAnonymizer.displayName(
                t.getRatername(), t.getRaterkey(), unit.getAnonymous());
        return "被评人「" + sheet.getObjname() + "」单元「" + unit.getName()
                + "」的评价人「" + raterDisplay + "」已提交评价，不能撤回";
    }

    private boolean hasFstate(List<PerfResolveFail> fails, String fstate) {
        for (PerfResolveFail f : fails) {
            if (fstate.equals(f.getFstate())) {
                return true;
            }
        }
        return false;
    }

    /*--------------------------------- 装载/工具 ---------------------------------*/

    /** F2c-2：锁开窗中窗口行并返回开窗中评价人单元 ID 集（FOR UPDATE 必须在事务内，空集由调用方短路） */
    private Set<String> lockOpenUnitIds(String cycleId, List<String> unitIds) {
        Set<String> open = new LinkedHashSet<>();
        for (List<String> batch : partition(unitIds)) {
            for (PerfCycleWindow w : perfCycleWindowMapper.lockOpenUnitWindows(cycleId, batch)) {
                if (w.getUnitid() != null) {
                    open.add(w.getUnitid());
                }
            }
        }
        return open;
    }

    /** 受影响考核表：一次拉周期内有效表后按入参过滤保序（量级=被评人数，同 openWindow 口径） */
    private List<PerfSheet> loadAffectedSheets(String cycleId, Collection<String> affectedSheetIds) {
        Set<String> want = new LinkedHashSet<>(affectedSheetIds);
        List<PerfSheet> out = new ArrayList<>();
        for (PerfSheet s : perfSheetDao.listByCycle(cycleId)) {
            if (want.contains(s.getId())) {
                out.add(s);
            }
        }
        return out;
    }

    private Map<String, List<PerfEtask>> loadEtaskIndex(String cycleId, List<SheetUnitKey> pairs) {
        Map<String, List<PerfEtask>> index = new LinkedHashMap<>();
        for (List<SheetUnitKey> batch : partition(pairs)) {
            for (PerfEtask t : perfEtaskMapper.listByKeys(cycleId, batch)) {
                index.computeIfAbsent(SheetUnitKey.of(t.getSheetid(), t.getUnitid()).key(),
                        k -> new ArrayList<>()).add(t);
            }
        }
        return index;
    }

    private Map<String, List<PerfResolveFail>> loadFailIndex(String cycleId, List<SheetUnitKey> pairs) {
        Map<String, List<PerfResolveFail>> index = new LinkedHashMap<>();
        for (List<SheetUnitKey> batch : partition(pairs)) {
            for (PerfResolveFail f : perfResolveFailMapper.listByKeys(cycleId, batch)) {
                index.computeIfAbsent(SheetUnitKey.of(f.getSheetid(), f.getUnitid()).key(),
                        k -> new ArrayList<>()).add(f);
            }
        }
        return index;
    }

    private static <T> List<List<T>> partition(List<T> all) {
        List<List<T>> batches = new ArrayList<>();
        for (int from = 0; from < all.size(); from += BATCH) {
            batches.add(all.subList(from, Math.min(from + BATCH, all.size())));
        }
        return batches;
    }
}
