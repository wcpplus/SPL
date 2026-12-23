package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfGroupType;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfResolveFailDao;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfFailHandleResult;
import org.farm2.perf.dto.rater.SheetUnitKey;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfFailHandleServiceInter;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 失败台账人工处置服务（F2a-3，详设 §3.8/§6.3.2 挂账承接）：
 * 指派（FSTATE 1/2→2，逐人建评价任务，可多次追加）、人工跳过（1/2→3，建 NONE 占位）、
 * 人工跳过恢复（3→1，撤占位）。三动作均限开窗中（WSTATE=2）评价组，强停/发布周期全禁；
 * 系统自动跳过行（HANDLERKEY=SYSTEM）不允许人工恢复，其生命周期归对账引擎。
 *
 * <p>与 {@link PerfEtaskReconcileService} 共用同一套任务工厂/落库器/uk 口径：
 * 指派撞 TSTATE=4 关闭任务走 4→1 重新开启而非插新行（uk_perf_etask_biz 双保险），
 * 已存在待评/已交任务幂等跳过；撤任务只物理删 TSTATE=1/3，TSTATE=2 已交硬拦。
 *
 * <p>F7-S3 共评组 GROUPTYPE=4 防护（刀5 论证、刀6 L3 收口为显式硬闸）：
 * 4 型单元 EVALTYPE 限人工 1~5，对账入口一只处理 6 型、入口二只对新表 insert，关窗后活动台账被
 * closeActiveByUnit 收口成 HANDLERKEY=SYSTEM 行（人工不可恢复），故 4 型台账行在正常数据流中不可达；
 * 刀6 起 assign/skip/revive 三入口在状态闸之前统一调 {@link #rejectSharedLedger} 显式拒绝 4 型，
 * 从"靠推理不可达"升级为 fail-closed 硬闸，上述不可达论证保留作纵深防御说明。
 * 即便误触也不损坏共评数据——共评值在 perf_shared_score 无评价人维度、dynitem 属主钉 SHARED，
 * 且共评任务的写入口全在 PerfSharedServiceImpl 四端点（老写端点 rejectSharedTask 拦）。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfFailHandleService implements PerfFailHandleServiceInter {

    private final PerfResolveFailDao perfResolveFailDao;
    private final PerfResolveFailMapper perfResolveFailMapper;
    private final PerfCycleDao perfCycleDao;
    private final PerfCycleWindowMapper perfCycleWindowMapper;
    private final PerfEtaskMapper perfEtaskMapper;
    private final PerfSheetDao perfSheetDao;
    private final PerfScopeMapper perfScopeMapper;
    private final PerfEtaskFactory etaskFactory;
    private final PerfRuntimeWriter runtimeWriter;
    private final ConfSnapshotParser snapshotParser;
    private final PerfAuditServiceInter perfAuditService;
    /** F3-3 审查 M1：人工跳过撤真人票时清草稿+注销附件归属 */
    private final PerfScoreMapper perfScoreMapper;
    private final PerfAttachmentService attachmentService;
    private final CycleSchemeAssembler cycleSchemeAssembler;
    /** F7-S3 刀6 L3 收口：台账三入口的共评组显式门禁组型查询 */
    private final PerfGroupDao perfGroupDao;
    /**
     * P8-3 台账指派补派通知（WINDOW_OPEN/source=FAIL_ASSIGN）。字段注入避免扩构造器，
     * 测试经 ReflectionTestUtils 塞 mock。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private org.farm2.perf.event.PerfEventEmitter eventEmitter;

    public PerfFailHandleService(PerfResolveFailDao perfResolveFailDao,
                                 PerfResolveFailMapper perfResolveFailMapper,
                                 PerfCycleDao perfCycleDao,
                                 PerfCycleWindowMapper perfCycleWindowMapper,
                                 PerfEtaskMapper perfEtaskMapper,
                                 PerfSheetDao perfSheetDao,
                                 PerfScopeMapper perfScopeMapper,
                                 PerfEtaskFactory etaskFactory,
                                 PerfRuntimeWriter runtimeWriter,
                                 ConfSnapshotParser snapshotParser,
                                 PerfAuditServiceInter perfAuditService,
                                 PerfScoreMapper perfScoreMapper,
                                 PerfAttachmentService attachmentService,
                                 CycleSchemeAssembler cycleSchemeAssembler,
                                 PerfGroupDao perfGroupDao) {
        this.perfResolveFailDao = perfResolveFailDao;
        this.perfResolveFailMapper = perfResolveFailMapper;
        this.perfCycleDao = perfCycleDao;
        this.perfCycleWindowMapper = perfCycleWindowMapper;
        this.perfEtaskMapper = perfEtaskMapper;
        this.perfSheetDao = perfSheetDao;
        this.perfScopeMapper = perfScopeMapper;
        this.etaskFactory = etaskFactory;
        this.runtimeWriter = runtimeWriter;
        this.snapshotParser = snapshotParser;
        this.perfAuditService = perfAuditService;
        this.perfScoreMapper = perfScoreMapper;
        this.attachmentService = attachmentService;
        this.cycleSchemeAssembler = cycleSchemeAssembler;
        this.perfGroupDao = perfGroupDao;
    }

    /**
     * F7-S3 刀6 L3 收口：失败台账三个人工入口（指派/跳过/恢复）的共评组显式门禁。
     * 刀5 时本服务对 GROUPTYPE=4 仅靠"6 型对账不产出 4 型台账行"的不可达论证防护（见类 javadoc），
     * 现升级为 fail-closed 硬闸：台账行所属组确认为共评组即拒绝，不依赖后续链路碰巧走不到。
     * 组查询走主键通用 SELECT（不带 STATE 过滤）：逻辑注销（STATE=9）的共评组仍能查回、照样硬拦，
     * 且 GROUPTYPE 在组更新白名单外（PerfGroupServiceImpl 锁定）建组后不可变，无组型翻转竞态；
     * 仅物理删除（项目级联删）才返 null，而该级联会同时清掉台账/任务行，实际不可达——null 放行只是
     * 防御性兜底、保持历史行为，正常数据流中走不到，不误伤存量数据。
     */
    private void rejectSharedLedger(PerfResolveFail fail) {
        PerfGroup group = perfGroupDao.findById(fail.getGroupid());
        if (group != null && PerfGroupType.SHARED.equals(group.getGrouptype())) {
            throw new RuntimeException("共评组不支持失败台账处置（指派/跳过/恢复），共评任务请走共填链路");
        }
    }

    /*--------------------------------- 指派 ---------------------------------*/

    /**
     * 人工指派评价人（支持一次多人、对已指派台账继续追加）。
     * 首次指派（1→2）落首个指派人键/姓名；追加指派（2→2）只刷处理人，完整指派事实看任务行。
     */
    @Transactional
    @Override
    public PerfFailHandleResult assign(String failId, List<String> rawRaterKeys) {
        List<String> wanted = normalizeKeys(rawRaterKeys);
        if (wanted.isEmpty()) {
            throw new RuntimeException("请至少选择一名评价人");
        }
        PerfResolveFail fail = requireFail(failId);
        rejectSharedLedger(fail);
        if ("4".equals(fail.getFstate())) {
            throw new RuntimeException("台账已废弃，不能指派");
        }
        if ("3".equals(fail.getFstate())) {
            throw new RuntimeException("台账已跳过，请先恢复再指派");
        }
        boolean firstAssign = "1".equals(fail.getFstate());
        if (!firstAssign && !"2".equals(fail.getFstate())) {
            throw new RuntimeException("台账当前处置态不允许指派（FSTATE=" + fail.getFstate() + "）");
        }
        PerfCycle cycle = requireOperableCycle(fail);
        PerfCycleWindow openWindow = requireOpenWindow(cycle, fail.getUnitid());

        //账号闸：指派对象必须全部是启用非接口账号（与解析取人同一把闸）
        List<String> enabled = perfScopeMapper.filterEnabledLoginnames(wanted);
        if (enabled.size() != wanted.size()) {
            List<String> bad = new ArrayList<>(wanted);
            bad.removeAll(enabled);
            throw new RuntimeException("评价人 " + String.join("、", bad)
                    + " 不存在或为停用/离职/接口账号，不能指派");
        }

        ConfSnapshot snapshot = snapshotParser.parse(cycle);
        Scheme.Unit unit = requireUnit(snapshot, fail.getUnitid());
        PerfSheet sheet = requireSheet(fail);

        String now = FarmTimeTool.getTimeDate14();
        String editor = currentEditor();
        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();

        List<PerfEtask> existing = perfEtaskMapper.listByKeys(cycle.getId(),
                List.of(SheetUnitKey.of(sheet.getId(), unit.getId())));
        Map<String, PerfEtask> realByRater = new LinkedHashMap<>();
        List<String> placeholderIds = new ArrayList<>();
        for (PerfEtask t : existing) {
            if (PerfEtaskFactory.NONE_RATER.equals(t.getRaterkey())) {
                placeholderIds.add(t.getId()); //防御：待处理/已指派台账理论上无占位，有则清掉
            } else {
                realByRater.put(t.getRaterkey(), t);
            }
        }

        List<PerfEtask> toInsert = new ArrayList<>();
        List<String> toReopen = new ArrayList<>();
        for (String key : wanted) {
            PerfEtask t = realByRater.get(key);
            if (t == null) {
                toInsert.add(etaskFactory.buildTask(cycle.getId(), sheet, unit, key));
            } else if ("4".equals(t.getTstate())) {
                toReopen.add(t.getId()); //同名关闭任务：4→1 重新开启，插新行会撞 uk
            }
            //TSTATE=1 待评/2 已交：幂等不重复建
        }

        assertAllDeleted(placeholderIds, "台账指派");
        if (!toInsert.isEmpty()) {
            runtimeWriter.insertEtasks(etaskFactory.fillNames(toInsert), currentUser);
        }
        if (!toReopen.isEmpty()) {
            //F3-4 N8：人工关闭票（CLOSESOURCE=2）不随台账指派自动恢复，返行数对账防假成功
            int reopened = perfEtaskMapper.reopenByIds(toReopen, now, editor);
            if (reopened != toReopen.size()) {
                throw new RuntimeException("存在人工关闭任务未自动恢复，请走任务纠错-重开（预期重开 "
                        + toReopen.size() + " 个，实际 " + reopened + " 个）");
            }
        }

        int updated;
        if (firstAssign) {
            String firstKey = wanted.get(0);
            Map<String, String> nameMap = etaskFactory.loadNameMap(Set.of(firstKey));
            String firstName = nameMap.getOrDefault(firstKey, firstKey);
            updated = perfResolveFailMapper.assignFirst(fail.getId(), firstKey, firstName, now, editor);
        } else {
            updated = perfResolveFailMapper.assignMore(fail.getId(), now, editor);
        }
        if (updated == 0) {
            throw new RuntimeException("台账状态已变化，请刷新后重试（并发处置冲突）");
        }

        PerfFailHandleResult result = new PerfFailHandleResult();
        result.setFailId(fail.getId());
        result.setFstate("2");
        result.setEtaskAdded(toInsert.size());
        result.setEtaskReopened(toReopen.size());
        result.setEtaskRemoved(placeholderIds.size());
        //有真人任务落位即推进考核表 2→3（与开窗/补建物化同口径；9 态 SQL 自身过滤，天然幂等）
        if (!toInsert.isEmpty() || !toReopen.isEmpty()) {
            result.setSheetsAdvanced(
                    perfSheetDao.advanceToPendingEval(List.of(sheet.getId()), now));
        }

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("fail_id", fail.getId());
        after.put("sheet_id", sheet.getId());
        after.put("unit_id", unit.getId());
        after.put("rater_keys", wanted);
        after.put("etask_added", toInsert.size());
        after.put("etask_reopened", toReopen.size());
        after.put("first_assign", firstAssign);
        perfAuditService.append("CYCLE", cycle.getId(), "FAIL_ASSIGN", null, after, null);
        //P8-3：补派通知，复用 WINDOW_OPEN 身份带 FAIL_ASSIGN 来源；wanted 已过启用账号闸
        eventEmitter.emitWindowSupplement(cycle, resolveGroupName(snapshot, unit), unit.getName(),
                openWindow.getWinend(), wanted, org.farm2.perf.event.PerfEventEmitter.SOURCE_FAIL_ASSIGN);
        return result;
    }

    /*--------------------------------- 人工跳过 ---------------------------------*/

    /**
     * 人工跳过（FSTATE 1/2→3）：撤未交真人任务并补 NONE 占位（与 FAILSAFE=1 系统跳过同构，
     * 区别在 HANDLERKEY 落操作人而非 SYSTEM）；已交任务硬拦，占位已存在则幂等不重插。
     */
    @Transactional
    @Override
    public PerfFailHandleResult skip(String failId) {
        PerfResolveFail fail = requireFail(failId);
        rejectSharedLedger(fail);
        if ("4".equals(fail.getFstate())) {
            throw new RuntimeException("台账已废弃，不能跳过");
        }
        if ("3".equals(fail.getFstate())) {
            throw new RuntimeException("台账已处于跳过状态，请勿重复操作");
        }
        if (!"1".equals(fail.getFstate()) && !"2".equals(fail.getFstate())) {
            throw new RuntimeException("台账当前处置态不允许跳过（FSTATE=" + fail.getFstate() + "）");
        }
        PerfCycle cycle = requireOperableCycle(fail);
        requireOpenWindow(cycle, fail.getUnitid());
        ConfSnapshot snapshot = snapshotParser.parse(cycle);
        Scheme.Unit unit = requireUnit(snapshot, fail.getUnitid());
        PerfSheet sheet = requireSheet(fail);

        String now = FarmTimeTool.getTimeDate14();
        String editor = currentEditor();
        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();

        List<PerfEtask> existing = perfEtaskMapper.listByKeys(cycle.getId(),
                List.of(SheetUnitKey.of(sheet.getId(), unit.getId())));
        List<String> toDelete = new ArrayList<>();
        boolean placeholderExists = false;
        for (PerfEtask t : existing) {
            if (PerfEtaskFactory.NONE_RATER.equals(t.getRaterkey())) {
                placeholderExists = true;
            } else if ("2".equals(t.getTstate())) {
                throw new RuntimeException("评价人「" + (t.getRatername() == null ? t.getRaterkey() : t.getRatername())
                        + "」已提交评价，不能跳过该单元（请先走退回流程）");
            } else if ("1".equals(t.getTstate())) {
                toDelete.add(t.getId());
            }
            //TSTATE=4 关闭任务保留
        }
        //F3-3 审查 M1：撤真人票前先注销附件归属并清草稿票（与对账 runReconcile 同编排），
        //否则 perf_score 草稿与 PERF_SCORE 注册成孤儿、文件常驻 STATE=1 直到整周期删除
        Set<String> fileValueKeys = attachmentService.collectFileValueKeys(
                cycleSchemeAssembler.assemble(snapshot, Set.of()));
        for (String id : toDelete) {
            PerfEtask victim = existing.stream().filter(t -> id.equals(t.getId())).findFirst().orElse(null);
            if (victim == null) {
                continue;
            }
            if (!fileValueKeys.isEmpty()) {
                List<PerfScore> victimDrafts = perfScoreMapper.listDraftByTask(
                        sheet.getId(), unit.getId(), victim.getRaterkey());
                attachmentService.cancelByRows(victimDrafts, fileValueKeys);
            }
            perfScoreMapper.deleteDraftByTask(sheet.getId(), unit.getId(), victim.getRaterkey());
        }
        assertAllDeleted(toDelete, "人工跳过");
        int placeholderAdded = 0;
        if (!placeholderExists) {
            PerfEtask placeholder = etaskFactory.buildPlaceholder(cycle.getId(), sheet, unit);
            runtimeWriter.insertEtasks(etaskFactory.fillNames(List.of(placeholder)), currentUser);
            placeholderAdded = 1;
        }

        int updated = perfResolveFailMapper.manualSkip(fail.getId(), now, editor);
        if (updated == 0) {
            throw new RuntimeException("台账状态已变化，请刷新后重试（并发处置冲突）");
        }

        PerfFailHandleResult result = new PerfFailHandleResult();
        result.setFailId(fail.getId());
        result.setFstate("3");
        result.setEtaskRemoved(toDelete.size());
        result.setPlaceholderAdded(placeholderAdded);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("fail_id", fail.getId());
        after.put("sheet_id", sheet.getId());
        after.put("unit_id", unit.getId());
        after.put("etask_removed", toDelete.size());
        after.put("placeholder_added", placeholderAdded);
        perfAuditService.append("CYCLE", cycle.getId(), "FAIL_SKIP", null, after, null);
        return result;
    }

    /*--------------------------------- 恢复 ---------------------------------*/

    /**
     * 人工跳过恢复（FSTATE 3→1）：撤 NONE 占位、台账回待处理（HANDLERKEY 归 NONE、
     * HANDLETIME 置 NULL）。系统自动跳过行（SYSTEM）硬拒——其归宿是名单调整后对账引擎自动废弃。
     */
    @Transactional
    @Override
    public PerfFailHandleResult revive(String failId) {
        PerfResolveFail fail = requireFail(failId);
        rejectSharedLedger(fail);
        if ("4".equals(fail.getFstate())) {
            throw new RuntimeException("台账已废弃，不能恢复");
        }
        if ("1".equals(fail.getFstate())) {
            throw new RuntimeException("台账本就处于待处理状态，无需恢复");
        }
        if ("2".equals(fail.getFstate())) {
            throw new RuntimeException("台账已指派，不支持直接回待处理（可继续指派或跳过）");
        }
        if (!"3".equals(fail.getFstate())) {
            throw new RuntimeException("台账当前处置态不允许恢复（FSTATE=" + fail.getFstate() + "）");
        }
        if (PerfEtaskReconcileService.SYSTEM_HANDLER.equals(fail.getHandlerkey())) {
            throw new RuntimeException("系统自动跳过台账不支持人工恢复；请调整名单或单元配置，由对账引擎自动处置");
        }
        PerfCycle cycle = requireOperableCycle(fail);
        requireOpenWindow(cycle, fail.getUnitid());
        ConfSnapshot snapshot = snapshotParser.parse(cycle);
        Scheme.Unit unit = requireUnit(snapshot, fail.getUnitid());
        PerfSheet sheet = requireSheet(fail);

        String now = FarmTimeTool.getTimeDate14();
        String editor = currentEditor();

        List<PerfEtask> existing = perfEtaskMapper.listByKeys(cycle.getId(),
                List.of(SheetUnitKey.of(sheet.getId(), unit.getId())));
        List<String> placeholderIds = new ArrayList<>();
        for (PerfEtask t : existing) {
            if (PerfEtaskFactory.NONE_RATER.equals(t.getRaterkey()) && "3".equals(t.getTstate())) {
                placeholderIds.add(t.getId());
            }
        }
        assertAllDeleted(placeholderIds, "台账恢复");

        //SQL 期望态再带一层 HANDLERKEY<>'SYSTEM' 防御并发/直调
        int updated = perfResolveFailMapper.reviveManualSkip(fail.getId(), now, editor);
        if (updated == 0) {
            throw new RuntimeException("台账状态已变化，请刷新后重试（并发处置冲突或系统行不可恢复）");
        }

        PerfFailHandleResult result = new PerfFailHandleResult();
        result.setFailId(fail.getId());
        result.setFstate("1");
        result.setEtaskRemoved(placeholderIds.size());

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("fail_id", fail.getId());
        after.put("sheet_id", sheet.getId());
        after.put("unit_id", unit.getId());
        after.put("placeholder_removed", placeholderIds.size());
        perfAuditService.append("CYCLE", cycle.getId(), "FAIL_REVIVE", null, after, null);
        return result;
    }

    /*--------------------------------- 装载/门禁 ---------------------------------*/

    /**
     * S1 守卫 DELETE 行数对账：deleteByIds 带 TSTATE IN('1','3') SQL 守卫，
     * 少删=快照后任务并发提交/关闭，按并发冲突整笔回滚，杜绝已交任务被无声物理删除。
     */
    private void assertAllDeleted(List<String> expected, String scene) {
        if (expected == null || expected.isEmpty()) {
            return;
        }
        int deleted = perfEtaskMapper.deleteByIds(expected);
        if (deleted != expected.size()) {
            throw new RuntimeException("评价任务状态在" + scene + "期间发生变化（可能已提交），请刷新后重试（预期删除 "
                    + expected.size() + " 个，实际 " + deleted + " 个）");
        }
    }

    private PerfResolveFail requireFail(String failId) {
        if (failId == null || failId.isBlank()) {
            throw new RuntimeException("台账 ID 不能为空");
        }
        PerfResolveFail fail = perfResolveFailDao.findById(failId.trim());
        if (fail == null || !"1".equals(fail.getState())) {
            throw new RuntimeException("失败台账不存在或已删除");
        }
        return fail;
    }

    private PerfCycle requireOperableCycle(PerfResolveFail fail) {
        PerfCycle cycle = perfCycleDao.lockById(fail.getCycleid());
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!Set.of("2", "3", "4").contains(cycle.getCstate())) {
            throw new RuntimeException("评价已收口，失败台账旧处置入口已关闭");
        }
        return cycle;
    }

    /** F2c-2：台账处置门禁按评价人单元窗（fail 自带 unitid）；P8-3 起返回窗口供补派事件取 winend */
    private PerfCycleWindow requireOpenWindow(PerfCycle cycle, String unitId) {
        PerfCycleWindow window = perfCycleWindowMapper.findOpenWindow(cycle.getId(), unitId);
        if (window == null) {
            throw new RuntimeException("该评价人单元窗口未处于开窗中：待开窗由开窗执行统一物化，已关窗定格不可再处置");
        }
        return window;
    }

    private Scheme.Unit requireUnit(ConfSnapshot snapshot, String unitId) {
        if (snapshot.getUnits() != null) {
            for (Scheme.Unit u : snapshot.getUnits()) {
                if (unitId.equals(u.getId())) {
                    return u;
                }
            }
        }
        throw new RuntimeException("评价人单元在周期结构快照中不存在，不能处置");
    }

    /** P8-3：按单元的 groupId 从快照查组名，查不到回退 groupId（与扫描器 nameOrId 同口径） */
    private String resolveGroupName(ConfSnapshot snapshot, Scheme.Unit unit) {
        if (snapshot.getGroups() != null && unit.getGroupId() != null) {
            for (Scheme.Group g : snapshot.getGroups()) {
                if (unit.getGroupId().equals(g.getId())) {
                    return g.getName();
                }
            }
        }
        return unit.getGroupId();
    }

    private PerfSheet requireSheet(PerfResolveFail fail) {
        PerfSheet sheet = perfSheetDao.findById(fail.getSheetid());
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("台账关联的考核表不存在或已移除");
        }
        return sheet;
    }

    /** 入规一：去空白、去重保序；前端传空数组/纯空白由调用方按业务报错 */
    private static List<String> normalizeKeys(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String key : raw) {
            if (key != null && !key.isBlank() && seen.add(key.trim())) {
                out.add(key.trim());
            }
        }
        return out;
    }

    /** loginname 归一：上下文缺失时落 NONE 哨兵，与开窗/建窗同口径 */
    private static String currentEditor() {
        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();
        return currentUser == null || currentUser.getLoginname() == null
                || currentUser.getLoginname().isBlank()
                ? "NONE" : currentUser.getLoginname();
    }
}
