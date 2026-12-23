package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.utils.FarmEmojiUtils;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfRaterListDao;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.OrgTreeCode;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.domain.PersonProfile;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.rater.RaterAvoidDto;
import org.farm2.perf.dto.rater.RaterMatch;
import org.farm2.perf.dto.rater.RaterPickResult;
import org.farm2.perf.dto.rater.RaterStateDto;
import org.farm2.perf.dto.rater.RaterTemplateDto;
import org.farm2.perf.dto.rater.RaterTemplateResult;
import org.farm2.perf.dto.rater.ReconcileSummary;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfRaterPickServiceInter;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 360 圈定工作台服务实现（F2b-1，详设 §6.3）。
 *
 * <p>名单态状态机：1 候选 ↔ 2 选中（仅 HR 圈定档 PICKMODE=2）→ 3 回避（必填原因，两档通用）；
 * 系统未中签行（LSTATE=3 且 AUDITKEY=NONE）只读；撤销回避统一回 1，不恢复历史中签态
 * （直发档态 1=待发卷，非回避即入选发卷，回 1 不影响发卷，见 ResolveContext.selectedOf）。
 * 写操作三闸：周期可运维（CSTATE 2~6）+ 组未冻结（任一引用评价组关窗即整组冻结）+ 状态机逐行硬校。
 * 分页查询的增强筛选与「选中全部匹配项」共用同一谓词包，保证批量作用域与界面所见一致。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfRaterPickServiceImpl implements PerfRaterPickServiceInter {

    /** 批量 UPDATE 单批上限（同仓 IN 查询 500 纪律） */
    private static final int BATCH = 500;
    private static final int REASON_MAX = 512;
    /** 账号状态特殊码：不在启用账号全集=停用/删除/接口账号 */
    public static final String STATUS_DISABLED = "X";
    private static final String SYSTEM_AUDITOR = "NONE";
    private static final Set<String> OPERABLE_CSTATE = Set.of("2", "3", "4");

    private final PerfRaterListDao perfRaterListDao;
    private final PerfCycleDao perfCycleDao;
    private final PerfCycleWindowMapper perfCycleWindowMapper;
    private final PerfSheetDao perfSheetDao;
    private final PerfScopeMapper scopeMapper;
    private final HrEmpStatusClassifier hrStatusClassifier;
    private final PerfAuditServiceInter perfAuditService;
    private final PerfEtaskReconcileService etaskReconcileService;

    public PerfRaterPickServiceImpl(PerfRaterListDao perfRaterListDao,
                                    PerfCycleDao perfCycleDao,
                                    PerfCycleWindowMapper perfCycleWindowMapper,
                                    PerfSheetDao perfSheetDao,
                                    PerfScopeMapper scopeMapper,
                                    HrEmpStatusClassifier hrStatusClassifier,
                                    PerfAuditServiceInter perfAuditService,
                                    PerfEtaskReconcileService etaskReconcileService) {
        this.perfRaterListDao = perfRaterListDao;
        this.perfCycleDao = perfCycleDao;
        this.perfCycleWindowMapper = perfCycleWindowMapper;
        this.perfSheetDao = perfSheetDao;
        this.scopeMapper = scopeMapper;
        this.hrStatusClassifier = hrStatusClassifier;
        this.perfAuditService = perfAuditService;
        this.etaskReconcileService = etaskReconcileService;
    }

    /*--------------------------------- 查询 ---------------------------------*/

    @Override
    public DataResult queryRaterPage(RaterMatch match, Integer page, Integer pageSize) {
        if (match == null || isBlank(match.getCycleid())) {
            throw new RuntimeException("周期不能为空");
        }
        String cycleId = match.getCycleid().trim();
        String groupId = blankToNull(match.getGroupid());
        if (groupId == null) {
            throw new RuntimeException("360 评价人组不能为空");
        }
        ConfSnapshot snapshot = parseSnapshot(requireCycle(cycleId));
        ConfSnapshot.RaterGroup cfg = groupConfig(snapshot, groupId);

        DataQuery query = DataQuery.getInstance();
        query.addRule(new SqlRule(" and A.CYCLEID = ?", cycleId));
        query.addRule(new SqlRule(" and A.RATERGROUPID = ?", groupId));
        if (!isBlank(match.getSheetid())) {
            query.addRule(new SqlRule(" and A.SHEETID = ?", match.getSheetid().trim()));
        }
        if (!isBlank(match.getLstate())) {
            query.addRule(new SqlRule(" and A.LSTATE = ?", match.getLstate().trim()));
        }
        if (!isBlank(match.getKeyword())) {
            String kw = "%" + match.getKeyword().trim() + "%";
            query.addRule(new SqlRule(" and (A.CANDNAME like ? or A.CANDIDATEKEY like ? or B.OBJNAME like ?)",
                    kw, kw, kw));
        }
        if (!isBlank(match.getAuditsource())) {
            if ("system".equals(match.getAuditsource().trim())) {
                query.addRule(new SqlRule(" and A.AUDITKEY = 'NONE'"));
            } else if ("manual".equals(match.getAuditsource().trim())) {
                query.addRule(new SqlRule(" and A.AUDITKEY <> 'NONE'"));
            }
        }
        if (!isBlank(match.getAuditkey())) {
            query.addRule(new SqlRule(" and A.AUDITKEY = ?", match.getAuditkey().trim()));
        }

        //组内全量行：增强筛选的集合收窄基准 + 不足警示判定（规模=被评人×候选，常规千行内）
        List<PerfRaterList> groupRows = perfRaterListDao.listByCycleGroup(cycleId, groupId);
        //HR 分类快照单次加载，筛选集合与当页富化共用，避免一请求内重复全量查询
        HrEmpStatusClassifier.Snapshot hrSnap = hrStatusClassifier.load();
        PredicateBundle bundle = buildBundle(match, groupRows, cfg, cycleId, hrSnap);
        bundle.applySqlRules(query);
        if (page != null && page > 0) {
            query.setPage(page);
        }
        if (pageSize != null && pageSize > 0) {
            query.setPageSize(pageSize);
        }
        //按被评人聚组（同 SHEETID 连续），组内保持启动冻结顺序；组间=考核表启动先后，可预期不依赖中文排序规则。
        //注意：addDefaultSort 是单值字段会互相覆盖，多字段排序必须走 addSort 列表（PerfGroupDao 先例）
        query.addSort(new DBSort("A.SHEETID", DBSort.SORT_TYPE.ASC));
        query.addSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.ASC));

        DataResult result = perfRaterListDao.queryRaterRows(query);
        enrichRows(result, hrSnap);
        return result;
    }

    /*--------------------------------- 状态机写操作 ---------------------------------*/

    @Transactional
    @Override
    public RaterPickResult changeState(RaterStateDto dto) {
        if (dto == null || isBlank(dto.getCycleid()) || isBlank(dto.getRatergroupid())) {
            throw new RuntimeException("周期与 360 组不能为空");
        }
        String target = dto.getTarget() == null ? "" : dto.getTarget().trim();
        if (!"1".equals(target) && !"2".equals(target)) {
            throw new RuntimeException("目标名单态非法（仅支持 1 候选 / 2 选中）");
        }
        PerfCycle cycle = requireOperableCycle(dto.getCycleid());
        ConfSnapshot snapshot = parseSnapshot(cycle);
        String groupId = dto.getRatergroupid().trim();
        ConfSnapshot.RaterGroup cfg = groupConfig(snapshot, groupId);
        assertGroupNotFrozen(snapshot, cycle.getId(), groupId);

        List<PerfRaterList> rows = resolveTargetRows(dto.getMode(), dto.getIds(), dto.getMatch(),
                cycle.getId(), groupId);
        boolean pickMode2 = "2".equals(cfg.getPickMode());
        List<String> changeIds = new ArrayList<>();
        List<PerfRaterList> changed = new ArrayList<>();
        List<String> rejects = new ArrayList<>();
        for (PerfRaterList r : rows) {
            String from = r.getLstate();
            if (isSystemAvoid(r)) {
                //系统随机未中签行只读（两档通用前置硬闸，防人工捞回变相加人）
                throw new RuntimeException("系统随机未中签行为只读，不能人工圈定/撤销：" + r.getCandname());
            }
            if ("2".equals(target)) {
                if (!pickMode2) {
                    throw new RuntimeException("直接发卷组的中签结果由系统定格，不支持人工圈入；"
                            + "如需排除评价人请使用回避");
                }
                if ("2".equals(from)) {
                    continue; //幂等跳过
                }
                if ("3".equals(from)) {
                    rejects.add(r.getCandname());
                    continue;
                }
                accept(changeIds, changed, r, target);
            } else {
                if ("1".equals(from)) {
                    continue; //幂等跳过
                }
                if ("2".equals(from) && !pickMode2) {
                    throw new RuntimeException("直接发卷组的中签结果由系统定格，不能人工取消；"
                            + "如需排除评价人请使用回避");
                }
                accept(changeIds, changed, r, target);
            }
        }
        if (!rejects.isEmpty()) {
            throw new RuntimeException("以下行需先撤销回避再圈定：" + String.join("、", rejects));
        }
        if (changeIds.isEmpty()) {
            return new RaterPickResult(0, new ReconcileSummary());
        }
        String now = FarmTimeTool.getTimeDate14();
        String editor = currentEditor();
        for (List<String> batch : partition(changeIds)) {
            perfRaterListDao.updateStateByIds(batch, target, null, editor, now);
        }
        for (PerfRaterList r : changed) {
            auditRow(r, "RATER_PICK", r.getLstate(), target, null, editor);
        }
        //F2b-2：仅对本次变更涉及的考核表，在开窗中评价组内联动任务对账
        ReconcileSummary reconcile = etaskReconcileService.reconcileRaterGroup(cycle, snapshot,
                groupId, distinctSheetIds(changed), editor);
        return new RaterPickResult(changed.size(), reconcile);
    }

    @Transactional
    @Override
    public RaterPickResult avoid(RaterAvoidDto dto) {
        if (dto == null || isBlank(dto.getCycleid()) || isBlank(dto.getRatergroupid())) {
            throw new RuntimeException("周期与 360 组不能为空");
        }
        String reason = dto.getReason() == null ? "" : dto.getReason().trim();
        if (reason.isEmpty()) {
            throw new RuntimeException("回避原因必填");
        }
        if (reason.length() > REASON_MAX) {
            throw new RuntimeException("回避原因不能超过 " + REASON_MAX + " 字");
        }
        //emojiHandle 是反射 bean 字段版，String 入参无效；自由文本走 removeEmoji（同库 emoji 纪律）
        reason = FarmEmojiUtils.removeEmoji(reason);
        PerfCycle cycle = requireOperableCycle(dto.getCycleid());
        ConfSnapshot snapshot = parseSnapshot(cycle);
        String groupId = dto.getRatergroupid().trim();
        groupConfig(snapshot, groupId);
        assertGroupNotFrozen(snapshot, cycle.getId(), groupId);

        List<PerfRaterList> rows = resolveTargetRows(dto.getMode(), dto.getIds(), dto.getMatch(),
                cycle.getId(), groupId);
        List<String> changeIds = new ArrayList<>();
        List<PerfRaterList> changed = new ArrayList<>();
        List<String> rejects = new ArrayList<>();
        for (PerfRaterList r : rows) {
            if (isSystemAvoid(r)) {
                rejects.add(r.getCandname());
                continue;
            }
            if ("3".equals(r.getLstate()) && reason.equals(r.getReason())) {
                continue; //同因幂等
            }
            accept(changeIds, changed, r, "3");
        }
        if (!rejects.isEmpty()) {
            throw new RuntimeException("系统随机未中签行为只读，不能人工回避/撤销：" + String.join("、", rejects));
        }
        if (changeIds.isEmpty()) {
            return new RaterPickResult(0, new ReconcileSummary());
        }
        String now = FarmTimeTool.getTimeDate14();
        String editor = currentEditor();
        for (List<String> batch : partition(changeIds)) {
            perfRaterListDao.updateStateByIds(batch, "3", reason, editor, now);
        }
        for (PerfRaterList r : changed) {
            auditRow(r, "RATER_AVOID", r.getLstate(), "3", reason, editor);
        }
        //F2b-2：回避可能触发 FAILSAFE 跳过/转人工，同事务联动任务与台账
        ReconcileSummary reconcile = etaskReconcileService.reconcileRaterGroup(cycle, snapshot,
                groupId, distinctSheetIds(changed), editor);
        return new RaterPickResult(changed.size(), reconcile);
    }

    /*--------------------------------- 圈定模板 ---------------------------------*/

    @Override
    public RaterTemplateResult previewTemplate(RaterTemplateDto dto) {
        //预览只读：周期存在即可，不做可运维/冻结闸，让管理员随时可评估影响
        PerfCycle cycle = requireCycle(dto.getCycleid());
        return alignTemplate(dto, parseSnapshot(cycle));
    }

    @Transactional
    @Override
    public RaterTemplateResult applyTemplate(RaterTemplateDto dto) {
        PerfCycle cycle = requireOperableCycle(dto.getCycleid());
        ConfSnapshot snapshot = parseSnapshot(cycle);
        assertGroupNotFrozen(snapshot, cycle.getId(), dto.getRatergroupid().trim());
        RaterTemplateResult result = alignTemplate(dto, snapshot);

        String now = FarmTimeTool.getTimeDate14();
        String editor = currentEditor();
        List<PerfRaterList> all = perfRaterListDao.listByCycleGroup(cycle.getId(), dto.getRatergroupid().trim());
        List<String> pickIds = new ArrayList<>();
        List<String> unpickIds = new ArrayList<>();
        List<PerfRaterList> pickRows = new ArrayList<>();
        List<PerfRaterList> unpickRows = new ArrayList<>();
        //以对齐算法同口径归集实际变更行（保证计数与落库严格一致）
        collectTemplateChanges(dto, all, pickIds, unpickIds, pickRows, unpickRows);
        for (List<String> batch : partition(pickIds)) {
            perfRaterListDao.updateStateByIds(batch, "2", null, editor, now);
        }
        for (List<String> batch : partition(unpickIds)) {
            perfRaterListDao.updateStateByIds(batch, "1", null, editor, now);
        }
        String sourceName = sheetName(cycle.getId(), dto.getSourcesheetid());
        for (PerfRaterList r : pickRows) {
            auditRow(r, "RATER_TEMPLATE", r.getLstate(), "2",
                    "圈定模板对齐（源被评人：" + sourceName + "）", editor);
        }
        for (PerfRaterList r : unpickRows) {
            auditRow(r, "RATER_TEMPLATE", r.getLstate(), "1",
                    "圈定模板对齐（源被评人：" + sourceName + "）", editor);
        }
        //F2b-2：零变更短路不空跑对账；有变更才按涉及考核表联动任务
        if (!pickRows.isEmpty() || !unpickRows.isEmpty()) {
            List<PerfRaterList> allChanged = new ArrayList<>(pickRows.size() + unpickRows.size());
            allChanged.addAll(pickRows);
            allChanged.addAll(unpickRows);
            ReconcileSummary reconcile = etaskReconcileService.reconcileRaterGroup(cycle, snapshot,
                    dto.getRatergroupid().trim(), distinctSheetIds(allChanged), editor);
            result.setReconcile(reconcile);
        }
        return result;
    }

    /*--------------------------------- 模板核心（预览/执行共用） ---------------------------------*/

    private RaterTemplateResult alignTemplate(RaterTemplateDto dto, ConfSnapshot snapshot) {
        if (dto == null || isBlank(dto.getCycleid()) || isBlank(dto.getRatergroupid())) {
            throw new RuntimeException("周期与 360 组不能为空");
        }
        String groupId = dto.getRatergroupid().trim();
        ConfSnapshot.RaterGroup cfg = groupConfig(snapshot, groupId);
        if (!"2".equals(cfg.getPickMode())) {
            throw new RuntimeException("圈定模板仅 HR 圈定档（PICKMODE=2）可用，直接发卷组不支持");
        }
        if (isBlank(dto.getSourcesheetid())) {
            throw new RuntimeException("模板来源被评人不能为空");
        }
        if (dto.getTargetsheetids() == null || dto.getTargetsheetids().isEmpty()) {
            throw new RuntimeException("请至少选择一个目标被评人");
        }
        String cycleId = dto.getCycleid().trim();
        PerfSheet source = perfSheetDao.findById(dto.getSourcesheetid().trim());
        if (source == null || !"1".equals(source.getState()) || !cycleId.equals(source.getCycleid())) {
            throw new RuntimeException("模板来源考核表不存在或不属于当前周期");
        }
        Set<String> targetIds = new LinkedHashSet<>(dto.getTargetsheetids());
        targetIds.remove(source.getId()); //源表不重复对齐
        Map<String, PerfSheet> sheetMap = new LinkedHashMap<>();
        for (PerfSheet s : perfSheetDao.listByCycle(cycleId)) {
            sheetMap.put(s.getId(), s);
        }
        for (String tid : targetIds) {
            PerfSheet s = sheetMap.get(tid);
            if (s == null || !"1".equals(s.getState())) {
                throw new RuntimeException("目标考核表不存在或已移除：" + tid);
            }
        }

        List<PerfRaterList> all = perfRaterListDao.listByCycleGroup(cycleId, groupId);
        //模板=源表选中集合（只带圈选不带回避）
        Set<String> templateKeys = all.stream()
                .filter(r -> source.getId().equals(r.getSheetid()) && "2".equals(r.getLstate()))
                .map(PerfRaterList::getCandidatekey)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        RaterTemplateResult result = new RaterTemplateResult();
        result.setSourceSheetId(source.getId());
        result.setSourcePickCount(templateKeys.size());
        Map<String, List<PerfRaterList>> bySheet = all.stream()
                .filter(r -> targetIds.contains(r.getSheetid()))
                .collect(Collectors.groupingBy(PerfRaterList::getSheetid, LinkedHashMap::new, Collectors.toList()));
        int pick = 0;
        int unpick = 0;
        int skipped = 0;
        for (String tid : targetIds) {
            PerfSheet target = sheetMap.get(tid);
            RaterTemplateResult.SheetDelta delta = new RaterTemplateResult.SheetDelta();
            delta.setSheetid(tid);
            delta.setObjname(target.getObjname());
            for (PerfRaterList r : bySheet.getOrDefault(tid, List.of())) {
                if ("3".equals(r.getLstate())) {
                    skipped++;
                    delta.setSkipped(delta.getSkipped() + 1);
                    continue; //回避行一律不动
                }
                boolean inTemplate = templateKeys.contains(r.getCandidatekey());
                if (inTemplate && "1".equals(r.getLstate())) {
                    pick++;
                    delta.setPick(delta.getPick() + 1);
                } else if (!inTemplate && "2".equals(r.getLstate())) {
                    unpick++;
                    delta.setUnpick(delta.getUnpick() + 1);
                }
            }
            result.getDetails().add(delta);
        }
        result.setTargetCount(result.getDetails().size());
        result.setPickRows(pick);
        result.setUnpickRows(unpick);
        result.setSkippedAvoidRows(skipped);
        return result;
    }

    /** 执行期按与预览同口径归集实际变更行（避免两处算法漂移） */
    private void collectTemplateChanges(RaterTemplateDto dto, List<PerfRaterList> all,
                                        List<String> pickIds, List<String> unpickIds,
                                        List<PerfRaterList> pickRows, List<PerfRaterList> unpickRows) {
        PerfSheet source = perfSheetDao.findById(dto.getSourcesheetid().trim());
        Set<String> templateKeys = all.stream()
                .filter(r -> source.getId().equals(r.getSheetid()) && "2".equals(r.getLstate()))
                .map(PerfRaterList::getCandidatekey)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> targetIds = new LinkedHashSet<>(dto.getTargetsheetids());
        targetIds.remove(source.getId());
        for (PerfRaterList r : all) {
            if (!targetIds.contains(r.getSheetid()) || "3".equals(r.getLstate())) {
                continue;
            }
            if (templateKeys.contains(r.getCandidatekey()) && "1".equals(r.getLstate())) {
                pickIds.add(r.getId());
                pickRows.add(r);
            } else if (!templateKeys.contains(r.getCandidatekey()) && "2".equals(r.getLstate())) {
                unpickIds.add(r.getId());
                unpickRows.add(r);
            }
        }
    }

    /*--------------------------------- 谓词包（SQL 规则与内存过滤单点） ---------------------------------*/

    private PredicateBundle buildBundle(RaterMatch match, List<PerfRaterList> groupRows,
                                        ConfSnapshot.RaterGroup cfg, String cycleId,
                                        HrEmpStatusClassifier.Snapshot hrSnap) {
        PredicateBundle bundle = new PredicateBundle();
        bundle.sheetid = blankToNull(match.getSheetid());
        bundle.lstate = blankToNull(match.getLstate());
        bundle.keyword = isBlank(match.getKeyword()) ? null : match.getKeyword().trim();
        bundle.auditsource = blankToNull(match.getAuditsource());
        bundle.auditkey = blankToNull(match.getAuditkey());
        if (bundle.keyword != null) {
            //内存模式的关键字还需匹配被评人名（SQL 侧联表 B.OBJNAME）
            bundle.objNameBySheet = new LinkedHashMap<>();
            for (PerfSheet s : perfSheetDao.listByCycle(cycleId)) {
                bundle.objNameBySheet.put(s.getId(), s.getObjname());
            }
        }

        Set<String> groupKeys = groupRows.stream().map(PerfRaterList::getCandidatekey)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        bundle.candidateKeys = groupKeys;

        //账号状态：分类器快照求常规码集合，X=组内候选减去启用全集
        List<String> statuses = match.getHrstatuses() == null ? List.of()
                : match.getHrstatuses().stream().filter(s -> !isBlank(s)).map(String::trim).toList();
        if (!statuses.isEmpty()) {
            Set<String> matched = new LinkedHashSet<>();
            Set<String> regularCodes = statuses.stream()
                    .filter(c -> !STATUS_DISABLED.equals(c)).collect(Collectors.toCollection(LinkedHashSet::new));
            if (!regularCodes.isEmpty()) {
                matched.addAll(hrSnap.userkeysByStatuses(regularCodes));
            }
            if (statuses.contains(STATUS_DISABLED)) {
                Set<String> disabled = new LinkedHashSet<>(groupKeys);
                disabled.removeAll(hrSnap.universe());
                matched.addAll(disabled);
            }
            bundle.statusMatched = new LinkedHashSet<>();
            for (String k : groupKeys) {
                if (matched.contains(k)) {
                    bundle.statusMatched.add(k);
                }
            }
        }

        //机构：ID → treecode 子树 → 在任岗人员（主兼岗全含），同样按组内候选收窄
        if (!isBlank(match.getOrgid())) {
            List<OrgTreeCode> orgs = scopeMapper.findOrgTreeCodes(List.of(match.getOrgid().trim()));
            if (orgs.isEmpty()) {
                bundle.orgMatched = Set.of();
            } else {
                Set<String> inOrg = new LinkedHashSet<>(scopeMapper.findUsersByOrgTreeCodes(
                        orgs.stream().map(OrgTreeCode::getTreecode).toList()));
                bundle.orgMatched = groupKeys.stream().filter(inOrg::contains)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
            }
        }

        //不足警示：组内按被评人统计选中数，低于最少有效票 M 的考核表集合
        if (Boolean.TRUE.equals(match.getUnderMin()) && cfg != null && cfg.getMinVotes() != null) {
            Map<String, Long> pickedBySheet = groupRows.stream()
                    .filter(r -> "2".equals(r.getLstate()))
                    .collect(Collectors.groupingBy(PerfRaterList::getSheetid, LinkedHashMap::new, Collectors.counting()));
            Set<String> sheetIds = groupRows.stream().map(PerfRaterList::getSheetid)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            bundle.underMinSheets = sheetIds.stream()
                    .filter(sid -> pickedBySheet.getOrDefault(sid, 0L) < cfg.getMinVotes())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
        return bundle;
    }

    /** 谓词包：同一预计算集合同时产出 SQL 规则（分页）与内存判定（全选匹配模式） */
    private static class PredicateBundle {
        private Set<String> candidateKeys = Set.of();
        private Set<String> statusMatched;
        private Set<String> orgMatched;
        private Set<String> underMinSheets;
        private Map<String, String> objNameBySheet;
        private String sheetid;
        private String lstate;
        private String keyword;
        private String auditsource;
        private String auditkey;

        void applySqlRules(DataQuery query) {
            if (sheetid != null) {
                query.addRule(new SqlRule(" and A.SHEETID = ?", sheetid));
            }
            if (lstate != null) {
                query.addRule(new SqlRule(" and A.LSTATE = ?", lstate));
            }
            if (auditsource != null) {
                if ("system".equals(auditsource)) {
                    query.addRule(new SqlRule(" and A.AUDITKEY = 'NONE'"));
                } else if ("manual".equals(auditsource)) {
                    query.addRule(new SqlRule(" and A.AUDITKEY <> 'NONE'"));
                }
            }
            if (auditkey != null) {
                query.addRule(new SqlRule(" and A.AUDITKEY = ?", auditkey));
            }
            addInRule(query, "A.CANDIDATEKEY", statusMatched);
            addInRule(query, "A.CANDIDATEKEY", orgMatched);
            addInRule(query, "A.SHEETID", underMinSheets);
        }

        boolean test(PerfRaterList r) {
            if (sheetid != null && !sheetid.equals(r.getSheetid())) {
                return false;
            }
            if (lstate != null && !lstate.equals(r.getLstate())) {
                return false;
            }
            if (auditsource != null) {
                boolean system = SYSTEM_AUDITOR.equals(r.getAuditkey());
                if ("system".equals(auditsource) != system) {
                    return false;
                }
            }
            if (auditkey != null && !auditkey.equals(r.getAuditkey())) {
                return false;
            }
            if (statusMatched != null && !statusMatched.contains(r.getCandidatekey())) {
                return false;
            }
            if (orgMatched != null && !orgMatched.contains(r.getCandidatekey())) {
                return false;
            }
            if (underMinSheets != null && !underMinSheets.contains(r.getSheetid())) {
                return false;
            }
            if (keyword != null) {
                String kw = keyword.toLowerCase();
                String objName = objNameBySheet == null ? null : objNameBySheet.get(r.getSheetid());
                boolean hit = contains(r.getCandname(), kw) || contains(r.getCandidatekey(), kw)
                        || contains(objName, kw);
                if (!hit) {
                    return false;
                }
            }
            return true;
        }

        private static boolean contains(String v, String kw) {
            return v != null && v.toLowerCase().contains(kw);
        }

        /** 集合=null 表示该维度不限制；空集合=限制且无命中，落恒假条件 */
        private static void addInRule(DataQuery query, String column, Set<String> keys) {
            if (keys == null) {
                return;
            }
            if (keys.isEmpty()) {
                query.addRule(new SqlRule(" and 1 = 0"));
                return;
            }
            String placeholders = String.join(",", Collections.nCopies(keys.size(), "?"));
            //SqlRule 仅支持 String 可变参/List<String> 两构造器，集合走 List 版
            query.addRule(new SqlRule(" and " + column + " IN (" + placeholders + ")",
                    new ArrayList<>(keys)));
        }
    }

    /*--------------------------------- 当页富化 ---------------------------------*/

    private void enrichRows(DataResult result, HrEmpStatusClassifier.Snapshot snap) {
        List<Map<String, Object>> rows = result.getData();
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Set<String> keys = rows.stream()
                .map(r -> String.valueOf(r.get("CANDIDATEKEY")))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, PersonProfile> profileMap = new LinkedHashMap<>();
        for (List<String> batch : partition(new ArrayList<>(keys))) {
            for (PersonProfile p : scopeMapper.findPersonProfiles(batch)) {
                profileMap.putIfAbsent(p.getUserkey(), p); //多主岗取 SQL 序首条
            }
        }
        for (Map<String, Object> row : rows) {
            String key = String.valueOf(row.get("CANDIDATEKEY"));
            String status = snap.statusCodes().get(key);
            if (status == null) {
                row.put("HRSTATUS", STATUS_DISABLED);
                row.put("HRSTATUSNAME", "停用/异常");
            } else {
                row.put("HRSTATUS", status);
                row.put("HRSTATUSNAME", hrStatusName(status));
            }
            PersonProfile p = profileMap.get(key);
            row.put("ORGNAME", p == null ? null : p.getOrgname());
            row.put("POSTNAME", p == null ? null : p.getPostname());
        }
    }

    private static String hrStatusName(String code) {
        return switch (code) {
            case "0" -> "未入职";
            case "1" -> "试用";
            case "2" -> "正式";
            case "3" -> "离职";
            case "4" -> "退休";
            default -> code;
        };
    }

    /*--------------------------------- 公共校验/工具 ---------------------------------*/

    /**
     * 全选匹配/页内勾选统一解析：组内全量行内存过滤，ids 模式顺带强校验归属（防跨组篡改）。
     */
    private List<PerfRaterList> resolveTargetRows(String mode, List<String> ids, RaterMatch match,
                                                  String cycleId, String groupId) {
        List<PerfRaterList> all = perfRaterListDao.listByCycleGroup(cycleId, groupId);
        if ("match".equalsIgnoreCase(mode)) {
            if (match == null) {
                throw new RuntimeException("全选匹配模式缺少筛选条件");
            }
            ConfSnapshot.RaterGroup cfg = groupConfig(parseSnapshot(requireCycle(cycleId)), groupId);
            PredicateBundle bundle = buildBundle(match, all, cfg, cycleId, hrStatusClassifier.load());
            return all.stream().filter(bundle::test).toList();
        }
        //默认 ids 模式
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("请先勾选要操作的名单行");
        }
        Set<String> want = new LinkedHashSet<>(ids);
        List<PerfRaterList> hit = all.stream().filter(r -> want.contains(r.getId())).toList();
        if (hit.size() != want.size()) {
            throw new RuntimeException("部分名单行不存在或不属于当前 360 组，拒绝操作");
        }
        return hit;
    }

    private void accept(List<String> changeIds, List<PerfRaterList> changed,
                        PerfRaterList r, String target) {
        changeIds.add(r.getId());
        changed.add(r);
    }

    /** 本次名单变更涉及的考核表 ID（去重保序）；对账作用域收敛到这些表，不全周期 fan-out */
    private List<String> distinctSheetIds(List<PerfRaterList> changed) {
        return changed.stream().map(PerfRaterList::getSheetid)
                .distinct().collect(Collectors.toList());
    }

    private static boolean isSystemAvoid(PerfRaterList r) {
        return "3".equals(r.getLstate()) && SYSTEM_AUDITOR.equals(r.getAuditkey());
    }

    private void auditRow(PerfRaterList r, String action, String from, String to,
                          String reason, String editor) {
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("candidatekey", r.getCandidatekey());
        before.put("candname", r.getCandname());
        before.put("lstate", from);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("lstate", to);
        after.put("auditkey", editor);
        perfAuditService.append("SHEET", r.getSheetid(), action, before, after, reason);
    }

    private PerfCycle requireCycle(String cycleId) {
        if (isBlank(cycleId)) {
            throw new RuntimeException("周期不能为空");
        }
        PerfCycle cycle = perfCycleDao.findById(cycleId.trim());
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        return cycle;
    }

    private PerfCycle requireOperableCycle(String cycleId) {
        if (isBlank(cycleId)) {
            throw new RuntimeException("周期不能为空");
        }
        PerfCycle cycle = perfCycleDao.lockById(cycleId.trim());
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!OPERABLE_CSTATE.contains(cycle.getCstate())) {
            throw new RuntimeException("周期当前状态不允许调整名单（当前状态码 " + cycle.getCstate() + "）");
        }
        return cycle;
    }

    private ConfSnapshot parseSnapshot(PerfCycle cycle) {
        if (cycle.getConfjson() == null || cycle.getConfjson().isBlank()) {
            throw new RuntimeException("周期结构快照（CONFJSON）缺失，数据异常请联系管理员");
        }
        try {
            ConfSnapshot snapshot = JSON.parseObject(cycle.getConfjson(), ConfSnapshot.class);
            if (snapshot == null) {
                throw new RuntimeException("null");
            }
            return snapshot;
        } catch (RuntimeException e) {
            throw new RuntimeException("周期结构快照（CONFJSON）解析失败，数据异常请联系管理员", e);
        }
    }

    private ConfSnapshot.RaterGroup groupConfig(ConfSnapshot snapshot, String groupId) {
        if (snapshot.getRaterGroups() != null) {
            for (ConfSnapshot.RaterGroup rg : snapshot.getRaterGroups()) {
                if (groupId.equals(rg.getId())) {
                    return rg;
                }
            }
        }
        throw new RuntimeException("360 评价人组不存在于本周期冻结快照：" + groupId);
    }

    /**
     * 冻结闸（F2c-2 单元维度，详设 19.5.6）：360 组被若干 6 型单元引用，只要任一引用单元的
     * 窗口已关（WSTATE=3），整份名单冻结。同组多 6 型单元时第一个关窗即冻结；关窗定格不留后门。
     */
    private void assertGroupNotFrozen(ConfSnapshot snapshot, String cycleId, String groupId) {
        //引用该 360 组的全部 6 型单元
        List<Scheme.Unit> refUnits = new ArrayList<>();
        if (snapshot.getUnits() != null) {
            for (Scheme.Unit u : snapshot.getUnits()) {
                if ("6".equals(u.getEvaltype())
                        && groupId.equals(PerfEvalRefUtils.raterGroupIdOf(u.getEvalref()))) {
                    refUnits.add(u);
                }
            }
        }
        //单元窗状态（unitid→wstate）
        Map<String, String> wstateByUnit = new LinkedHashMap<>();
        for (PerfCycleWindow w : perfCycleWindowMapper.listByCycle(cycleId)) {
            if (w.getUnitid() != null) {
                wstateByUnit.put(w.getUnitid(), w.getWstate());
            }
        }
        for (Scheme.Unit u : refUnits) {
            if ("3".equals(wstateByUnit.get(u.getId()))) {
                throw new RuntimeException("引用本 360 组的评价人单元【" + u.getName()
                        + "】已关窗定格，名单同步冻结；如需调整请强停后重启周期");
            }
        }
    }

    private String sheetName(String cycleId, String sheetId) {
        PerfSheet s = perfSheetDao.findById(sheetId);
        return s == null ? sheetId : s.getObjname();
    }

    private static String currentEditor() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (user == null || user.getLoginname() == null || user.getLoginname().isBlank()) {
            return SYSTEM_AUDITOR;
        }
        return user.getLoginname();
    }

    private static String blankToNull(String s) {
        return isBlank(s) ? null : s.trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static <T> List<List<T>> partition(List<T> all) {
        List<List<T>> batches = new ArrayList<>();
        for (int from = 0; from < all.size(); from += BATCH) {
            batches.add(all.subList(from, Math.min(from + BATCH, all.size())));
        }
        return batches;
    }
}
