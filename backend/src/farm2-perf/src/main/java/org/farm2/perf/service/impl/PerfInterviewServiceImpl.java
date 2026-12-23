package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.archive.PerfCycleArchiveGuard;
import org.farm2.perf.constant.PerfR4Constants;
import org.farm2.perf.dao.*;
import org.farm2.perf.domain.*;
import org.farm2.perf.analysis.service.PerfAnalysisServiceInter;
import org.farm2.perf.constant.PerfAiApps;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.interview.*;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfInterviewServiceInter;
import org.farm2.perf.service.PerfResultServiceInter;
import org.farm2.perf.service.resolve.PerfAppealHandlerResolver;
import org.farm2.perf.utils.PerfInterviewHtmlUtils;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * P6-8 单方版点评面谈闭环。管理（结果页121）、参与（136/137+记录身份）、发布内部建档严格分开。
 * 点评人填写点评并确认提交即定稿，同事务自动完成；被点评人不填不确认，仅完成后只读查看。
 * 点评人确认后立即锁定且不可撤回，管理端可重开纠错。保存和确认都带页面版本，避免旧页面覆盖和误确认。
 */
@Service
public class PerfInterviewServiceImpl implements PerfInterviewServiceInter {

    private static final DateTimeFormatter D8 = DateTimeFormatter.ofPattern("uuuuMMdd")
            .withResolverStyle(ResolverStyle.STRICT);
    private final PerfInterviewDao interviewDao;
    private final PerfSheetDao sheetDao;
    private final PerfCycleDao cycleDao;
    private final PerfProjectDao projectDao;
    private final PerfAuditServiceInter auditService;
    private final PerfAppealHandlerResolver holderResolver;
    private final ConfSnapshotParser snapshotParser;
    /** P7-2 智能点评素材：结果视图与同方案历史（两服务均不反向依赖面谈，无循环依赖） */
    private final PerfResultServiceInter resultService;
    private final PerfAnalysisServiceInter analysisService;
    private final PerfInterviewAiMaterialBuilder aiMaterialBuilder;
    /**
     * P8-4 点评面谈事件发射器（ASSIGN 三来源/FINISH）。字段注入避免扩构造器，
     * 测试经 ReflectionTestUtils 塞 mock。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private org.farm2.perf.event.PerfEventEmitter eventEmitter;

    public PerfInterviewServiceImpl(PerfInterviewDao interviewDao, PerfSheetDao sheetDao,
                                    PerfCycleDao cycleDao, PerfProjectDao projectDao,
                                    PerfAuditServiceInter auditService,
                                    PerfAppealHandlerResolver holderResolver,
                                    ConfSnapshotParser snapshotParser,
                                    PerfResultServiceInter resultService,
                                    PerfAnalysisServiceInter analysisService,
                                    PerfInterviewAiMaterialBuilder aiMaterialBuilder) {
        this.interviewDao = interviewDao;
        this.sheetDao = sheetDao;
        this.cycleDao = cycleDao;
        this.projectDao = projectDao;
        this.auditService = auditService;
        this.holderResolver = holderResolver;
        this.snapshotParser = snapshotParser;
        this.resultService = resultService;
        this.analysisService = analysisService;
        this.aiMaterialBuilder = aiMaterialBuilder;
    }

    /*================================= 统一参与工作区 =================================*/

    @Override
    public PerfInterviewPage participants(String cycleId, String keyword, Integer page, Integer pageSize, String login) {
        String owner = requireLogin(login);
        String scopedCycle = StringUtils.trimToNull(cycleId);
        if (scopedCycle != null) requirePublished(cycleDao.findById(scopedCycle));
        String cleanedKeyword = normalizeText(keyword, "人员关键字", 64);
        String like = cleanedKeyword == null ? null : "%" + cleanedKeyword + "%";
        int currentPage = page == null || page < 1 ? 1 : page;
        int size = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 200);
        int total = interviewDao.countParticipant(owner, scopedCycle, like);
        List<PerfInterview> rows = total == 0 ? List.of() : interviewDao.findParticipantPage(
                owner, scopedCycle, like, ((long) currentPage - 1) * size, size);
        return PerfInterviewPage.of(toViews(rows), total, currentPage, size);
    }

    @Override
    public List<InterviewParticipantBrief> myParticipation(String login, List<String> cycleIds) {
        String owner = requireLogin(login);
        if (cycleIds == null || cycleIds.isEmpty()) {
            return List.of();
        }
        //去重保序，防门户层传入重复周期 ID
        List<String> distinctIds = cycleIds.stream().filter(StringUtils::isNotBlank).distinct().toList();
        if (distinctIds.isEmpty()) {
            return List.of();
        }
        List<InterviewParticipantBrief> briefs = new ArrayList<>();
        for (Map<String, Object> row : interviewDao.findParticipantBrief(owner, distinctIds)) {
            InterviewParticipantBrief brief = new InterviewParticipantBrief();
            brief.setInterviewId(String.valueOf(row.get("INTERVIEWID")));
            brief.setCycleId(String.valueOf(row.get("CYCLEID")));
            brief.setSheetId(String.valueOf(row.get("SHEETID")));
            briefs.add(brief);
        }
        return briefs;
    }

    @Override
    public List<InterviewTodoItemView> myPendingInterviews(String login) {
        String owner = requireLogin(login);
        List<InterviewTodoItemView> items = new ArrayList<>();
        for (Map<String, Object> row : interviewDao.findMyPendingInterviews(owner)) {
            InterviewTodoItemView item = new InterviewTodoItemView();
            item.setInterviewId(mapStr(row, "INTERVIEWID"));
            item.setCycleId(mapStr(row, "CYCLEID"));
            item.setSheetId(mapStr(row, "SHEETID"));
            item.setCycleName(mapStr(row, "CYCLENAME"));
            item.setProjectName(mapStr(row, "PROJECTNAME"));
            item.setObjKey(mapStr(row, "OBJKEY"));
            item.setObjName(mapStr(row, "OBJNAME"));
            items.add(item);
        }
        return items;
    }

    @Override
    public List<InterviewPendingCycleCount> pendingCountByCycle() {
        List<InterviewPendingCycleCount> out = new ArrayList<>();
        for (Map<String, Object> row : interviewDao.countPendingGroupByCycle()) {
            Object cycleId = row.get("CYCLEID");
            Object cnt = row.get("CNT");
            //GROUP BY 行两列均非空，判空仅为防御
            if (cycleId == null || !(cnt instanceof Number number)) {
                continue;
            }
            out.add(new InterviewPendingCycleCount(cycleId.toString(), number.intValue()));
        }
        return out;
    }

    /** MyBatis Map 字符串归一，null 安全（区别于 myParticipation 既有 String.valueOf 写法）。 */
    private static String mapStr(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? null : String.valueOf(v);
    }

    @Override
    public PerfInterviewView participantDetail(String id, String login) {
        Context ctx = readContext(id);
        String owner = requireLogin(login);
        requireParticipant(ctx.row(), owner);
        return toView(ctx.row(), ctx.sheet(), ctx.cycle());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PerfInterviewAiMaterialView aiMaterial(String id, String login) {
        String owner = requireLogin(login);
        //readContext 天然继承时点闸：周期严格 cstate=7 且未归档、考核表状态受支持
        Context ctx = readContext(id);
        requireParticipant(ctx.row(), owner);
        if ("1".equals(ctx.row().getRatersign())) {
            throw new RuntimeException("点评面谈已确认并锁定，不能再生成智能点评初稿");
        }
        //147 大权闸在两控制器层；此处服务直调不绕任何检查，横向越权由上面的记录级身份硬校兜住
        PerfMineResultView result = resultService.viewBySheetId(ctx.sheet().getId());
        PerfMineHistoryView history = analysisService.sheetHistory(ctx.sheet().getId());
        String materialText = aiMaterialBuilder.build(result, history);
        auditService.append("SHEET", ctx.sheet().getId(), PerfR4Constants.AUDIT_INTERVIEW_AI_DRAFT, null,
                Map.of("appKey", PerfAiApps.APP_PERF_INTERVIEW, "materialLength", materialText.length()),
                "智能点评素材拉取");
        PerfInterviewAiMaterialView view = new PerfInterviewAiMaterialView();
        view.setAppKey(PerfAiApps.APP_PERF_INTERVIEW);
        view.setCycleName(ctx.cycle().getName());
        view.setObjName(ctx.sheet().getObjname());
        view.setMaterialText(materialText);
        view.setMaterialLength(materialText.length());
        return view;
    }

    @Override
    @Transactional(readOnly = true)
    public PerfInterviewResultView interviewResult(String id, String login) {
        String owner = requireLogin(login);
        //与素材口同尺继承时点闸（cstate=7 未归档）；不校验锁定——确认提交后点评人仍可回看依据
        Context ctx = readContext(id);
        requireParticipant(ctx.row(), owner);
        PerfMineResultView result = resultService.viewBySheetId(ctx.sheet().getId());
        //D4 同尺最小授权：剥离逐票评价行与附件元数据，组级算分/本人动态指标/历史走势保留
        result.setScoreRows(List.of());
        result.setSharedRows(List.of());
        result.setFileMetas(Map.of());
        PerfMineHistoryView history = analysisService.sheetHistory(ctx.sheet().getId());
        PerfInterviewResultView bundle = new PerfInterviewResultView();
        bundle.setResult(result);
        bundle.setHistory(history);
        return bundle;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PerfInterviewView saveParticipant(String id, PerfInterviewParticipantSaveDto dto, String login) {
        if (dto == null) throw new RuntimeException("请求体不能为空");
        Context ctx = lockContext(id);
        String owner = requireLogin(login);
        assertEditable(ctx.row(), ctx.sheet());
        requireParticipantPermission(owner);
        if (!owner.equals(ctx.row().getInterviewerkey())) {
            throw new RuntimeException("只有点评人可以填写点评内容，被点评人仅可查看");
        }
        if ("1".equals(ctx.row().getRatersign())) {
            throw new RuntimeException("点评面谈已确认并锁定，不能继续修改，如需修改请管理员重开");
        }
        Integer expected = requireVersion(dto.getExpectedContentRev());
        String content = PerfInterviewHtmlUtils.normalize(dto.getContent(), "点评人记录");
        String date = normalizeDate(dto.getIntvDate(), "点评面谈日期");
        String beforeHash = raterHash(ctx.row());
        String afterHash = PerfInterviewHtmlUtils.fingerprint(content);
        boolean changed = !Objects.equals(beforeHash, afterHash);
        String now = FarmTimeTool.getTimeDate14();
        int updated = interviewDao.saveRaterContent(id, content, changed, date, expected, now, owner);
        requireVersionWrite(updated);
        auditService.append("SHEET", ctx.sheet().getId(), "INTERVIEW_SAVE", null,
                Map.of("contentHash", afterHash, "contentRev", expected + 1), "保存点评人正文");
        Context current = readContext(id);
        return toView(current.row(), current.sheet(), current.cycle());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PerfInterviewView sign(String id, PerfInterviewSignDto dto, String login) {
        if (dto == null) throw new RuntimeException("请求体不能为空");
        String owner = requireLogin(login);
        Context ctx = lockContext(id);
        assertEditable(ctx.row(), ctx.sheet());
        requireParticipantPermission(owner);
        if (!owner.equals(ctx.row().getInterviewerkey())) {
            throw new RuntimeException("只能由当前点评人确认提交，被点评人无需确认");
        }
        Integer expected = requireVersion(dto.getExpectedContentRev());
        if (!Objects.equals(expected, ctx.row().getContentrev())) throw versionConflict();
        String hash = raterHash(ctx.row());
        if (validSignature(ctx.row().getRatersign(), hash, ctx.row().getRaterhash())) {
            return toView(ctx.row(), ctx.sheet(), ctx.cycle());
        }
        String now = FarmTimeTool.getTimeDate14();
        int updated = interviewDao.signRater(id, expected, hash, expected, now, owner);
        if (updated != 1) throw versionConflict();
        auditService.append("SHEET", ctx.sheet().getId(), PerfR4Constants.AUDIT_SIGN_RATER, null,
                Map.of("contentRev", expected, "contentHash", hash, "signer", owner), null);
        Context current = readContext(id);
        return finishOnRaterConfirm(current, owner);
    }

    /** 点评人单签是唯一定稿动作：确认成功后，在同一事务内完成点评面谈并推进考核表。 */
    private PerfInterviewView finishOnRaterConfirm(Context ctx, String editor) {
        PerfInterview row = ctx.row();
        if (!validSignature(row.getRatersign(), raterHash(row), row.getRaterhash())) {
            return toView(row, ctx.sheet(), ctx.cycle());
        }
        String now = FarmTimeTool.getTimeDate14();
        if (!isExempt(ctx.sheet())
                && sheetDao.completeInterview(ctx.sheet().getId(), now, editor) != 1) {
            throw new RuntimeException("考核表状态已变化，请刷新后重试");
        }
        if (interviewDao.complete(row.getId(), now, editor) != 1) {
            throw new RuntimeException("点评面谈状态已变化，请刷新后重试");
        }
        auditService.append("CYCLE", ctx.cycle().getId(), PerfR4Constants.AUDIT_INTERVIEW_COMPLETE,
                null, Map.of("sheetId", ctx.sheet().getId(), "finishTime", now, "trigger", "RATER_CONFIRMED"),
                isExempt(ctx.sheet()) ? "点评人确认提交，特殊处理保持9" : "点评人确认提交，正常表7→8");
        //P8-4：面谈完成告知被点评人（结果窗可查看），空白键发射器内部不发
        eventEmitter.emitInterviewFinish(ctx.cycle(), ctx.sheet().getObjkey());
        return currentView(row.getId());
    }

    /*================================= 考核结果窗口·点评卡片（本人126/他人147） =================================*/

    @Override
    public InterviewResultCardView resultCardBySheet(String sheetId, String login, boolean canViewAnalysis) {
        String owner = requireLogin(login);
        PerfSheet sheet = requireSheet(sheetId);
        PerfCycle cycle = cycleDao.findById(sheet.getCycleid());
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        //归档周期在线数据已清，无卡片可展示，静默返回 null
        if ("1".equals(cycle.getArchstate())) return null;
        if (!List.of("6", "7").contains(cycle.getCstate())) {
            throw new RuntimeException("仅公示中或已发布周期可以查看点评面谈");
        }
        //本人零门槛；他人必须持 147 分析查看点码
        if (!owner.equals(sheet.getObjkey()) && !canViewAnalysis) {
            throw new RuntimeException("无权查看他人的点评面谈");
        }
        PerfInterview row = interviewDao.findBySheetId(sheetId);
        //无记录或点评人尚未提交（未完成）：前端不渲染卡片
        if (row == null || !"1".equals(row.getState()) || StringUtils.isBlank(row.getFinishtime())) {
            return null;
        }
        InterviewResultCardView card = new InterviewResultCardView();
        card.setId(row.getId());
        card.setCycleId(row.getCycleid());
        card.setSheetId(sheetId);
        card.setInterviewerKey(row.getInterviewerkey());
        card.setInterviewerName(row.getInterviewername());
        card.setIntvDate(row.getIntvdate());
        card.setRaterContent(row.getRatercontent());
        card.setFinishTime(row.getFinishtime());
        return card;
    }

    /*================================= 考核结果管理工作区 =================================*/

    @Override
    public PerfInterviewView manageDetailBySheet(String sheetId) {
        PerfSheet sheet = requireSheet(sheetId);
        PerfCycle cycle = requirePublished(cycleDao.findById(sheet.getCycleid()));
        requireSupportedSheetState(sheet);
        return toView(interviewDao.findBySheetId(sheetId), sheet, cycle);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<IdResult> assign(PerfInterviewAssignDto dto) {
        if (dto == null || dto.getSheetIds() == null || dto.getSheetIds().isEmpty()) {
            throw new RuntimeException("请选择需要添加点评面谈的人员");
        }
        List<String> ids = dto.getSheetIds().stream().filter(StringUtils::isNotBlank)
                .map(String::trim).distinct().toList();
        if (ids.isEmpty() || ids.size() > 200) throw new RuntimeException("单次最多处理200条点评面谈记录");
        String key = StringUtils.trimToNull(dto.getInterviewerKey());
        if (key == null) throw new RuntimeException("请选择点评人");
        //服务层实时反查，不信客户端姓名，也不允许停用/接口账号。允许自我点评面谈（已拍板）。
        NameRow user = projectDao.findEnabledUser(key);
        if (user == null || StringUtils.isBlank(user.getUserkey())) {
            throw new RuntimeException("点评人不存在、已停用或不是真人账号");
        }
        List<IdResult> result = new ArrayList<>();
        for (String sheetId : ids) {
            result.add(new IdResult(assignOne(sheetId, user)));
        }
        //P8-4：手工指派/补齐聚合发 1 条（assignOne 全成功才走到这，部分失败已整体回滚）；同一点评人多 sheet 不刷屏
        PerfSheet firstSheet = requireSheet(ids.get(0));
        PerfCycle assignCycle = requirePublished(cycleDao.findById(firstSheet.getCycleid()));
        eventEmitter.emitInterviewAssign(assignCycle, List.of(user.getUserkey()),
                org.farm2.perf.event.PerfEventEmitter.INTERVIEW_SOURCE_MANUAL);
        return result;
    }

    private String assignOne(String sheetId, NameRow user) {
        PerfSheet before = requireSheet(sheetId);
        PerfCycle cycle = requirePublished(cycleDao.lockById(before.getCycleid()));
        //周期锁内重读考核表，再锁点评面谈；与归档保持同一锁序。
        PerfSheet sheet = requireSheet(sheetId);
        requireSupportedSheetState(sheet);
        PerfInterview row = interviewDao.findBySheetId(sheetId);
        String now = FarmTimeTool.getTimeDate14();
        if (row == null) {
            row = interviewDao.lockBySheetId(sheetId);
            if (row == null) row = createRecord(cycle, sheet, user, currentEditor(), now);
        } else {
            row = interviewDao.lockById(row.getId());
            if (StringUtils.isNotBlank(row.getInterviewerkey())
                    && !user.getUserkey().equals(row.getInterviewerkey())) {
                throw new RuntimeException("已有点评人，请先删除点评面谈记录后重新添加");
            }
            if (StringUtils.isBlank(row.getInterviewerkey())
                    && interviewDao.fillMissingInterviewer(row.getId(), user.getUserkey(), user.getName(), now,
                    currentEditor()) != 1) {
                throw new RuntimeException("记录状态已变化，请刷新后重试");
            }
        }
        auditService.append("SHEET", sheetId, "INTERVIEW_ASSIGN", null,
                Map.of("interviewerKey", user.getUserkey(), "interviewerName", StringUtils.defaultString(user.getName())),
                "添加或补齐点评人");
        return row.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PerfInterviewView reopen(String id, PerfInterviewReopenDto dto) {
        if (dto == null) throw new RuntimeException("请求体不能为空");
        String reason = normalizeText(dto.getReason(), "重开原因", 512);
        if (reason == null) throw new RuntimeException("重开原因不能为空");
        Context ctx = lockContext(id);
        if (StringUtils.isBlank(ctx.row().getFinishtime())) throw new RuntimeException("仅已完成记录可重开");
        String now = FarmTimeTool.getTimeDate14();
        String editor = currentEditor();
        if (!isExempt(ctx.sheet()) && sheetDao.reopenInterview(ctx.sheet().getId(), now, editor) != 1) {
            throw new RuntimeException("考核表状态已变化，请刷新后重试");
        }
        if (interviewDao.reopen(id, now, editor) != 1) throw new RuntimeException("记录状态已变化，请刷新后重试");
        auditService.append("SHEET", ctx.sheet().getId(), PerfR4Constants.AUDIT_INTERVIEW_REOPEN,
                null, Map.of("reopened", true), reason);
        //P8-4：重开=重新派活给原点评人（不换点评人），source=REOPEN
        eventEmitter.emitInterviewAssign(ctx.cycle(), List.of(ctx.row().getInterviewerkey()),
                org.farm2.perf.event.PerfEventEmitter.INTERVIEW_SOURCE_REOPEN);
        return currentView(id);
    }

    /*================================= 删除：完成记录也一步安全删除 =================================*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deleteOne(String id, String reason) {
        Context ctx = lockContext(id);
        String cleanedReason = normalizeText(reason, "删除原因", 512);
        if (cleanedReason == null) cleanedReason = "考核结果页删除点评面谈任务";
        PerfInterview row = ctx.row();
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("sheetId", ctx.sheet().getId());
        before.put("objKey", ctx.sheet().getObjkey());
        before.put("interviewerKey", row.getInterviewerkey());
        before.put("finishTime", row.getFinishtime());
        before.put("contentRev", row.getContentrev());
        before.put("raterHash", row.getRaterhash());
        before.put("raterSummary", PerfInterviewHtmlUtils.auditSummary(row.getRatercontent()));
        String now = FarmTimeTool.getTimeDate14();
        String editor = currentEditor();
        //完成记录一步删除：先按当前完成态回退正常sheet，特殊9不写；任一失败整笔回滚。
        if (StringUtils.isNotBlank(row.getFinishtime()) && !isExempt(ctx.sheet())
                && sheetDao.reopenInterview(ctx.sheet().getId(), now, editor) != 1) {
            throw new RuntimeException("考核表状态已变化，删除已回滚");
        }
        if (interviewDao.deleteByInterviewId(id) != 1) throw new RuntimeException("点评面谈记录已变化，请刷新后重试");
        auditService.append("SHEET", ctx.sheet().getId(), "INTERVIEW_DELETE", before,
                Map.of("deleted", true), cleanedReason);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("sheetId", ctx.sheet().getId());
        result.put("success", true);
        return result;
    }

    @Override
    public List<Map<String, Object>> deleteBatch(PerfInterviewBatchDeleteDto dto) {
        if (dto == null || dto.getIds() == null || dto.getIds().isEmpty()) throw new RuntimeException("请选择要删除的点评面谈记录");
        List<String> ids = dto.getIds().stream().filter(StringUtils::isNotBlank).distinct().toList();
        if (ids.size() > 200) throw new RuntimeException("单次最多删除200条点评面谈记录");
        List<Map<String, Object>> out = new ArrayList<>();
        //Controller通过注入的本接口self代理逐条调用deleteOne；每条独立事务、失败不连坐。
        for (String id : ids) {
            try {
                out.add(selfDelete(id, dto.getReason()));
            } catch (Exception e) {
                Map<String, Object> failed = new LinkedHashMap<>();
                failed.put("id", id);
                failed.put("success", false);
                failed.put("error", e.getMessage());
                out.add(failed);
            }
        }
        return out;
    }

    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.context.annotation.Lazy
    private PerfInterviewServiceInter self;
    private Map<String, Object> selfDelete(String id, String reason) { return self.deleteOne(id, reason); }

    /*================================= 发布内部建档 =================================*/

    @Override
    public Map<String, Integer> generateForCycle(PerfCycle cycle) {
        ConfSnapshot snapshot = snapshotParser.parse(cycle);
        ConfSnapshot.Project project = snapshot.getProject();
        String mode = project == null || StringUtils.isBlank(project.getInterviewMode()) ? "0" : project.getInterviewMode();
        if (!List.of("0", "1", "2").contains(mode)) throw new RuntimeException("周期快照中的点评面谈自动安排模式无效");
        if ("0".equals(mode)) return Map.of("created", 0, "missing", 0);
        List<PerfSheet> sheets = sheetDao.listByCycle(cycle.getId()).stream()
                .filter(s -> "1".equals(s.getState()) && (isExempt(s) ? "9".equals(s.getSstate())
                        : List.of("7", "8").contains(s.getSstate()))).toList();
        if (sheets.isEmpty()) return Map.of("created", 0, "missing", 0);
        Set<String> existing = interviewDao.findByCycleId(cycle.getId()).stream().map(PerfInterview::getSheetid).collect(Collectors.toSet());
        Set<String> candidates = new HashSet<>();
        if ("2".equals(mode) && StringUtils.isNotBlank(project.getInterviewKey())) candidates.add(project.getInterviewKey());
        if ("1".equals(mode)) sheets.forEach(s -> {
            if (StringUtils.isNotBlank(s.getMgrkey()) && !"NONE".equals(s.getMgrkey())) candidates.add(s.getMgrkey());
        });
        Map<String, NameRow> enabled = projectDao.findEnabledUsersByLogins(candidates).stream()
                .collect(Collectors.toMap(NameRow::getUserkey, Function.identity(), (a, b) -> a));
        String now = FarmTimeTool.getTimeDate14();
        int missing = 0;
        List<PerfInterview> rows = new ArrayList<>();
        for (PerfSheet sheet : sheets) {
            if (existing.contains(sheet.getId())) continue;
            String key = "1".equals(mode) ? sheet.getMgrkey() : project.getInterviewKey();
            NameRow user = StringUtils.isBlank(key) ? null : enabled.get(key);
            if (user == null) missing++;
            PerfInterview row = newRecord(cycle, sheet, user, now);
            rows.add(row);
        }
        for (int start = 0; start < rows.size(); start += 500) {
            try {
                interviewDao.batchInsert(rows.subList(start, Math.min(start + 500, rows.size())));
            } catch (DuplicateKeyException e) {
                throw new RuntimeException("点评面谈记录已存在，请勿重复发布", e);
            }
        }
        //P8-4：自动建档派活，名单=有效点评人去重（missing 记录 interviewerkey 为 null 不计），全 missing 时发射器内部不发
        List<String> interviewers = rows.stream()
                .map(PerfInterview::getInterviewerkey)
                .filter(k -> k != null && !k.isBlank())
                .distinct()
                .toList();
        eventEmitter.emitInterviewAssign(cycle, interviewers,
                org.farm2.perf.event.PerfEventEmitter.INTERVIEW_SOURCE_GENERATE);
        return Map.of("created", rows.size(), "missing", missing);
    }

    /*================================= 内部读取与状态 =================================*/

    private Context readContext(String id) {
        if (StringUtils.isBlank(id)) throw new RuntimeException("点评面谈记录ID不能为空");
        PerfInterview row = interviewDao.findById(id.trim());
        if (row == null || !"1".equals(row.getState())) throw new RuntimeException("点评面谈记录不存在");
        PerfSheet sheet = requireSheet(row.getSheetid());
        PerfCycle cycle = requirePublished(cycleDao.findById(sheet.getCycleid()));
        requireSupportedSheetState(sheet);
        return new Context(row, sheet, cycle);
    }

    private Context lockContext(String id) {
        if (StringUtils.isBlank(id)) throw new RuntimeException("点评面谈记录ID不能为空");
        //先普通读定位周期，再按归档同序锁 周期→点评面谈；锁后重读，防止定位记录被并发换掉。
        PerfInterview before = interviewDao.findById(id.trim());
        if (before == null || !"1".equals(before.getState())) throw new RuntimeException("点评面谈记录不存在");
        PerfSheet beforeSheet = requireSheet(before.getSheetid());
        PerfCycle cycle = requirePublished(cycleDao.lockById(beforeSheet.getCycleid()));
        PerfInterview row = interviewDao.lockById(id.trim());
        if (row == null || !before.getSheetid().equals(row.getSheetid())) {
            throw new RuntimeException("点评面谈记录已变化，请刷新后重试");
        }
        PerfSheet sheet = requireSheet(row.getSheetid());
        requireSupportedSheetState(sheet);
        return new Context(row, sheet, cycle);
    }

    private PerfInterviewView currentView(String id) {
        Context current = readContext(id);
        return toView(current.row(), current.sheet(), current.cycle());
    }

    private List<PerfInterviewView> toViews(List<PerfInterview> rows) {
        if (rows.isEmpty()) return List.of();
        List<String> sheetIds = rows.stream().map(PerfInterview::getSheetid).distinct().toList();
        Map<String, PerfSheet> sheets = sheetDao.findInterviewBriefByIds(sheetIds).stream()
                .collect(Collectors.toMap(PerfSheet::getId, Function.identity()));
        Map<String, PerfCycle> cycles = cycleDao.findByIds(rows.stream().map(PerfInterview::getCycleid).distinct().toList())
                .stream().collect(Collectors.toMap(PerfCycle::getId, Function.identity()));
        List<PerfInterviewView> out = new ArrayList<>();
        for (PerfInterview row : rows) {
            PerfSheet sheet = sheets.get(row.getSheetid());
            if (sheet != null) out.add(toView(row, sheet, cycles.get(row.getCycleid())));
        }
        return out;
    }

    private static PerfInterviewView toView(PerfInterview row, PerfSheet sheet, PerfCycle cycle) {
        PerfInterviewView view = new PerfInterviewView();
        view.setId(row == null ? null : row.getId());
        view.setCycleId(sheet.getCycleid());
        view.setCycleName(cycle == null ? null : cycle.getName());
        view.setSheetId(sheet.getId());
        view.setObjKey(sheet.getObjkey());
        view.setObjName(sheet.getObjname());
        view.setOrgName(sheet.getOrgname());
        view.setSheetState(sheet.getSstate());
        view.setExemptType(sheet.getExempttype());
        if (row == null) {
            view.setContentRev(0); view.setRaterSign("0");
            view.setReadOnly(false); return view;
        }
        view.setIntvDate(row.getIntvdate()); view.setInterviewerKey(row.getInterviewerkey());
        view.setInterviewerName(row.getInterviewername()); view.setRaterContent(row.getRatercontent());
        view.setContentRev(row.getContentrev());
        view.setRaterSign(row.getRatersign()); view.setRaterRev(row.getRaterrev()); view.setRaterTime(row.getRatertime());
        view.setFinishTime(row.getFinishtime());
        view.setReadOnly(isReadOnly(row, sheet));
        return view;
    }

    private static String raterHash(PerfInterview row) {
        return PerfInterviewHtmlUtils.fingerprint(row.getRatercontent());
    }
    private static boolean validSignature(String sign, String currentHash, String signedHash) {
        return "1".equals(sign) && StringUtils.isNotBlank(signedHash) && Objects.equals(currentHash, signedHash);
    }
    /** P6-8 收口：参与工作区只服务点评人；被点评人查看改走考核结果窗口的点评卡片只读口。 */
    private static void requireParticipant(PerfInterview row, String login) {
        if (!login.equals(row.getInterviewerkey())) {
            throw new RuntimeException("只能查看自己作为点评人的点评面谈记录");
        }
    }
    private void requireParticipantPermission(String login) {
        if (!holderResolver.isEnabledHolder(login, PerfR4Constants.ACTION_INTERVIEW_MINE)
                && !holderResolver.isEnabledHolder(login, PerfR4Constants.ACTION_INTERVIEW_MANAGE)) {
            throw new RuntimeException("当前账号未启用或不具备点评面谈参与权限");
        }
    }
    private static Integer requireVersion(Integer value) {
        if (value == null || value < 0 || value >= Integer.MAX_VALUE) throw new RuntimeException("页面版本不能为空或已失效");
        return value;
    }
    private static void requireVersionWrite(int updated) { if (updated != 1) throw versionConflict(); }
    private static RuntimeException versionConflict() { return new RuntimeException("记录已被其他人更新，请刷新后重试"); }
    private static boolean isReadOnly(PerfInterview row, PerfSheet sheet) {
        return "8".equals(sheet.getSstate()) || StringUtils.isNotBlank(row.getFinishtime());
    }
    private static void assertEditable(PerfInterview row, PerfSheet sheet) {
        if (isReadOnly(row, sheet)) throw new RuntimeException("点评面谈记录已完成并只读，如需修改请先重开");
    }
    private static boolean isExempt(PerfSheet sheet) { return StringUtils.isNotBlank(sheet.getExempttype()) && !"0".equals(sheet.getExempttype()); }
    private static PerfCycle requirePublished(PerfCycle cycle) {
        if (cycle == null || !"1".equals(cycle.getState()) || !"7".equals(cycle.getCstate())) throw new RuntimeException("仅已发布周期可以查看或操作点评面谈记录");
        return PerfCycleArchiveGuard.requireNotArchived(cycle);
    }
    private static void requireSupportedSheetState(PerfSheet sheet) {
        if (isExempt(sheet)) {
            if (!"9".equals(sheet.getSstate())) throw new RuntimeException("特殊处理考核表状态异常");
        } else if (!List.of("7", "8").contains(sheet.getSstate())) throw new RuntimeException("正常考核表须处于已发布或已完成状态");
    }
    private PerfSheet requireSheet(String sheetId) {
        if (StringUtils.isBlank(sheetId)) throw new RuntimeException("考核表ID不能为空");
        PerfSheet sheet = sheetDao.findById(sheetId.trim());
        if (sheet == null || !"1".equals(sheet.getState())) throw new RuntimeException("考核表不存在");
        return sheet;
    }
    private static String normalizeDate(String value, String label) {
        String date = StringUtils.trimToNull(value);
        if (date == null) return null;
        if (!date.matches("\\d{8}")) throw new RuntimeException(label + "须为yyyyMMdd");
        try { LocalDate.parse(date, D8); return date; }
        catch (DateTimeParseException e) { throw new RuntimeException(label + "不是合法日期：" + date); }
    }
    private static String normalizeText(String value, String label, int max) {
        String cleaned = StringUtils.trimToNull(value);
        if (cleaned != null && cleaned.length() > max) throw new RuntimeException(label + "最长" + max + "字");
        return cleaned;
    }
    private static String requireLogin(String login) {
        String cleaned = StringUtils.trimToNull(login);
        if (cleaned == null) throw new RuntimeException("登录状态已失效，请重新登录");
        return cleaned;
    }
    private static FarmUserContext currentUser() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (user == null || StringUtils.isBlank(user.getLoginname())) throw new RuntimeException("登录状态已失效，请重新登录");
        return user;
    }
    private static String currentEditor() { return currentUser().getLoginname(); }

    private PerfInterview createRecord(PerfCycle cycle, PerfSheet sheet, NameRow user, String editor, String now) {
        PerfInterview row = newRecord(cycle, sheet, user, now);
        row.setCuserkey(editor); row.setEuserkey(editor);
        try { interviewDao.insert(row); }
        catch (DuplicateKeyException e) { throw new RuntimeException("该人员已添加点评面谈，请刷新后重试", e); }
        return row;
    }
    private static PerfInterview newRecord(PerfCycle cycle, PerfSheet sheet, NameRow user, String now) {
        PerfInterview row = new PerfInterview();
        row.setId(FarmUUID.getUUID32()); row.setCtime(now); row.setEtime(now);
        row.setCuserkey("SYSTEM"); row.setEuserkey("SYSTEM"); row.setState("1");
        row.setCycleid(cycle.getId()); row.setSheetid(sheet.getId());
        row.setInterviewerkey(user == null ? null : user.getUserkey());
        row.setInterviewername(user == null ? null : user.getName());
        row.setContentrev(0); row.setRatersign("0");
        return row;
    }
    private record Context(PerfInterview row, PerfSheet sheet, PerfCycle cycle) { }
}
