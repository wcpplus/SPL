package org.farm2.perf.service.impl;

import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemMapper;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.dao.PerfRaterListMapper;
import org.farm2.perf.dao.PerfResolveFailDao;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.ManagerLine;
import org.farm2.perf.domain.NameRow;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.domain.PersonProfile;
import org.farm2.perf.dto.PerfValidateReport;
import org.farm2.perf.dto.confirm.ConfirmStatsView;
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
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.resolve.RaterResolveResult;
import org.farm2.perf.service.resolve.ResolveContext;
import org.farm2.perf.service.resolve.ResolveContextFactory;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfProjectValidator;
import org.farm2.perf.service.PerfSharedServiceInter;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 周期启动服务矩阵（P4-F1-4）：真实 planner/resolver/assembler 串真实口径，
 * mock 底层 Dao/校验器/审计；覆盖黄标、抽签 LSTATE、不足下限 fan-out、窗口、
 * uk 分流、空名单/加人剔除/闸/校验拦截等编排规则。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfCycleServiceImplTest {

    @Mock PerfCycleDao perfCycleDao;
    @Mock PerfProjectDao perfProjectDao;
    @Mock PerfPtypeDao perfPtypeDao;
    @Mock org.farm2.perf.dao.PerfScoreMapper perfScoreMapper;
    @Mock org.farm2.perf.dao.PerfCheckinMapper perfCheckinMapper;
    @Mock org.farm2.perf.dao.PerfKeyeventMapper perfKeyeventMapper;
    @Mock org.farm2.perf.dao.PerfDynitemMapper perfDynitemMapper;
    @Mock PerfSheetMapper perfSheetMapper;
    @Mock PerfRaterListMapper perfRaterListMapper;
    @Mock PerfCycleWindowMapper perfCycleWindowMapper;
    @Mock PerfResolveFailMapper perfResolveFailMapper;
    @Mock PerfEtaskMapper perfEtaskMapper;
    @Mock PerfGitemMapper perfGitemMapper;
    @Mock PerfScopeMapper scopeMapper;
    @Mock PerfRaterGroupDao perfRaterGroupDao;
    @Mock PerfEunitDao perfEunitDao;
    @Mock PerfGroupDao perfGroupDao;
    @Mock HrEmpStatusClassifier hrStatusClassifier;
    @Mock PerfProjectValidator validator;
    @Mock PerfAuditServiceInter perfAuditService;
    @Mock PerfResolveFailDao perfResolveFailDao;
    @Mock org.farm2.perf.service.resolve.PerfRaterResolver raterResolver;
    @Mock PerfSheetDao perfSheetDao;
    @Mock PerfAttachmentService attachmentService;
    @Mock CycleSchemeAssembler cycleSchemeAssembler;
    @Mock org.farm2.perf.service.PerfConfirmServiceInter perfConfirmService;
    @Mock org.farm2.perf.event.PerfEventEmitter perfEventEmitter;
    @Mock org.farm2.perf.service.PerfRecalcRetryServiceInter recalcRetryService;
    @Mock ExtractionResolver extractionResolver;
    @Mock PerfRecalcService recalcService;
    @Mock PerfSharedServiceInter sharedService;
    @Mock PerfResultVersionCleanupService resultVersionCleanupService;
    @Mock org.farm2.perf.dao.PerfPublicMapper perfPublicMapper;
    @Mock org.farm2.perf.dao.PerfCleanupVerifyMapper cleanupVerifyMapper;
    @Mock org.farm2.perf.dao.PerfRrunMapper rrunMapper;
    @Mock org.farm2.perf.dao.PerfInterviewMapper interviewMapper;
    @Mock org.farm2.perf.service.PerfAppealServiceInter appealService;
    //P8-2：阶段进入事件发射器（字段注入，手工塞 mock）
    @Mock org.farm2.perf.event.PerfCycleStageEmitter stageEmitter;

    private PerfCycleServiceImpl service;
    private PerfProject project;

    /**prepare() 内部用 LocalDate.now() 推算周期；冻结在 11/4，保证 11 月黄金断言不随跨月失效*/
    private static final LocalDate FROZEN_TODAY = LocalDate.of(2026, 11, 4);

    @BeforeEach
    void setUp() {
        PerfScopeResolver resolver = new PerfScopeResolver();
        ReflectionTestUtils.setField(resolver, "scopeMapper", scopeMapper);
        PerfCyclePlanner planner = new PerfCyclePlanner(scopeMapper, resolver, perfRaterGroupDao,
                perfEunitDao, perfGroupDao, hrStatusClassifier);
        SchemeSnapshotLoader loader = mock(SchemeSnapshotLoader.class);
        PerfConfJsonAssembler assembler = new PerfConfJsonAssembler(loader, perfProjectDao, perfRaterGroupDao,
                mock(org.farm2.perf.dao.PerfRruleDao.class), mock(org.farm2.luser.dao.LocalOrgDao.class));
        PerfRuntimeWriter runtimeWriter = new PerfRuntimeWriter(perfSheetMapper,
                perfRaterListMapper, perfResolveFailMapper, perfEtaskMapper);
        //F2b-2：服务侧 HR/Scope 两依赖收口为上下文/任务两工厂（planner 仍用原 mock）
        ResolveContextFactory resolveContextFactory = org.mockito.Mockito.mock(ResolveContextFactory.class);
        PerfEtaskFactory etaskFactory = org.mockito.Mockito.mock(PerfEtaskFactory.class);
        PerfProgressBoardBuilder boardBuilder = org.mockito.Mockito.mock(PerfProgressBoardBuilder.class);
        service = new PerfCycleServiceImpl(perfCycleDao, perfProjectDao, perfPtypeDao, perfSheetMapper,
                perfRaterListMapper, perfCycleWindowMapper, perfResolveFailMapper, perfEtaskMapper,
                perfGitemMapper, perfScoreMapper, perfCheckinMapper, perfKeyeventMapper, perfDynitemMapper,
                resolver, planner, assembler, validator, perfAuditService,
                runtimeWriter, perfResolveFailDao, raterResolver, resolveContextFactory,
                etaskFactory, perfSheetDao, boardBuilder, attachmentService, cycleSchemeAssembler,
                perfConfirmService, perfEventEmitter, recalcRetryService, extractionResolver, recalcService,
                sharedService, resultVersionCleanupService, perfPublicMapper, cleanupVerifyMapper);
        when(perfCycleDao.lockById(anyString())).thenAnswer(inv -> perfCycleDao.findById(inv.getArgument(0)));
        //F3-3：周期删除无条件收集附件值槽，mock 默认返 null 会 NPE，显式空集=无附件指标
        when(attachmentService.collectFileValueKeys(any())).thenReturn(java.util.Set.of());
        stubFactories(resolveContextFactory, etaskFactory);
        //@Value 阈值在手工 new 的实例上为 0，按生产默认值注入
        ReflectionTestUtils.setField(service, "freezeWarnRows", 50000L);
        ReflectionTestUtils.setField(service, "freezeBlockRows", 200000L);
        //批量编排自注入：无 Spring 代理时指向自身，单单元 @Transactional 方法在 mock 环境行为等价
        ReflectionTestUtils.setField(service, "self", service);
        //R3d：申诉级联是 @Lazy 字段注入，单测手工塞 mock（生产由 Spring 注入懒代理拆循环依赖）
        ReflectionTestUtils.setField(service, "appealService", appealService);
        //R4b：rrun/interview 级联删除为字段注入，单测手工塞 mock
        ReflectionTestUtils.setField(service, "rrunMapper", rrunMapper);
        ReflectionTestUtils.setField(service, "interviewMapper", interviewMapper);
        //P8-2：阶段事件发射器为字段注入，手工塞 mock（默认 do nothing，不干扰 start/openWindow 断言）
        ReflectionTestUtils.setField(service, "stageEmitter", stageEmitter);
        //R3d 刀2：删周期零残留终检默认无残留；残留回滚用例单独 stub
        when(cleanupVerifyMapper.listResidueCounts(anyString())).thenReturn(List.of());

        project = new PerfProject();
        project.setId("p1");
        project.setName("演示考核");
        project.setState("1");
        //PUB-6：启动闸要求已发布，统一在夹具置位；未发布拦截另立专测
        project.setPubstate("1");
        project.setCycletype("1");
        project.setCycleanchor(null);
        project.setNeedconfirm("0");
        when(perfProjectDao.findById("p1")).thenReturn(project);
        when(perfCycleDao.findActiveByProject("p1")).thenReturn(null);
        when(perfCycleDao.countTerminalSameName(eq("p1"), anyString())).thenReturn(0);
        PerfValidateReport okReport = new PerfValidateReport();
        when(validator.validate("p1")).thenReturn(okReport);

        //范围解析：全员在任主岗 u1/u2/u3
        when(scopeMapper.findAllCurrentMainUsers()).thenReturn(List.of("u1", "u2", "u3"));
        //画像：u2 挂两条主岗（多主岗黄标，取最新一条）；u3 无上级
        when(scopeMapper.findPersonProfiles(anyCollection())).thenAnswer(inv -> {
            List<PersonProfile> all = new ArrayList<>();
            all.add(profile("u1", "甲一", "orgA", "总裁办", "post1", "总经理", "20260101"));
            all.add(profile("u2", "甲二", "orgB", "技术部", "post2", "技术经理", "20260301"));
            all.add(profile("u2", "甲二", "orgB", "技术部", "postOld", "旧岗", "20260101"));
            all.add(profile("u3", "甲三", "orgB", "技术部", "post3", "工程师", "20260101"));
            return all;
        });
        when(scopeMapper.findCurrentManagerLines(anyCollection())).thenAnswer(inv -> {
            List<ManagerLine> lines = new ArrayList<>();
            lines.add(manager("u1", "m1", "20260101"));
            lines.add(manager("u2", "m1", "20260101"));
            return lines;
        });
        when(scopeMapper.findNameRows(anyCollection())).thenAnswer(inv -> {
            List<NameRow> rows = new ArrayList<>();
            for (Object o : (java.util.Collection<?>) inv.getArgument(0)) {
                String k = (String) o;
                String name = Map.of("u1", "甲一", "u2", "甲二", "u3", "甲三", "m1", "老大",
                        "x9", "离职哥").get(k);
                if (name != null) {
                    NameRow row = new NameRow();
                    row.setUserkey(k);
                    row.setName(name);
                    rows.add(row);
                }
            }
            return rows;
        });

        //360 组 rg1：指定人维 u1/u2/x9（x9 账号启用但 HR 离职→分类器排除）；N=1 抽签、min=2
        when(scopeMapper.filterEnabledLoginnames(anyCollection()))
                .thenAnswer(inv -> new ArrayList<>(inv.getArgument(0)));
        HrEmpStatusClassifier.Snapshot snapshot = mock(HrEmpStatusClassifier.Snapshot.class);
        when(snapshot.statusCodes()).thenReturn(Map.of("x9", "3"));
        when(hrStatusClassifier.load()).thenReturn(snapshot);

        PerfRaterGroup rg = new PerfRaterGroup();
        rg.setId("rg1");
        rg.setName("同事互评组");
        rg.setScopejson("{\"users\":[\"u1\",\"u2\",\"x9\"]}");
        rg.setPickmode("1");
        rg.setRatercount(1);
        rg.setMinrater(2);
        when(perfRaterGroupDao.findById("rg1")).thenReturn(rg);
        when(perfRaterGroupDao.findByProject("p1")).thenReturn(List.of(rg));

        PerfEunit eu = new PerfEunit();
        eu.setId("eu1");
        eu.setGroupid("grp_eval");
        eu.setEvaltype("6");
        eu.setEvalref("{\"raterGroupId\":\"rg1\",\"name\":\"同事互评组\"}");
        eu.setFailsafe("1");
        //F2c-2：评价窗口配置挂单元（原组级 WINDJSON 已删除）
        eu.setWindjson("{\"start\":\"D-5\",\"end\":\"D+5\"}");
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(eu));

        PerfGroup evalGroup = new PerfGroup();
        evalGroup.setId("grp_eval");
        evalGroup.setName("上级评价");
        evalGroup.setGrouptype("2");
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(evalGroup));

        //快照装配器的 Scheme 件（1 挂接→验 SNAPJSON 回写）
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId("gi1");
        Scheme scheme = new Scheme();
        scheme.setProjectId("p1");
        scheme.setGroups(List.of());
        scheme.setUnits(List.of());
        scheme.setGitems(List.of(gi));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        when(loader.loadCycleScheme("p1")).thenReturn(scheme);
    }

    /*--------------------------------- prepare ---------------------------------*/

    @Test
    void prepare_defaultsRosterFlagsStats() {
        PerfCyclePrepareView view;
        //CALLS_REAL_METHODS：只接管无参 now()，of/parse 等其他静态方法仍走真实实现
        try (MockedStatic<LocalDate> mocked = mockStatic(LocalDate.class, Answers.CALLS_REAL_METHODS)) {
            mocked.when(LocalDate::now).thenReturn(FROZEN_TODAY);
            view = service.prepare("p1");
        }
        assertNotNull(view.getDefaults());
        assertEquals("20261101", view.getDefaults().getBegindate());
        assertEquals("20261130", view.getDefaults().getEnddate());
        assertEquals("2026年11月考核", view.getDefaults().getName());
        assertEquals(0, view.getValidate().getErrorCount());

        assertEquals(3, view.getRoster().size());
        //u3 无上级黄标；u2 多主岗黄标
        assertEquals(1, view.getStats().getNoManagerCount());
        assertEquals(1, view.getStats().getMultiMainPostCount());
        assertEquals(0, view.getStats().getNoMainPostCount());
        PerfCyclePrepareView.RosterRow u3 = view.getRoster().stream()
                .filter(r -> "u3".equals(r.getLoginname())).findFirst().orElseThrow();
        assertTrue(u3.getFlags().contains("NO_MANAGER"));
        assertEquals("NONE", u3.getMgrkey());
        //u2 取最新主岗
        PerfCyclePrepareView.RosterRow u2 = view.getRoster().stream()
                .filter(r -> "u2".equals(r.getLoginname())).findFirst().orElseThrow();
        assertEquals("技术经理", u2.getPostname());
        assertEquals("老大", u2.getMgrname());

        //360：候选 2（x9 离职被排），冻结 4 行（u1→[u2],u2→[u1],u3→[u1,u2]），3 表均不足下限
        PerfCyclePrepareView.GroupStat gs = view.getGroups().get(0);
        assertEquals(2, gs.getCandidateCount());
        assertEquals(4, gs.getFreezeRows());
        assertEquals(3, gs.getShortageSheets());
        assertEquals(3, view.getStats().getResolveFailEstimate());
        assertEquals("none", view.getGate());

        //窗口 D=11/30 物化
        assertEquals(1, view.getWindows().size());
        assertEquals("20261125000000", view.getWindows().get(0).getWinBegin());
        assertEquals("20261205235959", view.getWindows().get(0).getWinEnd());
    }

    @Test
    void prepare_addedWithoutMainPost_keepsRealManager() {
        //临时加人即使在任主岗为空，也必须读取真实汇报关系；只有主岗字段按 NONE 展示
        when(scopeMapper.findCurrentManagerLines(org.mockito.ArgumentMatchers.argThat(
                c -> c != null && c.contains("x7")))).thenReturn(List.of(
                manager("u1", "m1", "20260101"),
                manager("u2", "m1", "20260101"),
                manager("x7", "m1", "20260101")));

        PerfCyclePrepareView view = service.prepare("p1", List.of("x7"));

        assertEquals(4, view.getRoster().size());
        PerfCyclePrepareView.RosterRow added = view.getRoster().stream()
                .filter(r -> "x7".equals(r.getLoginname())).findFirst().orElseThrow();
        assertEquals("NONE", added.getPostid());
        assertEquals("m1", added.getMgrkey());
        assertEquals("老大", added.getMgrname());
        assertTrue(added.getFlags().contains("NO_MAIN_POST"));
        assertFalse(added.getFlags().contains("NO_MANAGER"));
        assertEquals(1, view.getStats().getNoMainPostCount());
        assertEquals(1, view.getStats().getNoManagerCount(), "仅原名单 u3 无上级，加人不能误计");
    }

    @Test
    void prepare_addedAndRemoved_useFinalRosterForStats() {
        PerfCyclePrepareView view = service.prepare("p1", List.of("x7"), List.of("u1"));

        assertEquals(3, view.getRoster().size());
        assertTrue(view.getRoster().stream().noneMatch(r -> "u1".equals(r.getLoginname())));
        assertTrue(view.getRoster().stream().anyMatch(r -> "x7".equals(r.getLoginname())));
        assertEquals(3, view.getStats().getSheetCount(), "规模和启动闸必须按范围−剔除∪加人计算");
    }

    @Test
    void prepare_restartNameSuffix() {
        when(perfCycleDao.countTerminalSameName(eq("p1"), eq("2026年11月考核"))).thenReturn(2);
        PerfCyclePrepareView view;
        try (MockedStatic<LocalDate> mocked = mockStatic(LocalDate.class, Answers.CALLS_REAL_METHODS)) {
            mocked.when(LocalDate::now).thenReturn(FROZEN_TODAY);
            view = service.prepare("p1");
        }
        assertEquals("2026年11月考核-重启3", view.getDefaults().getName());
    }

    @Test
    void prepare_activeCycleRejected() {
        PerfCycle active = new PerfCycle();
        active.setName("旧周期");
        when(perfCycleDao.findActiveByProject("p1")).thenReturn(active);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.prepare("p1"));
        assertTrue(ex.getMessage().contains("已有未结束的考核周期"));
    }

    @Test
    void prepare_unpublishedProjectRejected() {
        //PUB-6：草稿（未发布）项目不能进启动向导预览，防绕页面直调
        project.setPubstate("0");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.prepare("p1"));
        assertTrue(ex.getMessage().contains("未发布"));
    }

    @Test
    void start_unpublishedProjectRejected() {
        //PUB-6：start 与 prepare 共用 getStartableProject，未发布同样硬拦
        project.setPubstate("0");
        PerfCycleStartDto dto = baseDto();
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.start(dto));
        assertTrue(ex.getMessage().contains("未发布"));
    }

    /*--------------------------------- start 主链 ---------------------------------*/

    @Test
    void start_fullChain_sheetsRaterListsFailRowsWindowsAudit() {
        List<PerfSheet> sheets = new ArrayList<>();
        doAnswer(inv -> {
            sheets.addAll(inv.getArgument(0));
            return null;
        }).when(perfSheetMapper).batchInsert(anyList());
        List<PerfRaterList> raterRows = new ArrayList<>();
        doAnswer(inv -> {
            raterRows.addAll(inv.getArgument(0));
            return null;
        }).when(perfRaterListMapper).batchInsert(anyList());
        List<PerfResolveFail> failRows = new ArrayList<>();
        doAnswer(inv -> {
            failRows.addAll(inv.getArgument(0));
            return null;
        }).when(perfResolveFailMapper).batchInsert(anyList());
        List<PerfCycleWindow> windows = new ArrayList<>();
        doAnswer(inv -> {
            windows.addAll(inv.getArgument(0));
            return null;
        }).when(perfCycleWindowMapper).batchInsert(anyList());

        PerfCycleStartDto dto = baseDto();
        PerfCycleStartResult result = service.start(dto);

        //周期行：免确认→CSTATE=3，守卫/最新标记显式置位，CONFJSON 非空
        ArgumentCaptor<PerfCycle> cycleCap = ArgumentCaptor.forClass(PerfCycle.class);
        verify(perfCycleDao).insert(cycleCap.capture());
        PerfCycle cycle = cycleCap.getValue();
        assertEquals("3", cycle.getCstate());
        assertEquals("1", cycle.getActiveguard());
        assertEquals("1", cycle.getIslatest());
        assertTrue(cycle.getConfjson().contains("\"version\":4"));
        verify(perfCycleDao).flipOthersLatest(eq("p1"), eq(cycle.getId()), anyString());

        assertEquals(3, result.getSheetCount());
        assertEquals(3, sheets.size());
        assertEquals("2", sheets.get(0).getSstate(), "免确认 sheet 起 SSTATE=2");
        PerfSheet u3 = sheets.stream().filter(s -> "u3".equals(s.getObjkey())).findFirst().orElseThrow();
        assertEquals("NONE", u3.getMgrkey());
        assertEquals(0, new BigDecimal("1.0000").compareTo(u3.getCoef()));

        //名单 4 行：全员态 2 行 + 抽签态（2 中/3 未中）
        assertEquals(4, raterRows.size());
        long state1 = raterRows.stream().filter(r -> "1".equals(r.getLstate())).count();
        long state2 = raterRows.stream().filter(r -> "2".equals(r.getLstate())).count();
        long state3 = raterRows.stream().filter(r -> "3".equals(r.getLstate())).count();
        assertEquals(2, state1);
        assertEquals(1, state2);
        assertEquals(1, state3);
        PerfRaterList loser = raterRows.stream().filter(r -> "3".equals(r.getLstate())).findFirst().orElseThrow();
        assertEquals("随机未中签", loser.getReason());
        assertEquals("NONE", loser.getAuditkey());

        //不足下限 fan-out：3 表 ×1 引用单元 =3 条
        assertEquals(3, failRows.size());
        assertEquals("4", failRows.get(0).getFailtype());
        assertEquals("6", failRows.get(0).getEvaltype());
        assertEquals("eu1", failRows.get(0).getUnitid());

        assertEquals(1, windows.size());
        assertNull(windows.get(0).getWstate(), "WSTATE 不显式插，走列 DEFAULT '1'");

        //SNAPJSON 回写 1 挂接；审计 START（AFTER 含人数/周期名）
        verify(perfGitemMapper).updateSnapjson(eq("gi1"), anyString());
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Map> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(perfAuditService).append(eq("CYCLE"), eq(cycle.getId()), eq("START"),
                any(), afterCap.capture(), any());
        assertEquals(3, afterCap.getValue().get("roster_count"));
        assertEquals("2026年11月考核", afterCap.getValue().get("cycle_name"));

        assertEquals(4, result.getRaterListRows());
        assertEquals(3, result.getResolveFailCount());
        assertEquals(1, result.getWindowCount());
    }

    @Test
    void start_needConfirm_sstate1AndCstate2() {
        project.setNeedconfirm("1");
        List<PerfSheet> sheets = new ArrayList<>();
        doAnswer(inv -> {
            sheets.addAll(inv.getArgument(0));
            return null;
        }).when(perfSheetMapper).batchInsert(anyList());
        service.start(baseDto());
        ArgumentCaptor<PerfCycle> cap = ArgumentCaptor.forClass(PerfCycle.class);
        verify(perfCycleDao).insert(cap.capture());
        assertEquals("2", cap.getValue().getCstate());
        assertEquals("1", sheets.get(0).getSstate());
        //P8-4：需确认项目启动发确认任务事件（名单非空），免确认项目不发在另一用例锁
        verify(perfEventEmitter).emitConfirmTask(any(), org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void start_noConfirmProject_doesNotEmitConfirmTask() {
        project.setNeedconfirm("0");
        service.start(baseDto());
        //免确认项目无确认任务事件，只有执行阶段广播（stageEmitter 另测）
        verify(perfEventEmitter, org.mockito.Mockito.never())
                .emitConfirmTask(any(), org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.any());
    }

    @Test
    void start_selfOnlyMode_marksNoMgrConfirmAndNoDeadline() {
        //F1b D-70：仅本人模式启动即把上级复核位置 1 占位；未配期限则截止日为 null（不限期）
        project.setNeedconfirm("1");
        project.setNeedmgrconfirm("0");
        project.setConfirmdays(null);
        doAnswer(inv -> null).when(perfSheetMapper).batchInsert(anyList());

        service.start(baseDto());

        verify(perfSheetMapper).markNoMgrConfirm(anyString(), anyList(), anyString());
        ArgumentCaptor<PerfCycle> cap = ArgumentCaptor.forClass(PerfCycle.class);
        verify(perfCycleDao).insert(cap.capture());
        assertEquals("2", cap.getValue().getCstate());
        assertNull(cap.getValue().getConfirmdeadline(), "未配确认期限=不限期 NULL");
    }

    @Test
    void start_dualSignMode_doesNotMarkMgrConfirm() {
        project.setNeedconfirm("1");
        project.setNeedmgrconfirm("1");//默认双签
        doAnswer(inv -> null).when(perfSheetMapper).batchInsert(anyList());

        service.start(baseDto());

        verify(perfSheetMapper, never()).markNoMgrConfirm(anyString(), anyList(), anyString());
    }

    @Test
    void start_confirmDeadline_calculatedByWorkdays() {
        //F1b D-72：起始 20261101（周日）+5 工作日=20261106（周五），跳周末
        project.setNeedconfirm("1");
        project.setNeedmgrconfirm("1");
        project.setConfirmdays(5);
        doAnswer(inv -> null).when(perfSheetMapper).batchInsert(anyList());

        service.start(baseDto());

        ArgumentCaptor<PerfCycle> cap = ArgumentCaptor.forClass(PerfCycle.class);
        verify(perfCycleDao).insert(cap.capture());
        assertEquals("20261106", cap.getValue().getConfirmdeadline());
    }

    /*--------------------------------- 拦截类 ---------------------------------*/

    @Test
    void start_validateErrorsBlock() {
        PerfValidateReport bad = new PerfValidateReport();
        bad.setErrorCount(2);
        when(validator.validate("p1")).thenReturn(bad);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.start(baseDto()));
        assertTrue(ex.getMessage().contains("校验未通过"));
        verify(perfCycleDao, never()).insert(any());
    }

    @Test
    void start_emptyRosterBlocked() {
        when(scopeMapper.findAllCurrentMainUsers()).thenReturn(List.of());
        PerfCycleStartDto dto = baseDto();
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.start(dto));
        assertTrue(ex.getMessage().contains("考核对象为 0 人"));
    }

    @Test
    void start_removedOutOfScopeRejected() {
        PerfCycleStartDto dto = baseDto();
        dto.setRemovedLogins(List.of("u9"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.start(dto));
        assertTrue(ex.getMessage().contains("不在考核范围"));
    }

    @Test
    void start_addedDisabledRejected() {
        //停用/不存在账号加人：enabledOnly 不回 x8 → 拒绝（加人校验在规划之前）
        when(scopeMapper.filterEnabledLoginnames(anyCollection())).thenReturn(List.of());
        PerfCycleStartDto dto = baseDto();
        dto.setAddedLogins(List.of("x8"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.start(dto));
        assertTrue(ex.getMessage().contains("停用"));
        verify(perfCycleDao, never()).insert(any());
    }

    @Test
    void start_addedWithoutMainPost_getsNoneSnapshotAndNoManagerFlag() throws Exception {
        //加人 x7 启用但无主岗：画像无行→NONE 快照；无现行上级→NO_MAIN_POST+NO_MANAGER 黄标，仍出 sheet
        when(scopeMapper.filterEnabledLoginnames(anyCollection()))
                .thenAnswer(inv -> new ArrayList<>(inv.getArgument(0)));
        when(scopeMapper.findCurrentManagerLines(org.mockito.ArgumentMatchers.argThat(
                c -> c != null && c.size() == 1 && c.contains("x7")))).thenReturn(List.of());
        List<PerfSheet> sheets = new ArrayList<>();
        doAnswer(inv -> {
            sheets.addAll(inv.getArgument(0));
            return null;
        }).when(perfSheetMapper).batchInsert(anyList());

        PerfCycleStartDto dto = baseDto();
        dto.setAddedLogins(List.of("x7"));
        PerfCycleStartResult result = service.start(dto);
        assertEquals(4, result.getSheetCount());
        PerfSheet added = sheets.stream().filter(s -> "x7".equals(s.getObjkey())).findFirst().orElseThrow();
        assertEquals("NONE", added.getOrgid());
        assertEquals("NONE", added.getPostid());
        assertEquals("NONE", added.getMgrkey());
    }

    @Test
    void start_ukConflictFriendlyMessage() {
        doThrow(new DuplicateKeyException(
                "Duplicate entry 'p1-2026年11月考核-1' for key 'uk_perf_cycle_name'"))
                .when(perfCycleDao).insert(any());
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.start(baseDto()));
        assertTrue(ex.getMessage().contains("同名活动周期"));
    }

    @Test
    void start_ukActiveConflictFriendlyMessage() {
        //两个 uk 分流：活动守卫撞键提示已有进行中周期（审查 W7 补分支）
        doThrow(new DuplicateKeyException("Duplicate entry 'p1-1' for key 'uk_perf_cycle_active'"))
                .when(perfCycleDao).insert(any());
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.start(baseDto()));
        assertTrue(ex.getMessage().contains("已有未结束的考核周期"));
    }

    @Test
    void start_hrPickMode_candidatesAllState1NoFailNoEstimate() {
        //PICKMODE=2 HR 圈定档（审查 W7）：候选恒 1、不预检下限、不估任务（needPick）
        PerfRaterGroup hr = new PerfRaterGroup();
        hr.setId("rg1");
        hr.setName("同事互评组");
        hr.setScopejson("{\"users\":[\"u1\",\"u2\",\"x9\"]}");
        hr.setPickmode("2");
        hr.setRatercount(1);
        hr.setMinrater(1);
        when(perfRaterGroupDao.findById("rg1")).thenReturn(hr);
        when(perfRaterGroupDao.findByProject("p1")).thenReturn(List.of(hr));

        PerfCyclePrepareView view = service.prepare("p1");
        PerfCyclePrepareView.GroupStat gs = view.getGroups().get(0);
        assertTrue(gs.isNeedPick());
        assertEquals(0, gs.getEtaskEstimate(), "HR圈定档不估任务");
        assertEquals(0, gs.getShortageSheets(), "HR圈定档不预检下限");
        assertEquals(4, gs.getFreezeRows());

        List<PerfRaterList> raterRows = new ArrayList<>();
        doAnswer(inv -> {
            raterRows.addAll(inv.getArgument(0));
            return null;
        }).when(perfRaterListMapper).batchInsert(anyList());
        service.start(baseDto());
        assertEquals(4, raterRows.size());
        assertTrue(raterRows.stream().allMatch(r -> "1".equals(r.getLstate())), "候选全态1等圈定");
        verify(perfResolveFailMapper, never()).batchInsert(anyList());
    }

    @Test
    void start_blockGateStopsOverFreezeLimit() {
        ReflectionTestUtils.setField(service, "freezeBlockRows", 4L);
        //4 行 >= 4 → 阻断（闸在 insert 前）
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.start(baseDto()));
        assertTrue(ex.getMessage().contains("超过上限"));
        verify(perfCycleDao, never()).insert(any());
    }

    @Test
    void start_badArgs_nameDateCoefNote() {
        PerfCycleStartDto noName = baseDto();
        noName.setName("  ");
        assertTrue(assertThrows(RuntimeException.class, () -> service.start(noName))
                .getMessage().contains("周期名"));

        PerfCycleStartDto badDate = baseDto();
        badDate.setEnddate("20261031");
        assertTrue(assertThrows(RuntimeException.class, () -> service.start(badDate))
                .getMessage().contains("不能早于"));

        PerfCycleStartDto negCoef = baseDto();
        negCoef.setCoefMap(Map.of("u1", new BigDecimal("-1")));
        assertTrue(assertThrows(RuntimeException.class, () -> service.start(negCoef))
                .getMessage().contains("系数不能为负"));

        //decimal(9,4) 上限（审查 W2）：超限给友好文案而非 DB 异常
        PerfCycleStartDto bigCoef = baseDto();
        bigCoef.setCoefMap(Map.of("u1", new BigDecimal("100000")));
        assertTrue(assertThrows(RuntimeException.class, () -> service.start(bigCoef))
                .getMessage().contains("不能超过 99999.9999"));

        PerfCycleStartDto longNote = baseDto();
        longNote.setNoteMap(Map.of("u1", "x".repeat(513)));
        assertTrue(assertThrows(RuntimeException.class, () -> service.start(longNote))
                .getMessage().contains("个人说明"));
    }

    /*--------------------------------- F1-5 强停（R3d 起 lock-first，详设 §20.5 第 1 条） ---------------------------------*/

    @Test
    void stop_happyPath_cascadeAndAudit() {
        PerfCycle cycle = activeCycle("3");
        when(perfCycleDao.lockById("c1")).thenReturn(cycle);
        //editor 在无登录态的测试环境可能为 null，用 any() 而非 anyString()
        when(perfCycleDao.stopCycle(eq("c1"), any(), any())).thenReturn(1);
        when(appealService.cancelOpenByCycleStop(eq("c1"), anyString(), anyString(), any()))
                .thenReturn(2);
        when(perfEtaskMapper.closeUnsubmittedByCycle(eq("c1"), any(), any())).thenReturn(2);
        when(perfCycleWindowMapper.closeActiveByCycle(eq("c1"), any(), any())).thenReturn(1);
        when(perfResolveFailMapper.discardActiveByCycle(eq("c1"), any(), any())).thenReturn(3);

        service.stop("c1", "  组织调整，本期终止  ");

        //四表连带 + 审计（before/after + 原因）
        verify(perfCycleDao).stopCycle(eq("c1"), any(), any());
        verify(perfEtaskMapper).closeUnsubmittedByCycle(eq("c1"), any(), any());
        verify(perfCycleWindowMapper).closeActiveByCycle(eq("c1"), any(), any());
        verify(perfResolveFailMapper).discardActiveByCycle(eq("c1"), any(), any());
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Map> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(perfAuditService).append(eq("CYCLE"), eq("c1"), eq("STOP"),
                any(), afterCap.capture(), eq("组织调整，本期终止"));
        assertEquals("8", afterCap.getValue().get("cstate"));
        assertEquals(2, afterCap.getValue().get("closed_tasks"));
        assertEquals(1, afterCap.getValue().get("closed_windows"));
        assertEquals(3, afterCap.getValue().get("discarded_fails"));
        assertEquals(2, afterCap.getValue().get("canceled_appeals"), "强停取消申诉单数进审计");
        //ISLATEST 保留（不清标记）
        assertEquals("1", afterCap.getValue().get("islatest_kept"));
    }

    @Test
    void stop_lockFirst_appealCancellationInsideCycleLockAndBeforeWindowCascade() {
        //R3d 锁序守护：周期行锁→锁内翻转→申诉取消（同一把周期 X 锁内）→window→etask，
        //与申诉写口的 周期→sheet→appeal 同以周期锁开头，不形成反向边；真锁对撞在 PerfAppealStopCancelIT
        PerfCycle cycle = activeCycle("6");
        //InOrder 会把 when(mock.x()) 打桩调用也算进序列，这里统一 doReturn 语法（不产生调用），
        //保证顺序序列里只有生产代码的真实交互
        doReturn(cycle).when(perfCycleDao).lockById("c1");
        doReturn(1).when(perfCycleDao).stopCycle(eq("c1"), any(), any());
        doReturn(1).when(perfCycleWindowMapper).closeActiveByCycle(eq("c1"), any(), any());
        doReturn(2).when(perfEtaskMapper).closeUnsubmittedByCycle(eq("c1"), any(), any());
        doReturn(0).when(appealService).cancelOpenByCycleStop(
                eq("c1"), anyString(), anyString(), any());

        service.stop("c1", "组织调整，本期终止");

        //操作人参数随登录上下文在测试环境可能为 null，顺序与前三个参数交给下方 InOrder 统一验证
        verify(perfCycleDao).lockById("c1");
        InOrder inOrder = inOrder(perfCycleDao, appealService, perfCycleWindowMapper, perfEtaskMapper);
        inOrder.verify(perfCycleDao).lockById("c1");
        inOrder.verify(perfCycleDao).stopCycle(eq("c1"), any(), any());
        inOrder.verify(appealService).cancelOpenByCycleStop(eq("c1"), anyString(), anyString(), any());
        inOrder.verify(perfCycleWindowMapper).closeActiveByCycle(eq("c1"), any(), any());
        inOrder.verify(perfEtaskMapper).closeUnsubmittedByCycle(eq("c1"), any(), any());
    }

    @Test
    void stop_reasonRequired() {
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.stop("c1", "   "));
        assertTrue(ex.getMessage().contains("强停原因不能为空"));
        verify(perfCycleDao, never()).lockById(anyString());
        verify(perfCycleDao, never()).stopCycle(any(), any(), any());
    }

    @Test
    void stop_lockFirst_branchesByCurrentStateInsideLock() {
        //已停止：锁内当前读直接分流，不触达翻转 SQL
        when(perfCycleDao.lockById("c1")).thenReturn(activeCycle("8"));
        RuntimeException stopped = assertThrows(RuntimeException.class,
                () -> service.stop("c1", "原因"));
        assertTrue(stopped.getMessage().contains("已停止"));
        verify(perfCycleDao, never()).stopCycle(any(), any(), any());

        //已发布：终态拒绝
        when(perfCycleDao.lockById("c1")).thenReturn(activeCycle("7"));
        RuntimeException published = assertThrows(RuntimeException.class,
                () -> service.stop("c1", "原因"));
        assertTrue(published.getMessage().contains("已发布"));
        verify(perfCycleDao, never()).stopCycle(any(), any(), any());

        //待启动 1 态不在可停集合
        when(perfCycleDao.lockById("c1")).thenReturn(activeCycle("1"));
        RuntimeException notStoppable = assertThrows(RuntimeException.class,
                () -> service.stop("c1", "原因"));
        assertTrue(notStoppable.getMessage().contains("不允许强停"));
        verify(perfCycleDao, never()).stopCycle(any(), any(), any());

        //周期不存在/已删
        when(perfCycleDao.lockById("c1")).thenReturn(null);
        RuntimeException missing = assertThrows(RuntimeException.class,
                () -> service.stop("c1", "原因"));
        assertTrue(missing.getMessage().contains("考核周期不存在"));

        //所有分支均不得触发连带与审计
        verify(appealService, never()).cancelOpenByCycleStop(anyString(), anyString(), anyString(), any());
        verify(perfEtaskMapper, never()).closeUnsubmittedByCycle(any(), any(), any());
        verify(perfAuditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void stop_lockInnerAssert_zeroRowsRollsBackWithoutCascade() {
        //锁内已校验可停但翻转 0 行=内部不一致，直接异常回滚，不产生任何半状态
        when(perfCycleDao.lockById("c1")).thenReturn(activeCycle("3"));
        when(perfCycleDao.stopCycle(eq("c1"), any(), any())).thenReturn(0);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.stop("c1", "原因"));
        assertTrue(ex.getMessage().contains("强停失败"));
        verify(appealService, never()).cancelOpenByCycleStop(anyString(), anyString(), anyString(), any());
        verify(perfEtaskMapper, never()).closeUnsubmittedByCycle(any(), any(), any());
        verify(perfAuditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void stop_sharedGroupsFrozen_viaFacadeAndAudited() {
        //F7-S3 刀5a：强停在窗口/任务连带之后调共评周期冻结门面，计数进 STOP 审计
        PerfCycle cycle = activeCycle("3");
        when(perfCycleDao.lockById("c1")).thenReturn(cycle);
        when(perfCycleDao.stopCycle(eq("c1"), any(), any())).thenReturn(1);
        when(sharedService.freezeOnCycleStop("c1", "组织调整，本期终止")).thenReturn(7);

        service.stop("c1", "  组织调整，本期终止  ");

        verify(sharedService).freezeOnCycleStop("c1", "组织调整，本期终止");
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Map> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(perfAuditService).append(eq("CYCLE"), eq("c1"), eq("STOP"),
                any(), afterCap.capture(), eq("组织调整，本期终止"));
        assertEquals(7, afterCap.getValue().get("frozen_shared_rows"));
        assertEquals(0, afterCap.getValue().get("canceled_appeals"));
    }

    @Test
    void detail_raterGroupFrozen_whenReferencedUnitClosed() {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfSheetMapper.statsSstateByCycle("c1")).thenReturn(List.of());
        when(perfSheetMapper.countExemptByCycle("c1")).thenReturn(0);
        //eu1=引用 rg1 的 6 型互评单元，WSTATE=3 关窗定格；eu0 普通单元开窗中不影响
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(
                windowRow("eu0", "grp_eval", "2"), windowRow("eu1", "grp_eval2", "3")));
        when(perfRaterListMapper.statsGroupByCycle("c1"))
                .thenReturn(List.of(Map.of("GID", "rg1", "LS", "2", "CNT", 1L)));
        when(perfRaterListMapper.listByCycleGroup("c1", "rg1")).thenReturn(List.of());
        when(perfSheetDao.listByCycle("c1")).thenReturn(List.of());
        when(perfResolveFailMapper.statsFstateByCycle("c1")).thenReturn(List.of());
        when(perfResolveFailMapper.countClosedByCycle("c1")).thenReturn(0);

        PerfCycleDetailView view = service.detail("c1");

        PerfCycleDetailView.RaterStat rg1 = view.getRaterStats().get(0);
        assertTrue(rg1.isFrozen(), "引用单元关窗定格，360 组应冻结");
        assertEquals(List.of("互评单元"), rg1.getFrozenUnitNames());
    }

    /*--------------------------------- F1-5 详情四区 ---------------------------------*/

    @Test
    void detail_zonesAndFrozenNames() {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfSheetMapper.statsSstateByCycle("c1"))
                .thenReturn(List.of(Map.of("ST", "2", "CNT", 3L), Map.of("ST", "9", "CNT", 1L)));
        when(perfSheetMapper.countExemptByCycle("c1")).thenReturn(1);
        when(perfPublicMapper.countByCycle("c1")).thenReturn(1);
        PerfCycleWindow g1row = new PerfCycleWindow();
        g1row.setUnitid("eu0");
        g1row.setGroupid("grp_eval");
        g1row.setWinbegin("20261125000000");
        g1row.setWinend("20261205235959");
        g1row.setWstate("1");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(g1row));
        when(perfRaterListMapper.statsGroupByCycle("c1"))
                .thenReturn(List.of(Map.of("GID", "rg1", "LS", "2", "CNT", 2L),
                        Map.of("GID", "rg1", "LS", "3", "CNT", 1L)));
        //F2b 合规聚合：直发档 M=2。sh1 可用 2（态2×2+态3×1）→合规；sh2 可用 1（态1）→未达标
        when(perfRaterListMapper.listByCycleGroup("c1", "rg1")).thenReturn(List.of(
                raterRow("rl1", "sh1", "u1", "2"), raterRow("rl2", "sh1", "u2", "2"),
                raterRow("rl3", "sh1", "u3", "3"), raterRow("rl4", "sh2", "u1", "1")));
        when(perfSheetDao.listByCycle("c1")).thenReturn(List.of(
                sheetRow("sh1", "张三"), sheetRow("sh2", "李四")));
        //两处置态：pending 只计 FSTATE=1 的 2 条，total 累加为 7（别名必须 FS，真机曾因 ST/FS 不一致恒 0）
        when(perfResolveFailMapper.statsFstateByCycle("c1"))
                .thenReturn(List.of(Map.of("FS", "1", "CNT", 2L), Map.of("FS", "3", "CNT", 5L)));
        //结案数独立聚合（已废弃+系统自动跳过），与 byFstate 不同源
        when(perfResolveFailMapper.countClosedByCycle("c1")).thenReturn(4);

        PerfCycleDetailView view = service.detail("c1");

        assertEquals(4, view.getSheetStats().getTotal());
        assertEquals(1, view.getSheetStats().getExempt());
        assertEquals(1, view.getSheetStats().getPublicityTotal(),
                "真实公示名单只有 1 人，不能拿 4 张考核表或其阶段状态数代替");
        assertEquals(2, view.getSheetStats().getBySstate().size());
        //F2c-2 窗口区按单元：eu0（配置窗+已建行 WSTATE=1）、eu1（无配置窗，需手动，未建行）
        assertEquals(2, view.getWindows().size());
        PerfCycleDetailView.WindowRow g1 = view.getWindows().stream()
                .filter(w -> "eu0".equals(w.getUnitId())).findFirst().orElseThrow();
        assertEquals("grp_eval", g1.getGroupId());
        assertTrue(g1.isConfigured());
        assertEquals("1", g1.getWstate());
        PerfCycleDetailView.WindowRow g2 = view.getWindows().stream()
                .filter(w -> "eu1".equals(w.getUnitId())).findFirst().orElseThrow();
        assertEquals("grp_eval2", g2.getGroupId());
        assertFalse(g2.isConfigured());
        assertNull(g2.getWstate());
        //圈定工作台：被引用组 rg1 名单分布 1/2 状态计数
        assertEquals(1, view.getRaterStats().size());
        PerfCycleDetailView.RaterStat rg1 = view.getRaterStats().get(0);
        assertEquals("同事互评组", rg1.getGroupName());
        assertEquals(2, rg1.getL2());
        assertEquals(1, rg1.getL3());
        assertEquals(3, rg1.getTotal());
        //F2b 页签合规聚合：2 个被评人，仅 sh1 过 M=2 线，sh2（李四）未达标
        assertEquals(2, rg1.getSheetCount());
        assertEquals(1, rg1.getReadyCount());
        assertEquals(List.of("李四"), rg1.getUnreadyNames());
        //F2c-2 冻结闸：引用 rg1 的 eu1 无窗口行（未建行），不算关窗，组不冻结
        assertFalse(rg1.isFrozen());
        assertTrue(rg1.getFrozenUnitNames().isEmpty());
        //台账：2 待处理（FSTATE=1），累计 7（含 5 条已跳过），结案 4（独立聚合口径）
        assertEquals(2, view.getFailStats().getPending());
        assertEquals(7, view.getFailStats().getTotal());
        assertEquals(4, view.getFailStats().getClosed());
        assertEquals(2, view.getFailStats().getByFstate().size());
        //冻结组名/单元名映射
        assertEquals("上级评价", view.getGroupNames().get("grp_eval"));
        assertEquals("互评单元", view.getUnitNames().get("eu1"));
    }

    @Test
    void detail_prereqSplitIntoEchoAndRefEdges() {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(prereqConfJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfSheetMapper.statsSstateByCycle("c1")).thenReturn(List.of());
        when(perfSheetMapper.countExemptByCycle("c1")).thenReturn(0);
        when(perfRaterListMapper.statsGroupByCycle("c1")).thenReturn(List.of());
        when(perfResolveFailMapper.statsFstateByCycle("c1")).thenReturn(List.of());
        when(perfResolveFailMapper.countClosedByCycle("c1")).thenReturn(0);
        //协同-本人待开（1）、本职-本人开窗中（2）、本职-主管无窗口行；三者对前置而言都未关
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(
                windowRow("eu_peer", "g_cur", "1"),
                windowRow("eu_ref1", "g_ref", "2")));

        PerfCycleDetailView view = service.detail("c1");

        //协同组主管：E1 回显边（同组本人）+ E2 引用边（本职工作组，组内两单元均未关）
        PerfCycleDetailView.WindowRow echoUnit = view.getWindows().stream()
                .filter(w -> "eu_echo".equals(w.getUnitId())).findFirst().orElseThrow();
        assertFalse(echoUnit.isPrereqReady());
        //回显边同组无歧义，标签保持短名
        assertEquals(List.of("本人"), echoUnit.getPrereqEchoNames());
        assertEquals(List.of("本职工作"), echoUnit.getPrereqRefGroupNames());
        //全集为全限定名：E1 在前 E2 在后，两个同名「本人」带组前缀不合并
        assertEquals(List.of("协同工作/本人", "本职工作/本人", "本职工作/主管"),
                echoUnit.getPrereqNames());

        //协同组本人：无回显边，仅 E2 引用
        PerfCycleDetailView.WindowRow peerUnit = view.getWindows().stream()
                .filter(w -> "eu_peer".equals(w.getUnitId())).findFirst().orElseThrow();
        assertTrue(peerUnit.getPrereqEchoNames().isEmpty());
        assertEquals(List.of("本职工作"), peerUnit.getPrereqRefGroupNames());
        assertFalse(peerUnit.isPrereqReady());

        //本职组单元：本组无引用、自己无回显源，恒就绪
        PerfCycleDetailView.WindowRow refUnit = view.getWindows().stream()
                .filter(w -> "eu_ref1".equals(w.getUnitId())).findFirst().orElseThrow();
        assertTrue(refUnit.isPrereqReady());
        assertTrue(refUnit.getPrereqNames().isEmpty());

        //第二段：前置全部关窗定格（含原本无行的本职-主管补建行）→ 提醒全灭
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(
                windowRow("eu_peer", "g_cur", "3"),
                windowRow("eu_ref1", "g_ref", "3"),
                windowRow("eu_ref2", "g_ref", "3")));
        PerfCycleDetailView view2 = service.detail("c1");
        PerfCycleDetailView.WindowRow echo2 = view2.getWindows().stream()
                .filter(w -> "eu_echo".equals(w.getUnitId())).findFirst().orElseThrow();
        assertTrue(echo2.isPrereqReady());
        assertTrue(echo2.getPrereqEchoNames().isEmpty());
        assertTrue(echo2.getPrereqRefGroupNames().isEmpty());
        assertTrue(echo2.getPrereqNames().isEmpty());
    }

    /*--------------------------------- F1b 扩2：详情确认窗口卡片 ---------------------------------*/

    /** 详情公共空桩：无窗口/无名单/无台账，只走通装配主流程 */
    private void stubEmptyDetail() {
        when(perfSheetMapper.statsSstateByCycle("c1")).thenReturn(List.of());
        when(perfSheetMapper.countExemptByCycle("c1")).thenReturn(0);
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of());
        when(perfRaterListMapper.statsGroupByCycle("c1")).thenReturn(List.of());
        when(perfSheetDao.listByCycle("c1")).thenReturn(List.of());
        when(perfResolveFailMapper.statsFstateByCycle("c1")).thenReturn(List.of());
        when(perfResolveFailMapper.countClosedByCycle("c1")).thenReturn(0);
    }

    @Test
    void detail_confirmStats_whenNeedConfirmSnapshot() {
        PerfCycle cycle = activeCycle("2");
        //仅本人确认模式（needMgrConfirm=false），带确认截止日
        cycle.setConfjson(confJsonWithConfirm(false));
        cycle.setConfirmdeadline("20261120");
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        stubEmptyDetail();
        ConfirmStatsView stats = new ConfirmStatsView();
        stats.setDueTotal(5);
        stats.setDoneCount(2);
        stats.setPendingCount(3);
        stats.setExemptCount(1);
        when(perfConfirmService.confirmStats("c1")).thenReturn(stats);

        PerfCycleDetailView view = service.detail("c1");

        //快照两开关进概要，截止日取活表
        assertTrue(view.getCycle().isNeedConfirm());
        assertFalse(view.getCycle().isNeedMgrConfirm());
        assertEquals("20261120", view.getCycle().getConfirmdeadline());
        //统计零新端点透传（四数与服务层聚合同对象）
        assertNotNull(view.getConfirmStats());
        assertEquals(5, view.getConfirmStats().getDueTotal());
        assertEquals(2, view.getConfirmStats().getDoneCount());
        assertEquals(3, view.getConfirmStats().getPendingCount());
        assertEquals(1, view.getConfirmStats().getExemptCount());
    }

    @Test
    void detail_noConfirmStats_whenSnapshotDisablesConfirm() {
        PerfCycle cycle = activeCycle("3");
        //标准夹具项目段不带确认开关，语义读取默认 false
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        stubEmptyDetail();

        PerfCycleDetailView view = service.detail("c1");

        assertFalse(view.getCycle().isNeedConfirm());
        //免确认项目不装配统计，也不触发确认服务调用
        assertNull(view.getConfirmStats());
        verify(perfConfirmService, never()).confirmStats(anyString());
    }

    /*--------------------------------- 批量建窗/开窗（M4 优化轮） ---------------------------------*/

    /** 批量编排公共桩：周期+快照（单元名解析用），self 替换为给定 stub */
    private void stubCycleForBatch(PerfCycleServiceInter stubSelf) {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        ReflectionTestUtils.setField(service, "self", stubSelf);
    }

    @Test
    void batchCreateWindows_partialFailureCollectedWithoutRollback() {
        PerfCycleServiceInter stub = mock(PerfCycleServiceInter.class);
        //eu0 建成；eu1 撞已存在窗口行（生产中由单单元事务独立回滚，本例用 stub 模拟）
        doThrow(new RuntimeException("该评价人单元已存在窗口运行态行（每单元一窗，不能重复建）"))
                .when(stub).createManualWindow(eq("c1"), eq("eu1"), anyString(), anyString());
        stubCycleForBatch(stub);

        PerfBatchResult<Void> out =
                service.batchCreateWindows("c1", List.of("eu0", "eu1"), "20261201", "20261205");

        assertEquals(2, out.getTotal());
        assertEquals(1, out.getSucceeded());
        assertTrue(out.getItems().get(0).isSuccess());
        assertFalse(out.getItems().get(1).isSuccess());
        assertTrue(out.getItems().get(1).getError().contains("不能重复建"));
        //保序+单元名取自快照（fixture：eu0=上级评价/eu1=互评单元）
        assertEquals("eu0", out.getItems().get(0).getUnitId());
        assertEquals("互评单元", out.getItems().get(1).getUnitName());
        verify(stub).createManualWindow(eq("c1"), eq("eu0"), eq("20261201"), eq("20261205"));
    }

    @Test
    void batchRescheduleWindows_partialFailureCollected() {
        PerfCycleServiceInter stub = mock(PerfCycleServiceInter.class);
        //eu0 待开行改期成功；eu1 已关定格被单单元逻辑拒绝
        doThrow(new RuntimeException("窗口已关闭定格，不能改期（如需调整须强停后重启周期）"))
                .when(stub).rescheduleWindow(eq("c1"), eq("eu1"), anyString(), anyString());
        stubCycleForBatch(stub);

        PerfBatchResult<Void> out =
                service.batchRescheduleWindows("c1", List.of("eu0", "eu1"), "20261210", "20261220");

        assertEquals(2, out.getTotal());
        assertEquals(1, out.getSucceeded());
        assertTrue(out.getItems().get(0).isSuccess());
        assertFalse(out.getItems().get(1).isSuccess());
        assertTrue(out.getItems().get(1).getError().contains("不能改期"));
        verify(stub).rescheduleWindow(eq("c1"), eq("eu0"), eq("20261210"), eq("20261220"));
    }

    @Test
    void batchOpenWindows_mixesResultAndCarriesOpenPayload() {
        PerfCycleServiceInter stub = mock(PerfCycleServiceInter.class);
        PerfWindowOpenResult opened = new PerfWindowOpenResult();
        opened.setOpened(true);
        opened.setEtaskCount(3);
        when(stub.openWindow("c1", "eu0")).thenReturn(opened);
        when(stub.openWindow("c1", "eu1")).thenThrow(new RuntimeException("窗口已关闭，不能重新开窗"));
        stubCycleForBatch(stub);

        PerfBatchResult<PerfWindowOpenResult> out = service.batchOpenWindows("c1", List.of("eu0", "eu1"));

        assertEquals(2, out.getTotal());
        assertEquals(1, out.getSucceeded());
        assertTrue(out.getItems().get(0).isSuccess());
        assertEquals(3, out.getItems().get(0).getData().getEtaskCount());
        assertFalse(out.getItems().get(1).isSuccess());
        assertTrue(out.getItems().get(1).getError().contains("窗口已关闭"));
    }

    @Test
    void batchWindows_emptyInputShortCircuits() {
        PerfBatchResult<Void> create = service.batchCreateWindows("c1", List.of(), "20261201", "20261205");
        PerfBatchResult<PerfWindowOpenResult> open = service.batchOpenWindows("c1", List.of());
        assertEquals(0, create.getTotal());
        assertEquals(0, open.getTotal());
        //空集合不触达周期加载
        verify(perfCycleDao, never()).findById(anyString());
    }

    /*--------------------------------- F1-5 手动建窗 ---------------------------------*/

    @Test
    void createManualWindow_happyPath() {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of());
        List<PerfCycleWindow> inserted = new ArrayList<>();
        doAnswer(inv -> {
            inserted.addAll(inv.getArgument(0));
            return null;
        }).when(perfCycleWindowMapper).batchInsert(anyList());

        service.createManualWindow("c1", "eu1", "20261201", "20261205");

        assertEquals(1, inserted.size());
        assertEquals("eu1", inserted.get(0).getUnitid());
        assertEquals("grp_eval2", inserted.get(0).getGroupid());
        assertEquals("20261201000000", inserted.get(0).getWinbegin());
        assertEquals("20261205235959", inserted.get(0).getWinend());
        assertNull(inserted.get(0).getWstate(), "WSTATE 走列 DEFAULT '1' 待开");
        verify(perfAuditService).append(eq("CYCLE"), eq("c1"), eq("WINDOW_CREATE"),
                any(), any(), any());
    }

    @Test
    void createManualWindow_duplicateRejected() {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        PerfCycleWindow exists = new PerfCycleWindow();
        exists.setUnitid("eu1");
        exists.setGroupid("grp_eval2");
        exists.setWstate("1");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(exists));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.createManualWindow("c1", "eu1", "20261201", "20261205"));
        assertTrue(ex.getMessage().contains("不能重复建"));
    }

    @Test
    void createManualWindow_unknownUnitRejected() {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of());
        //快照不存在的单元 ID：findSnapshotUnit 直接拒绝
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.createManualWindow("c1", "eu_ghost", "20261201", "20261205"));
        assertTrue(ex.getMessage().contains("不存在于本周期快照"));
    }

    @Test
    void createManualWindow_badDateOrderRejected() {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.createManualWindow("c1", "eu1", "20261206", "20261205"));
        assertTrue(ex.getMessage().contains("不能早于"));
    }

    @Test
    void createManualWindow_stoppedCycleRejected() {
        PerfCycle stopped = activeCycle("8");
        when(perfCycleDao.findById("c1")).thenReturn(stopped);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.createManualWindow("c1", "eu1", "20261201", "20261205"));
        assertTrue(ex.getMessage().contains("评价已收口"));
    }

    /*--------------------------------- 窗口改期（待开/已开可改，已关定格硬拒） ---------------------------------*/

    @Test
    void rescheduleWindow_pendingRow_updatesDatesAndAudits() {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu1", "grp_eval2", "1")));
        when(perfCycleWindowMapper.reschedule(eq("c1"), eq("eu1"),
                eq("20261210000000"), eq("20261220235959"), anyString())).thenReturn(1);

        service.rescheduleWindow("c1", "eu1", "20261210", "20261220");

        //D8 入参归一化为 14 位（起 000000/止 235959），与建窗同口径
        verify(perfCycleWindowMapper).reschedule(eq("c1"), eq("eu1"),
                eq("20261210000000"), eq("20261220235959"), anyString());
        verify(perfAuditService).append(eq("CYCLE"), eq("c1"), eq("WINDOW_RESCHEDULE"),
                any(), any(), any());
    }

    @Test
    void rescheduleWindow_openRow_allowedWithoutStateOrTaskTouch() {
        //已开行同样可改期：只动起止，WSTATE=2 不碰、不触发开窗/关窗认领、不物化任务
        PerfCycle cycle = activeCycle("4");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu1", "grp_eval2", "2")));
        when(perfCycleWindowMapper.reschedule(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(1);

        service.rescheduleWindow("c1", "eu1", "20261210", "20261220");

        verify(perfCycleWindowMapper).reschedule(eq("c1"), eq("eu1"),
                eq("20261210000000"), eq("20261220235959"), anyString());
        verify(perfCycleWindowMapper, never())
                .claimForOpen(anyString(), anyString(), anyString(), anyString());
        verify(perfCycleWindowMapper, never())
                .claimForClose(anyString(), anyString(), anyString(), anyString());
        verify(perfAuditService).append(eq("CYCLE"), eq("c1"), eq("WINDOW_RESCHEDULE"),
                any(), any(), any());
    }

    @Test
    void rescheduleWindow_auditShapeN4_pinned() {
        //N4 钉形状（独立改期路径）：WINDOW_RESCHEDULE 的 after 为 9 键全量形状、无 via 标记；
        //重开顺带改期是 5 键精简形状（见 PerfEtaskCorrectTest 同名 N4 用例），将来审计做结构化
        //解析前两形状必须同时兼容，任一键集合/顺序漂移本测试即红
        PerfCycle cycle = activeCycle("4");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu1", "grp_eval2", "2")));
        when(perfCycleWindowMapper.reschedule(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(1);
        when(perfEtaskMapper.resetWarnedByWindow(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(3);

        service.rescheduleWindow("c1", "eu1", "20261210", "20261220");

        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Map> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(perfAuditService).append(eq("CYCLE"), eq("c1"), eq("WINDOW_RESCHEDULE"),
                isNull(), afterCap.capture(), isNull());
        Map<?, ?> after = afterCap.getValue();
        //键集合与插入顺序一并钉死（生产侧用 LinkedHashMap 保序，顺序漂移视为形状变更）
        assertEquals(List.of("unit_id", "unit_name", "group_id", "wstate",
                "win_begin_before", "win_end_before", "win_begin", "win_end", "warned_reset"),
                List.copyOf(after.keySet()));
        assertEquals("eu1", after.get("unit_id"));
        assertEquals("互评单元", after.get("unit_name"));
        assertEquals("grp_eval2", after.get("group_id"));
        assertEquals("2", after.get("wstate"));
        assertEquals("20261101000000", after.get("win_begin_before"));
        assertEquals("20261231235959", after.get("win_end_before"));
        assertEquals("20261210000000", after.get("win_begin"));
        assertEquals("20261220235959", after.get("win_end"));
        assertEquals(3, after.get("warned_reset"));
        assertFalse(after.containsKey("via"));
    }

    @Test
    void rescheduleWindow_closedRowRejected() {
        PerfCycle cycle = activeCycle("4");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu1", "grp_eval2", "3")));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.rescheduleWindow("c1", "eu1", "20261210", "20261220"));
        assertTrue(ex.getMessage().contains("不能改期"));
        verify(perfCycleWindowMapper, never())
                .reschedule(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void rescheduleWindow_noRowRejected() {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.rescheduleWindow("c1", "eu1", "20261210", "20261220"));
        assertTrue(ex.getMessage().contains("请先建窗"));
        verify(perfCycleWindowMapper, never())
                .reschedule(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void rescheduleWindow_badDateOrderRejected() {
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu1", "grp_eval2", "1")));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.rescheduleWindow("c1", "eu1", "20261220", "20261210"));
        assertTrue(ex.getMessage().contains("不能早于"));
        verify(perfCycleWindowMapper, never())
                .reschedule(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void rescheduleWindow_concurrentCloseClaimZeroRejected() {
        //读时待开、条件更新时已被并发关窗：命中 0 行友好报错，改期不落库、不记审计
        PerfCycle cycle = activeCycle("3");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu1", "grp_eval2", "1")));
        when(perfCycleWindowMapper.reschedule(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(0);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.rescheduleWindow("c1", "eu1", "20261210", "20261220"));
        assertTrue(ex.getMessage().contains("状态已变化"));
        verify(perfAuditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    /** 活动/终态周期骨架（c1/p1） */
    private PerfCycle activeCycle(String cstate) {
        PerfCycle cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setProjectid("p1");
        cycle.setName("2026年11月考核");
        cycle.setBegindate("20261101");
        cycle.setEnddate("20261130");
        cycle.setCstate(cstate);
        cycle.setIslatest("1");
        cycle.setState("1");
        cycle.setActiveguard("2".equals(cstate) || "3".equals(cstate) || "4".equals(cstate)
                || "5".equals(cstate) || "6".equals(cstate) ? "1" : null);
        return cycle;
    }

    /**
     * CONFJSON v3 夹具（F2c-2 窗口单元化）：根聚合 g001 + 评价组 grp_eval/grp_eval2、
     * 单元 eu0（grp_eval 下，配置窗）/eu1（grp_eval2 下 6 型，无窗引用 rg1）；Window 段挂单元。
     */
    private String confJson() {
        ConfSnapshot snapshot = new ConfSnapshot();
        ConfSnapshot.Project p = new ConfSnapshot.Project();
        p.setId("p1");
        p.setName("演示考核");
        snapshot.setProject(p);
        Scheme.Group root = new Scheme.Group();
        root.setId("g001");
        root.setName("综合");
        root.setGrouptype("1");
        Scheme.Group eval1 = new Scheme.Group();
        eval1.setId("grp_eval");
        eval1.setName("上级评价");
        eval1.setGrouptype("2");
        eval1.setSortcode(1);
        Scheme.Group eval2 = new Scheme.Group();
        eval2.setId("grp_eval2");
        eval2.setName("同事互评");
        eval2.setGrouptype("2");
        eval2.setSortcode(2);
        snapshot.setGroups(List.of(root, eval1, eval2));
        Scheme.Unit unit0 = new Scheme.Unit();
        unit0.setId("eu0");
        unit0.setGroupId("grp_eval");
        unit0.setUnitkey("u001");
        unit0.setName("上级单元");
        unit0.setEvaltype("2");
        unit0.setEvalref("NONE");
        unit0.setFailsafe("2");
        unit0.setAnonymous("0");
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("eu1");
        unit.setGroupId("grp_eval2");
        unit.setUnitkey("u002");
        unit.setName("互评单元");
        unit.setEvaltype("6");
        unit.setEvalref("{\"raterGroupId\":\"rg1\",\"name\":\"同事互评组\"}");
        unit.setFailsafe("1");
        snapshot.setUnits(List.of(unit0, unit));
        snapshot.setGitems(List.of());
        snapshot.setRefs(List.of());
        snapshot.setParamDefs(List.of());
        ConfSnapshot.RaterGroup rg = new ConfSnapshot.RaterGroup();
        rg.setId("rg1");
        rg.setName("同事互评组");
        rg.setScopeJson("{\"users\":[\"u1\",\"u2\",\"x9\"]}");
        rg.setPickMode("1");
        rg.setRaterCount(1);
        rg.setMinVotes(2);
        snapshot.setRaterGroups(List.of(rg));
        //F2c-2：窗口挂单元 eu0（配置窗）；eu1 无配置窗，详情窗显示"需手动"
        ConfSnapshot.Window win = new ConfSnapshot.Window();
        win.setUnitId("eu0");
        win.setGroupId("grp_eval");
        win.setWinBegin("20261125000000");
        win.setWinEnd("20261205235959");
        snapshot.setWindows(List.of(win));
        return com.alibaba.fastjson2.JSON.toJSONString(snapshot);
    }

    /**
     * F1b 扩2 夹具：在标准 v3 快照上打目标确认两开关（needConfirm=true）。
     * 走解析-改值-重序列化，避免复制整段夹具；needMgr=false 模拟仅本人确认模式。
     */
    private String confJsonWithConfirm(boolean needMgr) {
        ConfSnapshot snapshot = com.alibaba.fastjson2.JSON.parseObject(confJson(), ConfSnapshot.class);
        snapshot.getProject().setNeedConfirm(Boolean.TRUE);
        snapshot.getProject().setNeedMgrConfirm(needMgr);
        return com.alibaba.fastjson2.JSON.toJSONString(snapshot);
    }

    /** 前置分类夹具：本职工作组（被引）+ 协同工作组（引用 g002），协同-主管带回显源 */
    private String prereqConfJson() {
        ConfSnapshot snapshot = new ConfSnapshot();
        ConfSnapshot.Project p = new ConfSnapshot.Project();
        p.setId("p1");
        p.setName("前置分类演示");
        snapshot.setProject(p);

        Scheme.Group gRef = new Scheme.Group();
        gRef.setId("g_ref");
        gRef.setGrpkey("g002");
        gRef.setName("本职工作");
        gRef.setGrouptype("2");
        gRef.setSortcode(1);
        Scheme.Group gCur = new Scheme.Group();
        gCur.setId("g_cur");
        gCur.setGrpkey("g006");
        gCur.setName("协同工作");
        gCur.setGrouptype("2");
        gCur.setSortcode(2);
        gCur.setRefGroups(List.of("g002"));
        snapshot.setGroups(List.of(gRef, gCur));

        //两组同名「本人/主管」复现真机：旧按名去重会把两个「本人」合并，全限定名后可区分
        Scheme.Unit ref1 = snapshotUnit("eu_ref1", "g_ref", "u001", "本人", "1");
        Scheme.Unit ref2 = snapshotUnit("eu_ref2", "g_ref", "u002", "主管", "2");
        Scheme.Unit peer = snapshotUnit("eu_peer", "g_cur", "u003", "本人", "1");
        Scheme.Unit echo = snapshotUnit("eu_echo", "g_cur", "u004", "主管", "2");
        echo.setShowUnits(List.of("u003")); //E1 回显边：同组前排协同组本人
        snapshot.setUnits(List.of(ref1, ref2, peer, echo));
        snapshot.setGitems(List.of());
        snapshot.setRefs(List.of());
        snapshot.setParamDefs(List.of());
        return com.alibaba.fastjson2.JSON.toJSONString(snapshot);
    }

    private Scheme.Unit snapshotUnit(String id, String groupId, String key, String name, String evaltype) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId(id);
        u.setGroupId(groupId);
        u.setUnitkey(key);
        u.setName(name);
        u.setEvaltype(evaltype);
        u.setFailsafe("2");
        u.setAnonymous("0");
        return u;
    }

    private PerfCycleWindow windowRow(String unitId, String groupId, String wstate) {
        PerfCycleWindow w = new PerfCycleWindow();
        w.setUnitid(unitId);
        w.setGroupid(groupId);
        w.setWstate(wstate);
        w.setWinbegin("20261101000000");
        w.setWinend("20261231235959");
        return w;
    }

    private PerfCycleStartDto baseDto() {
        PerfCycleStartDto dto = new PerfCycleStartDto();
        dto.setProjectid("p1");
        dto.setName("2026年11月考核");
        dto.setBegindate("20261101");
        dto.setEnddate("20261130");
        return dto;
    }

    private static PersonProfile profile(String user, String name, String orgid, String orgname,
                                         String postid, String postname, String start) {
        PersonProfile p = new PersonProfile();
        p.setUserkey(user);
        p.setName(name);
        p.setOrgid(orgid);
        p.setOrgname(orgname);
        p.setPostid(postid);
        p.setPostname(postname);
        p.setStartdate(start);
        return p;
    }

    private static ManagerLine manager(String user, String mgr, String start) {
        ManagerLine line = new ManagerLine();
        line.setUserkey(user);
        line.setManagerkey(mgr);
        line.setStartdate(start);
        return line;
    }

    /*--------------------------------- R48 分类过滤拦截与导航统计 ---------------------------------*/

    private PerfPtype ptype(String id, String treecode) {
        PerfPtype t = new PerfPtype();
        t.setId(id);
        t.setTreecode(treecode);
        t.setState("1");
        return t;
    }

    @Test
    void categoryRuleRewrittenToProjectInFilter() {
        //分类 c1（子树含自身与 c2）下挂项目 p1/p2
        when(perfPtypeDao.findById("c1")).thenReturn(ptype("c1", "0001"));
        when(perfPtypeDao.findSubNodes("c1")).thenReturn(List.of(
                ptype("c1", "0001"), ptype("c2", "00010002")));
        when(perfProjectDao.findIdsByCategories(anyList())).thenReturn(List.of("p1", "p2"));

        org.farm2.tools.db.DataQuery query = org.farm2.tools.db.DataQuery.getInstance();
        query.addRule(new org.farm2.tools.db.commons.DBRule("CATEGORYID", "c1", "="));
        service.searchCycle(query);

        //原分类规则已移除，改写后的规则不含 CATEGORYID 键
        assertNull(query.getRuleValue("CATEGORYID"));
        //SqlRule 落到 PROJECTID IN 参数化（两个占位参数）
        org.farm2.tools.db.commons.SqlRule sql = query.getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.SqlRule)
                .map(r -> (org.farm2.tools.db.commons.SqlRule) r)
                .findFirst().orElseThrow();
        Map<String, Object> safe = sql.getSafeValues();
        assertEquals("p1", safe.get("V0"));
        assertEquals("p2", safe.get("V1"));
        assertTrue(sql.getSafeSql("?").contains("PROJECTID IN"));
        verify(perfCycleDao).queryData(query);
    }

    @Test
    void categoryWithNoProjectsYieldsImpossibleCondition() {
        when(perfPtypeDao.findById("c9")).thenReturn(ptype("c9", "0009"));
        when(perfPtypeDao.findSubNodes("c9")).thenReturn(List.of(ptype("c9", "0009")));
        when(perfProjectDao.findIdsByCategories(anyList())).thenReturn(List.of());

        org.farm2.tools.db.DataQuery query = org.farm2.tools.db.DataQuery.getInstance();
        query.addRule(new org.farm2.tools.db.commons.DBRule("CATEGORYID", "c9", "="));
        service.searchCycle(query);

        org.farm2.tools.db.commons.SqlRule sql = query.getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.SqlRule)
                .map(r -> (org.farm2.tools.db.commons.SqlRule) r)
                .findFirst().orElseThrow();
        assertTrue(sql.getSafeSql("?").contains("1=0"));
    }

    @Test
    void uncategorizedVirtualNodeFiltersProjectsWithoutCategory() {
        org.farm2.tools.db.DataQuery query = org.farm2.tools.db.DataQuery.getInstance();
        query.addRule(new org.farm2.tools.db.commons.DBRule("CATEGORYID", "__uncategorized__", "="));
        service.searchCycle(query);

        assertNull(query.getRuleValue("CATEGORYID"));
        verify(perfPtypeDao, never()).findById(anyString());
        verify(perfProjectDao, never()).findIdsByCategories(anyList());
        org.farm2.tools.db.commons.SqlRule sql = query.getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.SqlRule)
                .map(r -> (org.farm2.tools.db.commons.SqlRule) r)
                .findFirst().orElseThrow();
        String text = sql.getSafeSql("?");
        assertTrue(text.contains("CATEGORYID IS NULL OR CATEGORYID = ''"), text);
    }

    @Test
    void missingCategoryRulePassesThroughUntouched() {
        org.farm2.tools.db.DataQuery query = org.farm2.tools.db.DataQuery.getInstance();
        service.searchCycle(query);
        verify(perfPtypeDao, never()).findById(anyString());
        verify(perfCycleDao).queryData(query);
    }

    /*--------------------------------- F2a-3 台账分页富化 ---------------------------------*/

    @Test
    @SuppressWarnings("unchecked")
    void searchFails_enriches_assigned_rows_with_current_assignees() {
        Map<String, Object> assigned = new LinkedHashMap<>();
        assigned.put("ID", "f1");
        assigned.put("CYCLEID", "cy1");
        assigned.put("SHEETID", "sh1");
        assigned.put("UNITID", "un1");
        assigned.put("FSTATE", "2");
        Map<String, Object> pending = new LinkedHashMap<>();
        pending.put("ID", "f2");
        pending.put("CYCLEID", "cy1");
        pending.put("SHEETID", "sh2");
        pending.put("UNITID", "un2");
        pending.put("FSTATE", "1");
        org.farm2.tools.db.DataResult dr =
                new org.farm2.tools.db.DataResult(List.of(assigned, pending), 2);
        when(perfResolveFailDao.queryFailRows(any())).thenReturn(dr);
        when(perfEtaskMapper.listAssigneesByKeys(anyString(), anyList())).thenReturn(List.of(
                Map.of("SID", "sh1", "UID", "un1", "RATERKEY", "u1", "RATERNAME", "甲一"),
                Map.of("SID", "sh1", "UID", "un1", "RATERKEY", "u2", "RATERNAME", "乙二")));

        org.farm2.tools.db.DataResult out =
                service.searchFails(org.farm2.tools.db.DataQuery.getInstance());

        List<Map<String, Object>> assignees =
                (List<Map<String, Object>>) out.getData().get(0).get("ASSIGNEES");
        assertEquals(2, assignees.size());
        assertEquals("u1", assignees.get(0).get("login"));
        assertEquals("甲一", assignees.get(0).get("name"));
        //待处理行不富化，避免无意义字段
        assertNull(out.getData().get(1).get("ASSIGNEES"));
    }

    @Test
    void searchFails_skips_assignee_query_when_no_assigned_row() {
        Map<String, Object> pending = new LinkedHashMap<>();
        pending.put("ID", "f2");
        pending.put("CYCLEID", "cy1");
        pending.put("SHEETID", "sh2");
        pending.put("UNITID", "un2");
        pending.put("FSTATE", "1");
        when(perfResolveFailDao.queryFailRows(any()))
                .thenReturn(new org.farm2.tools.db.DataResult(List.of(pending), 1));

        service.searchFails(org.farm2.tools.db.DataQuery.getInstance());

        verify(perfEtaskMapper, never()).listAssigneesByKeys(anyString(), anyList());
    }

    private org.farm2.perf.domain.PerfCycle cycle(String id, String cstate) {
        org.farm2.perf.domain.PerfCycle c = new org.farm2.perf.domain.PerfCycle();
        c.setId(id);
        c.setState("1");
        c.setCstate(cstate);
        c.setName("测试周期");
        c.setProjectid("p1");
        return c;
    }

    /*--------------------------------- F2a-2 开窗执行 ---------------------------------*/

    private PerfCycleWindow windowRow(String unitId, String wstate) {
        PerfCycleWindow w = new PerfCycleWindow();
        w.setCycleid("c1");
        //F2c-2：窗口行按单元唯一，groupid 为冗余列
        w.setUnitid(unitId);
        w.setGroupid("grp_g");
        w.setWstate(wstate);
        w.setWinbegin("20261105000000");
        w.setWinend("20261120235959");
        return w;
    }

    private PerfSheet sheetRow(String id, String objkey) {
        PerfSheet s = new PerfSheet();
        s.setId(id);
        s.setCycleid("c1");
        s.setObjkey(objkey);
        s.setObjname(objkey);
        s.setSstate("2");
        s.setState("1");
        return s;
    }

    /** 合规聚合夹具：组 rg1 下指定考核表的名单行 */
    private PerfRaterList raterRow(String id, String sheetId, String candidate, String lstate) {
        PerfRaterList r = new PerfRaterList();
        r.setId(id);
        r.setCycleid("c1");
        r.setRatergroupid("rg1");
        r.setSheetid(sheetId);
        r.setCandidatekey(candidate);
        r.setCandname(candidate);
        r.setLstate(lstate);
        r.setState("1");
        return r;
    }

    private NameRow nameRow(String key, String name) {
        NameRow r = new NameRow();
        r.setUserkey(key);
        r.setName(name);
        return r;
    }

    /** 开窗专用快照：评价组 grp_g 下四单元（BUILD/SKIP/MANUAL/EXTRACT 各一） */
    private String openConfJson() {
        ConfSnapshot snapshot = new ConfSnapshot();
        ConfSnapshot.Project p = new ConfSnapshot.Project();
        p.setId("p1");
        p.setName("演示考核");
        snapshot.setProject(p);
        Scheme.Group g = new Scheme.Group();
        g.setId("grp_g");
        g.setName("上级评价");
        g.setGrouptype("2");
        snapshot.setGroups(List.of(g));
        snapshot.setUnits(List.of(
                openUnit("eu_build", "1", "NONE"),
                openUnit("eu_skip", "2", "1"),
                openUnit("eu_manual", "3", "3"),
                openUnit("eu_extract", "7",
                        "{\"name\":\"CRM 回款\",\"items\":{\"gi1\":{\"values\":{"
                                + "\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}}}}")));
        Scheme.Gitem gi1 = new Scheme.Gitem();
        gi1.setId("gi1");
        gi1.setIndid("ind1");
        gi1.setIndkey("i001");
        snapshot.setGitems(List.of(gi1));
        snapshot.setRefs(List.of());
        snapshot.setParamDefs(List.of());
        return com.alibaba.fastjson2.JSON.toJSONString(snapshot);
    }

    private Scheme.Unit openUnit(String id, String evaltype, String evalref) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId(id);
        u.setGroupId("grp_g");
        u.setName(id);
        u.setEvaltype(evaltype);
        u.setEvalref(evalref);
        u.setFailsafe("3");
        u.setAnonymous("0");
        return u;
    }

    /**
     * F2b-2 工厂打桩：上下文工厂给空名单/空组配置的真实 ResolveContext（resolver 本身是 mock，
     * 不读上下文内容）；任务工厂产出与生产同字段清单的实体，fillNames 复刻 NONE 文案与
     * boss1→张总 的姓名投影（openWindow 夹具的真人 rater 恒为 boss1）。
     */
    private void stubFactories(ResolveContextFactory factory, PerfEtaskFactory etaskFactory) {
        HrEmpStatusClassifier.Snapshot snap = mock(HrEmpStatusClassifier.Snapshot.class);
        when(snap.statusCodes()).thenReturn(Map.of());
        when(factory.create(anyString(), any())).thenAnswer(inv -> new ResolveContext(
                inv.getArgument(0), snap, new LinkedHashMap<>(), new LinkedHashMap<>()));
        when(factory.loadHrSnapshot()).thenReturn(snap);
        when(etaskFactory.buildTask(any(), any(), any(), any())).thenAnswer(inv -> {
            PerfEtask t = new PerfEtask();
            t.setState("1");
            t.setCycleid(inv.getArgument(0));
            PerfSheet sheet = inv.getArgument(1);
            Scheme.Unit unit = inv.getArgument(2);
            t.setSheetid(sheet.getId());
            t.setGroupid(unit.getGroupId());
            t.setUnitid(unit.getId());
            t.setRaterkey(inv.getArgument(3));
            t.setAnonymous("0");
            t.setTstate("1");
            t.setWarned("0");
            return t;
        });
        when(etaskFactory.buildPlaceholder(any(), any(), any())).thenAnswer(inv -> {
            PerfEtask t = new PerfEtask();
            t.setState("1");
            t.setCycleid(inv.getArgument(0));
            PerfSheet sheet = inv.getArgument(1);
            Scheme.Unit unit = inv.getArgument(2);
            t.setSheetid(sheet.getId());
            t.setGroupid(unit.getGroupId());
            t.setUnitid(unit.getId());
            t.setRaterkey(PerfEtaskFactory.NONE_RATER);
            t.setAnonymous("0");
            t.setTstate("3");
            t.setWarned("0");
            return t;
        });
        when(etaskFactory.fillNames(anyList())).thenAnswer(inv -> {
            List<PerfEtask> tasks = inv.getArgument(0);
            for (PerfEtask t : tasks) {
                if (PerfEtaskFactory.NONE_RATER.equals(t.getRaterkey())) {
                    t.setRatername(PerfEtaskFactory.NONE_RATER_NAME);
                } else {
                    t.setRatername("boss1".equals(t.getRaterkey()) ? "张总" : t.getRaterkey());
                }
            }
            return tasks;
        });
    }

    private void stubOpenBase(String cstate) {
        PerfCycle c = activeCycle(cstate);
        c.setConfjson(openConfJson());
        when(perfCycleDao.findById("c1")).thenReturn(c);
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(windowRow("eu_build", "1")));
        when(perfSheetDao.listByCycle("c1")).thenReturn(List.of(sheetRow("s1", "u1")));
        HrEmpStatusClassifier.Snapshot snap = mock(HrEmpStatusClassifier.Snapshot.class);
        when(snap.statusCodes()).thenReturn(Map.of());
        when(hrStatusClassifier.load()).thenReturn(snap);
        when(perfRaterListMapper.listSelectedByCycle("c1")).thenReturn(List.of());
        when(perfResolveFailMapper.listPendingKeys("c1")).thenReturn(List.of());
    }

    @Test
    void openWindow_materializesTasksAndAdvancesStates() {
        stubOpenBase("3");
        when(perfCycleWindowMapper.claimForOpen(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(raterResolver.resolve(any(), any(), any())).thenReturn(RaterResolveResult.build(List.of("boss1")));
        when(scopeMapper.findNameRows(anyCollection())).thenReturn(List.of(nameRow("boss1", "张总")));
        when(perfSheetDao.advanceToPendingEval(anyList(), anyString())).thenReturn(1);

        //F2c-2：开窗按评价人单元（eu_build），只物化本单元
        PerfWindowOpenResult r = service.openWindow("c1", "eu_build");

        verify(perfCycleWindowMapper).claimForOpen(eq("c1"), eq("eu_build"), anyString(), eq("NONE"));
        assertTrue(r.isOpened());
        assertEquals(1, r.getSheetCount());
        assertEquals("eu_build", r.getUnitId());
        //单单元对该 sheet 建 1 任务（同组他单元不波及）
        assertEquals(1, r.getEtaskCount());
        assertEquals(1, r.getAdvancedSheets());
        verify(perfCycleDao).advanceCycleToEval(eq("c1"), anyString());
        //人工单元仍等首票提交才 3→4，不能在开窗时提前推进
        verify(perfSheetMapper, never()).advanceToEvalInProgress(anyString(), anyString());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<org.farm2.perf.domain.PerfEtask>> cap = ArgumentCaptor.forClass(List.class);
        verify(perfEtaskMapper).batchInsert(cap.capture());
        org.farm2.perf.domain.PerfEtask t = cap.getValue().get(0);
        assertEquals("boss1", t.getRaterkey());
        assertEquals("张总", t.getRatername());
        assertEquals("1", t.getTstate());
        assertEquals("eu_build", t.getUnitid());
        verify(perfAuditService).append(eq("CYCLE"), eq("c1"), eq("WINDOW_OPEN"),
                org.mockito.ArgumentMatchers.isNull(), any(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void openWindow_alreadyOpen_idempotentNoMaterialize() {
        stubOpenBase("4");
        when(perfCycleWindowMapper.claimForOpen(anyString(), anyString(), anyString(), anyString())).thenReturn(0);

        PerfWindowOpenResult r = service.openWindow("c1", "eu_build");

        assertFalse(r.isOpened());
        verify(raterResolver, never()).resolve(any(), any(), any());
        verify(perfEtaskMapper, never()).batchInsert(anyList());
        verify(perfCycleDao, never()).advanceCycleToEval(anyString(), anyString());
    }

    @Test
    void openWindow_closedWindow_rejected() {
        stubOpenBase("3");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(windowRow("eu_build", "3")));

        assertThrows(RuntimeException.class, () -> service.openWindow("c1", "eu_build"));
        verify(perfCycleWindowMapper, never())
                .claimForOpen(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void openWindow_noWindowRow_rejected() {
        stubOpenBase("3");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of());
        assertThrows(RuntimeException.class, () -> service.openWindow("c1", "eu_build"));
    }

    @Test
    void openWindow_wrongCstate_rejected() {
        stubOpenBase("2");
        assertThrows(RuntimeException.class, () -> service.openWindow("c1", "eu_build"));
        verify(perfCycleWindowMapper, never())
                .claimForOpen(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void openWindow_unknownUnit_rejected() {
        stubOpenBase("3");
        //快照不存在的单元 ID：找不到 Scheme.Unit 直接拒绝
        assertThrows(RuntimeException.class, () -> service.openWindow("c1", "eu_ghost"));
        verify(perfCycleWindowMapper, never())
                .claimForOpen(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void openWindow_skipAction_createsPlaceholderAndSystemFail() {
        //F2c-2：对 eu_skip 单元单独开窗，验证 SKIP 路由（占位任务+系统台账），不涉同组他单元
        stubOpenBase("3");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(windowRow("eu_skip", "1")));
        when(perfCycleWindowMapper.claimForOpen(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(raterResolver.resolve(any(), any(), any()))
                .thenReturn(RaterResolveResult.failed(RaterResolveResult.Action.SKIP, "1", "无直属上级"));

        PerfWindowOpenResult r = service.openWindow("c1", "eu_skip");

        assertEquals(1, r.getEtaskCount(), "SKIP 产 1 个 NONE 占位任务");
        assertEquals(1, r.getSkipCount());
        assertEquals(0, r.getManualCount());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PerfResolveFail>> failCap = ArgumentCaptor.forClass(List.class);
        verify(perfResolveFailMapper).batchInsertWithHandler(failCap.capture());
        assertEquals(1, failCap.getValue().size());
        PerfResolveFail fail = failCap.getValue().get(0);
        assertEquals("eu_skip", fail.getUnitid());
        assertEquals("3", fail.getFstate());
        assertEquals("SYSTEM", fail.getHandlerkey());
    }

    @Test
    void openWindow_manualAction_createsPendingFail() {
        //F2c-2：对 eu_manual 单元开窗，验证 MANUAL 路由（待处理台账，HANDLERKEY=NONE）
        stubOpenBase("3");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(windowRow("eu_manual", "1")));
        when(perfCycleWindowMapper.claimForOpen(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(raterResolver.resolve(any(), any(), any()))
                .thenReturn(RaterResolveResult.failed(RaterResolveResult.Action.MANUAL, "2", "汇报链断裂"));

        PerfWindowOpenResult r = service.openWindow("c1", "eu_manual");

        assertEquals(1, r.getManualCount());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PerfResolveFail>> failCap = ArgumentCaptor.forClass(List.class);
        verify(perfResolveFailMapper).batchInsertWithHandler(failCap.capture());
        PerfResolveFail fail = failCap.getValue().get(0);
        assertEquals("eu_manual", fail.getUnitid());
        assertEquals("1", fail.getFstate());
        //转人工待处理：HANDLERKEY 显式 NONE（真机 NOT NULL 列，null 会炸；对齐启动期 DEFAULT 'NONE'）
        assertEquals("NONE", fail.getHandlerkey());
    }

    @Test
    void openWindow_existingPendingFail_notDuplicated() {
        stubOpenBase("3");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(windowRow("eu_manual", "1")));
        when(perfCycleWindowMapper.claimForOpen(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        //本单元已有待处理台账，MANUAL 结果不得再写行
        when(perfResolveFailMapper.listPendingKeys("c1")).thenReturn(List.of(
                Map.of("SID", "s1", "UID", "eu_manual")));
        when(raterResolver.resolve(any(), any(), any()))
                .thenReturn(RaterResolveResult.failed(RaterResolveResult.Action.MANUAL, "2", "汇报链断裂"));

        service.openWindow("c1", "eu_manual");

        verify(perfResolveFailMapper, never()).batchInsertWithHandler(anyList());
    }

    /*--------------------------------- F6-4 EXTRACT 初取分支 ---------------------------------*/

    private Scheme extractScheme() {
        Scheme scheme = new Scheme();
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId("gi1");
        gi.setIndid("ind1");
        gi.setIndkey("i001");
        scheme.setGitems(List.of(gi));
        scheme.setUnits(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    @Test
    void openWindow_extractAction_runsResolverAdvancesAndRecalcs() {
        stubOpenBase("3");
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu_extract", "1")));
        when(perfCycleWindowMapper.claimForOpen(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(raterResolver.resolve(any(), any(), any())).thenReturn(RaterResolveResult.extract());
        when(cycleSchemeAssembler.assemble(any(org.farm2.perf.dto.cycle.ConfSnapshot.class), any()))
                .thenReturn(extractScheme());
        PerfScore ticket = new PerfScore();
        ticket.setId("sc1");
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(
                new ExtractionResolver.ExtractResult("eu_extract", List.of(ticket), List.of(), false, 0));
        when(perfSheetDao.advanceToPendingEval(anyList(), anyString())).thenReturn(1);

        PerfWindowOpenResult r = service.openWindow("c1", "eu_extract");

        assertEquals(1, r.getExtractCount());
        assertEquals(1, r.getAdvancedSheets());
        verify(extractionResolver).resolve(any(), any(), any(), any());
        //提取单元无人工提交动作，通用 2→3 后必须补 3→4，纯提取组才能关窗到 5
        verify(perfSheetMapper).advanceToEvalInProgress(eq("s1"), anyString());
        //无事务同步上下文时 afterCommit 兜底直调
        verify(recalcService).recalc("s1");
        verify(perfResolveFailMapper, never()).batchInsertWithHandler(anyList());
    }

    @Test
    void openWindow_extractBlockStillAdvancesWithoutRecalc() {
        //block 是合法终态：无票也推进 SSTATE，纯提取组不卡死；无票不触发重算
        stubOpenBase("3");
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu_extract", "1")));
        when(perfCycleWindowMapper.claimForOpen(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(raterResolver.resolve(any(), any(), any())).thenReturn(RaterResolveResult.extract());
        when(cycleSchemeAssembler.assemble(any(org.farm2.perf.dto.cycle.ConfSnapshot.class), any()))
                .thenReturn(extractScheme());
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(
                new ExtractionResolver.ExtractResult("eu_extract", List.of(), List.of(), false, 0));
        when(perfSheetDao.advanceToPendingEval(anyList(), anyString())).thenReturn(1);

        PerfWindowOpenResult r = service.openWindow("c1", "eu_extract");

        assertEquals(1, r.getAdvancedSheets());
        verify(recalcService, never()).recalc(anyString());
        verify(perfResolveFailMapper, never()).batchInsertWithHandler(anyList());
    }

    @Test
    void openWindow_extractRetractStillTriggersRecalc() {
        //F6-5 M2：无新票但取数器撤掉旧系统票（retracted>0），算分输入已变，afterCommit 必须重算
        stubOpenBase("3");
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu_extract", "1")));
        when(perfCycleWindowMapper.claimForOpen(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(raterResolver.resolve(any(), any(), any())).thenReturn(RaterResolveResult.extract());
        when(cycleSchemeAssembler.assemble(any(org.farm2.perf.dto.cycle.ConfSnapshot.class), any()))
                .thenReturn(extractScheme());
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(
                new ExtractionResolver.ExtractResult("eu_extract", List.of(), List.of(), false, 1));
        when(perfSheetDao.advanceToPendingEval(anyList(), anyString())).thenReturn(1);

        service.openWindow("c1", "eu_extract");

        verify(recalcService).recalc("s1");
    }

    @Test
    void openWindow_extractSkipMergesFailType7AndAdvances() {
        stubOpenBase("3");
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu_extract", "1")));
        when(perfCycleWindowMapper.claimForOpen(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(raterResolver.resolve(any(), any(), any())).thenReturn(RaterResolveResult.extract());
        when(cycleSchemeAssembler.assemble(any(org.farm2.perf.dto.cycle.ConfSnapshot.class), any()))
                .thenReturn(extractScheme());
        PerfResolveFail skipFail = new PerfResolveFail();
        skipFail.setUnitid("eu_extract");
        skipFail.setFailtype("7");
        skipFail.setFstate("3");
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(
                new ExtractionResolver.ExtractResult("eu_extract", List.of(), List.of(skipFail), true, 0));
        when(perfSheetDao.advanceToPendingEval(anyList(), anyString())).thenReturn(1);

        PerfWindowOpenResult r = service.openWindow("c1", "eu_extract");

        assertEquals(1, r.getAdvancedSheets());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PerfResolveFail>> failCap = ArgumentCaptor.forClass(List.class);
        verify(perfResolveFailMapper).batchInsertWithHandler(failCap.capture());
        assertEquals("7", failCap.getValue().get(0).getFailtype());
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void openWindow_extractSkipLedgerAlreadyExistsNoDuplicate() {
        //F6-5：未开窗手动重采已落 FSTATE=3 跳过台账（FAILTYPE=7），正式开窗再遇零行时不重复插，
        //否则同键两行台账把看板跳过计数撑虚（引擎按单元去重取 skipped 名单，算分本身不受影响）
        stubOpenBase("3");
        when(perfCycleWindowMapper.listByCycle("c1"))
                .thenReturn(List.of(windowRow("eu_extract", "1")));
        when(perfCycleWindowMapper.claimForOpen(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(raterResolver.resolve(any(), any(), any())).thenReturn(RaterResolveResult.extract());
        when(cycleSchemeAssembler.assemble(any(org.farm2.perf.dto.cycle.ConfSnapshot.class), any()))
                .thenReturn(extractScheme());
        PerfResolveFail skipFail = new PerfResolveFail();
        skipFail.setUnitid("eu_extract");
        skipFail.setFailtype("7");
        skipFail.setFstate("3");
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(
                new ExtractionResolver.ExtractResult("eu_extract", List.of(), List.of(skipFail), true, 0));
        //同 考核表|单元 键的 FSTATE=3 跳过台账已存在（未开窗重采留下）
        when(perfResolveFailMapper.listSkippedReasons("c1"))
                .thenReturn(List.of(Map.of("SID", "s1", "UID", "eu_extract", "RSN", "零行跳过")));
        when(perfSheetDao.advanceToPendingEval(anyList(), anyString())).thenReturn(1);

        PerfWindowOpenResult r = service.openWindow("c1", "eu_extract");

        assertEquals(1, r.getAdvancedSheets());
        //无新台账行：runtimeWriter 空列表短路，mapper 零调用
        verify(perfResolveFailMapper, never()).batchInsertWithHandler(anyList());
    }

    /*--------------------------------- F2a-3 B刀 关窗定格 ---------------------------------*/

    /** 关窗夹具：周期态+窗口行态可调；快照沿用 openConfJson（grp_g 评价组四单元） */
    private void stubCloseBase(String cstate, String wstate) {
        PerfCycle c = activeCycle(cstate);
        c.setConfjson(openConfJson());
        when(perfCycleDao.findById("c1")).thenReturn(c);
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(windowRow("eu_manual", wstate)));
        //2026-11-20 并发双关死锁修复：关窗入口先锁同组窗口行再认领（异常路径用例在锁前抛出，LENIENT 宽容）
        when(perfCycleWindowMapper.lockByCycleGroup(anyString(), anyString()))
                .thenReturn(List.of(windowRow("eu_manual", wstate)));
        when(perfSheetDao.listByCycle("c1")).thenReturn(List.of(sheetRow("s1", "u1")));
    }

    private PerfResolveFail failRow(String id, String sheetId, String unitId, String fstate) {
        PerfResolveFail f = new PerfResolveFail();
        f.setId(id);
        f.setCycleid("c1");
        f.setSheetid(sheetId);
        f.setGroupid("grp_g");
        f.setUnitid(unitId);
        f.setFstate(fstate);
        f.setState("1");
        return f;
    }

    private PerfEtask placeholderTask(String sheetId, String unitId) {
        PerfEtask t = new PerfEtask();
        t.setSheetid(sheetId);
        t.setUnitid(unitId);
        t.setGroupid("grp_g");
        t.setRaterkey(PerfEtaskFactory.NONE_RATER);
        t.setTstate("3");
        t.setState("1");
        return t;
    }

    @Test
    void closeWindow_fullClosure_closesTasksFailsAndAddsPlaceholder() {
        stubCloseBase("4", "2");
        when(perfCycleWindowMapper.claimForClose(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(perfEtaskMapper.closeUnsubmittedByCycleUnit(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(3);
        when(perfResolveFailMapper.listActiveByUnit("c1", "eu_manual"))
                .thenReturn(List.of(failRow("f1", "s1", "eu_manual", "1")));
        when(perfEtaskMapper.listByKeys(eq("c1"), anyList())).thenReturn(List.of());
        when(perfResolveFailMapper.closeActiveByUnit(anyString(), anyString(), anyString())).thenReturn(1);

        PerfWindowCloseResult r = service.closeWindow("c1", "eu_manual");

        assertTrue(r.isClosed());
        assertEquals(3, r.getClosedTasks());
        assertEquals(1, r.getFailsClosed());
        assertEquals(1, r.getPlaceholdersAdded());
        verify(perfCycleWindowMapper).claimForClose(eq("c1"), eq("eu_manual"), anyString(), eq("NONE"));
        verify(perfEtaskMapper).closeUnsubmittedByCycleUnit(eq("c1"), eq("eu_manual"), anyString(), eq("NONE"));
        verify(perfResolveFailMapper).closeActiveByUnit(eq("c1"), eq("eu_manual"), anyString());
        verify(perfScoreMapper).freezeSystemByUnit(eq("c1"), eq("eu_manual"), anyString());
        verify(perfSheetMapper).advanceToCalibration(eq("c1"), anyString());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PerfEtask>> cap = ArgumentCaptor.forClass(List.class);
        verify(perfEtaskMapper).batchInsert(cap.capture());
        assertEquals(1, cap.getValue().size());
        PerfEtask placeholder = cap.getValue().get(0);
        assertEquals(PerfEtaskFactory.NONE_RATER, placeholder.getRaterkey());
        assertEquals("3", placeholder.getTstate());
        assertEquals("eu_manual", placeholder.getUnitid());
        verify(perfAuditService).append(eq("CYCLE"), eq("c1"), eq("WINDOW_CLOSE"),
                org.mockito.ArgumentMatchers.isNull(), any(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void closeWindow_alreadyClosed_idempotentNoSweep() {
        stubCloseBase("4", "3");
        //claimForClose 期望态 WSTATE=2 命中 0 行（默认桩即返 0），显式打桩表明语义
        when(perfCycleWindowMapper.claimForClose(anyString(), anyString(), anyString(), anyString())).thenReturn(0);

        PerfWindowCloseResult r = service.closeWindow("c1", "eu_manual");

        assertFalse(r.isClosed());
        verify(perfEtaskMapper, never())
                .closeUnsubmittedByCycleUnit(anyString(), anyString(), anyString(), anyString());
        verify(perfResolveFailMapper, never()).listActiveByUnit(anyString(), anyString());
        verify(perfResolveFailMapper, never()).closeActiveByUnit(anyString(), anyString(), anyString());
        verify(perfScoreMapper, never()).freezeSystemByUnit(anyString(), anyString(), anyString());
        verify(perfSheetMapper, never()).advanceToCalibration(anyString(), anyString());
        verify(perfEtaskMapper, never()).batchInsert(anyList());
        verify(perfAuditService, never())
                .append(anyString(), anyString(), anyString(), any(), any(), anyString());
    }

    @Test
    void closeWindow_pendingWindow_rejectedAfterLockBeforeClaim() {
        //独立审查 L2：待开判定挪到组锁之后（锁内当前读），锁会拿但认领与后续清扫一律不发生
        stubCloseBase("3", "1");

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.closeWindow("c1", "eu_manual"));
        assertTrue(ex.getMessage().contains("待开窗") || ex.getMessage().contains("先执行开窗"));
        verify(perfCycleWindowMapper)
                .lockByCycleGroup(anyString(), anyString());
        verify(perfCycleWindowMapper, never())
                .claimForClose(anyString(), anyString(), anyString(), anyString());
        verify(perfEtaskMapper, never())
                .closeUnsubmittedByCycleUnit(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void closeWindow_noWindowRow_rejected() {
        stubCloseBase("4", "2");
        //L2：存在性改由锁内结果集判定，锁返回空集=该组无运行态窗口行
        when(perfCycleWindowMapper.lockByCycleGroup(anyString(), anyString())).thenReturn(List.of());

        assertThrows(RuntimeException.class, () -> service.closeWindow("c1", "eu_manual"));
        verify(perfCycleWindowMapper, never())
                .claimForClose(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void closeWindow_wrongCstate_rejected() {
        stubCloseBase("2", "2");

        assertThrows(RuntimeException.class, () -> service.closeWindow("c1", "eu_manual"));
        verify(perfCycleWindowMapper, never())
                .claimForClose(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void closeWindow_existingPlaceholder_notDuplicated() {
        stubCloseBase("4", "2");
        when(perfCycleWindowMapper.claimForClose(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(perfResolveFailMapper.listActiveByUnit("c1", "eu_manual"))
                .thenReturn(List.of(failRow("f1", "s1", "eu_manual", "1")));
        //同键 NONE 占位已存在（开窗 FAILSAFE=1 或人工跳过留下）
        when(perfEtaskMapper.listByKeys(eq("c1"), anyList()))
                .thenReturn(List.of(placeholderTask("s1", "eu_manual")));

        PerfWindowCloseResult r = service.closeWindow("c1", "eu_manual");

        assertEquals(0, r.getPlaceholdersAdded());
        verify(perfEtaskMapper, never()).batchInsert(anyList());
        //台账仍正常收口，不留悬挂
        verify(perfResolveFailMapper).closeActiveByUnit(eq("c1"), eq("eu_manual"), anyString());
    }

    @Test
    void closeWindow_noActiveFails_skipsPlaceholderButStillCloses() {
        stubCloseBase("4", "2");
        when(perfCycleWindowMapper.claimForClose(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(perfResolveFailMapper.listActiveByUnit("c1", "eu_manual")).thenReturn(List.of());

        PerfWindowCloseResult r = service.closeWindow("c1", "eu_manual");

        assertEquals(0, r.getPlaceholdersAdded());
        assertEquals(0, r.getFailsClosed());
        verify(perfEtaskMapper, never()).batchInsert(anyList());
        verify(perfEtaskMapper, never()).listByKeys(anyString(), anyList());
        //无活跃台账也要闭合 SQL（返 0 行），任务扫尾/冻结/推进照常
        verify(perfResolveFailMapper).closeActiveByUnit(eq("c1"), eq("eu_manual"), anyString());
        verify(perfEtaskMapper).closeUnsubmittedByCycleUnit(eq("c1"), eq("eu_manual"), anyString(), eq("NONE"));
    }

    @Test
    void closeWindow_twoFailsSameKey_onlyOnePlaceholder() {
        stubCloseBase("4", "2");
        when(perfCycleWindowMapper.claimForClose(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        //同（考核表,单元）两条活跃台账（待处理+已指派各一），uk 只允许一个 NONE 占位
        when(perfResolveFailMapper.listActiveByUnit("c1", "eu_manual")).thenReturn(List.of(
                failRow("f1", "s1", "eu_manual", "1"),
                failRow("f2", "s1", "eu_manual", "2")));
        when(perfEtaskMapper.listByKeys(eq("c1"), anyList())).thenReturn(List.of());
        when(perfResolveFailMapper.closeActiveByUnit(anyString(), anyString(), anyString())).thenReturn(2);

        PerfWindowCloseResult r = service.closeWindow("c1", "eu_manual");

        assertEquals(1, r.getPlaceholdersAdded());
        assertEquals(2, r.getFailsClosed());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PerfEtask>> cap = ArgumentCaptor.forClass(List.class);
        verify(perfEtaskMapper).batchInsert(cap.capture());
        assertEquals(1, cap.getValue().size());
    }

    @Test
    void closeWindow_sharedGroupLastWindow_freezesSharedRowsAndCounts() {
        //F7-S3 刀5a：4 型组关窗走共评冻结门面，计数进结果 DTO 与 WINDOW_CLOSE 审计
        stubSharedCloseBase();
        when(perfCycleWindowMapper.claimForClose(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(perfResolveFailMapper.listActiveByUnit("c1", "eu_manual")).thenReturn(List.of());
        when(sharedService.freezeOnWindowClose("c1", "grp_shared", null)).thenReturn(5);

        PerfWindowCloseResult r = service.closeWindow("c1", "eu_manual");

        assertTrue(r.isClosed());
        assertEquals(5, r.getFrozenSharedRows());
        verify(sharedService).freezeOnWindowClose("c1", "grp_shared", null);
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Map> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(perfAuditService).append(eq("CYCLE"), eq("c1"), eq("WINDOW_CLOSE"),
                org.mockito.ArgumentMatchers.isNull(), afterCap.capture(),
                org.mockito.ArgumentMatchers.isNull());
        assertEquals(5, afterCap.getValue().get("frozen_shared_rows"));
    }

    @Test
    void closeWindow_nonSharedGroup_neverInvokesSharedFreeze() {
        //环评组（2 型）关窗零共评触碰
        stubCloseBase("4", "2");
        when(perfCycleWindowMapper.claimForClose(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(perfResolveFailMapper.listActiveByUnit("c1", "eu_manual")).thenReturn(List.of());

        service.closeWindow("c1", "eu_manual");

        verify(sharedService, never()).freezeOnWindowClose(anyString(), anyString(), any());
        verify(sharedService, never()).freezeOnCycleStop(anyString(), any());
    }

    @Test
    void closeWindow_locksGroupWindowsBeforeClaim_toSerializeConcurrentClose() {
        //2026-11-20 刀7c 真机并发双关 1213 死锁修复：同组窗口行固定序 FOR UPDATE 必须先于条件认领，
        //后到事务在锁上排队，前序事务提交后认领期望态失配幂等返回，杜绝窗口行↔任务行交叉锁环
        stubCloseBase("4", "2");
        when(perfCycleWindowMapper.claimForClose(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(perfResolveFailMapper.listActiveByUnit("c1", "eu_manual")).thenReturn(List.of());
        when(perfCycleWindowMapper.lockByCycleGroup("c1", "grp_g"))
                .thenReturn(List.of(windowRow("eu_manual", "2")));

        service.closeWindow("c1", "eu_manual");

        InOrder inOrder = inOrder(perfCycleWindowMapper);
        inOrder.verify(perfCycleWindowMapper).lockByCycleGroup("c1", "grp_g");
        inOrder.verify(perfCycleWindowMapper).claimForClose(eq("c1"), eq("eu_manual"), anyString(), anyString());
    }

    /** 刀5a 关窗夹具：快照为共评组（4 型）grp_shared 单单元 eu_manual，窗口行已关态 */
    private void stubSharedCloseBase() {
        PerfCycle c = activeCycle("4");
        c.setConfjson(sharedConfJson());
        when(perfCycleDao.findById("c1")).thenReturn(c);
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(
                List.of(windowRow("eu_manual", "grp_shared", "3")));
        when(perfCycleWindowMapper.lockByCycleGroup(anyString(), anyString()))
                .thenReturn(List.of(windowRow("eu_manual", "grp_shared", "3")));
        when(perfSheetDao.listByCycle("c1")).thenReturn(List.of(sheetRow("s1", "u1")));
    }

    /** 刀5a 共评组快照：单 4 型组 grp_shared + 单单元 eu_manual */
    private String sharedConfJson() {
        ConfSnapshot snapshot = new ConfSnapshot();
        ConfSnapshot.Project p = new ConfSnapshot.Project();
        p.setId("p1");
        p.setName("演示考核");
        snapshot.setProject(p);
        Scheme.Group g = new Scheme.Group();
        g.setId("grp_shared");
        g.setName("民主测评");
        g.setGrouptype("4");
        snapshot.setGroups(List.of(g));
        Scheme.Unit u = new Scheme.Unit();
        u.setId("eu_manual");
        u.setGroupId("grp_shared");
        u.setUnitkey("u001");
        u.setName("测评人");
        snapshot.setUnits(List.of(u));
        snapshot.setGitems(List.of());
        snapshot.setRefs(List.of());
        snapshot.setParamDefs(List.of());
        return com.alibaba.fastjson2.JSON.toJSONString(snapshot);
    }

    @Test
    void deleteStoppedCycleCascadesAllTablesAndAudits() {
        when(perfCycleDao.findById("c8")).thenReturn(cycle("c8", "8"));
        service.deleteCycle("c8");

        //审计级联是状态闸后第一步：空 CYCLEID 老审计反查依赖对象行还在，必须先于全部表删除
        verify(perfAuditService).deleteCycleScopedAudits("c8");
        InOrder auditOrder = inOrder(perfAuditService, sharedService, perfScoreMapper, perfCycleDao);
        auditOrder.verify(perfAuditService).deleteCycleScopedAudits("c8");
        auditOrder.verify(sharedService).cascadeDeleteCycle("c8");
        auditOrder.verify(perfScoreMapper).deleteByCycleId("c8");
        auditOrder.verify(perfCycleDao).deleteById("c8");
        //F7-S3 刀5c：共评行先销附件后物理删，先于环评票级联
        verify(sharedService).cascadeDeleteCycle("c8");
        //九张关联表各清一次，最后删主表
        verify(perfScoreMapper).deleteByCycleId("c8");
        verify(perfCheckinMapper).deleteByCycleId("c8");
        verify(perfKeyeventMapper).deleteByCycleId("c8");
        verify(perfDynitemMapper).deleteByCycleId("c8");
        verify(perfEtaskMapper).deleteByCycleId("c8");
        verify(perfResolveFailMapper).deleteByCycleId("c8");
        verify(perfRaterListMapper).deleteByCycleId("c8");
        verify(perfCycleWindowMapper).deleteByCycleId("c8");
        //P5-R2b：公示名单先于考核表物理清空
        verify(perfPublicMapper).deleteByCycleId("c8");
        //R4b：执行记录/点评面谈记录先于花名册清空
        verify(rrunMapper).deleteByCycleId("c8");
        verify(interviewMapper).deleteByCycleId("c8");
        verify(perfSheetMapper).deleteByCycleId("c8");
        verify(perfCycleDao).deleteById("c8");
        //R3d：申诉整块（工单/日志/快照块/附件归属）级联一次，且必须先于考核表删除
        verify(appealService).cascadeDeleteCycle("c8");
        InOrder appealOrder = inOrder(appealService, perfSheetMapper);
        appealOrder.verify(appealService).cascadeDeleteCycle("c8");
        appealOrder.verify(perfSheetMapper).deleteByCycleId("c8");
        verify(perfAuditService).append(eq("CYCLE"), eq("c8"), eq("DELETE"),
                any(), org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void deleteStoppedCycle_withAttachmentKeys_cancelsRegistrationsBeforeCascade() {
        //F3-3 审查 N2：删周期级联清表前，必须先按全周期票行注销附件归属（同 Perf100 床 teardown 实测口径）
        when(perfCycleDao.findById("c8")).thenReturn(cycle("c8", "8"));
        when(cycleSchemeAssembler.assemble(any(org.farm2.perf.domain.PerfCycle.class), any())).thenReturn(new Scheme());
        when(attachmentService.collectFileValueKeys(any())).thenReturn(Set.of("v001"));
        PerfScore draft = new PerfScore();
        draft.setId("sc1");
        when(perfScoreMapper.listIdValuesByCycle("c8")).thenReturn(List.of(draft));

        service.deleteCycle("c8");

        verify(attachmentService).cancelByRows(eq(List.of(draft)), eq(Set.of("v001")));
        verify(perfScoreMapper).deleteByCycleId("c8");
        verify(perfCycleDao).deleteById("c8");
    }

    @Test
    void deleteUnstartedCycleAllowed() {
        when(perfCycleDao.findById("c1")).thenReturn(cycle("c1", "1"));
        service.deleteCycle("c1");
        verify(perfCycleDao).deleteById("c1");
    }

    @Test
    void deleteRunningCycleRejected() {
        when(perfCycleDao.findById("c3")).thenReturn(cycle("c3", "3"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteCycle("c3"));
        assertTrue(ex.getMessage().contains("禁止删除"));
        verify(perfCycleDao, never()).deleteById(anyString());
        verify(perfSheetMapper, never()).deleteByCycleId(anyString());
        verify(perfPublicMapper, never()).deleteByCycleId(anyString());
        //状态闸不过：审计清理与任何级联一律不启动
        verify(perfAuditService, never()).deleteCycleScopedAudits(anyString());
    }

    @Test
    void deletePublishedCycleRejected() {
        when(perfCycleDao.findById("c7")).thenReturn(cycle("c7", "7"));
        assertThrows(RuntimeException.class, () -> service.deleteCycle("c7"));
        verify(perfCycleDao, never()).deleteById(anyString());
        verify(perfAuditService, never()).deleteCycleScopedAudits(anyString());
    }

    @Test
    void deleteMissingCycleRejected() {
        when(perfCycleDao.findById("x")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.deleteCycle("x"));
        verify(perfAuditService, never()).deleteCycleScopedAudits(anyString());
    }

    @Test
    void deleteCycle_residueFound_rollsBackWithoutDeletingMaster() {
        when(perfCycleDao.findById("c8")).thenReturn(cycle("c8", "8"));
        //终检发现 PERF_APPEAL 残留（模拟某级联漏删），其余表为 0
        when(cleanupVerifyMapper.listResidueCounts("c8")).thenReturn(List.of(
                Map.of("T", "PERF_SCORE", "N", 0L),
                Map.of("T", "PERF_APPEAL", "N", 2L)));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteCycle("c8"));
        assertTrue(ex.getMessage().contains("PERF_APPEAL"), "异常须点名残留表：" + ex.getMessage());
        //主表不删、整笔回滚
        verify(perfCycleDao, never()).deleteById(anyString());
        verify(cleanupVerifyMapper).listResidueCounts("c8");
    }

    @Test
    void deleteCycle_holdsCycleLockBeforeCascade() {
        when(perfCycleDao.findById("c8")).thenReturn(cycle("c8", "8"));
        service.deleteCycle("c8");
        //lock-first：删除链路以周期行 FOR UPDATE 锁开头（setUp 桥接使 lockById 透传 findById 结果）
        verify(perfCycleDao).lockById("c8");
        verify(cleanupVerifyMapper).listResidueCounts("c8");
    }

    @Test
    void publishGate_delegatesToAppealService() {
        PerfCycle cycle = new PerfCycle(); cycle.setId("c6"); cycle.setArchstate("0");
        when(perfCycleDao.findById("c6")).thenReturn(cycle);
        service.publishGate("c6");
        verify(appealService).buildPublishGateView("c6");
    }

    @Test
    void publishGate_archivedCycleRejectedBeforeDelegate() {
        PerfCycle cycle = new PerfCycle(); cycle.setId("c7"); cycle.setArchstate("1");
        when(perfCycleDao.findById("c7")).thenReturn(cycle);
        assertThrows(RuntimeException.class, () -> service.publishGate("c7"));
        verify(appealService, never()).buildPublishGateView(anyString());
    }

    @Test
    void navStatsMapsProjectCounts() {
        when(perfCycleDao.countByProject("0")).thenReturn(List.of(
                Map.of("PROJECTID", "p1", "CNT", 3L),
                Map.of("PROJECTID", "p2", "CNT", 1L)));
        Map<String, Integer> stats = service.cycleNavStats("0");
        assertEquals(3, stats.get("p1"));
        assertEquals(1, stats.get("p2"));
        assertThrows(RuntimeException.class, () -> service.cycleNavStats("ALL"));
    }

    /*--------------------------------- 评价收口自动补关窗（方案 A） ---------------------------------*/

    @Test
    void autoCloseWindows_pendingTasksRejectedBeforeAnyWindowTouch() {
        stubCloseBase("4", "2");
        when(perfEtaskMapper.countPendingByCycle("c1")).thenReturn(2);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.autoCloseWindowsForClosure("c1"));
        assertTrue(ex.getMessage().contains("待评价任务"));
        verify(perfCycleWindowMapper, never()).closeUnopenedByCycle(anyString(), anyString());
        verify(perfCycleWindowMapper, never()).claimForClose(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void autoCloseWindows_unopenedRowsClosedBySweepWithoutCloseWindowChain() {
        stubCloseBase("4", "1");
        when(perfEtaskMapper.countPendingByCycle("c1")).thenReturn(0);
        PerfCycleWindow unopened = windowRow("eu_a", "1");
        unopened.setState("1");
        PerfCycleWindow closed = windowRow("eu_b", "3");
        closed.setState("1");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(unopened, closed));
        //只有 eu_a 是待开（1），eu_b 已关（3）应被过滤
        when(perfCycleWindowMapper.closeUnopenedByCycle(eq("c1"), anyString())).thenReturn(1);

        int closedCount = service.autoCloseWindowsForClosure("c1");

        assertEquals(1, closedCount);
        //待开窗从未物化任务，不走完整关窗定格链路
        verify(perfCycleWindowMapper, never()).claimForClose(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void autoCloseWindows_allClosedReturnsZeroWithoutWrites() {
        stubCloseBase("4", "3");
        when(perfEtaskMapper.countPendingByCycle("c1")).thenReturn(0);
        PerfCycleWindow closed = windowRow("eu_a", "3");
        closed.setState("1");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(closed));

        int closedCount = service.autoCloseWindowsForClosure("c1");

        assertEquals(0, closedCount);
        verify(perfCycleWindowMapper, never()).closeUnopenedByCycle(anyString(), anyString());
    }

    @Test
    void autoCloseWindows_openedRowsDelegatedToCloseWindowInFixedOrder() {
        stubCloseBase("4", "2");
        when(perfEtaskMapper.countPendingByCycle("c1")).thenReturn(0);
        PerfCycleWindow g2 = windowRow("eu_z", "2");
        g2.setGroupid("grp_b");
        g2.setState("1");
        PerfCycleWindow g1 = windowRow("eu_a", "2");
        g1.setGroupid("grp_a");
        g1.setState("1");
        //故意乱序返回，验证服务按 GROUPID+UNITID 固定序处理
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(g2, g1));
        when(perfCycleWindowMapper.closeUnopenedByCycle(eq("c1"), anyString())).thenReturn(0);

        //spy 桩掉完整关窗链路（其定格细节由 closeWindow_* 系列测试覆盖），只验证编排顺序
        PerfCycleServiceImpl spy = org.mockito.Mockito.spy(service);
        org.farm2.perf.dto.cycle.PerfWindowCloseResult ok =
                new org.farm2.perf.dto.cycle.PerfWindowCloseResult();
        ok.setClosed(true);
        org.mockito.Mockito.doReturn(ok).when(spy).closeWindow(anyString(), anyString());

        int closed = spy.autoCloseWindowsForClosure("c1");

        assertEquals(2, closed);
        InOrder order = org.mockito.Mockito.inOrder(spy);
        order.verify(spy).closeWindow("c1", "eu_a");
        order.verify(spy).closeWindow("c1", "eu_z");
    }

    @Test
    void autoCloseWindows_mixedSharedWindowsRunsFinalFreezeAfterUnopenedSweep() {
        stubSharedCloseBase();
        when(perfEtaskMapper.countPendingByCycle("c1")).thenReturn(0);
        PerfCycleWindow opened = windowRow("eu_manual", "grp_shared", "2");
        opened.setState("1");
        PerfCycleWindow pending = windowRow("eu_pending", "grp_shared", "1");
        pending.setState("1");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(opened, pending));
        when(perfCycleWindowMapper.closeUnopenedByCycle(eq("c1"), anyString())).thenReturn(1);
        when(sharedService.freezeOnWindowClose("c1", "grp_shared", "评价收口自动补关末窗定格"))
                .thenReturn(3);
        PerfCycleServiceImpl spy = org.mockito.Mockito.spy(service);
        org.farm2.perf.dto.cycle.PerfWindowCloseResult ok =
                new org.farm2.perf.dto.cycle.PerfWindowCloseResult();
        ok.setClosed(true);
        org.mockito.Mockito.doReturn(ok).when(spy).closeWindow("c1", "eu_manual");

        int closed = spy.autoCloseWindowsForClosure("c1");

        assertEquals(2, closed);
        InOrder freezeOrder = inOrder(perfCycleWindowMapper, sharedService);
        freezeOrder.verify(perfCycleWindowMapper).closeUnopenedByCycle(eq("c1"), anyString());
        freezeOrder.verify(sharedService).freezeOnWindowClose(
                "c1", "grp_shared", "评价收口自动补关末窗定格");
    }

    @Test
    void autoCloseWindows_onlyUnopenedSharedWindowStillRunsFinalFreeze() {
        stubSharedCloseBase();
        when(perfEtaskMapper.countPendingByCycle("c1")).thenReturn(0);
        PerfCycleWindow pending = windowRow("eu_pending", "grp_shared", "1");
        pending.setState("1");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(pending));
        when(perfCycleWindowMapper.closeUnopenedByCycle(eq("c1"), anyString())).thenReturn(1);
        when(sharedService.freezeOnWindowClose("c1", "grp_shared", "评价收口自动补关末窗定格"))
                .thenReturn(2);

        int closed = service.autoCloseWindowsForClosure("c1");

        assertEquals(1, closed);
        verify(sharedService).freezeOnWindowClose("c1", "grp_shared", "评价收口自动补关末窗定格");
    }

    @Test
    void autoCloseWindows_multipleSharedGroupsFreezeInGroupIdOrder() {
        PerfCycle cycle = activeCycle("4");
        ConfSnapshot snapshot = new ConfSnapshot();
        ConfSnapshot.Project project = new ConfSnapshot.Project();
        project.setId("p1");
        snapshot.setProject(project);
        Scheme.Group groupB = new Scheme.Group();
        groupB.setId("grp_b");
        groupB.setGrouptype("4");
        Scheme.Group groupA = new Scheme.Group();
        groupA.setId("grp_a");
        groupA.setGrouptype("4");
        snapshot.setGroups(List.of(groupB, groupA));
        snapshot.setUnits(List.of());
        snapshot.setGitems(List.of());
        snapshot.setRefs(List.of());
        snapshot.setParamDefs(List.of());
        cycle.setConfjson(com.alibaba.fastjson2.JSON.toJSONString(snapshot));
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfEtaskMapper.countPendingByCycle("c1")).thenReturn(0);
        PerfCycleWindow pendingB = windowRow("eu_b", "grp_b", "1");
        pendingB.setState("1");
        PerfCycleWindow pendingA = windowRow("eu_a", "grp_a", "1");
        pendingA.setState("1");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(pendingB, pendingA));
        when(perfCycleWindowMapper.closeUnopenedByCycle(eq("c1"), anyString())).thenReturn(2);

        service.autoCloseWindowsForClosure("c1");

        InOrder order = inOrder(sharedService);
        order.verify(sharedService).freezeOnWindowClose("c1", "grp_a", "评价收口自动补关末窗定格");
        order.verify(sharedService).freezeOnWindowClose("c1", "grp_b", "评价收口自动补关末窗定格");
    }

    /*--------------------------------- P6-4 门户 HR 视图（E3/E4） ---------------------------------*/

    @Test
    void countActiveGroupByCstate_fillsSixStagesInFixedOrder() {
        Map<String, Object> row2 = new HashMap<>();
        row2.put("ST", "2");
        row2.put("CNT", 3L);
        Map<String, Object> row4 = new HashMap<>();
        row4.put("ST", "4");
        row4.put("CNT", 1L);
        //SQL 已固定六档不会返 1/8，故意混入验证服务层 contains 防御（未来扩档不污染门户）
        Map<String, Object> rowStopped = new HashMap<>();
        rowStopped.put("ST", "8");
        rowStopped.put("CNT", 9L);
        when(perfCycleDao.countGroupByCstate()).thenReturn(List.of(row2, row4, rowStopped));

        Map<String, Integer> stats = service.countActiveGroupByCstate();

        //六档固定序、缺档补 0、档外值不落 Map
        assertEquals(List.of("2", "3", "4", "5", "6", "7"), new ArrayList<>(stats.keySet()));
        assertEquals(3, stats.get("2"));
        assertEquals(0, stats.get("3"));
        assertEquals(1, stats.get("4"));
        assertEquals(0, stats.get("7"));
        assertFalse(stats.containsKey("8"));
    }

    @Test
    void pageActivePortalCycles_sanitizesQueryAndClampsPaging() {
        when(perfCycleDao.countActivePortalCycles(any())).thenReturn(0);
        ActiveCycleQuery q = new ActiveCycleQuery();
        q.setCstate("8");//已停止：白名单外归 null（六档全量）
        q.setKeyword("   ");//空白关键字归 null
        q.setPage(0);//非法页码归 1
        q.setPageSize(999);//超大页夹 100

        ActiveCyclePageView view = service.pageActivePortalCycles(q);

        ArgumentCaptor<ActiveCycleQuery> cap = ArgumentCaptor.forClass(ActiveCycleQuery.class);
        verify(perfCycleDao).countActivePortalCycles(cap.capture());
        assertNull(cap.getValue().getCstate());
        assertNull(cap.getValue().getKeyword());
        assertEquals(1, view.getPage());
        assertEquals(100, view.getPageSize());
        //total=0 时空页短路，不调分页 mapper
        verify(perfCycleDao, never()).pageActivePortalCycles(any(), anyInt(), anyInt());
        assertTrue(view.getData().isEmpty());
    }

    @Test
    void pageActivePortalCycles_passesWhitelistedStageWithOffset() {
        ActiveCycleRowView row = new ActiveCycleRowView();
        row.setId("c1");
        row.setName("2026 年度考核");
        row.setCstate("6");
        row.setMembercount(42);
        when(perfCycleDao.countActivePortalCycles(any())).thenReturn(25);
        when(perfCycleDao.pageActivePortalCycles(any(), eq(10), eq(20))).thenReturn(List.of(row));

        ActiveCycleQuery q = new ActiveCycleQuery();
        q.setCstate("6");//合法单档透传（图例下钻）
        q.setKeyword(" 年度 ");//trim 后透传
        q.setPage(3);//offset=(3-1)*10=20
        q.setPageSize(10);

        ActiveCyclePageView view = service.pageActivePortalCycles(q);

        ArgumentCaptor<ActiveCycleQuery> cap = ArgumentCaptor.forClass(ActiveCycleQuery.class);
        verify(perfCycleDao).pageActivePortalCycles(cap.capture(), eq(10), eq(20));
        assertEquals("6", cap.getValue().getCstate());
        assertEquals("年度", cap.getValue().getKeyword());
        assertEquals(25, view.getTotalSize());
        assertEquals(3, view.getTotalPage());
        assertEquals(1, view.getData().size());
        assertEquals(42, view.getData().get(0).getMembercount());
    }
}
