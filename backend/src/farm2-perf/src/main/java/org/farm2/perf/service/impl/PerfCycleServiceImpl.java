package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.utils.FarmEmojiUtils;
import org.farm2.perf.dao.PerfCheckinMapper;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfGitemMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfPublicMapper;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.dao.PerfRaterListMapper;
import org.farm2.perf.dao.PerfResolveFailDao;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.PerfValidateReport;
import org.farm2.perf.dto.cycle.ActiveCyclePageView;
import org.farm2.perf.dto.cycle.ActiveCycleQuery;
import org.farm2.perf.dto.cycle.ActiveCycleRowView;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfBatchResult;
import org.farm2.perf.dto.cycle.PerfCycleDetailView;
import org.farm2.perf.dto.cycle.PerfCyclePrepareView;
import org.farm2.perf.dto.cycle.PerfCycleStartDto;
import org.farm2.perf.dto.cycle.PerfCycleStartResult;
import org.farm2.perf.dto.cycle.PerfWindowCloseResult;
import org.farm2.perf.dto.cycle.PerfWindowOpenResult;
import org.farm2.perf.dto.rater.SheetUnitKey;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.resolve.RaterResolveResult;
import org.farm2.perf.service.resolve.ResolveContext;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.perf.utils.PerfTreeOrderUtils;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfConfirmServiceInter;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfProjectValidator;
import org.farm2.perf.utils.PerfCyclePeriodTool;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.SqlRule;
import org.apache.commons.lang3.StringUtils;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 考核周期启动服务（P4-F1-4，详设 §5.2/§5.4）。
 *
 * <p>prepare 纯只读；start 单事务：范围实时重算（不信前端名单）→ 校验/闸 →
 * insert 周期（uk 抢占）→ ISLATEST 翻转 → CONFJSON → 考核表批量 → 360 名单冻结 →
 * 不足下限台账 → 窗口待开行 → SNAPJSON 留档 → 审计。
 *
 * @author farm2-perf
 */
@Service
public class PerfCycleServiceImpl implements PerfCycleServiceInter {

    /** 名单行数两级闸默认值（详设 §5.4 拍板，可配） */
    @Value("${perf.cycle.freezeWarnRows:50000}")
    private long freezeWarnRows;
    @Value("${perf.cycle.freezeBlockRows:200000}")
    private long freezeBlockRows;

    /**
     * R48 前端左树「未分类」虚拟节点 ID（与 perfcycle.ts NAV_UNCAT_ID 约定同值）。
     * 真实分类表无此 ID，拦截时改写为"CATEGORYID 为空的启用项目"子查询。
     */
    private static final String NAV_UNCAT_ID = "__uncategorized__";
    private static final DateTimeFormatter D8 =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);
    private static final int BATCH = 500;
    private static final int NAME_MAX = 128;
    private static final int NOTE_MAX = 512;
    /** COEF 列宽 decimal(9,4) 上限（审查 W2：超限走 DB 异则文案不可读） */
    private static final BigDecimal COEF_MAX = new BigDecimal("99999.9999");

    private final PerfCycleDao perfCycleDao;
    private final PerfProjectDao perfProjectDao;
    private final PerfPtypeDao perfPtypeDao;
    private final PerfSheetMapper perfSheetMapper;
    private final PerfRaterListMapper perfRaterListMapper;
    private final PerfCycleWindowMapper perfCycleWindowMapper;
    private final PerfResolveFailMapper perfResolveFailMapper;
    private final PerfEtaskMapper perfEtaskMapper;
    private final PerfGitemMapper perfGitemMapper;
    private final PerfScoreMapper perfScoreMapper;
    private final PerfCheckinMapper perfCheckinMapper;
    private final PerfKeyeventMapper perfKeyeventMapper;
    private final PerfDynitemMapper perfDynitemMapper;
    private final PerfScopeResolver scopeResolver;
    private final PerfCyclePlanner planner;
    private final PerfConfJsonAssembler confJsonAssembler;
    private final PerfProjectValidator validator;
    private final PerfAuditServiceInter perfAuditService;
    private final PerfRuntimeWriter runtimeWriter;
    private final PerfResolveFailDao perfResolveFailDao;
    /** F2a-2 开窗解析与装配依赖 */
    private final org.farm2.perf.service.resolve.PerfRaterResolver raterResolver;
    /** F2b-2 解析上下文/任务装配两工厂（开窗与对账共用，防口径漂移） */
    private final org.farm2.perf.service.resolve.ResolveContextFactory resolveContextFactory;
    private final PerfEtaskFactory etaskFactory;
    private final org.farm2.perf.dao.PerfSheetDao perfSheetDao;
    /** F2a-3 进度看板组装（两条聚合 SQL + 冻结单元左连接） */
    private final PerfProgressBoardBuilder progressBoardBuilder;
    /** F3-3 周期物理删时的附件归属注销 */
    private final PerfAttachmentService attachmentService;
    /** F3-3 从周期冻结快照装配 Scheme，识别附件型值槽 */
    private final CycleSchemeAssembler cycleSchemeAssembler;
    /** F1b 扩2：详情确认窗口卡片三胶囊统计（仅 needConfirm 周期调用，无循环依赖） */
    private final PerfConfirmServiceInter perfConfirmService;
    /** F5 事件发射收口（启动/强停/开窗逐人/关窗逐人，发射失败不连累业务事务） */
    private final org.farm2.perf.event.PerfEventEmitter perfEventEmitter;
    /** F5 重算队列收口（强停/删除周期时物理清活跃重试行，D-82） */
    private final org.farm2.perf.service.PerfRecalcRetryServiceInter recalcRetryService;
    /** F6-4 7 型单元开窗初取（系统票写入/空值三策/机构上溯） */
    private final ExtractionResolver extractionResolver;
    /** F6-4 重算服务（系统票落库后 afterCommit 触发综合分回写） */
    private final PerfRecalcService recalcService;
    /** F7-S3 刀5a：共评组定格门面（关窗末窗冻结/强停周期冻结，共同锁与审计在其内闭环） */
    private final org.farm2.perf.service.PerfSharedServiceInter sharedService;
    /** P5 结果版本与分块快照的物理级联清理 */
    private final PerfResultVersionCleanupService resultVersionCleanupService;
    /** P5-R2b 公示名单物理级联（须先于考核表删除） */
    private final PerfPublicMapper perfPublicMapper;
    /** R3d 刀2：删主表前的全子表零残留终检（只读，详设 §9.10 各步影响行数断言） */
    private final org.farm2.perf.dao.PerfCleanupVerifyMapper cleanupVerifyMapper;
    /**
     * 批量编排自注入：经 Spring 代理调用单单元 @Transactional 方法，保证逐单元独立事务、
     * 部分失败不连坐；测试由 ReflectionTestUtils 注入自身（无代理时行为等价，mapper 均为 mock）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.context.annotation.Lazy
    private PerfCycleServiceInter self;
    /**
     * R3d 删周期申诉整块级联（工单/处理日志/草稿快照块/证据附件归属零残留）。
     * 懒加载拆构造器循环依赖：appeal→calibration→cycle，构造器直注会启动期循环引用。
     */
    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.context.annotation.Lazy
    private org.farm2.perf.service.PerfAppealServiceInter appealService;
    /**
     * R4a 正式发布（6→7 四闸 + 窄 CAS + 审计）。字段注入：本类构造器已 35 参，且发布服务单向依赖
     * DAO/判定组件、不反向依赖本类，无循环风险；自动发布扫描器与手动入口共用该服务同一事务模板。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private PerfPublishService publishService;
    /**
     * R4b 删周期级联：结果规则执行记录与点评面谈记录（依附考核表，先于 PERF_SHEET 物理清空）。
     * 字段注入：本类构造器已 35 参，两 Mapper 为无状态单表删除，无循环依赖。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private org.farm2.perf.dao.PerfRrunMapper rrunMapper;
    @org.springframework.beans.factory.annotation.Autowired
    private org.farm2.perf.dao.PerfInterviewMapper interviewMapper;
    /**
     * P8-2 阶段进入事件发射器（确认/执行/评价三个发射点在本类）。
     * 字段注入：本类构造器已 35 参，发射器只依赖 PerfSheetDao 无循环风险；测试经 ReflectionTestUtils 塞 mock。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private org.farm2.perf.event.PerfCycleStageEmitter stageEmitter;
    /**
     * F7-S4 共评组 7 型取数写入器（环评 7 型仍走 ExtractionResolver 写 perf_score）。
     * 字段注入：本类构造器已 35 参，写入器单向依赖 DAO/collector 无循环风险；测试经 ReflectionTestUtils 塞 mock。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private SharedExtractionWriter sharedExtractionWriter;

    public PerfCycleServiceImpl(PerfCycleDao perfCycleDao,
                                PerfProjectDao perfProjectDao,
                                PerfPtypeDao perfPtypeDao,
                                PerfSheetMapper perfSheetMapper,
                                PerfRaterListMapper perfRaterListMapper,
                                PerfCycleWindowMapper perfCycleWindowMapper,
                                PerfResolveFailMapper perfResolveFailMapper,
                                PerfEtaskMapper perfEtaskMapper,
                                PerfGitemMapper perfGitemMapper,
                                PerfScoreMapper perfScoreMapper,
                                PerfCheckinMapper perfCheckinMapper,
                                PerfKeyeventMapper perfKeyeventMapper,
                                PerfDynitemMapper perfDynitemMapper,
                                PerfScopeResolver scopeResolver,
                                PerfCyclePlanner planner,
                                PerfConfJsonAssembler confJsonAssembler,
                                PerfProjectValidator validator,
                                PerfAuditServiceInter perfAuditService,
                                PerfRuntimeWriter runtimeWriter,
                                PerfResolveFailDao perfResolveFailDao,
                                org.farm2.perf.service.resolve.PerfRaterResolver raterResolver,
                                org.farm2.perf.service.resolve.ResolveContextFactory resolveContextFactory,
                                PerfEtaskFactory etaskFactory,
                                org.farm2.perf.dao.PerfSheetDao perfSheetDao,
                                PerfProgressBoardBuilder progressBoardBuilder,
                                PerfAttachmentService attachmentService,
                                CycleSchemeAssembler cycleSchemeAssembler,
                                PerfConfirmServiceInter perfConfirmService,
                                org.farm2.perf.event.PerfEventEmitter perfEventEmitter,
                                org.farm2.perf.service.PerfRecalcRetryServiceInter recalcRetryService,
                                ExtractionResolver extractionResolver,
                                PerfRecalcService recalcService,
                                org.farm2.perf.service.PerfSharedServiceInter sharedService,
                                PerfResultVersionCleanupService resultVersionCleanupService,
                                PerfPublicMapper perfPublicMapper,
                                org.farm2.perf.dao.PerfCleanupVerifyMapper cleanupVerifyMapper) {
        this.perfCycleDao = perfCycleDao;
        this.perfProjectDao = perfProjectDao;
        this.perfPtypeDao = perfPtypeDao;
        this.perfSheetMapper = perfSheetMapper;
        this.perfRaterListMapper = perfRaterListMapper;
        this.perfCycleWindowMapper = perfCycleWindowMapper;
        this.perfResolveFailMapper = perfResolveFailMapper;
        this.perfEtaskMapper = perfEtaskMapper;
        this.perfGitemMapper = perfGitemMapper;
        this.perfScoreMapper = perfScoreMapper;
        this.perfCheckinMapper = perfCheckinMapper;
        this.perfKeyeventMapper = perfKeyeventMapper;
        this.perfDynitemMapper = perfDynitemMapper;
        this.scopeResolver = scopeResolver;
        this.planner = planner;
        this.confJsonAssembler = confJsonAssembler;
        this.validator = validator;
        this.perfAuditService = perfAuditService;
        this.runtimeWriter = runtimeWriter;
        this.perfResolveFailDao = perfResolveFailDao;
        this.raterResolver = raterResolver;
        this.resolveContextFactory = resolveContextFactory;
        this.etaskFactory = etaskFactory;
        this.perfSheetDao = perfSheetDao;
        this.progressBoardBuilder = progressBoardBuilder;
        this.attachmentService = attachmentService;
        this.cycleSchemeAssembler = cycleSchemeAssembler;
        this.perfConfirmService = perfConfirmService;
        this.perfEventEmitter = perfEventEmitter;
        this.recalcRetryService = recalcRetryService;
        this.extractionResolver = extractionResolver;
        this.recalcService = recalcService;
        this.sharedService = sharedService;
        this.resultVersionCleanupService = resultVersionCleanupService;
        this.perfPublicMapper = perfPublicMapper;
        this.cleanupVerifyMapper = cleanupVerifyMapper;
    }

    /*--------------------------------- prepare ---------------------------------*/

    @Override
    public PerfCyclePrepareView prepare(String projectId) {
        return prepare(projectId, List.of());
    }

    @Override
    public PerfCyclePrepareView prepare(String projectId, List<String> addedLogins) {
        return prepare(projectId, addedLogins, List.of());
    }

    @Override
    public PerfCyclePrepareView prepare(String projectId, List<String> addedLogins, List<String> removedLogins) {
        PerfProject project = getStartableProject(projectId);
        assertNoActiveCycle(projectId);

        PerfCyclePrepareView view = new PerfCyclePrepareView();
        view.setProject(toBrief(project));
        PerfValidateReport report = validator.validate(projectId);
        view.setValidate(report);

        LocalDate today = LocalDate.now();
        PerfCyclePeriodTool.Period period =
                PerfCyclePeriodTool.resolve(project.getCycletype(), project.getCycleanchor(), today);
        if (period != null) {
            PerfCyclePrepareView.Defaults defaults = new PerfCyclePrepareView.Defaults();
            int terminal = perfCycleDao.countTerminalSameName(projectId, period.defaultName());
            defaults.setName(PerfCyclePeriodTool.restartName(period.defaultName(), terminal));
            defaults.setBegindate(period.beginDate());
            defaults.setEnddate(period.endDate());
            view.setDefaults(defaults);
        } else {
            view.setSuggestName(PerfCyclePeriodTool.irregularSuggestName(project.getName(), today));
        }

        //方案有错（error>0）时跳过名单/360/窗口规划：坏 WINDJSON/SCOPEJSON 会在规划期抛异常
        //把 prepare 整个炸成 500，校验报告就到不了第三步（审查 M2）；空结构+none 即可，向导三步拦 error
        if (report.getErrorCount() > 0) {
            view.setRoster(List.of());
            view.setGroups(List.of());
            view.setWindows(List.of());
            view.setStats(new PerfCyclePrepareView.Stats());
            view.setGate("none");
            return view;
        }
        LinkedHashSet<String> baseScope =
                new LinkedHashSet<>(scopeResolver.resolveProjectScope(project.getPostscope()));
        List<String> requestedRemoved = cleanList(removedLogins);
        assertRemovedInScope(baseScope, requestedRemoved);
        LinkedHashSet<String> finalLogins = new LinkedHashSet<>(baseScope);
        finalLogins.removeAll(requestedRemoved);
        Set<String> addedSet = new LinkedHashSet<>();
        for (String login : enabledAddedOrThrow(cleanList(addedLogins))) {
            if (finalLogins.add(login)) {
                addedSet.add(login);
            }
        }
        PerfCyclePlanner.Plan plan = planner.plan(project,
                period == null ? today.format(D8) : period.endDate(), finalLogins, addedSet);
        fillViewFromPlan(view, plan);
        return view;
    }

    private void fillViewFromPlan(PerfCyclePrepareView view, PerfCyclePlanner.Plan plan) {
        List<PerfCyclePrepareView.RosterRow> rows = new ArrayList<>();
        for (PerfCyclePlanner.Person p : plan.roster) {
            PerfCyclePrepareView.RosterRow row = new PerfCyclePrepareView.RosterRow();
            row.setLoginname(p.login);
            row.setName(p.name);
            row.setOrgid(p.orgid);
            row.setOrgname(p.orgname);
            row.setPostid(p.postid);
            row.setPostname(p.postname);
            row.setMgrkey(p.mgrkey);
            row.setMgrname(p.mgrname);
            List<String> flags = new ArrayList<>();
            if (p.noManager) {
                flags.add(PerfCyclePlanner.FLAG_NO_MANAGER);
            }
            if (p.noMainPost) {
                flags.add(PerfCyclePlanner.FLAG_NO_MAIN_POST);
            }
            if (p.multiMainPost) {
                flags.add(PerfCyclePlanner.FLAG_MULTI_MAIN_POST);
            }
            row.setFlags(flags);
            rows.add(row);
        }
        view.setRoster(rows);

        List<PerfCyclePrepareView.GroupStat> groupStats = new ArrayList<>();
        for (PerfCyclePlanner.RefGroup rg : plan.refGroups) {
            PerfCyclePrepareView.GroupStat stat = new PerfCyclePrepareView.GroupStat();
            stat.setId(rg.group.getId());
            stat.setName(rg.group.getName());
            stat.setPickmode(rg.group.getPickmode());
            stat.setRatercount(rg.group.getRatercount());
            stat.setMinvotes(rg.group.getMinrater());
            stat.setRefUnitCount(rg.refUnits.size());
            stat.setCandidateCount(rg.candidates.size());
            stat.setFreezeRows(rg.freezeRows);
            stat.setEtaskEstimate(rg.etaskEstimate);
            stat.setShortageSheets(rg.shortageSheets);
            stat.setNeedPick("2".equals(rg.group.getPickmode()));
            groupStats.add(stat);
        }
        view.setGroups(groupStats);

        //F2c-2：窗口预览按评价人单元（unitId+冗余 groupId；单元名/组名从 plan 全量装载取）
        Map<String, PerfEunit> unitIndex = new LinkedHashMap<>();
        Map<String, PerfGroup> groupIndex = new LinkedHashMap<>();
        for (PerfEunit u : plan.allUnits) {
            unitIndex.put(u.getId(), u);
        }
        for (PerfGroup g : plan.allGroups) {
            groupIndex.put(g.getId(), g);
        }
        List<PerfCyclePrepareView.WindowRow> windowRows = new ArrayList<>();
        for (ConfSnapshot.Window w : plan.windows) {
            PerfCyclePrepareView.WindowRow row = new PerfCyclePrepareView.WindowRow();
            row.setUnitId(w.getUnitId());
            row.setGroupId(w.getGroupId());
            PerfEunit u = unitIndex.get(w.getUnitId());
            PerfGroup g = groupIndex.get(w.getGroupId());
            if (u != null) {
                row.setUnitName(u.getName());
            }
            if (g != null) {
                row.setGroupName(g.getName());
            }
            row.setWinBegin(w.getWinBegin());
            row.setWinEnd(w.getWinEnd());
            windowRows.add(row);
        }
        //与周期详情窗同口径：组树路径→单元位次，同组相邻
        Map<String, List<Integer>> previewPathIndex = PerfTreeOrderUtils.buildGroupPathIndex(
                plan.allGroups.stream()
                        .map(g -> new PerfTreeOrderUtils.TreeGroup(g.getId(), g.getParentid(), g.getSortcode()))
                        .toList());
        windowRows.sort(PerfTreeOrderUtils.unitComparator(previewPathIndex,
                PerfCyclePrepareView.WindowRow::getGroupId,
                r -> {
                    PerfEunit u = unitIndex.get(r.getUnitId());
                    return u == null ? null : u.getSortcode();
                },
                PerfCyclePrepareView.WindowRow::getUnitId));
        view.setWindows(windowRows);

        PerfCyclePrepareView.Stats stats = new PerfCyclePrepareView.Stats();
        stats.setSheetCount(plan.roster.size());
        stats.setRaterListRows(plan.freezeRows);
        stats.setEtaskEstimate(plan.etaskEstimate);
        stats.setNoManagerCount(plan.noManagerCount);
        stats.setNoMainPostCount(plan.noMainPostCount);
        stats.setMultiMainPostCount(plan.multiMainPostCount);
        stats.setResolveFailEstimate(plan.resolveFailEstimate);
        view.setStats(stats);

        view.setGate(plan.freezeRows >= freezeBlockRows ? "block"
                : plan.freezeRows >= freezeWarnRows ? "warn" : "none");
    }

    /*--------------------------------- start ---------------------------------*/

    @Transactional
    @Override
    public PerfCycleStartResult start(PerfCycleStartDto dto) {
        PerfProject project = getStartableProject(dto == null ? null : dto.getProjectid());
        assertNoActiveCycle(project.getId());

        //1. 校验报告：error=0 才允许启动（prepare 显示用，start 服务端强制）
        PerfValidateReport report = validator.validate(project.getId());
        if (report.getErrorCount() > 0) {
            throw new RuntimeException("考核方案校验未通过（" + report.getErrorCount()
                    + " 个错误），请先在设计页修正后再启动");
        }

        //2. 入参校验
        String name = dto.getName() == null ? null : dto.getName().trim();
        if (name == null || name.isEmpty()) {
            throw new RuntimeException("周期名不能为空");
        }
        if (name.length() > NAME_MAX) {
            throw new RuntimeException("周期名不能超过 " + NAME_MAX + " 字");
        }
        LocalDate begin = parseDate(dto.getBegindate(), "考核期间起");
        LocalDate end = parseDate(dto.getEnddate(), "考核期间止");
        if (end.isBefore(begin)) {
            throw new RuntimeException("考核期间止不能早于起");
        }
        String beginD8 = begin.format(D8);
        String endD8 = end.format(D8);

        List<String> requestedAdded = cleanList(dto.getAddedLogins());
        List<String> requestedRemoved = cleanList(dto.getRemovedLogins());
        //剔除必须在考核范围解析结果内（解析器保序，包一层 LinkedHashSet 维持名单顺序）
        LinkedHashSet<String> baseScope =
                new LinkedHashSet<>(scopeResolver.resolveProjectScope(project.getPostscope()));
        assertRemovedInScope(baseScope, requestedRemoved);
        //加人只过启用账号闸（不要求在任主岗），停用/接口账号拒绝，与范围重复者忽略
        List<String> enabledAdded = enabledAddedOrThrow(requestedAdded);
        LinkedHashSet<String> finalLogins = new LinkedHashSet<>(baseScope);
        finalLogins.removeAll(requestedRemoved);
        Set<String> addedSet = new LinkedHashSet<>();
        for (String login : enabledAdded) {
            if (finalLogins.add(login)) {
                addedSet.add(login);
            }
        }
        if (finalLogins.isEmpty()) {
            throw new RuntimeException("考核对象为 0 人，不能启动考核周期");
        }
        //系数/个人说明键必须在最终名单内
        Map<String, BigDecimal> coefMap = normalizeCoef(dto.getCoefMap(), finalLogins);
        Map<String, String> noteMap = normalizeNotes(dto.getNoteMap(), finalLogins);

        //3. 规划（实时重算；含两级闸复核，防绕过 prepare 直调）
        PerfCyclePlanner.Plan plan = planner.plan(project, endD8, finalLogins, addedSet);
        if (plan.freezeRows >= freezeBlockRows) {
            throw new RuntimeException("预计冻结 360 名单 " + plan.freezeRows
                    + " 行，超过上限 " + freezeBlockRows + " 行；请先为 360 评价人组配置评价人数（抽样）后再启动");
        }

        //4. 装配 CONFJSON v4 并 insert 周期（uk 抢占）
        ConfSnapshot snapshot = confJsonAssembler.build(project.getId(), plan.windows);
        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();
        String needConfirm = "1".equals(project.getNeedconfirm()) ? "1" : "0";

        PerfCycle cycle = new PerfCycle();
        FarmDbFields.initInsertBean(cycle, currentUser);
        cycle.setId(FarmUUID.getUUID32());
        cycle.setProjectid(project.getId());
        cycle.setName(name);
        cycle.setBegindate(beginD8);
        cycle.setEnddate(endD8);
        cycle.setConfjson(confJsonAssembler.toJson(snapshot));
        cycle.setCstate("1".equals(needConfirm) ? "2" : "3");
        //F1b D-72：确认中周期按项目配置的工作日期限算截止日（NULL=不限期；负期限允许落过去日）；免确认保持 NULL
        if ("1".equals(needConfirm) && project.getConfirmdays() != null) {
            cycle.setConfirmdeadline(
                    org.farm2.perf.utils.PerfWorkdayTool.plusWorkdays(beginD8, project.getConfirmdays()));
        }
        cycle.setActiveguard("1");
        cycle.setIslatest("1");
        //周期名含 emoji 会 utf8 报错且文案不可读，与 sheet/rater_list 同法剥离（审查 M1）
        FarmEmojiUtils.emojiHandle(cycle);
        try {
            perfCycleDao.insert(cycle);
        } catch (DuplicateKeyException e) {
            throw new RuntimeException(friendlyCycleConflict(e, project, name), e);
        }
        perfCycleDao.flipOthersLatest(project.getId(), cycle.getId(), FarmTimeTool.getTimeDate14());

        //5. 考核表批量物化（F1-5 起统一走 PerfRuntimeWriter：ID/骨架/emoji/分批单点）
        Map<String, String> sheetIdByLogin = new LinkedHashMap<>();
        List<PerfSheet> sheets = new ArrayList<>(plan.roster.size());
        for (PerfCyclePlanner.Person p : plan.roster) {
            PerfSheet sheet = newSheet(cycle.getId(), p, needConfirm, coefMap.get(p.login),
                    noteMap.get(p.login), currentUser);
            sheetIdByLogin.put(p.login, sheet.getId());
            sheets.add(sheet);
        }
        runtimeWriter.insertSheets(sheets, currentUser);

        //F1b D-70：仅本人确认模式，同事务把新表上级复核位置 1 占位（无复核行；双签模式不动保持 0）
        if ("1".equals(needConfirm) && "0".equals(project.getNeedmgrconfirm())) {
            runtimeWriter.markNoMgrConfirm(cycle.getId(),
                    sheets.stream().map(PerfSheet::getId).toList(), FarmTimeTool.getTimeDate14());
        }

        //6. 360 名单冻结 + 不足下限台账（确定性抽签按真 cycleId；与花名册补建共用落库器）
        PerfCyclePlanner.Material material = planner.materializeRows(plan, cycle.getId(), sheetIdByLogin);
        runtimeWriter.insertRaterRows(cycle.getId(), material.raterRows, currentUser);
        runtimeWriter.insertFailRows(cycle.getId(), material.failRows, currentUser);

        //7. 窗口待开行
        batchInsertWindows(cycle.getId(), plan, currentUser);

        //8. SNAPJSON 挂接留档（最近一次启动快照）
        for (Map.Entry<String, String> entry : confJsonAssembler.gitemSnapshots(snapshot).entrySet()) {
            perfGitemMapper.updateSnapjson(entry.getKey(), entry.getValue());
        }

        //9. 审计（剔除/加人/系数覆盖清单入 AFTER）
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("proj_name", project.getName());
        after.put("cycle_name", name);
        after.put("begin_date", beginD8);
        after.put("end_date", endD8);
        after.put("roster_count", plan.roster.size());
        after.put("freeze_rows", material.raterRows.size());
        after.put("resolve_fail_count", material.failRows.size());
        after.put("window_count", plan.windows.size());
        after.put("added", new ArrayList<>(addedSet));
        after.put("removed", requestedRemoved);
        after.put("coef_overrides", new LinkedHashMap<>(coefMap));
        perfAuditService.append("CYCLE", cycle.getId(), "START", null, after, null);
        //F5（D-79）：周期启动事件，审计级 1 条；afterCommit 派发，事件异常被发射器吞掉不影响主事务
        //P8-2：携带花名册全员名单（Person.login）
        List<String> rosterKeys = plan.roster.stream().map(p -> p.login).toList();
        perfEventEmitter.emitCycleStart(cycle, project.getName(), plan.roster.size(), rosterKeys);
        //P8-2 阶段进入事件：需确认项目进确认中，免确认项目直达执行中（各发 1 条广播）
        if ("1".equals(needConfirm)) {
            stageEmitter.emitConfirmEnter(cycle);
            //P8-4 确认任务派活：员工 + 双签模式下的经理 union 去重，剔 NONE/空白；仅本人模式不含经理
            java.util.LinkedHashSet<String> confirmRoster = new java.util.LinkedHashSet<>();
            for (PerfCyclePlanner.Person p : plan.roster) {
                if (p.login != null && !p.login.isBlank()) {
                    confirmRoster.add(p.login);
                }
            }
            if (!"0".equals(project.getNeedmgrconfirm())) {
                for (PerfCyclePlanner.Person p : plan.roster) {
                    if (p.mgrkey != null && !p.mgrkey.isBlank() && !"NONE".equals(p.mgrkey)) {
                        confirmRoster.add(p.mgrkey);
                    }
                }
            }
            perfEventEmitter.emitConfirmTask(cycle, List.copyOf(confirmRoster), cycle.getConfirmdeadline());
        } else {
            stageEmitter.emitExecutionEnter(cycle);
        }

        PerfCycleStartResult result = new PerfCycleStartResult();
        result.setCycleId(cycle.getId());
        result.setCycleName(name);
        result.setCstate(cycle.getCstate());
        result.setSheetCount(plan.roster.size());
        result.setRaterListRows(material.raterRows.size());
        result.setResolveFailCount(material.failRows.size());
        result.setWindowCount(plan.windows.size());
        return result;
    }

    /*--------------------------------- query ---------------------------------*/

    @Override
    public DataResult searchCycle(DataQuery query) {
        applyCategoryFilter(query);
        return perfCycleDao.queryData(query);
    }

    /**
     * R48：CATEGORYID 规则拦截——周期表无分类列，先按 treecode 解析子树全部分类，
     * 再查出归属项目 ID，改写为参数化 PROJECTID IN（空集=恒假返回空页）。
     * 分类 ID 来自前端左树（DB 主键），项目 ID 经 SqlRule 占位符绑定，无注入面。
     */
    private void applyCategoryFilter(DataQuery query) {
        Object categoryId = query.getRuleValue("CATEGORYID");
        if (categoryId == null || StringUtils.isBlank(categoryId.toString())) {
            return;
        }
        String cid = categoryId.toString();
        query.removeRule("CATEGORYID");
        //未分类虚拟节点：项目 CATEGORYID 为空（NULL 或空串）
        if (NAV_UNCAT_ID.equals(cid)) {
            query.addRule(new SqlRule(" and A.PROJECTID IN ("
                    + "SELECT ID FROM PERF_PROJECT WHERE STATE = '1' "
                    + "AND (CATEGORYID IS NULL OR CATEGORYID = ''))"));
            return;
        }
        //findSubNodes 按 treecode 前缀匹配，含自身；分类已删→空集
        List<PerfPtype> subtree = perfPtypeDao.findById(cid) == null
                ? List.of() : perfPtypeDao.findSubNodes(cid);
        List<String> categoryIds = subtree.stream().map(PerfPtype::getId).toList();
        List<String> projectIds = perfProjectDao.findIdsByCategories(categoryIds);
        if (projectIds.isEmpty()) {
            query.addRule(new SqlRule(" and 1=0"));
            return;
        }
        String placeholders = String.join(",", projectIds.stream().map(x -> "?").toList());
        query.addRule(new SqlRule(" and A.PROJECTID IN (" + placeholders + ")",
                projectIds.toArray(new String[0])));
    }

    @Override
    public Map<String, Integer> cycleNavStats(String archiveScope) {
        if (!List.of("0", "1").contains(archiveScope)) {
            throw new RuntimeException("归档档位只支持0非归档或1已归档");
        }
        Map<String, Integer> stats = new LinkedHashMap<>();
        for (Map<String, Object> row : perfCycleDao.countByProject(archiveScope)) {
            Object pid = row.get("PROJECTID");
            Object cnt = row.get("CNT");
            if (pid != null && cnt instanceof Number n) {
                stats.put(pid.toString(), n.intValue());
            }
        }
        return stats;
    }

    /*--------------------------------- 强停（F1-5，详设 §5.3/§2.2；R3d 改 lock-first，§20.5 第 1 条） ---------------------------------*/

    /** 可强停周期态（与 PerfCycleMapper.stopCycle 的期望态 WHERE 同集合，单点维护防漂移） */
    private static final Set<String> STOPPABLE_CSTATES = Set.of("2", "3", "4", "5", "6");

    @Transactional
    @Override
    public void stop(String cycleId, String reason) {
        String cleaned = FarmEmojiUtils.removeEmoji(reason == null ? "" : reason.trim());
        if (cleaned.isEmpty()) {
            throw new RuntimeException("强停原因不能为空");
        }
        if (cleaned.length() > NOTE_MAX) {
            throw new RuntimeException("强停原因不能超过 " + NOTE_MAX + " 字");
        }
        //R3d lock-first：周期行 FOR UPDATE 拿 X 锁后再当前读校验。全部申诉写口（创建/分派/办结/
        //作废/撤回）与本方法共用同一把周期锁，先到先得，迟到方按锁内现态友好拒绝，不会互穿。
        PerfCycle cycle = perfCycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        String cstate = cycle.getCstate();
        if ("8".equals(cstate)) {
            throw new RuntimeException("该周期已停止，无需重复操作");
        }
        if ("7".equals(cstate)) {
            throw new RuntimeException("该周期已发布（终态），不能强停");
        }
        if (!STOPPABLE_CSTATES.contains(cstate)) {
            throw new RuntimeException("周期当前状态不允许强停（仅确认中~公示中的周期可停）");
        }
        String before = cstate;
        String now = FarmTimeTool.getTimeDate14();
        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();
        String editor = currentUser == null ? "NONE" : currentUser.getLoginname();
        //锁内翻转：原期望态 WHERE 降级为锁内断言（双保险），0 行=内部不一致，整笔回滚不产生半状态
        int rows = perfCycleDao.stopCycle(cycleId, now, editor);
        if (rows == 0) {
            throw new RuntimeException("周期状态已变化，强停失败，请刷新后重试");
        }
        //R3d 申诉取消扫描：仍在同一把周期 X 锁内，逐单按 ID 序 FOR UPDATE 终止 1/2/3 态工单
        //（4 已办结不动），与申诉各写口串行化，杜绝 7/8 态僵尸工单
        int canceledAppeals = appealService.cancelOpenByCycleStop(cycleId, cycle.getName(), cleaned, editor);
        //连带：窗口→3、未交任务→4（已交/跳过保留原态）、台账→4；ISLATEST 保留（重启口径靠它）
        //2026-11-20 跨表锁序统一（审查余账②）：窗口关闭必须先于任务关闭（window→etask），
        //与关窗 closeWindow、共评保存/重开的跨表加锁顺序同向。旧顺序 etask→window 与 closeWindow
        //的 window→etask 相反，而强停与关窗不共享周期行锁（closeWindow 仅普通读周期不加锁），
        //同秒并发可成 etask↔window 跨表死锁环。两个 UPDATE 相互独立、无业务顺序依赖，交换安全；
        //未交任务 1→4、窗口→3 均在 freezeOnCycleStop 之前完成（N2 硬约束不受影响）
        int closedWindows = perfCycleWindowMapper.closeActiveByCycle(cycleId, now, editor);
        int closedTasks = perfEtaskMapper.closeUnsubmittedByCycle(cycleId, now, editor);
        int discardedFails = perfResolveFailMapper.discardActiveByCycle(cycleId, now, editor);
        //F5（D-82）：废弃周期的重算待办不再有意义，物理清活跃重试行（待人工行 ACTIVEGUARD=NULL 保留）
        recalcRetryService.deleteActiveByCycle(cycleId);
        //F7-S3 刀5a：共评组周期级定格——门面内共同锁后逐组冻结有共评行的 4 型组并写 SHARED_FREEZE 审计；
        //未交任务 1→4、窗口→3 已在上方完成（N2 硬约束），无共评行零操作
        int frozenSharedRows = sharedService.freezeOnCycleStop(cycleId, cleaned);

        Map<String, Object> beforeMap = new LinkedHashMap<>();
        beforeMap.put("cstate", before);
        Map<String, Object> afterMap = new LinkedHashMap<>();
        afterMap.put("cstate", "8");
        afterMap.put("reason", cleaned);
        afterMap.put("closed_tasks", closedTasks);
        afterMap.put("closed_windows", closedWindows);
        afterMap.put("discarded_fails", discardedFails);
        afterMap.put("frozen_shared_rows", frozenSharedRows);
        afterMap.put("canceled_appeals", canceledAppeals);
        afterMap.put("islatest_kept", cycle.getIslatest());
        perfAuditService.append("CYCLE", cycleId, "STOP", beforeMap, afterMap, cleaned);
        //F5（D-80）：周期终止事件（TERMINATE 非 STOP，避免配置页显示"流程终止"歧义）
        //P8-2：携带周期全部被考核人名单
        List<String> stopRoster = perfSheetDao.listByCycle(cycleId).stream()
                .map(PerfSheet::getObjkey).toList();
        perfEventEmitter.emitCycleTerminate(cycle, cleaned, stopRoster);
    }

    /*--------------------------------- R49 删除周期（仅待启动/已停止） ---------------------------------*/

    /** 允许物理删除的周期态：1 待启动（向导空壳）、8 已停止（终态废弃） */
    private static final Set<String> DELETABLE_CSTATES = Set.of("1", "8");

    @Transactional
    @Override
    public void deleteCycle(String cycleId) {
        //R3d 刀2：周期行 FOR UPDATE 拿锁后再当前读校验，与强停/全部申诉写口在同一把锁上互斥，
        //杜绝删除进行中并发写子表留下孤儿行
        PerfCycle cycle = perfCycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!DELETABLE_CSTATES.contains(cycle.getCstate())) {
            throw new RuntimeException("仅待启动或已停止的周期可以删除；其他状态禁止删除");
        }
        //审计级联（状态闸后第一步）：CYCLEID 为空的升级前老审计要靠反查 17 张对象表认祖归宗，
        //对象表一旦删光反查永久失效，故必须先于全部级联删除；末尾 DELETE 追责行后写，不在本次清理范围
        perfAuditService.deleteCycleScopedAudits(cycleId);
        //F3-3 附件平衡：级联删票前先注销全周期评分附件归属（引用计数归零的文件回临时态由定时任务物理清）
        Set<String> fileValueKeys = attachmentService.collectFileValueKeys(
                cycleSchemeAssembler.assemble(cycle, Set.of()));
        if (!fileValueKeys.isEmpty()) {
            attachmentService.cancelByRows(perfScoreMapper.listIdValuesByCycle(cycleId), fileValueKeys);
        }
        //F7-S3 刀5c：共评行级联——先逐行注销 PERF_SHARED_SCORE 附件归属再物理删行，防孤儿文件/孤儿数据
        sharedService.cascadeDeleteCycle(cycleId);
        //级联顺序：先清依附考核表/任务的子表，再清花名册，最后删主表（单事务，任一失败全回滚）
        perfScoreMapper.deleteByCycleId(cycleId);
        perfCheckinMapper.deleteByCycleId(cycleId);
        perfKeyeventMapper.deleteByCycleId(cycleId);
        perfDynitemMapper.deleteByCycleId(cycleId);
        perfEtaskMapper.deleteByCycleId(cycleId);
        perfResolveFailMapper.deleteByCycleId(cycleId);
        perfRaterListMapper.deleteByCycleId(cycleId);
        perfCycleWindowMapper.deleteByCycleId(cycleId);
        //P5：先清结果版本快照/影响明细/版本主表；物理删除连待人工重算历史也清零。
        resultVersionCleanupService.deleteAllByCycle(cycleId);
        recalcRetryService.deleteAllByCycle(cycleId);
        //R3d：申诉整块级联（工单/处理日志/草稿快照块/证据附件归属），依附考核表须先于表删除；
        //能删的周期仅待启动/已停止，此时申诉办理闸口已关，工单均为死信
        appealService.cascadeDeleteCycle(cycleId);
        //P5-R2b：公示名单依附考核表，先于考核表物理清空，零残留进真机清单
        perfPublicMapper.deleteByCycleId(cycleId);
        //R4b：结果规则执行记录与点评面谈记录同样依附考核表，先于花名册清空（终检 15→17 表）
        rrunMapper.deleteByCycleId(cycleId);
        interviewMapper.deleteByCycleId(cycleId);
        perfSheetMapper.deleteByCycleId(cycleId);
        //R3d 刀2 零残留终检：17 张按 CYCLEID 清理的子表必须全部删净，任一有残留即抛异常回滚，
        //主表不删、不留半状态（chunk 块表与 appeal_log 的属主断言在两个清理门面内闭环）
        assertNoResidue(cycleId);
        perfCycleDao.deleteById(cycleId);
        //过程审计已在流程开头级联清掉；此处仅留 DELETE 追责行（谁删了这个周期），合规留痕不断
        Map<String, Object> beforeMap = new LinkedHashMap<>();
        beforeMap.put("cstate", cycle.getCstate());
        beforeMap.put("name", cycle.getName());
        beforeMap.put("projectid", cycle.getProjectid());
        perfAuditService.append("CYCLE", cycleId, "DELETE", beforeMap, null, null);
    }

    @Override
    public org.farm2.perf.dto.publicity.PerfPublishGateView publishGate(String cycleId) {
        org.farm2.perf.archive.PerfCycleArchiveGuard.requireNotArchived(perfCycleDao.findById(cycleId));
        //只读视图，委托申诉域装配（appealService 为 @Lazy 字段，拆 appeal→calibration→cycle 构造器循环）
        return appealService.buildPublishGateView(cycleId);
    }

    @Override
    public org.farm2.perf.dto.process.IdResult publish(String cycleId) {
        //R4a 正式发布委托独立服务：四闸锁内重查 + 6→7 窄 CAS，手动入口与自动发布扫描器共用
        return publishService.publish(cycleId);
    }

    @Override
    public org.farm2.perf.dto.process.IdResult forcePublish(String cycleId, String reason) {
        //独立强制入口仍走同一发布事务；只允许跳过双期限，其余硬闸不变
        return publishService.forcePublish(cycleId, reason);
    }

    /**
     * R3d 刀2：删周期主表前核验全部按 CYCLEID 清理的子表零残留（详设 §9.10 各步影响行数断言）。
     * 终检比逐行 affected 对账更直接——无论中间哪一步漏删，这里必抓到；任一表残留即抛异常，
     * 主表不删、整笔事务回滚。chunk 块表与 appeal_log 无 CYCLEID，由两个清理门面做属主断言。
     */
    private void assertNoResidue(String cycleId) {
        List<Map<String, Object>> rows = cleanupVerifyMapper.listResidueCounts(cycleId);
        List<String> dirty = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object n = row.get("N");
            if (n instanceof Number num && num.longValue() > 0) {
                Object t = row.get("T");
                dirty.add(t == null ? "未知表" : t.toString());
            }
        }
        if (!dirty.isEmpty()) {
            throw new RuntimeException("删除周期失败：以下数据表仍有残留数据，请联系管理员核查："
                    + String.join("、", dirty));
        }
    }

    /*--------------------------------- 详情四区（F1-5，详设 §5.3） ---------------------------------*/

    @Override
    public PerfCycleDetailView detail(String cycleId) {
        PerfCycle cycle = requireCycle(cycleId);
        org.farm2.perf.archive.PerfCycleArchiveGuard.requireNotArchived(cycle);
        ConfSnapshot snapshot = parseConf(cycle);

        PerfCycleDetailView view = new PerfCycleDetailView();
        PerfCycleDetailView.CycleBrief brief = new PerfCycleDetailView.CycleBrief();
        brief.setId(cycle.getId());
        brief.setName(cycle.getName());
        brief.setProjectid(cycle.getProjectid());
        PerfProject project = perfProjectDao.findById(cycle.getProjectid());
        brief.setProjectName(project == null ? cycle.getProjectid() : project.getName());
        brief.setBegindate(cycle.getBegindate());
        brief.setEnddate(cycle.getEnddate());
        brief.setCstate(cycle.getCstate());
        brief.setIslatest(cycle.getIslatest());
        brief.setCtime(cycle.getCtime());
        //F1b 扩2：确认卡片随详情同返（截止日取活表、两开关取冻结快照，免确认项目不装配统计）
        brief.setConfirmdeadline(cycle.getConfirmdeadline());
        brief.setNeedConfirm(snapshot.getProject().isNeedConfirm());
        brief.setNeedMgrConfirm(snapshot.getProject().isNeedMgrConfirm());
        //R2c 阶段状态卡：公示双期限随详情同返（5 态为 null，开始公示后有值）
        brief.setPublishBegin(cycle.getPublishbegin());
        brief.setPublishEnd(cycle.getPublishend());
        brief.setAppealEnd(cycle.getAppealend());
        brief.setCalibtime(cycle.getCalibtime());
        brief.setResultRev(cycle.getResultrev());
        //R2c 校准中给阶段卡预演期限（与考核结果 sheets 同口径：v4 且天数齐全才算，否则 null）
        if ("5".equals(cycle.getCstate()) && snapshot.getVersion() == 4
                && snapshot.getProject().getPublishDays() != null
                && snapshot.getProject().getAppealDays() != null) {
            String now14 = FarmTimeTool.getTimeDate14();
            brief.setProjectedPublishEnd(org.farm2.perf.utils.PerfPublicityDeadlineTool
                    .endOfDayAfterWorkdays(now14, snapshot.getProject().getPublishDays()));
            brief.setProjectedAppealEnd(org.farm2.perf.utils.PerfPublicityDeadlineTool
                    .endOfDayAfterWorkdays(now14, snapshot.getProject().getAppealDays()));
        }
        view.setCycle(brief);
        if (brief.isNeedConfirm()) {
            view.setConfirmStats(perfConfirmService.confirmStats(cycleId));
        }

        //进度总览：考核表按表态计数 + 特殊处理人数
        PerfCycleDetailView.SheetStats sheetStats = new PerfCycleDetailView.SheetStats();
        List<PerfCycleDetailView.StateCount> bySstate = new ArrayList<>();
        int total = 0;
        for (Map<String, Object> row : perfSheetMapper.statsSstateByCycle(cycleId)) {
            int cnt = ((Number) row.get("CNT")).intValue();
            bySstate.add(new PerfCycleDetailView.StateCount(String.valueOf(row.get("ST")), cnt));
            total += cnt;
        }
        sheetStats.setTotal(total);
        sheetStats.setExempt(perfSheetMapper.countExemptByCycle(cycleId));
        //SSTATE=6 表示考核表进入公示阶段，不代表此人已入选对外名单；真实名单人数独立计数。
        sheetStats.setPublicityTotal(perfPublicMapper.countByCycle(cycleId));
        sheetStats.setBySstate(bySstate);
        view.setSheetStats(sheetStats);

        //圈定工作台（只读）：被 6 型引用的组（冻结口径）× 名单态分布。先于窗口区计算：
        //F2b-2 窗口行的开窗合规闸（pickReady）复用 360 组合规聚合，避免两套查询
        List<PerfCycleDetailView.RaterStat> raterStats = buildRaterStats(snapshot, cycleId);
        view.setRaterStats(raterStats);

        //窗口区：CONFJSON 冻结评价组全集 × 运行态行（未建行组也列出，供手动建窗定位）
        view.setWindows(buildWindowRows(snapshot, cycleId, raterStats));

        //失败台账统计（SQL 别名 FS=处置态，与名单 GID/LS 两键风格区分）
        PerfCycleDetailView.FailStats failStats = new PerfCycleDetailView.FailStats();
        List<PerfCycleDetailView.StateCount> byFstate = new ArrayList<>();
        int failTotal = 0;
        for (Map<String, Object> row : perfResolveFailMapper.statsFstateByCycle(cycleId)) {
            int cnt = ((Number) row.get("CNT")).intValue();
            String st = String.valueOf(row.get("FS"));
            byFstate.add(new PerfCycleDetailView.StateCount(st, cnt));
            failTotal += cnt;
            if ("1".equals(st)) {
                failStats.setPending(cnt);
            }
        }
        failStats.setTotal(failTotal);
        failStats.setByFstate(byFstate);
        //结案数（已废弃+系统自动跳过）：byFstate 无法拆 FSTATE=3 的人工/系统，单独聚合供前端开关提示
        failStats.setClosed(perfResolveFailMapper.countClosedByCycle(cycleId));
        view.setFailStats(failStats);

        //冻结名映射（台账/单元展示回填；改方案定义不影响本场）
        if (snapshot.getGroups() != null) {
            for (Scheme.Group g : snapshot.getGroups()) {
                view.getGroupNames().put(g.getId(), g.getName());
            }
        }
        if (snapshot.getUnits() != null) {
            for (Scheme.Unit u : snapshot.getUnits()) {
                view.getUnitNames().put(u.getId(), u.getName());
            }
        }

        //F2a-3 进度看板：评价组×评价人单元计数（7 型数据提取列留 F6）
        view.setProgress(progressBoardBuilder.build(snapshot, cycleId));
        return view;
    }

    private List<PerfCycleDetailView.WindowRow> buildWindowRows(ConfSnapshot snapshot, String cycleId,
                                                                List<PerfCycleDetailView.RaterStat> raterStats) {
        //F2c-2：运行态窗口行按单元 ID 索引（每单元一窗）
        Map<String, PerfCycleWindow> windowByUnitId = new LinkedHashMap<>();
        for (PerfCycleWindow w : perfCycleWindowMapper.listByCycle(cycleId)) {
            if (w.getUnitid() != null) {
                windowByUnitId.put(w.getUnitid(), w);
            }
        }
        //快照中配置了窗口（启动即建行）的单元
        Set<String> configuredUnitIds = new LinkedHashSet<>();
        if (snapshot.getWindows() != null) {
            for (ConfSnapshot.Window w : snapshot.getWindows()) {
                configuredUnitIds.add(w.getUnitId());
            }
        }
        //组/单元索引
        Map<String, Scheme.Group> groupById = new LinkedHashMap<>();
        if (snapshot.getGroups() != null) {
            for (Scheme.Group g : snapshot.getGroups()) {
                groupById.put(g.getId(), g);
            }
        }
        List<Scheme.Unit> units = snapshot.getUnits() == null ? List.of() : snapshot.getUnits();
        Map<String, Scheme.Unit> unitById = new LinkedHashMap<>();
        //同组单元按 unitkey 查（SHOWUNITS 存 key）
        Map<String, Map<String, Scheme.Unit>> unitByGroupAndKey = new LinkedHashMap<>();
        //组 grpkey→组 id（REFGROUPS 存 key）
        Map<String, String> groupIdByGrpKey = new LinkedHashMap<>();
        for (Scheme.Group g : groupById.values()) {
            if (g.getGrpkey() != null) {
                groupIdByGrpKey.put(g.getGrpkey(), g.getId());
            }
        }
        for (Scheme.Unit u : units) {
            unitById.put(u.getId(), u);
            unitByGroupAndKey.computeIfAbsent(u.getGroupId(), k -> new LinkedHashMap<>())
                    .put(u.getUnitkey(), u);
        }
        Map<String, PerfCycleDetailView.RaterStat> statByRaterGroup = new LinkedHashMap<>();
        for (PerfCycleDetailView.RaterStat stat : raterStats) {
            statByRaterGroup.put(stat.getGroupId(), stat);
        }

        //单元按 组树路径（根→自身祖先位次）→单元位次 排序，同组相邻、口径同设计器树顺序
        Map<String, List<Integer>> groupPathIndex = PerfTreeOrderUtils.buildGroupPathIndex(
                groupById.values().stream()
                        .map(g -> new PerfTreeOrderUtils.TreeGroup(g.getId(), g.getParentId(), g.getSortcode()))
                        .toList());
        List<Scheme.Unit> ordered = new ArrayList<>(units);
        ordered.sort(PerfTreeOrderUtils.unitComparator(groupPathIndex,
                Scheme.Unit::getGroupId, Scheme.Unit::getSortcode, Scheme.Unit::getId));

        List<PerfCycleDetailView.WindowRow> out = new ArrayList<>();
        for (Scheme.Unit u : ordered) {
            Scheme.Group owner = groupById.get(u.getGroupId());
            PerfCycleDetailView.WindowRow row = new PerfCycleDetailView.WindowRow();
            row.setUnitId(u.getId());
            row.setUnitName(u.getName());
            row.setGroupId(u.getGroupId());
            row.setGroupName(owner == null ? null : owner.getName());
            row.setConfigured(configuredUnitIds.contains(u.getId()));
            PerfCycleWindow rt = windowByUnitId.get(u.getId());
            if (rt != null) {
                row.setWinbegin(rt.getWinbegin());
                row.setWinend(rt.getWinend());
                row.setWstate(rt.getWstate());
                row.setOpentime(rt.getOpentime());
                row.setClosetime(rt.getClosetime());
            }
            //开窗合规闸（单元维度）：6 型单元只引一个 360 组，非 6 型恒就绪
            List<String> unready = new ArrayList<>();
            if ("6".equals(u.getEvaltype())) {
                String rgid = PerfEvalRefUtils.raterGroupIdOf(u.getEvalref());
                PerfCycleDetailView.RaterStat stat = rgid == null ? null : statByRaterGroup.get(rgid);
                if (stat != null) {
                    unready.addAll(stat.getUnreadyNames());
                }
            }
            row.setPickReady(unready.isEmpty());
            row.setUnreadyNames(unready);
            //前置软提醒（19.5.8）：E1 回显边 + E2 引用组边，前置窗未关（含无窗行）即未就绪
            PrereqView prereq = buildPrereq(u, unitById, unitByGroupAndKey, groupById,
                    groupIdByGrpKey, windowByUnitId);
            row.setPrereqEchoNames(prereq.echoNames());
            row.setPrereqRefGroupNames(prereq.refGroupNames());
            row.setPrereqNames(prereq.allNames());
            row.setPrereqReady(prereq.allNames().isEmpty());
            out.add(row);
        }
        return out;
    }

    /**
     * 计算单元的前置依赖分类（F2c-2 软提醒）：
     * E1=SHOWUNITS 同组前排回显源单元；E2=所属组 REFGROUPS 引用组的全部单元（全对全）。
     * 前置单元无窗口行或 WSTATE≠3 即未就绪。
     */
    private PrereqView buildPrereq(Scheme.Unit self, Map<String, Scheme.Unit> unitById,
                                   Map<String, Map<String, Scheme.Unit>> unitByGroupAndKey,
                                   Map<String, Scheme.Group> groupById,
                                   Map<String, String> groupIdByGrpKey,
                                   Map<String, PerfCycleWindow> windowByUnitId) {
        //E1：回显源（UNITKEY → 同组单元 id）
        Set<String> echoIds = new LinkedHashSet<>();
        if (self.getShowUnits() != null) {
            Map<String, Scheme.Unit> siblings = unitByGroupAndKey.getOrDefault(self.getGroupId(), Map.of());
            for (String key : self.getShowUnits()) {
                Scheme.Unit pre = siblings.get(key);
                if (pre != null) {
                    echoIds.add(pre.getId());
                }
            }
        }
        //E2：所属组 REFGROUPS（GRPKEY → 被引组全部单元 id；全对全），组内任一单元窗未关则该组上榜
        Set<String> refUnitIds = new LinkedHashSet<>();
        Set<String> unreadyRefGroupIds = new LinkedHashSet<>();
        Scheme.Group owner = groupById.get(self.getGroupId());
        if (owner != null && owner.getRefGroups() != null) {
            for (String grpKey : owner.getRefGroups()) {
                String refGroupId = groupIdByGrpKey.get(grpKey);
                if (refGroupId == null) {
                    continue;
                }
                for (Scheme.Unit refUnit : unitById.values()) {
                    if (refGroupId.equals(refUnit.getGroupId())) {
                        refUnitIds.add(refUnit.getId());
                        if (!isClosedWindow(windowByUnitId, refUnit.getId())) {
                            unreadyRefGroupIds.add(refGroupId);
                        }
                    }
                }
            }
        }
        //未关前置单元全集（E1 在前 E2 在后，去重保序），并拆出回显边单元名
        Set<String> allIds = new LinkedHashSet<>();
        allIds.addAll(echoIds);
        allIds.addAll(refUnitIds);
        List<String> allNames = new ArrayList<>();
        List<String> echoNames = new ArrayList<>();
        for (String id : allIds) {
            if (isClosedWindow(windowByUnitId, id)) {
                continue;
            }
            Scheme.Unit pre = unitById.get(id);
            if (pre == null) {
                continue;
            }
            //跨组同名单元（多个组都有「本人」）须带组前缀，否则按名去重会合并、悬停明细分不清来源
            Scheme.Group preGroup = groupById.get(pre.getGroupId());
            String fullName = (preGroup == null || preGroup.getName() == null
                    ? "" : preGroup.getName() + "/") + pre.getName();
            if (!allNames.contains(fullName)) {
                allNames.add(fullName);
            }
            //回显边是同组前排单元，组内单元名唯一，标签保持短名不带前缀
            if (echoIds.contains(id) && !echoNames.contains(pre.getName())) {
                echoNames.add(pre.getName());
            }
        }
        List<String> refGroupNames = new ArrayList<>();
        for (String gid : unreadyRefGroupIds) {
            Scheme.Group g = groupById.get(gid);
            if (g != null && !refGroupNames.contains(g.getName())) {
                refGroupNames.add(g.getName());
            }
        }
        return new PrereqView(echoNames, refGroupNames, allNames);
    }

    /** 前置单元窗已关定格（WSTATE=3）才算就绪；无窗口行/待开/开窗中均为未就绪 */
    private static boolean isClosedWindow(Map<String, PerfCycleWindow> windowByUnitId, String unitId) {
        PerfCycleWindow w = windowByUnitId.get(unitId);
        return w != null && "3".equals(w.getWstate());
    }

    /** 前置依赖分类结果（回显边单元名/引用边组名/未关前置单元全集名） */
    private record PrereqView(List<String> echoNames, List<String> refGroupNames, List<String> allNames) {
    }

    private List<PerfCycleDetailView.RaterStat> buildRaterStats(ConfSnapshot snapshot, String cycleId) {
        //被引用组（冻结）：units 段 evaltype=6 的 EVALREF 引用，组参数取 raterGroups 冻结段
        Map<String, ConfSnapshot.RaterGroup> frozen = new LinkedHashMap<>();
        if (snapshot.getRaterGroups() != null) {
            for (ConfSnapshot.RaterGroup rg : snapshot.getRaterGroups()) {
                frozen.put(rg.getId(), rg);
            }
        }
        Set<String> referenced = new LinkedHashSet<>();
        //F2c-2 冻结判定（与 PerfRaterPickServiceImpl.assertGroupNotFrozen 同口径）：
        //一次查窗口态，6 型引用单元中 WSTATE=3 者按组收集单元名，供 raterStats 界面收口
        Map<String, String> wstateByUnit = new LinkedHashMap<>();
        for (PerfCycleWindow w : perfCycleWindowMapper.listByCycle(cycleId)) {
            if (w.getUnitid() != null) {
                wstateByUnit.put(w.getUnitid(), w.getWstate());
            }
        }
        Map<String, List<String>> frozenUnitsByGroup = new LinkedHashMap<>();
        if (snapshot.getUnits() != null) {
            for (Scheme.Unit u : snapshot.getUnits()) {
                if ("6".equals(u.getEvaltype())) {
                    String rgid = PerfEvalRefUtils.raterGroupIdOf(u.getEvalref());
                    if (rgid != null) {
                        referenced.add(rgid);
                        if ("3".equals(wstateByUnit.get(u.getId()))) {
                            frozenUnitsByGroup.computeIfAbsent(rgid, k -> new ArrayList<>()).add(u.getName());
                        }
                    }
                }
            }
        }
        Map<String, Map<String, Integer>> counts = new LinkedHashMap<>();
        for (Map<String, Object> row : perfRaterListMapper.statsGroupByCycle(cycleId)) {
            counts.computeIfAbsent(String.valueOf(row.get("GID")), k -> new LinkedHashMap<>())
                    .put(String.valueOf(row.get("LS")), ((Number) row.get("CNT")).intValue());
        }
        //合规聚合（F2b）：一次拉考核表名映射，各组三态全量名单按 sheet 分组，与表格合规列同尺判定
        Map<String, String> sheetNames = new LinkedHashMap<>();
        for (PerfSheet s : perfSheetDao.listByCycle(cycleId)) {
            sheetNames.put(s.getId(), s.getObjname());
        }
        //F2b-2：HR 快照一次加载，供各组算"有效名单中的停用/离职评价人"标记
        org.farm2.hr.service.HrEmpStatusClassifier.Snapshot hrSnapshot =
                resolveContextFactory.loadHrSnapshot();
        List<PerfCycleDetailView.RaterStat> out = new ArrayList<>();
        for (String rgid : referenced) {
            PerfCycleDetailView.RaterStat stat = new PerfCycleDetailView.RaterStat();
            stat.setGroupId(rgid);
            ConfSnapshot.RaterGroup f = frozen.get(rgid);
            if (f != null) {
                stat.setGroupName(f.getName());
                stat.setPickmode(f.getPickMode());
                stat.setRatercount(f.getRaterCount());
                stat.setMinvotes(f.getMinVotes());
            } else {
                stat.setGroupName(rgid);
            }
            Map<String, Integer> dist = counts.getOrDefault(rgid, Map.of());
            stat.setL1(dist.getOrDefault("1", 0));
            stat.setL2(dist.getOrDefault("2", 0));
            stat.setL3(dist.getOrDefault("3", 0));
            stat.setTotal(stat.getL1() + stat.getL2() + stat.getL3());
            fillCompliance(stat, f, perfRaterListMapper.listByCycleGroup(cycleId, rgid),
                    sheetNames, hrSnapshot);
            List<String> frozenUnits = frozenUnitsByGroup.getOrDefault(rgid, List.of());
            stat.setFrozen(!frozenUnits.isEmpty());
            stat.setFrozenUnitNames(frozenUnits);
            out.add(stat);
        }
        return out;
    }

    /**
     * 组级合规聚合：按考核表分组统计 [已圈, 可用, 总数]，逐表套三级合规线
     * （M→N→候选总数；圈定档看已圈、直发档看可用），产出合规被评人数与未达标名单。
     */
    private void fillCompliance(PerfCycleDetailView.RaterStat stat, ConfSnapshot.RaterGroup f,
                                List<PerfRaterList> rows, Map<String, String> sheetNames,
                                org.farm2.hr.service.HrEmpStatusClassifier.Snapshot hrSnapshot) {
        Map<String, int[]> bySheet = new LinkedHashMap<>();
        //F2b-2 停用标记：有效名单（与 ResolveContext.selectedOf 同口径——直发档非回避即有效）中的停用/离职/非启用账号
        boolean directIssue = f != null && "1".equals(f.getPickMode());
        List<String> disabled = new ArrayList<>();
        for (PerfRaterList r : rows) {
            int[] c = bySheet.computeIfAbsent(r.getSheetid(), k -> new int[3]);
            c[2]++;
            if ("2".equals(r.getLstate())) {
                c[0]++;
                c[1]++;
            } else if ("1".equals(r.getLstate())) {
                c[1]++;
            }
            boolean effective = "2".equals(r.getLstate()) || (directIssue && "1".equals(r.getLstate()));
            if (effective && isDisabled(r.getCandidatekey(), hrSnapshot)
                    && !disabled.contains(r.getCandname())) {
                disabled.add(r.getCandname());
            }
        }
        stat.setDisabledNames(disabled);
        boolean direct = f == null || !"2".equals(f.getPickMode());
        int ready = 0;
        List<String> unready = new ArrayList<>();
        for (Map.Entry<String, int[]> e : bySheet.entrySet()) {
            int[] c = e.getValue();
            int threshold;
            if (f != null && f.getMinVotes() != null) {
                threshold = f.getMinVotes();
            } else if (f != null && f.getRaterCount() != null) {
                threshold = f.getRaterCount();
            } else {
                threshold = c[2]; //M/N 皆空：全员档满员才合规
            }
            int cnt = direct ? c[1] : c[0];
            if (cnt >= threshold) {
                ready++;
            } else {
                unready.add(sheetNames.getOrDefault(e.getKey(), e.getKey()));
            }
        }
        stat.setSheetCount(bySheet.size());
        stat.setReadyCount(ready);
        stat.setUnreadyNames(unready);
    }

    /** 停用判定（与解析器 activeOnly 双闸同口径）：HR 离职/退休，或不在启用账号全集 */
    private boolean isDisabled(String userkey,
                               org.farm2.hr.service.HrEmpStatusClassifier.Snapshot hrSnapshot) {
        if (hrSnapshot == null || userkey == null) {
            return false;
        }
        String code = hrSnapshot.statusCodes().get(userkey);
        return "3".equals(code) || "4".equals(code) || !hrSnapshot.universe().contains(userkey);
    }

    /*--------------------------------- 手动建窗（F1-5；开窗执行归 F2a） ---------------------------------*/

    @Transactional
    @Override
    public void createManualWindow(String cycleId, String unitId, String winBeginD8, String winEndD8) {
        PerfCycle cycle = requireActiveCycle(cycleId);
        ConfSnapshot snapshot = parseConf(cycle);
        Scheme.Unit target = findSnapshotUnit(snapshot, unitId);
        for (PerfCycleWindow w : perfCycleWindowMapper.listByCycle(cycleId)) {
            if (w.getUnitid() != null && w.getUnitid().equals(unitId)) {
                throw new RuntimeException("该评价人单元已存在窗口运行态行（每单元一窗，不能重复建）");
            }
        }
        LocalDate begin = parseDate(winBeginD8, "窗口起始日");
        LocalDate end = parseDate(winEndD8, "窗口截止日");
        if (end.isBefore(begin)) {
            throw new RuntimeException("窗口截止日不能早于起始日");
        }
        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();
        PerfCycleWindow row = new PerfCycleWindow();
        FarmDbFields.initInsertBean(row, currentUser);
        row.setId(FarmUUID.getUUID32());
        row.setCycleid(cycleId);
        row.setUnitid(unitId);
        row.setGroupid(target.getGroupId());
        row.setWinbegin(begin.format(D8) + "000000");
        row.setWinend(end.format(D8) + "235959");
        //WSTATE 走列 DEFAULT '1'（待开）；认领开窗（1→2+物化）归开窗器；
        //并发双击撞 uk_perf_cycle_window(CYCLEID,UNITID) 给友好文案
        List<PerfCycleWindow> one = new ArrayList<>(1);
        one.add(row);
        try {
            perfCycleWindowMapper.batchInsert(one);
        } catch (DuplicateKeyException e) {
            throw new RuntimeException("该评价人单元已存在窗口运行态行（每单元一窗，不能重复建）", e);
        }

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("unit_id", unitId);
        after.put("unit_name", target.getName());
        after.put("group_id", target.getGroupId());
        after.put("win_begin", row.getWinbegin());
        after.put("win_end", row.getWinend());
        after.put("wstate", "1");
        perfAuditService.append("CYCLE", cycleId, "WINDOW_CREATE", null, after, null);
    }

    /**
     * 窗口改期（单事务）：仅待开（1）/已开（2）可改，已关定格（3）硬拒。
     * 只改 WINBEGIN/WINEND 两列，不碰 WSTATE 与任何任务/台账/评分数据；
     * 条件 UPDATE WSTATE IN ('1','2') 兜底并发关窗（读到 1/2、写时已 3 → 0 行友好报错）。
     */
    @Transactional
    @Override
    public void rescheduleWindow(String cycleId, String unitId, String winBeginD8, String winEndD8) {
        PerfCycle cycle = requireActiveCycle(cycleId);
        ConfSnapshot snapshot = parseConf(cycle);
        Scheme.Unit target = findSnapshotUnit(snapshot, unitId);
        PerfCycleWindow win = null;
        for (PerfCycleWindow w : perfCycleWindowMapper.listByCycle(cycleId)) {
            if (unitId.equals(w.getUnitid())) {
                win = w;
                break;
            }
        }
        if (win == null) {
            throw new RuntimeException("该评价人单元暂无窗口运行态行，请先建窗");
        }
        if ("3".equals(win.getWstate())) {
            throw new RuntimeException("窗口已关闭定格，不能改期（如需调整须强停后重启周期）");
        }
        LocalDate begin = parseDate(winBeginD8, "窗口起始日");
        LocalDate end = parseDate(winEndD8, "窗口截止日");
        if (end.isBefore(begin)) {
            throw new RuntimeException("窗口截止日不能早于起始日");
        }
        String newBegin = begin.format(D8) + "000000";
        String newEnd = end.format(D8) + "235959";
        String now = FarmTimeTool.getTimeDate14();
        int updated = perfCycleWindowMapper.reschedule(cycleId, unitId, newBegin, newEnd, now);
        if (updated == 0) {
            //并发兜底：读时 1/2，条件更新时已被关窗（或行被删），本次改期不落库
            throw new RuntimeException("窗口状态已变化（可能已被关窗定格），改期未生效，请刷新后重试");
        }
        //F5（D-78 挂点①）：改期后该单元已催办的待办票复位催办标记，按新窗时间可再催一次
        FarmUserContext rescheduleUser = FarmUserContextLoader.getCurrentUser();
        String rescheduleEditor = rescheduleUser == null || rescheduleUser.getLoginname() == null
                || rescheduleUser.getLoginname().isBlank()
                ? "NONE" : rescheduleUser.getLoginname();
        int warnedReset = perfEtaskMapper.resetWarnedByWindow(cycleId, unitId, now, rescheduleEditor);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("unit_id", unitId);
        after.put("unit_name", target.getName());
        after.put("group_id", target.getGroupId());
        after.put("wstate", win.getWstate());
        after.put("win_begin_before", win.getWinbegin());
        after.put("win_end_before", win.getWinend());
        after.put("win_begin", newBegin);
        after.put("win_end", newEnd);
        after.put("warned_reset", warnedReset);
        perfAuditService.append("CYCLE", cycleId, "WINDOW_RESCHEDULE", null, after, null);
    }

    /*--------------------------------- 批量建窗/开窗（M4 优化轮；逐单元独立事务） ---------------------------------*/

    @Override
    public PerfBatchResult<Void> batchCreateWindows(String cycleId, List<String> unitIds,
                                                    String winBeginD8, String winEndD8) {
        PerfBatchResult<Void> result = new PerfBatchResult<>();
        if (unitIds == null || unitIds.isEmpty()) {
            return result;
        }
        ConfSnapshot snapshot = parseConf(requireActiveCycle(cycleId));
        result.setTotal(unitIds.size());
        for (String unitId : unitIds) {
            String unitName = unitNameOf(snapshot, unitId);
            try {
                self.createManualWindow(cycleId, unitId, winBeginD8, winEndD8);
                result.addSuccess(unitId, unitName, null);
            } catch (RuntimeException ex) {
                result.addFailure(unitId, unitName, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    public PerfBatchResult<PerfWindowOpenResult> batchOpenWindows(String cycleId, List<String> unitIds) {
        PerfBatchResult<PerfWindowOpenResult> result = new PerfBatchResult<>();
        if (unitIds == null || unitIds.isEmpty()) {
            return result;
        }
        ConfSnapshot snapshot = parseConf(requireActiveCycle(cycleId));
        result.setTotal(unitIds.size());
        for (String unitId : unitIds) {
            String unitName = unitNameOf(snapshot, unitId);
            try {
                result.addSuccess(unitId, unitName, self.openWindow(cycleId, unitId));
            } catch (RuntimeException ex) {
                result.addFailure(unitId, unitName, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    public PerfBatchResult<Void> batchRescheduleWindows(String cycleId, List<String> unitIds,
                                                        String winBeginD8, String winEndD8) {
        PerfBatchResult<Void> result = new PerfBatchResult<>();
        if (unitIds == null || unitIds.isEmpty()) {
            return result;
        }
        ConfSnapshot snapshot = parseConf(requireActiveCycle(cycleId));
        result.setTotal(unitIds.size());
        for (String unitId : unitIds) {
            String unitName = unitNameOf(snapshot, unitId);
            try {
                self.rescheduleWindow(cycleId, unitId, winBeginD8, winEndD8);
                result.addSuccess(unitId, unitName, null);
            } catch (RuntimeException ex) {
                result.addFailure(unitId, unitName, ex.getMessage());
            }
        }
        return result;
    }

    /** 快照取单元名，找不到/异常时回退单元 ID，保证批量结果行始终可辨识 */
    private String unitNameOf(ConfSnapshot snapshot, String unitId) {
        try {
            String name = findSnapshotUnit(snapshot, unitId).getName();
            return name != null && !name.isBlank() ? name : unitId;
        } catch (RuntimeException ex) {
            return unitId;
        }
    }

    /** 按单元 ID 从周期快照找评价人单元（找不到抛友好异常） */
    private Scheme.Unit findSnapshotUnit(ConfSnapshot snapshot, String unitId) {
        if (unitId == null || unitId.isBlank()) {
            throw new RuntimeException("评价人单元不能为空");
        }
        if (snapshot.getUnits() != null) {
            for (Scheme.Unit u : snapshot.getUnits()) {
                if (unitId.equals(u.getId())) {
                    return u;
                }
            }
        }
        throw new RuntimeException("评价人单元不存在于本周期快照，无法操作窗口:" + unitId);
    }

    /** 按组 ID 从周期快照找分组（找不到返回 null，仅用于取组名等非关键路径） */
    private Scheme.Group findSnapshotGroup(ConfSnapshot snapshot, String groupId) {
        if (snapshot.getGroups() != null) {
            for (Scheme.Group g : snapshot.getGroups()) {
                if (g.getId() != null && g.getId().equals(groupId)) {
                    return g;
                }
            }
        }
        return null;
    }

    /*--------------------------------- F2a-2 开窗执行 ---------------------------------*/

    /**
     * 开窗（单事务）：条件认领窗口行 → 七型解析逐 sheet×单元物化 etask →
     * FAILSAFE 处置 → 考核表 2→3、周期 3→4 条件推进 → 审计。窗口已开则幂等返回不重复物化。
     */
    @Transactional
    @Override
    public PerfWindowOpenResult openWindow(String cycleId, String unitId) {
        PerfCycle cycle = requireActiveCycle(cycleId);
        if (!"3".equals(cycle.getCstate()) && !"4".equals(cycle.getCstate())) {
            throw new RuntimeException("仅执行中或评价中的周期可以开窗（当前状态码 " + cycle.getCstate() + "）");
        }
        ConfSnapshot snapshot = parseConf(cycle);
        Scheme.Unit unit = findSnapshotUnit(snapshot, unitId);
        Scheme.Group group = findSnapshotGroup(snapshot, unit.getGroupId());
        PerfCycleWindow win = null;
        for (PerfCycleWindow w : perfCycleWindowMapper.listByCycle(cycleId)) {
            if (unitId.equals(w.getUnitid())) {
                win = w;
                break;
            }
        }
        if (win == null) {
            throw new RuntimeException("该评价人单元暂无窗口运行态行，请先手动建窗");
        }
        if ("3".equals(win.getWstate())) {
            throw new RuntimeException("窗口已关闭，不能重新开窗（如需重开请强停后重启周期）");
        }

        String now = FarmTimeTool.getTimeDate14();
        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();
        //loginname 归一：上下文缺失或残留空登录名时落 NONE 哨兵，杜绝 OPENBY 落 null
        String editor = currentUser == null || currentUser.getLoginname() == null
                || currentUser.getLoginname().isBlank()
                ? "NONE" : currentUser.getLoginname();

        PerfWindowOpenResult result = new PerfWindowOpenResult();
        result.setCycleId(cycleId);
        result.setUnitId(unitId);
        result.setUnitName(unit.getName());
        result.setGroupId(unit.getGroupId());
        if (group != null) {
            result.setGroupName(group.getName());
        }

        //条件认领（多实例/双击安全）：0 行=已开过，幂等返回
        int claimed = perfCycleWindowMapper.claimForOpen(cycleId, unitId, now, editor);
        if (claimed == 0) {
            result.setOpened(false);
            result.getWarnings().add("窗口已处于开窗状态，未重复物化任务");
            return result;
        }
        result.setOpened(true);

        List<PerfSheet> sheets = perfSheetDao.listByCycle(cycleId);
        result.setSheetCount(sheets.size());

        //F2b-2：上下文装配收口工厂，开窗与开窗后对账共用同一套名单/HR 快照口径
        ResolveContext ctx = resolveContextFactory.create(cycleId, snapshot);

        //台账防重：启动期已登记且仍待处理（FSTATE=1）的同 考核表|单元 不重复写
        Set<String> pendingKeys = new LinkedHashSet<>();
        for (Map<String, Object> row : perfResolveFailMapper.listPendingKeys(cycleId)) {
            pendingKeys.add(row.get("SID") + "|" + row.get("UID"));
        }
        //F6-5：FSTATE=3 跳过键（含 FAILTYPE=7 系统自动跳过）同防重。未开窗考核表也可手动重采，
        //零行+跳过策略会先落跳过台账；正式开窗再遇零行时不得插重复行（否则看板跳过计数虚高）
        Set<String> skippedKeys = new LinkedHashSet<>();
        for (Map<String, Object> row : perfResolveFailMapper.listSkippedReasons(cycleId)) {
            Object sid = row.get("SID");
            Object uid = row.get("UID");
            if (sid != null && uid != null) {
                skippedKeys.add(sid + "|" + uid);
            }
        }

        List<PerfEtask> tasks = new ArrayList<>();
        List<PerfResolveFail> fails = new ArrayList<>();
        Set<String> advancedSheetIds = new LinkedHashSet<>();
        //F6-6：提取单元没有人工提交动作，开窗后除通用 2→3 外还须补 3→4；
        //与真人 BUILD 分开收集，避免把人工表提前从“待评价”改成“评价中”。
        Set<String> extractSheetIds = new LinkedHashSet<>();
        //F6-4：本轮开窗产生系统票的考核表，提交后 afterCommit 触发重算（按表合并）
        Set<String> recalcSheetIds = new LinkedHashSet<>();
        //N6：7 型单元共享同一份周期快照 Scheme，懒装配一次，避免按 sheet 重复构建（纯内存函数，无 N+1）
        Scheme extractScheme = null;
        int skip = 0;
        int manual = 0;
        int extract = 0;

        //F2c-2：单单元物化（逐 sheet × 本单元），不再扫组内全部单元
        for (PerfSheet sheet : sheets) {
            RaterResolveResult rr = raterResolver.resolve(unit, sheet, ctx);
            switch (rr.getAction()) {
                case BUILD -> {
                    for (String raterKey : rr.getRaterKeys()) {
                        tasks.add(etaskFactory.buildTask(cycleId, sheet, unit, raterKey));
                    }
                    advancedSheetIds.add(sheet.getId());
                    if (rr.isFallbackDirect()) {
                        result.getWarnings().add(sheet.getObjname() + " 的单元「" + unit.getName()
                                + "」" + rr.getReason());
                    }
                }
                case SKIP -> {
                    //FAILSAFE=1：NONE 占位任务（TSTATE=3 供引擎重归一化）+ 系统自动处置台账
                    tasks.add(etaskFactory.buildPlaceholder(cycleId, sheet, unit));
                    skip++;
                    addFailIfAbsent(fails, pendingKeys, cycleId, sheet, unit, rr, now, true);
                }
                case MANUAL -> {
                    manual++;
                    addFailIfAbsent(fails, pendingKeys, cycleId, sheet, unit, rr, now, false);
                }
                case EXTRACT -> {
                    extract++;
                    //F6-4：7 型初取。系统票在本事务内 upsert；skip 台账并入 fails 批次；
                    //block 也是合法终态（等补推刷新），照样推进 SSTATE，纯提取组不会卡死
                    if (extractScheme == null) {
                        extractScheme = cycleSchemeAssembler.assemble(snapshot, Set.of());
                    }
                    if (group != null && org.farm2.perf.constant.PerfGroupType.isShared(group.getGrouptype())) {
                        //F7-S4：共评组 7 型写共填当前值表（manual 槽保护、block 只撤系统槽），
                        //不产 etask/失败台账；touched（写/撤/空行清理）即改变算分输入，触发重算
                        SharedExtractionWriter.SharedExtractResult sr =
                                sharedExtractionWriter.write(cycle, sheet, unit, extractScheme);
                        advancedSheetIds.add(sheet.getId());
                        extractSheetIds.add(sheet.getId());
                        if (sr.touched()) {
                            recalcSheetIds.add(sheet.getId());
                        }
                    } else {
                        ExtractionResolver.ExtractResult er =
                                extractionResolver.resolve(cycle, sheet, unit, extractScheme);
                        for (PerfResolveFail f : er.skipFails()) {
                            String key = sheet.getId() + "|" + unit.getId();
                            //FSTATE=1 待处理键与 FSTATE=3 跳过键双防重（刷新链/重采链同口径）
                            if (!skippedKeys.contains(key) && pendingKeys.add(key)) {
                                fails.add(f);
                            }
                        }
                        advancedSheetIds.add(sheet.getId());
                        extractSheetIds.add(sheet.getId());
                        //F6-5 M2：撤票（block/skip 清走旧系统票）同样改变算分输入，须触发 afterCommit 重算
                        if (!er.tickets().isEmpty() || er.retracted() > 0) {
                            recalcSheetIds.add(sheet.getId());
                        }
                    }
                }
            }
        }

        //评价人姓名批量装配收口工厂（缺失落登录名；NONE 占位行固定文案）
        etaskFactory.fillNames(tasks);

        runtimeWriter.insertEtasks(tasks, currentUser);
        runtimeWriter.insertResolveFails(fails, currentUser);

        int advanced = perfSheetDao.advanceToPendingEval(new ArrayList<>(advancedSheetIds), now);
        //7 型没有“人工首票提交”这个后续动作，开窗即完成 3→4；纯提取组关窗才能继续 4→5。
        //混评组也允许先到 4，关窗 SQL 仍以全周期无 TSTATE=1 为硬闸，不会越过未交真人票。
        for (String sheetId : extractSheetIds) {
            perfSheetMapper.advanceToEvalInProgress(sheetId, now);
        }
        //P8-2：首窗 3→4 条件推进，返 1 才发 EVAL_ENTER（返 0=已在评价中，幂等静默）
        int evalAdvanced = perfCycleDao.advanceCycleToEval(cycleId, now);
        if (evalAdvanced == 1) {
            stageEmitter.emitEvalEnter(cycle);
        }

        result.setEtaskCount(tasks.size());
        result.setSkipCount(skip);
        result.setManualCount(manual);
        result.setExtractCount(extract);
        result.setAdvancedSheets(advanced);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("unit_id", unitId);
        after.put("unit_name", unit.getName());
        after.put("group_id", unit.getGroupId());
        after.put("etask_count", tasks.size());
        after.put("skip_count", skip);
        after.put("manual_count", manual);
        after.put("extract_count", extract);
        after.put("advanced_sheets", advanced);
        perfAuditService.append("CYCLE", cycleId, "WINDOW_OPEN", null, after, null);
        //F5（D-79）：开窗逐评价人发事件（emitter 内部按 raterKey 去重、排除 NONE 占位、匿名不带姓名）；
        //claim 0 的幂等路径在方法开头已 return，不会走到这里
        String groupName = group != null ? group.getName() : unit.getGroupId();
        perfEventEmitter.emitWindowOpen(cycle, groupName, unit.getName(), win, tasks);
        //F6-4：系统票已随主事务落库，提交后异步重算综合分（重算自身吞异常+重试队列，不连累开窗）
        registerExtractionRecalc(recalcSheetIds);
        return result;
    }

    /** F6-4 系统票 afterCommit 重算注册（同 PerfEtaskServiceImpl 范式；无事务上下文时直调兜底） */
    private void registerExtractionRecalc(Set<String> sheetIds) {
        if (sheetIds.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sheetIds.forEach(recalcService::recalc);
                }
            });
        } else {
            sheetIds.forEach(recalcService::recalc);
        }
    }

    /*--------------------------------- F2a-3 B刀 关窗定格 ---------------------------------*/

    /**
     * 关窗（单事务，详设 §6.2/§6.3.5）：条件认领窗口行 2→3 → 未交任务 1→4 →
     * 活跃台账（FSTATE 1/2）补缺的 NONE 占位后按系统跳过收口（1/2→3，HANDLERKEY=SYSTEM）→
     * 系统票 FROZEN=1 → 考核表 4→5 条件推进 → 审计 WINDOW_CLOSE。
     * 待开行（WSTATE=1）硬拒；窗口已关时 claimForClose 返 0，幂等返回 closed=false 不重复扫尾。
     * F5 扫描器到点关窗将来直接复用本方法（SYSTEM 上下文，editor 落 NONE 哨兵）。
     */
    @Transactional
    @Override
    public PerfWindowCloseResult closeWindow(String cycleId, String unitId) {
        PerfCycle cycle = requireActiveCycle(cycleId);
        if (!"3".equals(cycle.getCstate()) && !"4".equals(cycle.getCstate())) {
            throw new RuntimeException("仅执行中或评价中的周期可以关窗（当前状态码 " + cycle.getCstate() + "）");
        }
        ConfSnapshot snapshot = parseConf(cycle);
        Scheme.Unit unit = findSnapshotUnit(snapshot, unitId);
        Scheme.Group group = findSnapshotGroup(snapshot, unit.getGroupId());
        //2026-11-20 刀7c 真机并发双关死锁修复（M1 真机化）：认领前先按 UNITID 固定序锁同组全部窗口行，
        //把同组并发关窗在入口串行化——后到事务在锁上排队，等先到事务提交后 claimForClose 期望态失配幂等返回；
        //同时让本事务后续 etask 批量 UPDATE 的行锁区间确定（配合 idx_perf_etask_cycle_unit 精确定位本单元），
        //杜绝两事务在 PERF_CYCLE_WINDOW 与 PERF_ETASK 上交叉等待成环（真机 1213 死锁实证）
        List<PerfCycleWindow> lockedGroupWindows =
                perfCycleWindowMapper.lockByCycleGroup(cycleId, unit.getGroupId());
        //独立审查 L2 修复（2026-11-20）：窗口存在性/待开判定挪到组锁之后用当前读——
        //旧实现在锁前走快照读，RR（可重复读）下与并发开窗同秒交错时会按旧快照误报一次"尚待开窗"
        PerfCycleWindow win = null;
        for (PerfCycleWindow w : lockedGroupWindows) {
            if (unitId.equals(w.getUnitid())) {
                win = w;
                break;
            }
        }
        if (win == null) {
            throw new RuntimeException("该评价人单元暂无窗口运行态行，无法关窗");
        }
        if ("1".equals(win.getWstate())) {
            throw new RuntimeException("窗口尚待开窗，不能关窗；请先执行开窗");
        }

        String now = FarmTimeTool.getTimeDate14();
        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();
        //loginname 归一：上下文缺失（F5 扫描器 SYSTEM 场景）落 NONE 哨兵，与开窗同口径
        String editor = currentUser == null || currentUser.getLoginname() == null
                || currentUser.getLoginname().isBlank()
                ? "NONE" : currentUser.getLoginname();

        PerfWindowCloseResult result = new PerfWindowCloseResult();
        result.setCycleId(cycleId);
        result.setUnitId(unitId);
        result.setUnitName(unit.getName());
        result.setGroupId(unit.getGroupId());
        if (group != null) {
            result.setGroupName(group.getName());
        }

        //条件认领（多实例/双击安全）：0 行=已关窗（含并发双关），幂等返回
        int claimed = perfCycleWindowMapper.claimForClose(cycleId, unitId, now, editor);
        if (claimed == 0) {
            result.setClosed(false);
            return result;
        }
        result.setClosed(true);

        //F5（D-79）：关窗事件名单必须在 1→4 批量关之前取（UPDATE 后 TSTATE=1 查不到）；
        //P8-3：NONE 占位已在 SQL 侧排除，评价人键保序去重后聚合一条事件，不再取被考核人姓名 map。
        List<PerfEtask> closingRealTasks = perfEtaskMapper.findRealOpenTasksBeforeClose(cycleId, unitId);
        List<String> closingRaterKeys = closingRealTasks.stream()
                .map(PerfEtask::getRaterkey)
                .filter(k -> k != null && !k.isBlank())
                .distinct()
                .toList();

        //①未交任务 1→4（已交 2/跳过占位 3/已关闭 4 不动），作用域限本评价人单元（同组他单元不波及）
        int closedTasks = perfEtaskMapper.closeUnsubmittedByCycleUnit(cycleId, unitId, now, editor);

        //②活跃台账收口（拍板方案 B）：先补缺的 NONE 占位，再 FSTATE 1/2→3/SYSTEM
        List<PerfResolveFail> activeFails = perfResolveFailMapper.listActiveByUnit(cycleId, unitId);
        int placeholdersAdded = closeActiveFailsWithPlaceholder(cycle, snapshot, activeFails, currentUser);
        int failsClosed = perfResolveFailMapper.closeActiveByUnit(cycleId, unitId, now);

        //③系统票定格（F3/F6 评分面上线前 0 行生效，接通后自动点亮）
        int frozenScores = perfScoreMapper.freezeSystemByUnit(cycleId, unitId, now);

        //④考核表 4→5 条件推进（该表全周期已无 TSTATE=1 才推；F3 前恒 0 行生效）
        int advancedSheets = perfSheetMapper.advanceToCalibration(cycleId, now);

        //⑤F7-S3 刀5a：共评组末窗定格——门面内复核同组窗口全关后按 cycle+group 冻结（共同锁+SHARED_FREEZE 审计）；
        //非 4 型组零触碰，仍有在窗通道返 0。未交任务 1→4 已在本方法第①步按单元完成（N2 硬约束）
        int frozenSharedRows = 0;
        if (group != null && "4".equals(group.getGrouptype())) {
            frozenSharedRows = sharedService.freezeOnWindowClose(cycleId, group.getId(), null);
        }

        result.setClosedTasks(closedTasks);
        result.setFailsClosed(failsClosed);
        result.setPlaceholdersAdded(placeholdersAdded);
        result.setFrozenScores(frozenScores);
        result.setFrozenSharedRows(frozenSharedRows);
        result.setAdvancedSheets(advancedSheets);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("unit_id", unitId);
        after.put("unit_name", unit.getName());
        after.put("group_id", unit.getGroupId());
        after.put("closed_tasks", closedTasks);
        after.put("fails_closed", failsClosed);
        after.put("placeholders_added", placeholdersAdded);
        after.put("frozen_scores", frozenScores);
        after.put("frozen_shared_rows", frozenSharedRows);
        after.put("advanced_sheets", advancedSheets);
        perfAuditService.append("CYCLE", cycleId, "WINDOW_CLOSE", null, after, null);
        //F5（D-79）：被关闭的未交真人票聚合发 1 条事件（名单取于 UPDATE 前；空名单发射器内部不发）
        perfEventEmitter.emitTaskClose(cycle, unit.getName(), win.getWinend(), closingRaterKeys);
        return result;
    }

    /**
     * 拍板方案 A：评价收口自动补关。仅在真人票交齐（无 TSTATE=1）时可执行，
     * 已开窗按组/单元固定序走完整关窗定格，待开窗连坐关闭；同事务、可重入（已关窗口幂等跳过）。
     */
    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public int autoCloseWindowsForClosure(String cycleId) {
        PerfCycle cycle = requireActiveCycle(cycleId);
        //有待评真人票=交卷未齐，禁止自动关窗（closeWindow 会把未交票 1→4 强制关闭，不能静默执行）
        if (perfEtaskMapper.countPendingByCycle(cycleId) > 0) {
            throw new RuntimeException("仍有待评价任务，请先收齐评价或手动关窗后再评价收口");
        }
        List<PerfCycleWindow> openWindows = perfCycleWindowMapper.listByCycle(cycleId).stream()
                .filter(w -> "1".equals(w.getState()) && !"3".equals(w.getWstate()))
                //组间按 GROUPID、组内按 UNITID 固定序，与 closeWindow 内组锁同向，杜绝交叉等锁
                .sorted(java.util.Comparator.comparing(PerfCycleWindow::getGroupid)
                        .thenComparing(PerfCycleWindow::getUnitid))
                .toList();
        int closedOpened = 0;
        boolean hasUnopened = false;
        for (PerfCycleWindow w : openWindows) {
            if ("2".equals(w.getWstate())) {
                //已开窗：复用完整关窗（未交票关闭/台账收口/系统票定格/共评冻结/考核表 4→5）
                PerfWindowCloseResult r = closeWindow(cycleId, w.getUnitid());
                if (r.isClosed()) {
                    closedOpened++;
                }
            } else if ("1".equals(w.getWstate())) {
                hasUnopened = true;
            }
        }
        //待开窗（从未开窗、无任务/定格负担）连坐置已关，与强停 closeActiveByCycle 同口径；无待开窗零写入
        int closedUnopened = hasUnopened
                ? perfCycleWindowMapper.closeUnopenedByCycle(cycleId, FarmTimeTool.getTimeDate14())
                : 0;
        int total = closedOpened + closedUnopened;
        int frozenSharedRows = 0;
        if (total > 0) {
            //已开窗逐个 closeWindow 时，同组若还有待开窗，共评末窗判断会暂时跳过；
            //待开窗扫尾后必须统一补一次末窗冻结，覆盖“已开+待开混合”和“仅剩待开”两种路径。
            ConfSnapshot snapshot = parseConf(cycle);
            List<String> sharedGroupIds = openWindows.stream().map(PerfCycleWindow::getGroupid)
                    .filter(groupId -> {
                        Scheme.Group group = findSnapshotGroup(snapshot, groupId);
                        return group != null && "4".equals(group.getGrouptype());
                    })
                    .distinct().sorted().toList();
            for (String groupId : sharedGroupIds) {
                frozenSharedRows += sharedService.freezeOnWindowClose(cycleId, groupId, "评价收口自动补关末窗定格");
            }
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("closed_opened", closedOpened);
            after.put("closed_unopened", closedUnopened);
            after.put("total", total);
            after.put("frozen_shared_rows", frozenSharedRows);
            perfAuditService.append("CYCLE", cycleId, "AUTO_CLOSE_WINDOWS", null, after,
                    "评价收口自动补关未关闭窗口");
        }
        return total;
    }

    /**
     * 关窗台账收口配套：对 FSTATE 1/2 台账逐（考核表,单元）键补 NONE 占位，
     * 同键多行只补一个、已有占位幂等不重插；考核表/单元在快照中已不存在时跳过
     * （台账仍由 closeActiveByUnit 闭合，不留悬挂）。返补建占位数。
     */
    private int closeActiveFailsWithPlaceholder(PerfCycle cycle, ConfSnapshot snapshot,
                                                List<PerfResolveFail> activeFails,
                                                FarmUserContext currentUser) {
        if (activeFails == null || activeFails.isEmpty()) {
            return 0;
        }
        Map<String, PerfSheet> sheetMap = new LinkedHashMap<>();
        for (PerfSheet s : perfSheetDao.listByCycle(cycle.getId())) {
            sheetMap.put(s.getId(), s);
        }
        Map<String, Scheme.Unit> unitMap = new LinkedHashMap<>();
        if (snapshot.getUnits() != null) {
            for (Scheme.Unit u : snapshot.getUnits()) {
                unitMap.put(u.getId(), u);
            }
        }
        List<SheetUnitKey> keys = new ArrayList<>();
        Set<String> distinctKeys = new LinkedHashSet<>();
        for (PerfResolveFail f : activeFails) {
            if (distinctKeys.add(f.getSheetid() + "|" + f.getUnitid())) {
                keys.add(SheetUnitKey.of(f.getSheetid(), f.getUnitid()));
            }
        }
        Set<String> placeholderKeys = new LinkedHashSet<>();
        for (PerfEtask t : perfEtaskMapper.listByKeys(cycle.getId(), keys)) {
            if (PerfEtaskFactory.NONE_RATER.equals(t.getRaterkey())) {
                placeholderKeys.add(t.getSheetid() + "|" + t.getUnitid());
            }
        }
        List<PerfEtask> toInsert = new ArrayList<>();
        Set<String> handled = new LinkedHashSet<>();
        for (PerfResolveFail f : activeFails) {
            String key = f.getSheetid() + "|" + f.getUnitid();
            if (!handled.add(key) || placeholderKeys.contains(key)) {
                continue;
            }
            PerfSheet sheet = sheetMap.get(f.getSheetid());
            Scheme.Unit unit = unitMap.get(f.getUnitid());
            if (sheet == null || unit == null) {
                continue;
            }
            toInsert.add(etaskFactory.buildPlaceholder(cycle.getId(), sheet, unit));
        }
        if (toInsert.isEmpty()) {
            return 0;
        }
        runtimeWriter.insertEtasks(etaskFactory.fillNames(toInsert), currentUser);
        return toInsert.size();
    }

    /** 台账行装配（autoSkip=FAILSAFE=1 系统处置 FSTATE=3+SYSTEM；否则转人工 FSTATE=1），同键防重 */
    private void addFailIfAbsent(List<PerfResolveFail> fails, Set<String> pendingKeys,
                                 String cycleId, PerfSheet sheet, Scheme.Unit unit,
                                 RaterResolveResult rr, String now, boolean autoSkip) {
        String key = sheet.getId() + "|" + unit.getId();
        if (pendingKeys.contains(key)) {
            return;
        }
        PerfResolveFail f = new PerfResolveFail();
        f.setState("1");
        f.setCycleid(cycleId);
        f.setSheetid(sheet.getId());
        f.setGroupid(unit.getGroupId());
        f.setUnitid(unit.getId());
        f.setEvaltype(unit.getEvaltype());
        f.setFailtype(rr.getFailType());
        f.setReason(rr.getReason());
        f.setFailsafe(unit.getFailsafe());
        if (autoSkip) {
            f.setFstate("3");
            f.setHandlerkey("SYSTEM");
            f.setHandletime(now);
        } else {
            //转人工待处理：HANDLERKEY 显式落 NONE（batchInsertWithHandler 显式插该列，null 会撞
            //NOT NULL；HANDLETIME 保持 null），与启动期 batchInsert 走列 DEFAULT 'NONE' 同口径
            f.setFstate("1");
            f.setHandlerkey("NONE");
        }
        fails.add(f);
        pendingKeys.add(key);
    }

    /*--------------------------------- 失败台账分页（F1-5 只读） ---------------------------------*/

    @Override
    public DataResult searchFails(DataQuery query) {
        DataResult result = perfResolveFailDao.queryFailRows(query);
        enrichAssignees(result);
        return result;
    }

    /**
     * F2a-3 已指派台账富化：FSTATE=2 行补 ASSIGNEES（同键在评真人任务的登录名+姓名）。
     * 台账 ASSIGNKEY 只存首个指派人，完整指派事实以评价任务行为准，本富化是前端追加指派的回显源。
     */
    private void enrichAssignees(DataResult result) {
        if (result.getData() == null || result.getData().isEmpty()) {
            return;
        }
        List<SheetUnitKey> keys = new ArrayList<>();
        String cycleId = null;
        for (Map<String, Object> row : result.getData()) {
            if ("2".equals(String.valueOf(row.get("FSTATE")))) {
                keys.add(SheetUnitKey.of(String.valueOf(row.get("SHEETID")),
                        String.valueOf(row.get("UNITID"))));
                if (cycleId == null) {
                    cycleId = String.valueOf(row.get("CYCLEID"));
                }
            }
        }
        if (keys.isEmpty()) {
            return;
        }
        Map<String, List<Map<String, Object>>> index = new LinkedHashMap<>();
        for (Map<String, Object> t : perfEtaskMapper.listAssigneesByKeys(cycleId, keys)) {
            Map<String, Object> person = new LinkedHashMap<>();
            person.put("login", t.get("RATERKEY"));
            person.put("name", t.get("RATERNAME"));
            index.computeIfAbsent(t.get("SID") + "|" + t.get("UID"),
                    k -> new ArrayList<>()).add(person);
        }
        for (Map<String, Object> row : result.getData()) {
            if ("2".equals(String.valueOf(row.get("FSTATE")))) {
                String key = row.get("SHEETID") + "|" + row.get("UNITID");
                row.put("ASSIGNEES", index.getOrDefault(key, List.of()));
            }
        }
    }

    /*--------------------------------- 内部 ---------------------------------*/

    /** 周期存在且骨架有效（详情/强停共用的第一道闸） */
    private PerfCycle requireCycle(String cycleId) {
        if (cycleId == null || cycleId.isBlank()) {
            throw new RuntimeException("周期不能为空");
        }
        PerfCycle cycle = perfCycleDao.findById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        return cycle;
    }

    /** P5 起旧建窗/开窗/关窗/改期等写口仅在评价收口前开放，并统一锁周期行。 */
    private PerfCycle requireActiveCycle(String cycleId) {
        if (cycleId == null || cycleId.isBlank()) {
            throw new RuntimeException("周期不能为空");
        }
        PerfCycle cycle = perfCycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!Set.of("2", "3", "4").contains(cycle.getCstate())) {
            throw new RuntimeException("评价已收口，旧窗口操作入口已关闭");
        }
        return cycle;
    }

    /** CONFJSON → 快照（结构损坏给结构化文案；P5 结果入口强制 v4） */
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

    private PerfProject getStartableProject(String projectId) {
        if (projectId == null || projectId.isBlank()) {
            throw new RuntimeException("考核项目不能为空");
        }
        PerfProject project = perfProjectDao.findById(projectId);
        if (project == null || !"1".equals(project.getState())) {
            throw new RuntimeException("考核项目不存在或已停用");
        }
        //PUB-6：仅已发布项目可启动周期（prepare/start 共用本入口，防绕页面直调）
        if (!"1".equals(project.getPubstate())) {
            throw new RuntimeException("考核项目「" + project.getName() + "」未发布，不能启动周期；请先在考核项目中发布");
        }
        return project;
    }

    private void assertNoActiveCycle(String projectId) {
        PerfCycle active = perfCycleDao.findActiveByProject(projectId);
        if (active != null) {
            throw new RuntimeException("该项目已有未结束的考核周期「" + active.getName()
                    + "」，强停后才能启动新周期");
        }
    }

    private LocalDate parseDate(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            throw new RuntimeException(label + "不能为空（yyyyMMdd）");
        }
        try {
            return LocalDate.parse(raw.trim(), D8);
        } catch (Exception e) {
            throw new RuntimeException(label + "不是合法日期（yyyyMMdd）:" + raw);
        }
    }

    private List<String> cleanList(List<String> raw) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (raw != null) {
            for (String s : raw) {
                if (s != null && !s.isBlank()) {
                    set.add(s.trim());
                }
            }
        }
        return new ArrayList<>(set);
    }

    /** prepare/start 共用剔除范围闸，保证预览统计与正式启动使用同一最终名单 */
    private void assertRemovedInScope(Set<String> baseScope, List<String> requestedRemoved) {
        for (String login : requestedRemoved) {
            if (!baseScope.contains(login)) {
                throw new RuntimeException("剔除人员「" + login + "」不在考核范围内，不能剔除");
            }
        }
    }

    /** prepare/start 共用加人账号闸，避免预览能加、启动才报停用账号 */
    private List<String> enabledAddedOrThrow(List<String> requestedAdded) {
        if (requestedAdded.isEmpty()) {
            return List.of();
        }
        List<String> enabledAdded = new ArrayList<>(scopeResolver.enabledOnly(requestedAdded));
        List<String> rejectedAdded = new ArrayList<>(requestedAdded);
        rejectedAdded.removeAll(enabledAdded);
        if (!rejectedAdded.isEmpty()) {
            throw new RuntimeException("加人名单中存在停用、删除或接口类账号:" + String.join("、", rejectedAdded));
        }
        return enabledAdded;
    }

    private Map<String, BigDecimal> normalizeCoef(Map<String, BigDecimal> raw, Set<String> finalLogins) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (Map.Entry<String, BigDecimal> e : raw.entrySet()) {
            String login = e.getKey() == null ? null : e.getKey().trim();
            BigDecimal v = e.getValue();
            if (login == null || v == null || v.compareTo(BigDecimal.ONE) == 0) {
                continue;//缺省 1 不进覆盖表
            }
            if (!finalLogins.contains(login)) {
                throw new RuntimeException("系数调整对象「" + login + "」不在最终考核名单内");
            }
            if (v.signum() < 0) {
                throw new RuntimeException("负荷与价值系数不能为负:" + login);
            }
            if (v.compareTo(COEF_MAX) > 0) {
                throw new RuntimeException("负荷与价值系数不能超过 " + COEF_MAX.toPlainString() + ":" + login);
            }
            out.put(login, v.setScale(4, RoundingMode.HALF_UP));
        }
        return out;
    }

    private Map<String, String> normalizeNotes(Map<String, String> raw, Set<String> finalLogins) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (Map.Entry<String, String> e : raw.entrySet()) {
            String login = e.getKey() == null ? null : e.getKey().trim();
            String note = e.getValue() == null ? null : e.getValue().trim();
            if (login == null || note == null || note.isEmpty()) {
                continue;
            }
            if (!finalLogins.contains(login)) {
                throw new RuntimeException("个人说明对象「" + login + "」不在最终考核名单内");
            }
            if (note.length() > NOTE_MAX) {
                throw new RuntimeException("个人说明不能超过 " + NOTE_MAX + " 字:" + login);
            }
            out.put(login, note);
        }
        return out;
    }

    private PerfSheet newSheet(String cycleId, PerfCyclePlanner.Person p, String needConfirm,
                               BigDecimal coef, String note, FarmUserContext currentUser) {
        PerfSheet sheet = new PerfSheet();
        FarmDbFields.initInsertBean(sheet, currentUser);
        sheet.setId(FarmUUID.getUUID32());
        sheet.setCycleid(cycleId);
        sheet.setObjkey(p.login);
        sheet.setObjname(p.name == null ? p.login : p.name);
        sheet.setOrgid(p.orgid);
        sheet.setOrgname(p.orgname);
        sheet.setPostid(p.postid);
        sheet.setPostname(p.postname);
        sheet.setMgrkey(p.mgrkey);
        sheet.setSstate("1".equals(needConfirm) ? "1" : "2");
        sheet.setCoef(coef == null ? new BigDecimal("1.0000") : coef);
        sheet.setExempttype("0");
        sheet.setNote(note);
        FarmEmojiUtils.emojiHandle(sheet);
        return sheet;
    }

    private void batchInsertWindows(String cycleId, PerfCyclePlanner.Plan plan,
                                    FarmUserContext currentUser) {
        if (plan.windows.isEmpty()) {
            return;
        }
        List<PerfCycleWindow> buffer = new ArrayList<>();
        for (ConfSnapshot.Window w : plan.windows) {
            PerfCycleWindow entity = new PerfCycleWindow();
            FarmDbFields.initInsertBean(entity, currentUser);
            entity.setId(FarmUUID.getUUID32());
            entity.setCycleid(cycleId);
            entity.setUnitid(w.getUnitId());
            entity.setGroupid(w.getGroupId());
            entity.setWinbegin(w.getWinBegin());
            entity.setWinend(w.getWinEnd());
            buffer.add(entity);
            if (buffer.size() == BATCH) {
                perfCycleWindowMapper.batchInsert(buffer);
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) {
            perfCycleWindowMapper.batchInsert(buffer);
        }
    }

    private String friendlyCycleConflict(DuplicateKeyException e, PerfProject project, String name) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        if (msg.contains("uk_perf_cycle_name")) {
            return "同项目下已存在同名活动周期:" + name;
        }
        if (msg.contains("uk_perf_cycle_active")) {
            return "该项目已有未结束的考核周期，强停后才能启动新周期";
        }
        return "启动失败（周期唯一约束冲突），项目「" + project.getName() + "」";
    }

    private PerfCyclePrepareView.ProjectBrief toBrief(PerfProject p) {
        PerfCyclePrepareView.ProjectBrief brief = new PerfCyclePrepareView.ProjectBrief();
        brief.setId(p.getId());
        brief.setName(p.getName());
        brief.setCycletype(p.getCycletype());
        brief.setCycleanchor(p.getCycleanchor());
        brief.setNeedconfirm(p.getNeedconfirm());
        brief.setConfirmdays(p.getConfirmdays());
        return brief;
    }

    /*================================= P6-4 门户 HR 视图（E3/E4） =================================*/

    /** 进行中周期六档固定序（与 CSTATE 字典 2~7 对齐；1 待启动/8 已停止不进门户运转视图） */
    private static final List<String> PORTAL_ACTIVE_CSTATES = List.of("2", "3", "4", "5", "6", "7");
    private static final int PORTAL_DEFAULT_PAGE_SIZE = 20;
    private static final int PORTAL_MAX_PAGE_SIZE = 100;

    @Override
    public Map<String, Integer> countActiveGroupByCstate() {
        //固定六档先补 0：环图档位顺序稳定，无周期的档也显 0（前端不自行造档）
        Map<String, Integer> result = new LinkedHashMap<>();
        for (String cstate : PORTAL_ACTIVE_CSTATES) {
            result.put(cstate, 0);
        }
        for (Map<String, Object> row : perfCycleDao.countGroupByCstate()) {
            Object st = row.get("ST");
            Object cnt = row.get("CNT");
            //SQL 已 IN 六档，contains 再防御一层（脏数据/未来扩档不污染门户）
            if (st != null && cnt instanceof Number n && PORTAL_ACTIVE_CSTATES.contains(st.toString())) {
                result.put(st.toString(), n.intValue());
            }
        }
        return result;
    }

    @Override
    public ActiveCyclePageView pageActivePortalCycles(ActiveCycleQuery query) {
        ActiveCycleQuery q = query == null ? new ActiveCycleQuery() : query;
        int page = q.getPage() == null || q.getPage() < 1 ? 1 : q.getPage();
        int pageSize = q.getPageSize() == null || q.getPageSize() < 1
                ? PORTAL_DEFAULT_PAGE_SIZE : Math.min(q.getPageSize(), PORTAL_MAX_PAGE_SIZE);
        //白名单夹取：非六档 cstate 归 null（六档全量），防调用方透传 1/8 等已排除档位绕过 SQL 固定谓词
        if (q.getCstate() == null || !PORTAL_ACTIVE_CSTATES.contains(q.getCstate().trim())) {
            q.setCstate(null);
        } else {
            q.setCstate(q.getCstate().trim());
        }
        if (q.getKeyword() != null) {
            String kw = q.getKeyword().trim();
            q.setKeyword(kw.isEmpty() ? null : kw);
        }
        int total = perfCycleDao.countActivePortalCycles(q);
        long offset = (long) (page - 1) * pageSize;
        if (offset >= total) {
            //越界页不报错返空页（与公示分页同范式），前端翻页夹取自然回退
            return new ActiveCyclePageView(List.of(), page, pageSize, total);
        }
        List<ActiveCycleRowView> rows = perfCycleDao.pageActivePortalCycles(q, pageSize, (int) offset);
        return new ActiveCyclePageView(rows, page, pageSize, total);
    }
}
