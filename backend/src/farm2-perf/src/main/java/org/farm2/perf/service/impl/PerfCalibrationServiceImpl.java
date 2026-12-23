package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfInterviewMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfPublicMapper;
import org.farm2.perf.dao.PerfRecalcRetryMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfRversionDao;
import org.farm2.perf.dao.PerfRversionItemDao;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.domain.OrgTreeCode;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfInterview;
import org.farm2.perf.domain.PerfRversion;
import org.farm2.perf.domain.PerfRversionItem;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfBaselineResult;
import org.farm2.perf.dto.cycle.PerfCalibrationCycleView;
import org.farm2.perf.dto.cycle.PerfCalibrationGuardView;
import org.farm2.perf.dto.cycle.PerfCalibrationPreview;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.farm2.perf.dto.cycle.PerfCalibrationVersionDetail;
import org.farm2.perf.dto.appeal.PerfAppealFinishResult;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfCalibrationVersionEntry;
import org.farm2.perf.dto.cycle.PerfFormalResultBatch;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.dto.publicity.PerfPublicityFilter;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfCalibrationServiceInter;
import org.farm2.perf.utils.PerfGradeOptionUtils;
import org.farm2.perf.utils.PerfPublicityDeadlineTool;
import org.farm2.perf.utils.PerfSha256Utils;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

@Service
public class PerfCalibrationServiceImpl implements PerfCalibrationServiceInter {

    private final PerfCycleDao cycleDao;
    private final PerfCycleMapper cycleMapper;
    private final PerfSheetDao sheetDao;
    private final PerfSheetMapper sheetMapper;
    private final PerfCycleWindowMapper windowMapper;
    private final PerfEtaskMapper etaskMapper;
    private final PerfResolveFailMapper resolveFailMapper;
    private final PerfRecalcRetryMapper retryMapper;
    private final PerfFormalResultCalculator calculator;
    private final PerfExternalFactResolver externalFactResolver;
    private final PerfResultSnapshotService snapshotService;
    private final PerfRversionDao versionDao;
    private final PerfRversionItemDao versionItemDao;
    private final PerfAuditServiceInter auditService;
    private final ConfSnapshotParser snapshotParser;
    private final PerfExtractionBlockGuard extractionBlockGuard;
    private final PerfCalibrationInputService inputService;
    private final PerfCalibrationWriter calibrationWriter;
    /** R3c 重构：结果变更落账公共内核（校准/申诉同主干，差异走上下文） */
    private final PerfResultChangeKernel resultChangeKernel;
    /** R3c 重构：结果完整性纯判定（DB 适配器与内存全场闸共用） */
    private final PerfResultCompleteness resultCompleteness;
    /** R2c 公示合并：名单勾选态与机构子树筛选 */
    private final PerfPublicMapper publicMapper;
    /** R4F：只读装配点评面谈状态，不在校准服务中写点评面谈正文。 */
    private final org.farm2.perf.dao.PerfInterviewMapper interviewMapper;
    private final PerfScopeMapper scopeMapper;
    /** 完成校准后同事务自动进入公示（与手动开始公示共用状态机） */
    private final PublicityTransitionService publicityTransition;
    /** 收口前自动补关未关闭窗口（拍板方案 A） */
    private final org.farm2.perf.service.PerfCycleServiceInter cycleService;
    /**
     * P8-2 进入校准阶段广播。字段注入避免扩本类大构造器，发射器只依赖 PerfSheetDao 无循环；
     * 测试经 ReflectionTestUtils 塞 mock。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private org.farm2.perf.event.PerfCycleStageEmitter stageEmitter;

    public PerfCalibrationServiceImpl(PerfCycleDao cycleDao, PerfCycleMapper cycleMapper,
                                      PerfSheetDao sheetDao, PerfSheetMapper sheetMapper,
                                      PerfCycleWindowMapper windowMapper, PerfEtaskMapper etaskMapper,
                                      PerfResolveFailMapper resolveFailMapper,
                                      PerfRecalcRetryMapper retryMapper,
                                      PerfFormalResultCalculator calculator,
                                      PerfExternalFactResolver externalFactResolver,
                                      PerfResultSnapshotService snapshotService,
                                      PerfRversionDao versionDao, PerfRversionItemDao versionItemDao,
                                      PerfAuditServiceInter auditService,
                                      ConfSnapshotParser snapshotParser,
                                      PerfExtractionBlockGuard extractionBlockGuard,
                                      PerfCalibrationInputService inputService,
                                      PerfCalibrationWriter calibrationWriter,
                                      PerfResultChangeKernel resultChangeKernel,
                                      PerfResultCompleteness resultCompleteness,
                                      PerfPublicMapper publicMapper,
                                      org.farm2.perf.dao.PerfInterviewMapper interviewMapper,
                                      PerfScopeMapper scopeMapper,
                                      PublicityTransitionService publicityTransition,
                                      org.farm2.perf.service.PerfCycleServiceInter cycleService) {
        this.cycleDao = cycleDao;
        this.cycleMapper = cycleMapper;
        this.sheetDao = sheetDao;
        this.sheetMapper = sheetMapper;
        this.windowMapper = windowMapper;
        this.etaskMapper = etaskMapper;
        this.resolveFailMapper = resolveFailMapper;
        this.retryMapper = retryMapper;
        this.calculator = calculator;
        this.externalFactResolver = externalFactResolver;
        this.snapshotService = snapshotService;
        this.versionDao = versionDao;
        this.versionItemDao = versionItemDao;
        this.auditService = auditService;
        this.snapshotParser = snapshotParser;
        this.extractionBlockGuard = extractionBlockGuard;
        this.inputService = inputService;
        this.calibrationWriter = calibrationWriter;
        this.resultChangeKernel = resultChangeKernel;
        this.resultCompleteness = resultCompleteness;
        this.publicMapper = publicMapper;
        this.interviewMapper = interviewMapper;
        this.scopeMapper = scopeMapper;
        this.publicityTransition = publicityTransition;
        this.cycleService = cycleService;
    }

    @Override
    public PerfCalibrationGuardView guard(String cycleId) {
        PerfCycle cycle = cycleDao.findById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        return buildGuard(cycle, true);
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public PerfBaselineResult enter(String cycleId) {
        //周期锁必须先于全部计算与结果写入；迟到旧写口也须遵守同一锁序。
        PerfCycle cycle = cycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        //拍板方案 A：票已交齐但窗口未全关时，同事务自动补关（已开窗完整定格、待开窗连坐），
        //有待评票会在该方法内拒绝；全已关则 0 操作，不产生审计噪音
        if (windowMapper.countOpenByCycle(cycleId) > 0) {
            cycleService.autoCloseWindowsForClosure(cycleId);
        }
        PerfCalibrationGuardView guard = buildGuard(cycle, false);
        if (!guard.isAllowed()) {
            throw new RuntimeException("评价收口条件未满足：" + String.join("；", guard.getBlockers()));
        }
        List<PerfSheet> sheets = sheetDao.listByCycle(cycleId);
        Map<String, PerfSheet> sheetByObj = new LinkedHashMap<>();
        Map<String, Integer> revisions = new LinkedHashMap<>();
        for (PerfSheet sheet : sheets) {
            sheetByObj.put(sheet.getObjkey(), sheet);
            revisions.put(sheet.getId(), sheet.getRevision());
        }

        PerfFormalResultBatch batch = calculator.calculate(cycle);
        List<String> blockedExternal = externalFactResolver.blockedDetails(batch.getExternalFacts());
        if (!blockedExternal.isEmpty()) {
            throw new RuntimeException("存在阻断型外部引用缺失，禁止评价收口："
                    + String.join("；", blockedExternal));
        }
        if (batch.getMembers().size() != sheets.size()) {
            throw new RuntimeException("正式计算人数与花名册不一致，已取消评价收口");
        }
        List<RosterGradeContext.Member> ordered = new ArrayList<>(batch.getMembers());
        ordered.sort(Comparator.comparing(m -> sheetByObj.get(m.getPerson().getObjkey()).getId()));
        String now = FarmTimeTool.getTimeDate14();
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String editor = user == null || user.getLoginname() == null || user.getLoginname().isBlank()
                ? "NONE" : user.getLoginname();
        String confHash = PerfSha256Utils.sha256OfCanonical(JSON.parse(cycle.getConfjson()));
        String extHash = externalFactResolver.hash(batch.getExternalFacts());
        int pendingCount = 0;

        for (RosterGradeContext.Member member : ordered) {
            String objkey = member.getPerson().getObjkey();
            PerfSheet before = sheetByObj.get(objkey);
            PerfSheet locked = sheetDao.lockById(before.getId());
            if (locked == null || !revisions.get(before.getId()).equals(locked.getRevision())) {
                throw new RuntimeException("「" + before.getObjname() + "」的输入在收口期间发生变化，请重新评价收口");
            }
            EngineOutput output = member.getOutput();
            PerfSheetResultSnapshot after = PerfResultChangeKernel.resultSnapshot(member, batch.getScheme());
            if (after.isExpectedResult() && !after.isPureRecordProject() && !output.isComputable()) {
                pendingCount++;
            }
            PerfRversion version = newVersion(cycleId, before.getId(), user, confHash, extHash);
            after.setResultVersionId(version.getId());
            String resultJson = PerfResultChangeKernel.currentResultJson(after);
            Map<String, Object> snapshots = new LinkedHashMap<>();
            Map<String, Object> input = batch.getInputs().get(objkey);
            snapshots.put("BEFOREINPUT", input);
            snapshots.put("AFTERINPUT", input);
            snapshots.put("BEFORERESULT", oldResult(before));
            snapshots.put("AFTERRESULT", after);
            version.setSnapjson(snapshotService.save("VERSION", version.getId(), snapshots));
            version.setWarnjson(PerfResultChangeKernel.warningSummary(output.getWarnings()));
            versionDao.insert(version);
            versionItemDao.insert(newBaselineItem(version, before, output, user));

            EngineOutput.GradeResult grade = output.getGrade();
            Integer rank = grade == null || grade.getRankNo() == null ? null : grade.getRankNo().intValue();
            int rows = sheetMapper.writeBaselineResult(before.getId(), output.getTotalScore(),
                    grade == null ? null : grade.getFinalGrade(),
                    grade == null ? null : grade.getGradeByScoreOnly(), rank, resultJson,
                    revisions.get(before.getId()), now, editor);
            if (rows != 1) {
                throw new RuntimeException("「" + before.getObjname() + "」基线写入冲突，已整笔回滚");
            }
        }
        String externalJson = externalFactResolver.toJson(batch.getExternalFacts());
        if (cycleMapper.completeBaseline(cycleId, externalJson, now, editor) != 1) {
            throw new RuntimeException("周期状态已变化，评价收口失败");
        }
        auditService.append("CYCLE", cycleId, "BASELINE_ENTER", Map.of("cstate", "4"),
                Map.of("cstate", "5", "resultRev", 1, "sheetCount", sheets.size(),
                        "pendingCount", pendingCount, "extHash", extHash), "评价收口生成基线");
        //P8-2：基线收口成功即进入校准中（4→5），发阶段广播；completeBaseline 返 1 才走到这里
        PerfCycle stageCycle = cycleDao.findById(cycleId);
        if (stageCycle != null) {
            stageEmitter.emitCalibrationEnter(stageCycle);
        }

        PerfBaselineResult result = new PerfBaselineResult();
        result.setCycleId(cycleId);
        result.setResultRev(1);
        result.setSheetCount(sheets.size());
        result.setPendingCount(pendingCount);
        result.setVersionCount(ordered.size());
        result.setExtHash(extHash);
        return result;
    }

    @Override
    public PerfCalibrationCycleView sheets(String cycleId, PerfPublicityFilter filter) {
        PerfCycle cycle = cycleDao.findById(cycleId);
        assertResultCycle(cycle);
        ConfSnapshot snapshot = snapshotParser.parse(cycle);
        boolean noGrade = snapshot.getProject() != null && snapshot.getProject().isNoGrade();
        String gradeFilter = filter == null ? null : blankToNull(filter.getGrade());
        if (gradeFilter != null && noGrade) {
            throw new RuntimeException("不定档项目不支持按等次筛选");
        }
        String keyword = filter == null || isBlank(filter.getKeyword())
                ? null : filter.getKeyword().trim().toLowerCase();

        //机构维：选树节点→子树全部机构 ID→匹配考核表启动快照 ORGID（不回查在任岗位，调岗不影响本场）
        Set<String> orgIdMatch = null;
        String orgFilter = filter == null ? null : blankToNull(filter.getOrgId());
        if (orgFilter != null) {
            List<OrgTreeCode> orgs = scopeMapper.findOrgTreeCodes(List.of(orgFilter));
            orgIdMatch = orgs.isEmpty() ? Set.of()
                    : new LinkedHashSet<>(scopeMapper.findOrgIdsByTreeCodes(
                            orgs.stream().map(OrgTreeCode::getTreecode).toList()));
        }

        PerfCalibrationCycleView view = new PerfCalibrationCycleView();
        view.setCycleId(cycleId);
        view.setCstate(cycle.getCstate());
        view.setResultRev(cycle.getResultrev());
        view.setCalibtime(cycle.getCalibtime());
        view.setCompleted(cycle.getCalibtime() != null && !cycle.getCalibtime().isBlank());
        view.setNoGrade(noGrade);
        view.setGradeOptions(PerfGradeOptionUtils.gradeItems(snapshot));
        Map<String, String> gradeNames = PerfGradeOptionUtils.gradeNameMap(snapshot);
        applyPublicityView(view, cycle, snapshot);
        Set<String> selected = new LinkedHashSet<>(publicMapper.listSheetIdsByCycle(cycleId));
        view.setPublicityTotal(selected.size());

        Map<String, PerfRversion> latest = new LinkedHashMap<>();
        Map<String, PerfRversion> byId = new LinkedHashMap<>();
        for (PerfRversion version : versionDao.listByCycle(cycleId)) {
            latest.putIfAbsent(version.getSheetid(), version);
            byId.put(version.getId(), version);
        }
        Map<String, PerfInterview> interviewBySheet = interviewMapper.findByCycleId(cycleId).stream()
                .collect(Collectors.toMap(PerfInterview::getSheetid, java.util.function.Function.identity()));
        List<PerfSheet> sheets = new ArrayList<>(sheetDao.listByCycle(cycleId));
        sheets.sort(Comparator.comparing(PerfSheet::getObjname, Comparator.nullsLast(String::compareTo))
                .thenComparing(PerfSheet::getId));
        Map<String, String> sheetNames = new LinkedHashMap<>();
        for (PerfSheet sheet : sheets) {
            sheetNames.put(sheet.getId(), sheet.getObjname());
        }
        for (PerfSheet sheet : sheets) {
            if (orgIdMatch != null && !orgIdMatch.contains(sheet.getOrgid())) {
                continue;
            }
            if (gradeFilter != null && !gradeFilter.equals(sheet.getGrade())) {
                //null 等次（特殊处理/未定档）永不命中具体等次筛选
                continue;
            }
            if (keyword != null && !keywordHits(sheet, keyword)) {
                continue;
            }
            PerfCalibrationCycleView.Row row = new PerfCalibrationCycleView.Row();
            row.setSheetId(sheet.getId());
            row.setObjkey(sheet.getObjkey());
            row.setObjname(sheet.getObjname());
            row.setOrgname(sheet.getOrgname());
            row.setSstate(sheet.getSstate());
            row.setExempttype(sheet.getExempttype());
            row.setCoef(sheet.getCoef());
            row.setTotalscore(sheet.getTotalscore());
            row.setOrigrade(sheet.getOrigrade());
            row.setGrade(sheet.getGrade());
            row.setGradeName(PerfGradeOptionUtils.displayName(noGrade, sheet.getGrade(), gradeNames));
            row.setSelected(selected.contains(sheet.getId()));
            PerfInterview interview = interviewBySheet.get(sheet.getId());
            row.setInterviewId(interview == null ? null : interview.getId());
            //完成优先于缺失；无记录只认“无”，不能拿sheet=8反推一条不存在的点评面谈
            row.setInterviewStatus(interview == null ? "NONE" : interview.getFinishtime() != null
                    && !interview.getFinishtime().isBlank() ? "FINISHED"
                    : StringUtils.isBlank(interview.getInterviewerkey()) ? "MISSING" : "ASSIGNED");
            row.setInterviewerName(interview == null ? null : interview.getInterviewername());
            row.setRankno(sheet.getRankno());
            Map<String, Object> evidence = currentEvidence(sheet);
            row.setEvidence(evidence);
            row.setComputable(Boolean.TRUE.equals(evidence.get("computable")));
            row.setPendingReason((String) evidence.get("pendingReason"));
            Object grade = evidence.get("grade");
            if (grade instanceof Map<?, ?> g) {
                row.setNotEntered(Boolean.TRUE.equals(g.get("notEntered")));
                Object roster = g.get("rosterSize");
                row.setRosterSize(roster instanceof Number n ? n.intValue() : null);
            }
            String anchorId = PerfResultChangeKernel.currentSnapshot(sheet).getResultVersionId();
            PerfRversion version = anchorId == null ? latest.get(sheet.getId()) : byId.get(anchorId);
            if (version == null) {
                version = latest.get(sheet.getId());
            }
            if (version != null) {
                row.setVersionId(version.getId());
                row.setVersionNo(version.getVersionno());
                row.setLinkedVersion(!sheet.getId().equals(version.getSheetid()));
                row.setAppealAdjusted("2".equals(version.getSource()));
                row.setSourceObjname(sheetNames.get(version.getSheetid()));
                row.setLastReason(version.getReason());
                row.setLastTime(version.getCtime());
                row.setLastUser(version.getCuserkey());
            }
            view.getRows().add(row);
        }
        return view;
    }

    @Override
    public PerfCalibrationSheetView sheet(String sheetId) {
        PerfSheet sheet = requireSheet(sheetId);
        PerfCycle cycle = cycleDao.findById(sheet.getCycleid());
        assertResultCycle(cycle);
        //只读“结果依据”窗同样给当前查看人开留痕，得分树点分数可下钻算式；响应不入库
        PerfFormalResultBatch batch = calculator.calculate(cycle, UnaryOperator.identity(),
                Set.of(sheet.getObjkey()));
        PerfCalibrationSheetView view = new PerfCalibrationSheetView();
        view.setCycleId(cycle.getId());
        view.setCstate(cycle.getCstate());
        view.setResultRev(cycle.getResultrev());
        view.setCalibtime(cycle.getCalibtime());
        view.setCompleted(cycle.getCalibtime() != null && !cycle.getCalibtime().isBlank());
        view.setSheet(sheet);
        view.setScheme(publicScheme(batch.getScheme()));
        view.setInput(batch.getInputs().get(sheet.getObjkey()));
        PerfSheetResultSnapshot currentResult = PerfResultChangeKernel.resultSnapshot(
                PerfResultChangeKernel.targetMember(batch, sheet.getObjkey()), batch.getScheme());
        currentResult.setResultVersionId(
                PerfResultChangeKernel.currentSnapshot(sheet).getResultVersionId());
        view.setResult(currentResult);
        inputService.fillView(view, cycle, sheet, batch.getScheme());
        view.setVersions(versions(sheetId));
        return view;
    }

    @Override
    public PerfCalibrationPreview preview(PerfCalibrationRequest request) {
        PerfSheet sheet = requireSheet(request.getSheetId());
        PerfCycle cycle = cycleDao.findById(sheet.getCycleid());
        assertEditable(cycle, request);
        return simulateDraft(request, false, true);
    }

    @Override
    public PerfCalibrationPreview simulateDraft(PerfCalibrationRequest request, boolean strict,
                                                 boolean withTrace) {
        PerfSheet sheet = requireSheet(request.getSheetId());
        PerfCycle cycle = cycleDao.findById(sheet.getCycleid());
        //无业务状态闸（校准 5 态/申诉 6 态各自在外层硬校），仅守结果阶段底线与计算器输入有效性
        assertResultCycle(cycle);
        //预览只给当前被校准人开算分留痕，供前端得分树下钻；响应不入库
        DraftCalculation calc = calculateDraft(cycle, sheet, request, strict, withTrace);
        RosterGradeContext.Member target = PerfResultChangeKernel.targetMember(calc.batch, sheet.getObjkey());
        PerfSheetResultSnapshot after = PerfResultChangeKernel.resultSnapshot(target, calc.batch.getScheme());
        List<PerfRversionItem> impacts = resultChangeKernel.buildImpacts(null,
                sheetDao.listByCycle(cycle.getId()),
                calc.batch, sheet.getId(), null, false);
        return toPreview(cycle, calc, after, impacts, null, cycle.getResultrev(), Map.of());
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public PerfCalibrationPreview submit(PerfCalibrationRequest request) {
        if (request.getReason() == null || request.getReason().isBlank()) {
            throw new RuntimeException("校准提交原因必填");
        }
        if (request.getReason().length() > 512) {
            throw new RuntimeException("校准原因不能超过 512 字");
        }
        PerfSheet preliminary = requireSheet(request.getSheetId());
        PerfCycle cycle = cycleDao.lockById(preliminary.getCycleid());
        assertEditable(cycle, request);
        PerfSheet sheet = sheetDao.lockById(preliminary.getId());
        if (sheet == null) {
            throw new RuntimeException("考核表不存在或已删除");
        }
        List<String> scopes = inputService.existingDynScopes(cycle, sheet, request);
        inputService.lockDynScopes(cycle, sheet, scopes);
        inputService.lockInputs(sheet.getId());

        //先保留当前完整结果，再叠加草稿；联动人的主版本快照在他人版本里，不能错读成自己的目标快照。
        PerfFormalResultBatch beforeBatch = calculator.calculate(cycle);
        //提交落库链路不开留痕：版本快照不膨胀，排查细节只存在于预览响应
        DraftCalculation calc = calculateDraft(cycle, sheet, request, true, false);
        List<PerfSheet> currentSheets = sheetDao.listByCycle(cycle.getId());
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String now = FarmTimeTool.getTimeDate14();
        //R3c 重构：落账主干委托公共内核，校准宿主注入 5 态写口、系数写口与目标人防退步策略
        PerfResultChangeKernel.Context context = PerfResultChangeKernel.Context.builder()
                .allowedCstates(Set.of("5"))
                .source("1")
                .appealId("NONE")
                .requireChange(true)
                .sheetResultWriter(sheetMapper::writeCalibrationResult)
                .resultRevBumper(cycleMapper::bumpCalibrationResultRev)
                .coefWriter(sheetMapper::writeCalibrationCoef)
                .completenessPolicy(PerfResultChangeKernel.CALIBRATION_TARGET_POLICY)
                .cycle(cycle)
                .targetSheet(sheet)
                .currentSheets(currentSheets)
                .beforeBatch(beforeBatch)
                .batch(calc.batch)
                .beforeInput(calc.beforeInput)
                .draft(calc.draft)
                .reason(request.getReason().trim())
                .user(user)
                .now(now)
                .auditAction("CALIBRATION_SUBMIT")
                .auditLabel("校准提交并联动重算")
                .build();
        PerfResultChangeKernel.Outcome outcome = resultChangeKernel.applyChange(context);
        Map<String, String> rowKeyMap = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : outcome.getRealIds().entrySet()) {
            rowKeyMap.put(calc.draft.getRowKeyByTempId().get(entry.getKey()), entry.getValue());
        }
        return toPreview(cycle, calc, outcome.getAfterTarget(), outcome.getImpacts(),
                outcome.getVersionId(), outcome.getNextResultRev(), rowKeyMap);
    }

    /**
     * R3c 端点 18·申诉办结落账（与 submit 平行的第二条内核委托路径）。
     * 锁序（周期→sheet→appeal→原始值行→其他 sheet）与全部权限/状态硬校由申诉服务在同事务先行完成，
     * 本方法只负责草稿重算与内核装配：6 态平行写口、SOURCE=2、零修改也出版本、coefWriter=null、
     * 内存全场完整性闸（冻结期望取落库快照，实际输出取当次重算批次）。
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public PerfAppealFinishResult applyAppealFinish(PerfCalibrationRequest request,
                                                    String appealId, String reason) {
        PerfSheet preliminary = requireSheet(request.getSheetId());
        PerfCycle cycle = cycleDao.findById(preliminary.getCycleid());
        assertResultCycle(cycle);
        //动态作用域与原始值行锁在 appeal 行锁之后获取（§7.9 锁序），同事务重入不升级
        List<String> scopes = inputService.existingDynScopes(cycle, preliminary, request);
        inputService.lockDynScopes(cycle, preliminary, scopes);
        inputService.lockInputs(preliminary.getId());

        //先保留当前完整结果，再叠加办结草稿；落库链路不开留痕，版本快照不膨胀
        PerfFormalResultBatch beforeBatch = calculator.calculate(cycle);
        DraftCalculation calc = calculateDraft(cycle, preliminary, request, true, false);
        List<PerfSheet> currentSheets = sheetDao.listByCycle(cycle.getId());
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String now = FarmTimeTool.getTimeDate14();
        //版本 REASON 列仅容 512：处理意见全文存工单 RESULT，版本保存截断副本（零表变更，不扩列）
        String versionReason = reason.length() > PerfAppealConstants.VERSION_REASON_MAX_LEN
                ? reason.substring(0, PerfAppealConstants.VERSION_REASON_MAX_LEN) : reason;
        PerfResultChangeKernel.Context context = PerfResultChangeKernel.Context.builder()
                .allowedCstates(Set.of("6"))
                .source("2")
                .appealId(appealId)
                .requireChange(false)
                .sheetResultWriter(sheetMapper::writeAppealResult)
                .resultRevBumper(cycleMapper::bumpAppealResultRev)
                .coefWriter(null)
                .completenessPolicy((ctx, before, after, batch, sheets) ->
                        resultCompleteness.assertBatchComplete(sheets, batch))
                .cycle(cycle)
                .targetSheet(preliminary)
                .currentSheets(currentSheets)
                .beforeBatch(beforeBatch)
                .batch(calc.batch)
                .beforeInput(calc.beforeInput)
                .draft(calc.draft)
                .reason(versionReason)
                .user(user)
                .now(now)
                .auditAction("APPEAL_FINISH")
                .auditLabel("申诉办结并联动重算")
                .build();
        PerfResultChangeKernel.Outcome outcome = resultChangeKernel.applyChange(context);

        //被动受影响人：联动明细（impacttype=2）对应 sheet 属主，去重保序；目标人恒为 impacttype=1 不在其列
        Map<String, String> sheetObjkeys = new LinkedHashMap<>();
        for (PerfSheet sheet : currentSheets) {
            sheetObjkeys.put(sheet.getId(), sheet.getObjkey());
        }
        List<String> impactedObjkeys = outcome.getImpacts().stream()
                .filter(item -> "2".equals(item.getImpacttype()))
                .map(item -> sheetObjkeys.get(item.getSheetid()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return PerfAppealFinishResult.builder()
                .versionId(outcome.getVersionId())
                .versionNo(outcome.getVersionNo())
                .nextResultRev(outcome.getNextResultRev())
                .changed(calc.draft.isChanged())
                .impactCount(impactedObjkeys.size())
                .impactedObjkeys(impactedObjkeys)
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void complete(String cycleId) {
        PerfCycle cycle = cycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!"5".equals(cycle.getCstate())) {
            throw new RuntimeException("仅校准中的周期可以完成校准");
        }
        if (cycle.getCalibtime() != null && !cycle.getCalibtime().isBlank()) {
            throw new RuntimeException("本场校准已经完成，不能重复完成");
        }
        assertResultComplete(cycleId);
        String now = FarmTimeTool.getTimeDate14();
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String editor = user == null || user.getLoginname() == null ? "NONE" : user.getLoginname();
        if (cycleMapper.completeCalibration(cycleId, now, editor) != 1) {
            throw new RuntimeException("周期状态已变化，完成校准失败");
        }
        auditService.append("CYCLE", cycleId, "CALIBRATION_COMPLETE",
                Map.of("calibtime", ""), Map.of("calibtime", now), "完成校准并锁定直接校准入口");
        //拍板方案 A：完成校准即同事务自动进入公示（冻结双期限+普通表 5→6），
        //任一步失败整体回滚，周期不会停在“校准完成但未公示”的中间态
        publicityTransition.start(cycleId);
    }

    @Override
    public void assertResultComplete(String cycleId) {
        //R4a：DB 装配下沉到 PerfResultCompleteness.assertCompleteByCycle（校准/公示/发布三入口共用同一装配），
        //本方法保留为接口入口（PerfPublicServiceImpl 仍经校准服务接口调用），行为与 R3c 版逐行等价。
        resultCompleteness.assertCompleteByCycle(cycleId);
    }

    @Override
    public List<PerfCalibrationVersionEntry> versions(String sheetId) {
        PerfSheet sheet = requireSheet(sheetId);
        assertResultCycle(cycleDao.findById(sheet.getCycleid()));
        Map<String, String> names = new LinkedHashMap<>();
        for (PerfSheet current : sheetDao.listByCycle(sheet.getCycleid())) {
            names.put(current.getId(), current.getObjname());
        }
        Map<String, PerfCalibrationVersionEntry> merged = new LinkedHashMap<>();
        for (PerfRversion version : versionDao.listBySheet(sheetId)) {
            merged.put(version.getId(), versionEntry(version, "MAIN", names));
        }
        for (PerfRversion version : versionDao.listLinkedBySheet(sheetId)) {
            merged.putIfAbsent(version.getId(), versionEntry(version, "LINK", names));
        }
        List<PerfCalibrationVersionEntry> entries = new ArrayList<>(merged.values());
        entries.sort(Comparator.comparing((PerfCalibrationVersionEntry entry) -> entry.getVersion().getCtime(),
                Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(entry -> entry.getVersion().getId(), Comparator.reverseOrder()));
        return entries;
    }

    private static PerfCalibrationVersionEntry versionEntry(PerfRversion version, String relation,
                                                            Map<String, String> names) {
        PerfCalibrationVersionEntry entry = new PerfCalibrationVersionEntry();
        entry.setVersion(version);
        entry.setRelation(relation);
        entry.setSourceSheetId(version.getSheetid());
        entry.setSourceObjname(names.get(version.getSheetid()));
        return entry;
    }

    @Override
    public PerfCalibrationVersionDetail version(String versionId) {
        PerfRversion version = versionDao.findById(versionId);
        if (version == null) {
            throw new RuntimeException("结果版本不存在");
        }
        assertResultCycle(cycleDao.findById(version.getCycleid()));
        PerfCalibrationVersionDetail detail = new PerfCalibrationVersionDetail();
        detail.setVersion(version);
        detail.setItems(versionItemDao.listByVersion(versionId));
        for (String key : List.of("BEFOREINPUT", "AFTERINPUT", "BEFORERESULT", "AFTERRESULT")) {
            detail.getSnapshots().put(key, JSON.parse(snapshotService.read(version.getSnapjson(), key)));
        }
        return detail;
    }

    private PerfSheet requireSheet(String sheetId) {
        if (sheetId == null || sheetId.isBlank()) {
            throw new RuntimeException("缺少校准考核表 ID");
        }
        PerfSheet sheet = sheetDao.findById(sheetId);
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在或已删除");
        }
        return sheet;
    }

    private static void assertResultCycle(PerfCycle cycle) {
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!Set.of("5", "6", "7", "8").contains(cycle.getCstate())) {
            throw new RuntimeException("评价收口后才可以查看结果校准与版本");
        }
        org.farm2.perf.archive.PerfCycleArchiveGuard.requireNotArchived(cycle);
    }

    /**
     * 公示合并区装配（R2c）：5 态给预演期限且恒可预选；6 且未过 PUBLISHEND 可增删；
     * 截止后与 7 只读；4/8 不给名单操作权与期限。
     */
    private void applyPublicityView(PerfCalibrationCycleView view, PerfCycle cycle, ConfSnapshot snapshot) {
        String cstate = cycle.getCstate();
        String now = FarmTimeTool.getTimeDate14();
        if ("5".equals(cstate)) {
            view.setEditable(true);
            ConfSnapshot.Project project = snapshot.getProject();
            Integer publishDays = project == null ? null : project.getPublishDays();
            Integer appealDays = project == null ? null : project.getAppealDays();
            //旧快照/缺天数不给预演值（开始公示会 fail-fast），工作台其余部分仍可打开
            if (snapshot.getVersion() == 4 && publishDays != null && appealDays != null) {
                view.setProjectedPublishEnd(PerfPublicityDeadlineTool.endOfDayAfterWorkdays(now, publishDays));
                view.setProjectedAppealEnd(PerfPublicityDeadlineTool.endOfDayAfterWorkdays(now, appealDays));
            }
            return;
        }
        if ("6".equals(cstate) || "7".equals(cstate)) {
            view.setPublishBegin(cycle.getPublishbegin());
            view.setPublishEnd(cycle.getPublishend());
            view.setAppealEnd(cycle.getAppealend());
            //定宽 14 位时刻字典序=时间序
            view.setEditable("6".equals(cstate) && cycle.getPublishend() != null
                    && now.compareTo(cycle.getPublishend()) <= 0);
        }
    }

    private boolean keywordHits(PerfSheet sheet, String kwLower) {
        return containsLower(sheet.getObjname(), kwLower)
                || containsLower(sheet.getObjkey(), kwLower);
    }

    private static boolean containsLower(String value, String kwLower) {
        return value != null && value.toLowerCase().contains(kwLower);
    }

    private static String blankToNull(String s) {
        return isBlank(s) ? null : s.trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static void assertEditable(PerfCycle cycle, PerfCalibrationRequest request) {
        assertResultCycle(cycle);
        if (!"5".equals(cycle.getCstate())) {
            throw new RuntimeException("仅校准中的周期可以校准");
        }
        if (cycle.getCalibtime() != null && !cycle.getCalibtime().isBlank()) {
            throw new RuntimeException("本场校准已经完成，直接校准入口已锁定");
        }
        if (request.getResultRev() == null || !request.getResultRev().equals(cycle.getResultrev())) {
            throw new RuntimeException("全场结果版本已变化，请重新加载并预览");
        }
    }

    private DraftCalculation calculateDraft(PerfCycle cycle, PerfSheet sheet,
                                            PerfCalibrationRequest request, boolean strict,
                                            boolean withTrace) {
        DraftCalculation calc = new DraftCalculation();
        calc.batch = calculator.calculate(cycle, base -> {
            calc.beforeInput = captureInput(base, sheet.getObjkey());
            calc.draft = inputService.prepare(cycle, sheet, base.scheme(), request, strict);
            PerfResultChangeKernel.attachRowSnapshots(calc.beforeInput, calc.draft, true);
            base.applyCalibration(calc.draft.override());
            return base;
        }, withTrace ? Set.of(sheet.getObjkey()) : Set.of());
        PerfResultChangeKernel.attachRowSnapshots(
                calc.batch.getInputs().get(sheet.getObjkey()), calc.draft, false);
        return calc;
    }

    private static Map<String, Object> captureInput(CycleRuntimeDataProvider provider, String objkey) {
        EngineInput.Person person = provider.roster().stream().filter(p -> objkey.equals(p.getObjkey()))
                .findFirst().orElseThrow(() -> new RuntimeException("被考核人不在本场花名册"));
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("person", person);
        input.put("votes", provider.votesOf(objkey));
        input.put("sharedVotes", provider.sharedVotesOf(objkey));
        input.put("events", provider.eventsOf(objkey));
        input.put("paramValues", provider.paramValues(objkey));
        input.put("refScores", provider.refScoresOf(objkey));
        return input;
    }

    private PerfCalibrationPreview toPreview(PerfCycle cycle, DraftCalculation calc,
                                             PerfSheetResultSnapshot target,
                                             List<PerfRversionItem> impacts, String versionId,
                                             Integer resultRev, Map<String, String> rowKeyMap) {
        PerfCalibrationPreview view = new PerfCalibrationPreview();
        view.setCycleId(cycle.getId());
        view.setSheetId(calc.draft.getSheet().getId());
        view.setResultRev(resultRev);
        view.setVersionId(versionId);
        view.setConfHash(PerfSha256Utils.sha256OfCanonical(JSON.parse(cycle.getConfjson())));
        view.setExtHash(externalFactResolver.hash(calc.batch.getExternalFacts()));
        view.setInput(calc.batch.getInputs().get(calc.draft.getSheet().getObjkey()));
        view.setTargetResult(target);
        view.setImpacts(impacts);
        view.setDeletionWarnings(calc.draft.getDeletionWarnings());
        view.setValidationErrors(calc.draft.getCompletenessErrors());
        for (EngineOutput.Warning warning : target.getOutput().getWarnings() == null
                ? List.<EngineOutput.Warning>of() : target.getOutput().getWarnings().stream().limit(20).toList()) {
            view.getWarnings().add(warning.getCode() + "：" + warning.getMessage());
        }
        view.setRowKeyMap(rowKeyMap);
        return view;
    }

    private static Map<String, Object> currentEvidence(PerfSheet sheet) {
        if (sheet.getResultjson() == null || sheet.getResultjson().isBlank()) {
            return new LinkedHashMap<>();
        }
        EngineOutput output = PerfResultChangeKernel.currentSnapshot(sheet).getOutput();
        return output == null ? new LinkedHashMap<>() : PerfResultChangeKernel.compactEvidence(output);
    }

    private static Scheme publicScheme(Scheme scheme) {
        Scheme copy = JSON.parseObject(JSON.toJSONString(scheme), Scheme.class);
        for (Scheme.RefLine ref : copy.getRefs() == null ? List.<Scheme.RefLine>of() : copy.getRefs()) {
            ref.setResolvedScores(null);
        }
        copy.ensureIndexes();
        return copy;
    }

    private static class DraftCalculation {
        private PerfFormalResultBatch batch;
        private PerfCalibrationDraft draft;
        private Map<String, Object> beforeInput;
    }

    private PerfCalibrationGuardView buildGuard(PerfCycle cycle, boolean evaluateExternal) {
        PerfCalibrationGuardView view = new PerfCalibrationGuardView();
        view.setCycleId(cycle.getId());
        view.setCstate(cycle.getCstate());
        view.setOpenWindowCount(windowMapper.countOpenByCycle(cycle.getId()));
        view.setPendingTaskCount(etaskMapper.countPendingByCycle(cycle.getId()));
        view.setActiveFailCount(resolveFailMapper.countActiveByCycle(cycle.getId()));
        view.setUnfinishedRecalcCount(retryMapper.countUnfinishedByCycle(cycle.getId()));
        org.farm2.perf.dto.cycle.ConfSnapshot snapshot = snapshotParser.parse(cycle);
        if (snapshot.getVersion() != 4) {
            view.getBlockers().add("周期结构快照版本过旧，请重建周期后再评价收口");
        }
        List<String> blockedExtract = extractionBlockGuard.findBlockers(snapshot, cycle.getId());
        view.setBlockedExtractDetails(blockedExtract);
        view.setBlockedExtractCount(blockedExtract.size());
        if (!blockedExtract.isEmpty()) {
            view.getBlockers().add("还有 " + blockedExtract.size() + " 项阻断型数据提取缺采");
        }
        int invalidSheets = 0;
        for (PerfSheet sheet : sheetDao.listByCycle(cycle.getId())) {
            boolean special = sheet.getExempttype() != null && !"0".equals(sheet.getExempttype());
            if ((special && !"9".equals(sheet.getSstate())) || (!special && !"5".equals(sheet.getSstate()))) {
                invalidSheets++;
            }
        }
        view.setInvalidSheetCount(invalidSheets);
        if (!"4".equals(cycle.getCstate())) {
            view.getBlockers().add("仅评价中的周期可以收口");
        }
        if (view.getOpenWindowCount() > 0) {
            view.getBlockers().add("还有 " + view.getOpenWindowCount() + " 个窗口未关闭");
        }
        if (view.getPendingTaskCount() > 0) {
            view.getBlockers().add("还有 " + view.getPendingTaskCount() + " 条待评价任务");
        }
        if (view.getActiveFailCount() > 0) {
            view.getBlockers().add("还有 " + view.getActiveFailCount() + " 条活跃失败台账");
        }
        if (view.getUnfinishedRecalcCount() > 0) {
            view.getBlockers().add("还有 " + view.getUnfinishedRecalcCount() + " 条未终结重算");
        }
        if (invalidSheets > 0) {
            view.getBlockers().add("还有 " + invalidSheets + " 张考核表未到待校准/特殊处理状态");
        }
        view.setAllowed(view.getBlockers().isEmpty());
        //方案 A：无待评真人票时，窗口未关及其连带的考核表未推进都可由收口事务自动补齐；
        //补关后 enter 会复校全部护栏，考核表若仍未到态则拒绝并整体回滚，其他硬阻断不放宽
        view.setAutoClosable(!view.isAllowed()
                && view.getOpenWindowCount() > 0
                && view.getPendingTaskCount() == 0
                && view.getActiveFailCount() == 0
                && view.getUnfinishedRecalcCount() == 0
                && view.getBlockedExtractCount() == 0
                && "4".equals(cycle.getCstate())
                && snapshot.getVersion() == 4
                && view.getBlockers().stream().allMatch(b -> b.contains("窗口未关闭")
                        || b.contains("考核表未到待校准/特殊处理状态")));
        if (view.isAllowed() && evaluateExternal) {
            PerfFormalResultBatch batch = calculator.calculate(cycle);
            List<String> blockedExternal = externalFactResolver.blockedDetails(batch.getExternalFacts());
            view.setBlockedExternalDetails(blockedExternal);
            view.setBlockedExternalCount(blockedExternal.size());
            if (!blockedExternal.isEmpty()) {
                view.getBlockers().add("还有 " + blockedExternal.size() + " 项阻断型外部引用缺失");
                view.setAllowed(false);
            }
        }
        return view;
    }

    private static Map<String, Object> oldResult(PerfSheet sheet) {
        Map<String, Object> old = new LinkedHashMap<>();
        old.put("totalScore", sheet.getTotalscore());
        old.put("grade", sheet.getGrade());
        old.put("oriGrade", sheet.getOrigrade());
        old.put("rankNo", sheet.getRankno());
        old.put("result", sheet.getResultjson() == null || sheet.getResultjson().isBlank()
                ? null : JSON.parse(sheet.getResultjson()));
        return old;
    }

    private static PerfRversion newVersion(String cycleId, String sheetId, FarmUserContext user,
                                           String confHash, String extHash) {
        PerfRversion version = new PerfRversion();
        FarmDbFields.initInsertBean(version, user);
        version.setId(FarmUUID.getUUID32());
        version.setCycleid(cycleId);
        version.setSheetid(sheetId);
        version.setSource("0");
        version.setAppealid("NONE");
        version.setVersionno(1);
        version.setResultrev(1);
        version.setReason("评价收口基线");
        version.setConfhash(confHash);
        version.setExthash(extHash);
        return version;
    }

    private static PerfRversionItem newBaselineItem(PerfRversion version, PerfSheet sheet,
                                                    EngineOutput output, FarmUserContext user) {
        PerfRversionItem item = new PerfRversionItem();
        FarmDbFields.initInsertBean(item, user);
        item.setId(FarmUUID.getUUID32());
        item.setVersionid(version.getId());
        item.setCycleid(version.getCycleid());
        item.setSheetid(sheet.getId());
        item.setObjname(sheet.getObjname());
        item.setImpacttype("1");
        item.setBeforescore(sheet.getTotalscore());
        item.setBeforegrade(sheet.getGrade());
        item.setBeforeorigrade(sheet.getOrigrade());
        item.setBeforerank(sheet.getRankno());
        item.setAfterscore(output.getTotalScore());
        EngineOutput.GradeResult grade = output.getGrade();
        item.setAftergrade(grade == null ? null : grade.getFinalGrade());
        item.setAfterorigrade(grade == null ? null : grade.getGradeByScoreOnly());
        item.setAfterrank(grade == null || grade.getRankNo() == null ? null : grade.getRankNo().intValue());
        item.setAfterpending(output.getPendingReason());
        item.setAfterevidence(JSON.toJSONString(PerfResultChangeKernel.compactEvidence(output)));
        return item;
    }
}
