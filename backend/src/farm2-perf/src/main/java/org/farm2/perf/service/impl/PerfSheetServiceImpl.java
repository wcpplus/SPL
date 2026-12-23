package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.utils.FarmEmojiUtils;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfCheckinMapper;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfRaterListMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.sheet.PerfSheetCoefDto;
import org.farm2.perf.dto.sheet.PerfSheetCreateDto;
import org.farm2.perf.dto.sheet.PerfSheetCreateResult;
import org.farm2.perf.dto.sheet.PerfSheetFlagDto;
import org.farm2.perf.dto.sheet.PerfSheetRemoveDto;
import org.farm2.perf.dto.rater.ReconcileSummary;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfSheetServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 考核表（花名册）维护服务（P4-F1-5，详设 §5.3）。
 *
 * <p>系数/特殊处理/个人说明/补建/移除五个维护面，全部要求周期处于可运维态（CSTATE 2~6）；
 * 移除放行 CSTATE 2~4（含评价中）且逐表零 score，模型 B（2026-11-07 拍板）：仅级联物理删本人七表，
 * 其作为评价人在他人考核表上的任务（全状态）与他人 360 名单候选行全部保留，不做跨表清理与对账；
 * 补建 360 名单仅同步开窗中（WSTATE=2）单元的引用——待开/无行归开窗全量物化、已关定格零触碰。
 * 所有操作逐对象记 SHEET 审计；系数重算接线归 F3。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfSheetServiceImpl implements PerfSheetServiceInter {

    private static final int NOTE_MAX = 512;
    /** COEF 列宽 decimal(9,4) 上限（与启动向导同把尺） */
    private static final BigDecimal COEF_MAX = new BigDecimal("99999.9999");
    /** 特殊处理原因字典标识（farm2_auth_dicentity.KEYID；Runner 启动自供给，常量收口至 PerfProcessConstants） */
    private static final String DICT_EXEMPT_TYPE = PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY;
    /**
     * 系统内置特殊处理键（不进字典、恒合法）：
     * 0=正常（引擎/SQL 语义锚点），4=其他（字典缺失时的兜底原因）。
     */
    private static final Set<String> SYSTEM_EXEMPT_TYPES = Set.of("0", "4");

    private final PerfSheetDao perfSheetDao;
    private final PerfSheetMapper perfSheetMapper;
    private final PerfCycleDao perfCycleDao;
    private final PerfCycleWindowMapper perfCycleWindowMapper;
    private final PerfRaterListMapper perfRaterListMapper;
    private final PerfResolveFailMapper perfResolveFailMapper;
    private final PerfEtaskMapper perfEtaskMapper;
    private final PerfDynitemMapper perfDynitemMapper;
    private final PerfCheckinMapper perfCheckinMapper;
    private final PerfKeyeventMapper perfKeyeventMapper;
    private final PerfScoreMapper perfScoreMapper;
    private final PerfScopeResolver scopeResolver;
    private final PerfCyclePlanner planner;
    private final PerfRuntimeWriter runtimeWriter;
    private final PerfAuditServiceInter perfAuditService;
    private final DicEntityServiceInter dicEntityService;
    private final DicTypeServiceInter dicTypeService;
    private final PerfEtaskReconcileService etaskReconcileService;
    /** F7-S3 刀5a：手动关闭考核表时补共评表定格（按 sheet 冻结，共同锁与审计在门面内闭环） */
    private final org.farm2.perf.service.PerfSharedServiceInter sharedService;

    /**
     * P8-2 特殊处理回流/花名册移除自愈的 2→3 收口（含 EXECUTION_ENTER 发射）。
     * 字段注入避免扩构造器（本类被 PerfSheetRecloseTest 等手工 new），测试经 ReflectionTestUtils 塞 mock。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private PerfCycleStageAdvancer stageAdvancer;

    public PerfSheetServiceImpl(PerfSheetDao perfSheetDao,
                                PerfSheetMapper perfSheetMapper,
                                PerfCycleDao perfCycleDao,
                                PerfCycleWindowMapper perfCycleWindowMapper,
                                PerfRaterListMapper perfRaterListMapper,
                                PerfResolveFailMapper perfResolveFailMapper,
                                PerfEtaskMapper perfEtaskMapper,
                                PerfDynitemMapper perfDynitemMapper,
                                PerfCheckinMapper perfCheckinMapper,
                                PerfKeyeventMapper perfKeyeventMapper,
                                PerfScoreMapper perfScoreMapper,
                                PerfScopeResolver scopeResolver,
                                PerfCyclePlanner planner,
                                PerfRuntimeWriter runtimeWriter,
                                PerfAuditServiceInter perfAuditService,
                                DicEntityServiceInter dicEntityService,
                                DicTypeServiceInter dicTypeService,
                                PerfEtaskReconcileService etaskReconcileService,
                                org.farm2.perf.service.PerfSharedServiceInter sharedService) {
        this.perfSheetDao = perfSheetDao;
        this.perfSheetMapper = perfSheetMapper;
        this.perfCycleDao = perfCycleDao;
        this.perfCycleWindowMapper = perfCycleWindowMapper;
        this.perfRaterListMapper = perfRaterListMapper;
        this.perfResolveFailMapper = perfResolveFailMapper;
        this.perfEtaskMapper = perfEtaskMapper;
        this.perfDynitemMapper = perfDynitemMapper;
        this.perfCheckinMapper = perfCheckinMapper;
        this.perfKeyeventMapper = perfKeyeventMapper;
        this.perfScoreMapper = perfScoreMapper;
        this.scopeResolver = scopeResolver;
        this.planner = planner;
        this.runtimeWriter = runtimeWriter;
        this.perfAuditService = perfAuditService;
        this.dicEntityService = dicEntityService;
        this.dicTypeService = dicTypeService;
        this.etaskReconcileService = etaskReconcileService;
        this.sharedService = sharedService;
    }

    /*--------------------------------- 查询 ---------------------------------*/

    @Override
    public DataResult searchSheet(DataQuery query) {
        return perfSheetDao.queryData(query);
    }

    /*--------------------------------- 系数 ---------------------------------*/

    @Transactional
    @Override
    public void editCoef(PerfSheetCoefDto dto) {
        if (dto == null || dto.getItems() == null || dto.getItems().isEmpty()) {
            throw new RuntimeException("请先勾选要调整系数的考核对象");
        }
        PerfCycle cycle = requireCycleOf(dto.getCycleid());
        for (PerfSheetCoefDto.CoefItem item : dto.getItems()) {
            PerfSheet sheet = requireSheet(item.getSheetid(), cycle.getId());
            BigDecimal coef = item.getCoef();
            if (coef == null) {
                throw new RuntimeException("「" + sheet.getObjname() + "」的系数不能为空");
            }
            if (coef.signum() < 0) {
                throw new RuntimeException("「" + sheet.getObjname() + "」的系数不能为负");
            }
            if (coef.compareTo(COEF_MAX) > 0) {
                throw new RuntimeException("「" + sheet.getObjname() + "」的系数不能超过 "
                        + COEF_MAX.toPlainString());
            }
            BigDecimal scaled = coef.setScale(4, RoundingMode.HALF_UP);
            //通用 update 跳 null 列：只带 id+coef+骨架编辑列，正好窄更新
            PerfSheet patch = new PerfSheet();
            patch.setId(sheet.getId());
            patch.setCoef(scaled);
            stampEdit(patch);
            perfSheetDao.update(patch);
            audit(sheet, "EDIT",
                    Map.of("coef", sheet.getCoef() == null ? "" : sheet.getCoef().toPlainString()),
                    Map.of("coef", scaled.toPlainString()),
                    "花名册系数调整（仅本期有效）");
        }
    }

    /*--------------------------------- 特殊处理 ---------------------------------*/

    /**
     * 特殊处理原因合法性：系统键（0 正常/4 其他）恒放行；其余须命中字典 PERF_EXEMPT_TYPE 的启用项。
     * 字典缺失/查询异常按 fail-closed 拒绝（系统键仍可用，保证字典未配置时最小兜底）。
     */
    private boolean isValidExemptType(String type) {
        if (type == null || type.isBlank()) {
            return false;
        }
        if (SYSTEM_EXEMPT_TYPES.contains(type)) {
            return true;
        }
        try {
            DicEntity entity = dicEntityService.getDicEntityByKeyId(DICT_EXEMPT_TYPE);
            if (entity == null) {
                log.warn("[花名册] 字典 {} 不存在，请联系管理员在系统管理-字典中配置", DICT_EXEMPT_TYPE);
                return false;
            }
            for (DicType item : dicTypeService.getDicTypes(DataQuery.getInstance()
                    .addRule(new DBRule("ENTITYID", entity.getId(), "="))
                    .setCount(false).setPageSizeAll())) {
                if (type.equals(item.getKeyid())) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            log.warn("[花名册] 字典 {} 校验异常，按非法处理：{}", DICT_EXEMPT_TYPE, e.getMessage());
            return false;
        }
    }

    @Transactional
    @Override
    public void setExempt(PerfSheetFlagDto dto) {
        if (dto == null || dto.getSheetid() == null || dto.getSheetid().isBlank()) {
            throw new RuntimeException("考核表不能为空");
        }
        String type = dto.getExempttype() == null ? "" : dto.getExempttype().trim();
        if (!isValidExemptType(type)) {
            throw new RuntimeException("特殊处理类型非法：仅「正常/其他」或字典 PERF_EXEMPT_TYPE 中已配置的原因可用");
        }
        PerfSheet sheet = perfSheetDao.findById(dto.getSheetid());
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在");
        }
        PerfCycle cycle = requireCycleOf(sheet.getCycleid());
        PerfSheet patch = new PerfSheet();
        patch.setId(sheet.getId());
        //非 null 表示本次是取消特殊处理且回流到待目标确认（1）态，供块外 F1b 半态自愈判断
        String backToConfirm = null;
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("exempttype", sheet.getExempttype());
        before.put("sstate", sheet.getSstate());
        Map<String, Object> after = new LinkedHashMap<>();
        if (!"0".equals(type)) {
            if (!Set.of("1", "2", "3", "4").contains(sheet.getSstate())) {
                throw new RuntimeException("「" + sheet.getObjname() + "」当前表态不允许标记特殊处理");
            }
            patch.setExempttype(type);
            patch.setSstate("9");
            after.put("exempttype", type);
            after.put("sstate", "9");
        } else {
            if ("0".equals(sheet.getExempttype()) || sheet.getExempttype() == null) {
                throw new RuntimeException("「" + sheet.getObjname() + "」未标记特殊处理，无需取消");
            }
            if (!"9".equals(sheet.getSstate())) {
                throw new RuntimeException("仅特殊处理态（9）的考核表可取消特殊处理");
            }
            //手工回流基线：周期仍在确认中→回 1 待确认，否则回 2 执行中
            String back = "2".equals(cycle.getCstate()) ? "1" : "2";
            patch.setExempttype("0");
            patch.setSstate(back);
            after.put("exempttype", "0");
            after.put("sstate", back);
            if ("1".equals(back)) {
                backToConfirm = back;
            }
        }
        stampEdit(patch);
        perfSheetDao.update(patch);
        //F2b-2：开窗后取消特殊处理（回流 2 态）补推进 2→3，避免考核表静默卡在执行中
        //（开窗只发生一次不可重入；条件 SQL 只推 2 态，回 1 态时 0 行生效，天然幂等）
        perfSheetDao.advanceToPendingEval(List.of(sheet.getId()), FarmTimeTool.getTimeDate14());
        //F1b：取消特殊处理回流 1 态时，若两签已齐（仅本人模式员工已签等半态）自愈 1→2，并尝试周期 2→3
        if (backToConfirm != null) {
            int moved = perfSheetMapper.advanceIfConfirmed(sheet.getId(), FarmTimeTool.getTimeDate14());
            if (moved > 0) {
                //P8-2 收口到 advancer，返 1 时发 EXECUTION_ENTER
                stageAdvancer.tryEnterExecutionByAllConfirmed(cycle.getId(), FarmTimeTool.getTimeDate14());
            }
        }
        audit(sheet, "EXEMPT", before, after, null);
    }

    /*--------------------------------- 个人说明 ---------------------------------*/

    @Transactional
    @Override
    public void setNote(PerfSheetFlagDto dto) {
        if (dto == null || dto.getSheetid() == null || dto.getSheetid().isBlank()) {
            throw new RuntimeException("考核表不能为空");
        }
        String note = dto.getNote() == null ? "" : dto.getNote().trim();
        if (note.length() > NOTE_MAX) {
            throw new RuntimeException("个人说明不能超过 " + NOTE_MAX + " 字");
        }
        PerfSheet sheet = perfSheetDao.findById(dto.getSheetid());
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在");
        }
        requireCycleOf(sheet.getCycleid());
        PerfSheet patch = new PerfSheet();
        patch.setId(sheet.getId());
        patch.setNote(note.isEmpty() ? null : note);
        stampEdit(patch);
        //注意：通用 update 跳 null 列——note 置空需专用 SET NULL 语句
        if (note.isEmpty()) {
            perfSheetMapper.clearNote(sheet.getId(), FarmTimeTool.getTimeDate14());
        } else {
            perfSheetDao.update(patch);
        }
        audit(sheet, "NOTE", Map.of("note", sheet.getNote() == null ? "" : sheet.getNote()),
                Map.of("note", note), null);
    }

    /*--------------------------------- 补建 ---------------------------------*/

    @Transactional
    @Override
    public PerfSheetCreateResult createSheets(PerfSheetCreateDto dto) {
        if (dto == null || dto.getCycleid() == null || dto.getCycleid().isBlank()) {
            throw new RuntimeException("周期不能为空");
        }
        PerfCycle cycle = requireCycleOf(dto.getCycleid());
        //入参清洗：去重去空白
        LinkedHashSet<String> logins = new LinkedHashSet<>();
        if (dto.getLogins() != null) {
            for (String s : dto.getLogins()) {
                if (s != null && !s.isBlank()) {
                    logins.add(s.trim());
                }
            }
        }
        if (logins.isEmpty()) {
            throw new RuntimeException("请先选择要补建的考核对象");
        }
        String exempttype = dto.getExempttype() == null || dto.getExempttype().isBlank()
                ? "1" : dto.getExempttype().trim();
        if (!isValidExemptType(exempttype)) {
            throw new RuntimeException("特殊处理类型非法：仅「正常/其他」或字典 PERF_EXEMPT_TYPE 中已配置的原因可用");
        }
        List<String> loginList = new ArrayList<>(logins);
        //启用账号闸（与启动加人同口径：停用/删除/接口账号拒绝）
        List<String> enabled = new ArrayList<>(scopeResolver.enabledOnly(loginList));
        List<String> rejected = new ArrayList<>(loginList);
        rejected.removeAll(enabled);
        if (!rejected.isEmpty()) {
            throw new RuntimeException("补建名单中存在停用、删除、接口类或不存在的账号:" + String.join("、", rejected));
        }
        //周期内查重（先给友好文案；并发窗口由 uk 兜底分流，审查 M1）
        List<String> existing = perfSheetMapper.findObjkeysByCycle(cycle.getId(), loginList);
        if (!existing.isEmpty()) {
            throw new RuntimeException("以下人员已在本周期花名册中:" + String.join("、", existing));
        }
        //CONFJSON 快照（组参数/引用关系以冻结值为准，改方案定义不影响本场）
        ConfSnapshot snapshot = parseConf(cycle);
        //画像现算快照（与启动同一套装载口径）
        List<PerfCyclePlanner.Person> persons = planner.loadPersons(loginList);
        //F2c-2（S2 硬口径）：360 名单同步按【单元窗】过滤——只收开窗中（WSTATE=2）的引用单元；
        //待开（1/无行）归将来开窗全量物化、已关（3）定格零触碰；同组他单元互不影响
        Map<String, String> wstateByUnit = new LinkedHashMap<>();
        for (PerfCycleWindow w : perfCycleWindowMapper.listByCycle(cycle.getId())) {
            if (w.getUnitid() != null) {
                wstateByUnit.put(w.getUnitid(), w.getWstate());
            }
        }
        List<PerfCyclePlanner.RefGroup> allGroups = planner.refGroupsFromSnapshot(snapshot);
        List<PerfCyclePlanner.RefGroup> syncGroups = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (PerfCyclePlanner.RefGroup rg : allGroups) {
            List<PerfCyclePlanner.RefUnit> openUnits = new ArrayList<>();
            for (PerfCyclePlanner.RefUnit unit : rg.refUnits) {
                if ("2".equals(wstateByUnit.get(unit.unitId))) {
                    openUnits.add(unit);
                }
            }
            if (openUnits.isEmpty()) {
                skipped.add(rg.group.getName() == null ? rg.group.getId() : rg.group.getName());
                continue;
            }
            rg.refUnits.clear();
            rg.refUnits.addAll(openUnits);
            syncGroups.add(rg);
        }

        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();
        //sheet：默认特殊处理（EXEMPTTYPE≠0 → SSTATE=9 中途加入不进常规流）；
        //EXEMPTTYPE=0 时随周期态起步（确认中=1，否则 2）
        String sstate = !"0".equals(exempttype) ? "9"
                : ("2".equals(cycle.getCstate()) ? "1" : "2");
        Map<String, String> sheetIdByLogin = new LinkedHashMap<>();
        List<PerfSheet> sheets = new ArrayList<>(persons.size());
        for (PerfCyclePlanner.Person p : persons) {
            PerfSheet sheet = new PerfSheet();
            FarmDbFields.initInsertBean(sheet, currentUser);
            sheet.setId(FarmUUID.getUUID32());
            sheet.setCycleid(cycle.getId());
            sheet.setObjkey(p.login);
            sheet.setObjname(p.name == null ? p.login : p.name);
            sheet.setOrgid(p.orgid);
            sheet.setOrgname(p.orgname);
            sheet.setPostid(p.postid);
            sheet.setPostname(p.postname);
            sheet.setMgrkey(p.mgrkey);
            sheet.setSstate(sstate);
            sheet.setCoef(new BigDecimal("1.0000"));
            sheet.setExempttype(exempttype);
            FarmEmojiUtils.emojiHandle(sheet);
            sheetIdByLogin.put(p.login, sheet.getId());
            sheets.add(sheet);
        }
        try {
            runtimeWriter.insertSheets(sheets, currentUser);
        } catch (DuplicateKeyException e) {
            //并发补建同一人撞 uk_perf_sheet_obj：与先查后插同款文案（审查 M1）
            throw new RuntimeException("部分人员已被其他操作加入本周期花名册，请刷新后重试:"
                    + String.join("、", loginList), e);
        }
        //F1b D-70：确认中周期且仅本人模式，新补建的待确认表同事务置上级复核位占位（与启动路径同收口，坑②）
        if ("2".equals(cycle.getCstate()) && snapshot.getProject() != null
                && snapshot.getProject().isNeedConfirm() && !snapshot.getProject().isNeedMgrConfirm()) {
            List<String> confirmSheetIds = sheets.stream()
                    .filter(s -> "1".equals(s.getSstate()))
                    .map(PerfSheet::getId).toList();
            runtimeWriter.markNoMgrConfirm(cycle.getId(), confirmSheetIds, FarmTimeTool.getTimeDate14());
        }
        //360 名单/不足下限台账（与启动共用内核：确定性抽签按真 cycleId/sheetId）
        PerfCyclePlanner.Material material = planner.materializeForGroups(
                syncGroups, persons, cycle.getId(), sheetIdByLogin);
        runtimeWriter.insertRaterRows(cycle.getId(), material.raterRows, currentUser);
        runtimeWriter.insertFailRows(cycle.getId(), material.failRows, currentUser);

        //F2b-2（F1-5 挂账并入）：开窗中评价组内，新考核表的评价任务补物化（1~6 型；
        //不区分 SSTATE，特殊处理表照常物化；有真人任务的新表同事务推进 2→3）
        String editor = currentUser == null || currentUser.getLoginname() == null
                || currentUser.getLoginname().isBlank() ? "NONE" : currentUser.getLoginname();
        ReconcileSummary reconcile = etaskReconcileService.materializeForNewSheets(
                cycle, snapshot, sheets, editor);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("objkeys", new ArrayList<>(loginList));
        after.put("exempttype", exempttype);
        after.put("sstate", sstate);
        after.put("rater_list_rows", material.raterRows.size());
        after.put("resolve_fail_rows", material.failRows.size());
        after.put("etask_added", reconcile.etaskCreated());
        after.put("skipped_closed_groups", skipped);
        perfAuditService.append("SHEET", cycle.getId(), "CREATE_BATCH", null, after, "花名册补建");

        PerfSheetCreateResult result = new PerfSheetCreateResult();
        result.setSheetCount(sheets.size());
        result.setRaterListRows(material.raterRows.size());
        result.setResolveFailRows(material.failRows.size());
        result.setEtaskAdded(reconcile.etaskCreated());
        result.setSkippedGroups(skipped);
        return result;
    }

    /*--------------------------------- 移除 ---------------------------------*/

    @Transactional
    @Override
    public void removeSheets(PerfSheetRemoveDto dto) {
        if (dto == null || dto.getSheetids() == null || dto.getSheetids().isEmpty()) {
            throw new RuntimeException("请先勾选要移除的考核对象");
        }
        PerfCycle cycle = requireCycleOf(dto.getCycleid());
        //CSTATE 2/3/4（确认中/执行中/评价中）可移除；校准/公示/终态由状态闸拦，零 score 逐表再拦
        if (!Set.of("2", "3", "4").contains(cycle.getCstate())) {
            throw new RuntimeException("仅确认中/执行中/评价中的周期可移除考核对象");
        }
        //重复 ID 去重（缺陷客户端重复提交时防重复审计行，审查 L5）
        LinkedHashSet<String> sheetIds = new LinkedHashSet<>();
        for (String id : dto.getSheetids()) {
            if (id != null && !id.isBlank()) {
                sheetIds.add(id.trim());
            }
        }
        if (sheetIds.isEmpty()) {
            throw new RuntimeException("请先勾选要移除的考核对象");
        }
        List<PerfSheet> sheets = new ArrayList<>();
        for (String sheetId : sheetIds) {
            PerfSheet sheet = requireSheet(sheetId, cycle.getId());
            int scores = perfScoreMapper.countBySheet(sheet.getId());
            if (scores > 0) {
                throw new RuntimeException("「" + sheet.getObjname() + "」已有 " + scores
                        + " 条评分数据，不能移除（评分后仅可强停周期）");
            }
            sheets.add(sheet);
        }

        //模型 B（2026-11-07 拍板）：移除=仅退出「被考核人」身份。只级联物理删本人七表（六子表+sheet
        //本身）；其作为评价人在他人考核表上的任务（全状态，含已交）与他人 360 名单候选行一律保留，
        //不做跨表清理、不挂对账——解析器派评价人只认 HR 在职态不看花名册，补建时自然重新物化。
        for (PerfSheet sheet : sheets) {
            Map<String, Object> before = new LinkedHashMap<>();
            before.put("objkey", sheet.getObjkey());
            before.put("objname", sheet.getObjname());
            before.put("sstate", sheet.getSstate());
            before.put("coef", sheet.getCoef() == null ? "" : sheet.getCoef().toPlainString());
            before.put("exempttype", sheet.getExempttype());
            //先记审计再物理删对象，确保归档所需 CYCLEID 能在对象仍存在时固化；同事务失败会整体回滚。
            perfAuditService.append("SHEET", sheet.getId(), "DELETE", before, null, "花名册移除（级联物理删七表）");
            //窗口行周期级与 sheet 无关不动
            deleteChildren(sheet.getId());
            perfSheetDao.deleteById(sheet.getId());
        }

        //周期级汇总审计（模型 B 无跨表清理：只记移除表数+评价人侧保留策略标记，便于按代际追溯）
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("removed_sheets", sheets.size());
        after.put("rater_side_policy", "PRESERVED");
        perfAuditService.append("CYCLE", cycle.getId(), "SHEET_REMOVE_BATCH",
                null, after, "花名册移除（仅退出被考核人身份，评价人侧数据保留）");

        //F1b：确认中周期移除后可能已无待确认表，原子尝试周期 2→3（尚有未确认表时返 0，幂等不报错）
        //P8-2 收口到 advancer，返 1 时发 EXECUTION_ENTER
        if ("2".equals(cycle.getCstate())) {
            stageAdvancer.tryEnterExecutionByAllConfirmed(cycle.getId(), FarmTimeTool.getTimeDate14());
        }
    }

    /**
     * 级联物理删子表（按 SHEETID）：先 F7-S3 刀5c 清共评表（附件先销后删行），
     * 再删 etask/rater_list/dynitem/checkin/keyevent/resolve_fail 六张环评子表。
     */
    private void deleteChildren(String sheetId) {
        //共评行不计入老的零评分移除闸，移除时由本旁路收口，防孤儿共评数据与附件注册
        sharedService.cascadeDeleteSheet(sheetId);
        List<QueryRule> rules =
                DBRuleList.getInstance().add(new DBRule("SHEETID", sheetId, "=")).toList();
        perfEtaskMapper.delete("PERF_ETASK", rules);
        perfRaterListMapper.delete("PERF_RATER_LIST", rules);
        perfDynitemMapper.delete("PERF_DYNITEM", rules);
        perfCheckinMapper.delete("PERF_CHECKIN", rules);
        perfKeyeventMapper.delete("PERF_KEYEVENT", rules);
        perfResolveFailMapper.delete("PERF_RESOLVE_FAIL", rules);
    }

    /*--------------------------------- F3-4 手动关闭考核表（reclose：评价中 4→待校准 5） ---------------------------------*/

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void reclose(String sheetId, String editorLoginname) {
        if (editorLoginname == null || editorLoginname.isBlank()) {
            throw new RuntimeException("登录态失效，无法关闭考核表");
        }
        if (sheetId == null || sheetId.isBlank()) {
            throw new RuntimeException("考核表不能为空");
        }
        PerfSheet sheet = perfSheetDao.findById(sheetId.trim());
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在或已移除");
        }
        PerfCycle cycle = perfCycleDao.lockById(sheet.getCycleid());
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!"4".equals(cycle.getCstate())) {
            throw new RuntimeException("仅评价中的周期可以手动关闭考核表");
        }
        if (!"4".equals(sheet.getSstate())) {
            throw new RuntimeException("仅评价中的考核表可以关闭，当前表态：" + sheet.getSstate());
        }
        String now = FarmTimeTool.getTimeDate14();
        //D-34：先清同表重开特许标记残留（不限任务态，0 行合法），再原子硬校推进 4→5
        perfEtaskMapper.clearReopenFlagsBySheet(sheet.getId(), now, editorLoginname);
        int rows = perfSheetMapper.closeToCalibrationAtomic(sheet.getId(), now, editorLoginname);
        if (rows == 0) {
            //原子语句返 0 只可能是仍有待评任务（表态=4 已在上面预校），杜绝先 COUNT 后 UPDATE 的竞态
            throw new RuntimeException("还有待评价任务，不能关闭；请先完成重开任务的评价或人工关闭");
        }
        //F7-S3 刀5a：手动关闭补共评定格（按 sheet，跨组冻结未冻共评行；无共评行零操作）。
        //closeToCalibrationAtomic 成功即保证表内无 TSTATE=1 任务，N2 硬约束在此前提下成立
        sharedService.freezeOnSheetReclose(sheet.getId(), sheet.getCycleid(), null);
        audit(sheet, "TASK_CLOSE",
                Map.of("sstate", "4"),
                Map.of("sstate", "5", "closesource", "2"), null);
    }

    /*--------------------------------- 内部 ---------------------------------*/

    /** 周期存在且处于可运维态（F1-5 维护面通用闸） */
    private PerfCycle requireCycleOf(String cycleId) {
        if (cycleId == null || cycleId.isBlank()) {
            throw new RuntimeException("周期不能为空");
        }
        PerfCycle cycle = perfCycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if ("8".equals(cycle.getCstate())) {
            throw new RuntimeException("周期已停止，花名册不能再调整；如需继续请重启新周期");
        }
        if ("7".equals(cycle.getCstate())) {
            throw new RuntimeException("周期已发布（终态），花名册不能再调整");
        }
        boolean operable = "2".equals(cycle.getCstate()) || "3".equals(cycle.getCstate())
                || "4".equals(cycle.getCstate());
        if (!operable) {
            throw new RuntimeException("周期当前状态不允许调整花名册");
        }
        return cycle;
    }

    private PerfSheet requireSheet(String sheetId, String cycleId) {
        if (sheetId == null || sheetId.isBlank()) {
            throw new RuntimeException("考核表不能为空");
        }
        PerfSheet sheet = perfSheetDao.findById(sheetId);
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在或已移除");
        }
        if (!sheet.getCycleid().equals(cycleId)) {
            throw new RuntimeException("考核表不属于当前周期，拒绝操作");
        }
        return sheet;
    }

    private void stampEdit(PerfSheet patch) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (user != null) {
            patch.setEuserkey(user.getLoginname());
            patch.setEusername(user.getName());
        }
        patch.setEtime(FarmTimeTool.getTimeDate14());
    }

    private void audit(PerfSheet sheet, String action,
                       Map<String, Object> before, Map<String, Object> after, String reason) {
        perfAuditService.append("SHEET", sheet.getId(), action, before, after, reason);
    }

    private ConfSnapshot parseConf(PerfCycle cycle) {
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
}
