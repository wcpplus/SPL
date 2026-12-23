package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskDao;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.dto.etask.EtaskAdminQueryDto;
import org.farm2.perf.dto.etask.EtaskAssignResult;
import org.farm2.perf.dto.etask.MyPendingEtaskView;
import org.farm2.perf.dto.etask.MyTaskQuery;
import org.farm2.perf.dto.etask.SchemeView;
import org.farm2.perf.dto.etask.TicketView;
import org.farm2.perf.dto.etask.UnitRaterView;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfEtaskServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.WhereInRule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;

/**
 * F3-1 M3c：我的评价任务读路径+取票装配单测。
 * 属主过滤的 SQL 文本归真机冒烟；本类锁服务编排、越权闸与视图装配。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfEtaskServiceImplTest {

    private static final String LOGIN = "user001";
    private static final String ETASK = "etask1";
    private static final String SHEET = "sheet1";
    private static final String CYCLE = "cyc1";
    private static final String UNIT = "u1";
    private static final String GROUP = "g1";

    @Mock private PerfEtaskDao etaskDao;
    @Mock private PerfSheetDao sheetDao;
    @Mock private PerfCycleDao cycleDao;
    @Mock private PerfCycleWindowDao windowDao;
    @Mock private PerfCycleWindowMapper windowMapper;
    @Mock private PerfScoreMapper scoreMapper;
    @Mock private PerfDynitemMapper dynitemMapper;
    @Mock private PerfEtaskMapper etaskMapper;
    @Mock private PerfSheetMapper sheetMapper;
    @Mock private CycleSchemeAssembler schemeAssembler;
    @Mock private SchemeSnapshotLoader schemeSnapshotLoader;
    @Mock private PrereqGuard prereqGuard;
    @Mock private TicketValueValidator valueValidator;
    @Mock private PerfDraftWriter draftWriter;
    @Mock private PerfAuditServiceInter auditService;
    @Mock private PerfRecalcService recalcService;
    @Mock private SchemeViewAssembler schemeViewAssembler;
    @Mock private org.farm2.perf.dao.PerfEunitDao eunitDao;
    @Mock private org.farm2.perf.dao.PerfGroupDao groupDao;
    @Mock private org.farm2.perf.dao.PerfResolveFailMapper resolveFailMapper;
    @Mock private org.farm2.perf.dao.PerfScopeMapper scopeMapper;
    @Mock private PerfEtaskFactory etaskFactory;
    @Mock private PerfRuntimeWriter runtimeWriter;
    @Mock private PerfAttachmentService attachmentService;
    @Mock private org.farm2.perf.service.PerfSharedServiceInter sharedService;

    private PerfEtaskServiceInter service;

    @BeforeEach
    void setUp() {
        service = new PerfEtaskServiceImpl(etaskDao, sheetDao, cycleDao, windowDao, windowMapper,
                scoreMapper, dynitemMapper, etaskMapper, sheetMapper,
                schemeAssembler, schemeSnapshotLoader,
                prereqGuard, valueValidator, draftWriter, auditService, recalcService,
                schemeViewAssembler, eunitDao, groupDao, resolveFailMapper,
                scopeMapper, etaskFactory, runtimeWriter, attachmentService, sharedService);
        //F3-3 取票附件回显：默认无附件值槽，resolveRowMetas 空集合短路
        lenient().when(attachmentService.collectFileValueKeys(any())).thenReturn(java.util.Set.of());
        lenient().when(attachmentService.resolveRowMetas(anyList(), any()))
                .thenReturn(java.util.Map.of());
        //默认护栏就绪（不就绪场景在 saveDraft 专例覆盖）
        lenient().when(prereqGuard.check(any(), any()))
                .thenReturn(new PrereqGuard.Result(true, List.of()));
        //saveDraft 走 FOR UPDATE 行锁（S2）+窗口谓词（M8），默认开窗中、本人待评任务
        lenient().when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN));
        lenient().when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN));
        PerfCycleWindow openWindow = new PerfCycleWindow();
        openWindow.setWstate("2");
        lenient().when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(openWindow);
        PerfCycle activeCycle = new PerfCycle();
        activeCycle.setState("1");
        activeCycle.setCstate("4");
        lenient().when(cycleDao.findById(CYCLE)).thenReturn(activeCycle);
        lenient().when(cycleDao.lockById(CYCLE)).thenAnswer(inv -> {
            PerfCycle found = cycleDao.findById(inv.getArgument(0));
            if (found != null && found.getCstate() == null) {
                found.setCstate("4");
            }
            return found;
        });
        lenient().when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        lenient().when(schemeSnapshotLoader.buildUniverse(any())).thenReturn(java.util.Map.of());
        //D-50 写路径默认开窗中（锁非空即放行），门禁失败用例内部覆盖
        lenient().when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList()))
                .thenReturn(List.of(new PerfCycleWindow()));
        //F3-4 N8：reopenByIds 带 CLOSESOURCE 过滤后默认全量命中，人工关闭漏返路径单独用例覆写
        lenient().when(etaskMapper.reopenByIds(anyList(), anyString(), anyString()))
                .thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());
    }

    /*--------------------------------- mine ---------------------------------*/

    @Test
    void mine_blankLoginname_rejected() {
        assertThrows(RuntimeException.class, () -> service.mine(new MyTaskQuery(), "  "));
    }

    @Test
    void mine_nullLoginname_rejected() {
        assertThrows(RuntimeException.class, () -> service.mine(new MyTaskQuery(), null));
    }

    @Test
    void mine_delegatesToDaoAndReturnsResult() {
        DataResult expected = mock(DataResult.class);
        when(etaskDao.queryData(any())).thenReturn(expected);
        assertSame(expected, service.mine(new MyTaskQuery(), LOGIN));
        verify(etaskDao).queryData(any());
    }

    @Test
    void mine_nullQuery_treatedAsDefaultTodoScope() {
        DataResult expected = mock(DataResult.class);
        when(etaskDao.queryData(any())).thenReturn(expected);
        assertSame(expected, service.mine(null, LOGIN));
    }

    /*--------------------------------- getTicket 越权闸 ---------------------------------*/

    @Test
    void getTicket_blankLogin_rejected() {
        assertThrows(RuntimeException.class, () -> service.getTicket(ETASK, " "));
    }

    @Test
    void getTicket_taskMissing_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.getTicket(ETASK, LOGIN));
    }

    @Test
    void getTicket_notOwner_rejected() {
        PerfEtask etask = etask("rater-other");
        when(etaskDao.findById(ETASK)).thenReturn(etask);
        assertThrows(RuntimeException.class, () -> service.getTicket(ETASK, LOGIN));
        verify(scoreMapper, never()).listByTask(anyString(), anyString(), anyString());
    }

    /*--------------------------------- getTicket 装配 ---------------------------------*/

    @Test
    void getTicket_owner_assemblesFullView() {
        PerfEtask etask = etask(LOGIN);
        when(etaskDao.findById(ETASK)).thenReturn(etask);
        PerfSheet sheet = new PerfSheet();
        sheet.setObjkey("obj1");
        sheet.setObjname("张三");
        when(sheetDao.findById(SHEET)).thenReturn(sheet);
        PerfCycle cycle = new PerfCycle();
        cycle.setName("2026 下半年考核");
        when(cycleDao.findById(CYCLE)).thenReturn(cycle);
        PerfCycleWindow window = new PerfCycleWindow();
        window.setWstate("2");
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window);
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        PerfScore score = new PerfScore();
        score.setGroupid(GROUP);
        score.setIndkey("ind1");
        score.setDynid("NONE");
        score.setValuesjson("{\"score\":88}");
        score.setSubmitted("1");
        score.setEtime("20261107100000");
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(score));
        when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());

        TicketView view = service.getTicket(ETASK, LOGIN);

        assertEquals(ETASK, view.getEtaskId());
        assertEquals("2", view.getWstate());
        assertEquals("张三", view.getObjname());
        assertEquals(1, view.getItems().size());
        TicketView.TicketItem item = view.getItems().get(0);
        assertEquals("gi1", item.getGitemId());
        assertEquals(1, item.getRows().size());
        assertEquals(new java.math.BigDecimal("88"), item.getRows().get(0).getValues().get("score"));
        assertEquals("20261107100000", view.getEtag());
        assertTrue(view.isPrereqReady());
    }

    @Test
    void getTicket_dynitemDraftOnlyVisibleToOwner() {
        PerfEtask etask = etask(LOGIN);
        when(etaskDao.findById(ETASK)).thenReturn(etask);
        when(sheetDao.findById(SHEET)).thenReturn(new PerfSheet());
        when(cycleDao.findById(CYCLE)).thenReturn(new PerfCycle());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());

        PerfDynitem formal = dyn("d1", "2", LOGIN);
        PerfDynitem otherDraft = dyn("d2", "1", "rater-other");
        PerfDynitem myDraft = dyn("d3", "1", LOGIN);
        when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(formal, otherDraft, myDraft));

        TicketView view = service.getTicket(ETASK, LOGIN);

        //正式行+本人草稿可见，他人草稿被隔离
        assertEquals(2, view.getDynRows().size());
        assertTrue(view.getDynRows().stream().anyMatch(d -> "d1".equals(d.getId())));
        assertTrue(view.getDynRows().stream().anyMatch(d -> "d3".equals(d.getId())));
        assertFalse(view.getDynRows().stream().anyMatch(d -> "d2".equals(d.getId())));
    }

    @Test
    void getTicket_anonymousDynRows_raterKeyHidden() {
        //M6 核销：匿名单元动态行属主身份不出库，mine 标记仍准确
        PerfEtask etask = etask(LOGIN);
        etask.setAnonymous("1");
        when(etaskDao.findById(ETASK)).thenReturn(etask);
        when(sheetDao.findById(SHEET)).thenReturn(new PerfSheet());
        when(cycleDao.findById(CYCLE)).thenReturn(new PerfCycle());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());
        PerfDynitem othersFormal = dyn("d1", "2", "rater-other");
        PerfDynitem myDraft = dyn("d3", "1", LOGIN);
        when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(othersFormal, myDraft));
        //同单元评价人集合：rater-other 在本单元有任务，其正式行可读
        when(etaskMapper.listRaterKeysByUnit(CYCLE, SHEET, UNIT))
                .thenReturn(List.of(LOGIN, "rater-other"));

        TicketView view = service.getTicket(ETASK, LOGIN);

        assertEquals(2, view.getDynRows().size());
        assertTrue(view.getDynRows().stream().allMatch(d -> d.getRaterkey() == null));
        TicketView.DynRow mine = view.getDynRows().stream()
                .filter(d -> "d3".equals(d.getId())).findFirst().orElseThrow();
        TicketView.DynRow other = view.getDynRows().stream()
                .filter(d -> "d1".equals(d.getId())).findFirst().orElseThrow();
        assertTrue(mine.isMine());
        assertFalse(other.isMine());
    }

    @Test
    void getTicket_foreignFormalRowsLimitedToSameUnit() {
        //刀7 修复：注册表按组共享无单元列，他人正式行只认同单元评价人；跨单元行靠前排回显展示
        PerfEtask etask = etask(LOGIN);
        when(etaskDao.findById(ETASK)).thenReturn(etask);
        when(sheetDao.findById(SHEET)).thenReturn(new PerfSheet());
        when(cycleDao.findById(CYCLE)).thenReturn(new PerfCycle());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());

        PerfDynitem sameUnitFormal = dyn("d1", "2", "rater-mate");
        PerfDynitem crossUnitFormal = dyn("d2", "2", "rater-otherunit");
        PerfDynitem myDraft = dyn("d3", "1", LOGIN);
        when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(sameUnitFormal, crossUnitFormal, myDraft));
        //本单元任务评价人=本人+rater-mate；rater-otherunit 属别的单元
        when(etaskMapper.listRaterKeysByUnit(CYCLE, SHEET, UNIT))
                .thenReturn(List.of(LOGIN, "rater-mate"));

        TicketView view = service.getTicket(ETASK, LOGIN);

        List<String> ids = view.getDynRows().stream().map(TicketView.DynRow::getId).toList();
        assertTrue(ids.contains("d1"), "同单元他人正式行应可见，实际=" + ids);
        assertTrue(ids.contains("d3"), "本人草稿应可见，实际=" + ids);
        assertFalse(ids.contains("d2"), "跨单元他人正式行应过滤，实际=" + ids);
    }

    @Test
    void getTicket_foreignDynRowAttachment_metasBridgedViaScoreRow() {
        //B 切片：他人正式动态行的附件经"票行 DYNID=动态行 ID"桥接反解，装配进 DynRow.fileMetas
        PerfEtask etask = etask(LOGIN);
        when(etaskDao.findById(ETASK)).thenReturn(etask);
        when(sheetDao.findById(SHEET)).thenReturn(new PerfSheet());
        when(cycleDao.findById(CYCLE)).thenReturn(new PerfCycle());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());

        PerfDynitem foreign = dyn("d1", "2", "rater-mate");
        when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(foreign));
        when(etaskMapper.listRaterKeysByUnit(CYCLE, SHEET, UNIT))
                .thenReturn(List.of(LOGIN, "rater-mate"));
        when(attachmentService.collectFileValueKeys(any())).thenReturn(Set.of("fk1"));
        PerfScore bridge = new PerfScore();
        bridge.setId("score-1");
        bridge.setUnitid(UNIT);
        bridge.setRaterkey("rater-mate");//与动态行属主一致才会被装配
        bridge.setDynid("d1");
        bridge.setValuesjson("{\"fk1\":[\"fa\"]}");
        when(scoreMapper.listByDynIds(eq(SHEET), eq(UNIT), anyCollection())).thenReturn(List.of(bridge));
        AttachmentView meta = new AttachmentView();
        meta.setId("fa");
        meta.setTitle("周报.pdf");
        when(attachmentService.resolveRowMetas(anyList(), any()))
                .thenReturn(Map.of("score-1", Map.of("fk1", List.of(meta))));

        TicketView view = service.getTicket(ETASK, LOGIN);

        TicketView.DynRow row = view.getDynRows().get(0);
        assertEquals("d1", row.getId());
        assertEquals("fa", row.getFileMetas().get("fk1").get(0).getId());
        assertEquals("周报.pdf", row.getFileMetas().get("fk1").get(0).getTitle());
        //桥接查询入参=本单元 + 该任务可见动态行 ID 集
        verify(scoreMapper).listByDynIds(eq(SHEET), eq(UNIT),
                argThat((Collection<String> ids) -> ids != null && ids.contains("d1")));
    }

    @Test
    void getTicket_foreignDynRowAttachment_unitIsolated_otherUnitScoreIgnored() {
        //S1 回归：同一动态行被多单元打分时，只装配本单元属主票行附件，他单元票绝不混入灰条
        PerfEtask etask = etask(LOGIN);
        when(etaskDao.findById(ETASK)).thenReturn(etask);
        when(sheetDao.findById(SHEET)).thenReturn(new PerfSheet());
        when(cycleDao.findById(CYCLE)).thenReturn(new PerfCycle());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());

        PerfDynitem foreign = dyn("d1", "2", "rater-mate");
        when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(foreign));
        when(etaskMapper.listRaterKeysByUnit(CYCLE, SHEET, UNIT))
                .thenReturn(List.of(LOGIN, "rater-mate"));
        when(attachmentService.collectFileValueKeys(any())).thenReturn(Set.of("fk1"));
        //mock 不过 SQL，故意把他单元票也放进返回集：验证服务层属主匹配的第二道隔离
        PerfScore own = new PerfScore();
        own.setId("score-own");
        own.setUnitid(UNIT);
        own.setRaterkey("rater-mate");
        own.setDynid("d1");
        own.setValuesjson("{\"fk1\":[\"fa\"]}");
        PerfScore otherUnit = new PerfScore();
        otherUnit.setId("score-other");
        otherUnit.setUnitid("u2");
        otherUnit.setRaterkey("rater-u2");
        otherUnit.setDynid("d1");
        otherUnit.setValuesjson("{\"fk1\":[\"fb\"]}");
        //同单元另一评价人也对 d1 打了分（第二道隔离的同单元异 rater 分支）
        PerfScore sameUnitOtherRater = new PerfScore();
        sameUnitOtherRater.setId("score-b");
        sameUnitOtherRater.setUnitid(UNIT);
        sameUnitOtherRater.setRaterkey("rater-b");
        sameUnitOtherRater.setDynid("d1");
        sameUnitOtherRater.setValuesjson("{\"fk1\":[\"fc\"]}");
        when(scoreMapper.listByDynIds(eq(SHEET), eq(UNIT), anyCollection()))
                .thenReturn(List.of(own, otherUnit, sameUnitOtherRater));
        AttachmentView ownMeta = new AttachmentView();
        ownMeta.setId("fa");
        AttachmentView otherMeta = new AttachmentView();
        otherMeta.setId("fb");
        AttachmentView raterBMeta = new AttachmentView();
        raterBMeta.setId("fc");
        when(attachmentService.resolveRowMetas(anyList(), any())).thenReturn(Map.of(
                "score-own", Map.of("fk1", List.of(ownMeta)),
                "score-other", Map.of("fk1", List.of(otherMeta)),
                "score-b", Map.of("fk1", List.of(raterBMeta))));

        TicketView view = service.getTicket(ETASK, LOGIN);

        List<AttachmentView> metas = view.getDynRows().get(0).getFileMetas().get("fk1");
        assertEquals(1, metas.size());
        //他单元文件 fb、同单元异 rater 文件 fc 都不出现，灰条只取动态行属主 rater-mate 的 fa
        assertEquals("fa", metas.get(0).getId());
    }

    @Test
    void getTicket_dynRowsWithoutFileSlot_bridgeSkippedAndMetasNull() {
        //B 切片短路：快照无附件型值槽（默认 mock 返空集）时，不搭桥查询、fileMetas 留 null
        PerfEtask etask = etask(LOGIN);
        when(etaskDao.findById(ETASK)).thenReturn(etask);
        when(sheetDao.findById(SHEET)).thenReturn(new PerfSheet());
        when(cycleDao.findById(CYCLE)).thenReturn(new PerfCycle());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());
        PerfDynitem foreign = dyn("d1", "2", "rater-mate");
        when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(foreign));
        when(etaskMapper.listRaterKeysByUnit(CYCLE, SHEET, UNIT))
                .thenReturn(List.of(LOGIN, "rater-mate"));

        TicketView view = service.getTicket(ETASK, LOGIN);

        verify(scoreMapper, never()).listByDynIds(anyString(), anyString(), anyCollection());
        assertNull(view.getDynRows().get(0).getFileMetas());
    }

    /*--------------------------------- getScheme 越权闸与委托 ---------------------------------*/

    @Test
    void getScheme_blankLogin_rejected() {
        assertThrows(RuntimeException.class, () -> service.getScheme(ETASK, " "));
    }

    @Test
    void getScheme_taskMissing_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.getScheme(ETASK, LOGIN));
        verify(schemeViewAssembler, never()).assemble(any(), any(), any());
    }

    @Test
    void getScheme_notOwner_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etask("rater-other"));
        assertThrows(RuntimeException.class, () -> service.getScheme(ETASK, LOGIN));
        verify(schemeViewAssembler, never()).assemble(any(), any(), any());
    }

    @Test
    void getScheme_owner_assemblesFromSnapshotAndUniverse() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN));
        when(cycleDao.findById(CYCLE)).thenReturn(new PerfCycle());
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        when(schemeSnapshotLoader.buildUniverse(any())).thenReturn(java.util.Map.of());
        SchemeView expected = new SchemeView();
        expected.setEtaskId(ETASK);
        when(schemeViewAssembler.assemble(any(PerfEtask.class), any(Scheme.class), anyMap()))
                .thenReturn(expected);

        SchemeView actual = service.getScheme(ETASK, LOGIN);

        assertSame(expected, actual);
        //同源纪律：走冻结快照装配入口，宇宙经 buildUniverse 解析后下传
        verify(schemeAssembler).assemble(any(PerfCycle.class), any());
        verify(schemeSnapshotLoader).buildUniverse(any(Scheme.class));
        verify(schemeViewAssembler).assemble(any(PerfEtask.class), any(Scheme.class), anyMap());
    }

    /*--------------------------------- F3-4 管理员只读查看（093 旁路属主硬条） ---------------------------------*/

    @Test
    void getTicketForAdmin_bypassesOwnerCheck_andAssembles() {
        //票属 rater-other，管理员通道不做属主比对，按属主视角完整装配（含其草稿动态行）
        PerfEtask others = etask("rater-other");
        when(etaskDao.findById(ETASK)).thenReturn(others);
        when(sheetDao.findById(SHEET)).thenReturn(new PerfSheet());
        when(cycleDao.findById(CYCLE)).thenReturn(new PerfCycle());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        when(scoreMapper.listByTask(SHEET, UNIT, "rater-other")).thenReturn(List.of());
        when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());

        TicketView view = service.getTicketForAdmin(ETASK);

        assertEquals(ETASK, view.getEtaskId());
        //对比锁：员工通道对同一张票仍被属主硬条拒绝，旁路只在 admin 方法生效
        assertThrows(RuntimeException.class, () -> service.getTicket(ETASK, LOGIN));
    }

    @Test
    void getTicketForAdmin_missingTask_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.getTicketForAdmin(ETASK));
        verify(scoreMapper, never()).listByTask(anyString(), anyString(), anyString());
    }

    @Test
    void getSchemeForAdmin_bypassesOwnerCheck() {
        when(etaskDao.findById(ETASK)).thenReturn(etask("rater-other"));
        when(cycleDao.findById(CYCLE)).thenReturn(new PerfCycle());
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        when(schemeSnapshotLoader.buildUniverse(any())).thenReturn(java.util.Map.of());
        SchemeView expected = new SchemeView();
        expected.setEtaskId(ETASK);
        when(schemeViewAssembler.assemble(any(PerfEtask.class), any(Scheme.class), anyMap()))
                .thenReturn(expected);

        assertSame(expected, service.getSchemeForAdmin(ETASK));
        //员工通道仍拒绝同一非本人任务
        assertThrows(RuntimeException.class, () -> service.getScheme(ETASK, LOGIN));
    }

    @Test
    void getSchemeForAdmin_deletedTask_rejected() {
        PerfEtask deleted = etask(LOGIN);
        deleted.setState("9");
        when(etaskDao.findById(ETASK)).thenReturn(deleted);
        assertThrows(RuntimeException.class, () -> service.getSchemeForAdmin(ETASK));
        verify(schemeViewAssembler, never()).assemble(any(), any(), any());
    }

    /*--------------------------------- saveDraft ---------------------------------*/

    @Test
    void saveDraft_submittedTask_rejected() {
        //TSTATE=2 在窗口闸之前拦截，锁返回已交任务即可
        PerfEtask etask = etask(LOGIN);
        etask.setTstate("2");
        when(etaskDao.lockById(ETASK)).thenReturn(etask);
        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);
        assertThrows(RuntimeException.class, () -> service.saveDraft(dto, LOGIN));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void saveDraft_prereqNotReady_rejected() {
        when(prereqGuard.check(any(), any()))
                .thenReturn(new PrereqGuard.Result(false, List.of("自评单元")));
        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.saveDraft(dto, LOGIN));
        assertTrue(ex.getMessage().contains("自评单元"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void saveDraft_windowClosedWithoutReopenFlag_rejected() {
        PerfCycleWindow closed = new PerfCycleWindow();
        closed.setWstate("3");
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(closed);
        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.saveDraft(dto, LOGIN));
        assertTrue(ex.getMessage().contains("未开放或已关闭"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void saveDraft_valueValidationFails_rejected() {
        when(valueValidator.validateDraft(any(), any(), anyString(), any()))
                .thenReturn(List.of("字段[分数]超过上限100"));
        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);
        assertThrows(RuntimeException.class, () -> service.saveDraft(dto, LOGIN));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void saveDraft_valid_delegatesWriterAndReturnsEtag() {
        when(valueValidator.validateDraft(any(), any(), anyString(), any())).thenReturn(List.of());
        PerfScore saved = new PerfScore();
        saved.setEtime("20261107120000");
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(saved));

        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);
        dto.setItems(List.of());
        //D-42：服务端已有票行（etag 非空），客户端须携带同值
        dto.setEtag("20261107120000");
        String etag = service.saveDraft(dto, LOGIN);

        assertEquals("20261107120000", etag);
        verify(draftWriter).write(any(), any(), any(), any());
        //S2 正向守护：行锁确实被获取
        verify(etaskDao).lockById(ETASK);
    }

    @Test
    void saveDraft_lockReturnsNull_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(null);
        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);
        assertThrows(RuntimeException.class, () -> service.saveDraft(dto, LOGIN));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void saveDraft_noWindow_rejected() {
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);
        assertThrows(RuntimeException.class, () -> service.saveDraft(dto, LOGIN));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void saveDraft_closedWindowWithReopenFlag_allowed() {
        PerfEtask reopened = etask(LOGIN);
        reopened.setReopenflag("1");
        when(etaskDao.lockById(ETASK)).thenReturn(reopened);
        PerfCycleWindow closed = new PerfCycleWindow();
        closed.setWstate("3");
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(closed);
        when(valueValidator.validateDraft(any(), any(), anyString(), any())).thenReturn(List.of());
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());

        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);
        dto.setItems(List.of());
        service.saveDraft(dto, LOGIN);
        verify(draftWriter).write(any(), any(), any(), any());
    }

    @Test
    void saveDraft_exemptOrClosedTaskState_rejected() {
        for (String tstate : List.of("3", "4")) {
            PerfEtask t = etask(LOGIN);
            t.setTstate(tstate);
            when(etaskDao.lockById(ETASK)).thenReturn(t);
            DraftSaveDto dto = new DraftSaveDto();
            dto.setEtaskId(ETASK);
            assertThrows(RuntimeException.class, () -> service.saveDraft(dto, LOGIN));
        }
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    /*--------------------------------- adminQuery 管理员查询（M4，093） ---------------------------------*/

    @Test
    void adminQuery_passthroughAndDefaultSort() {
        EtaskAdminQueryDto dto = new EtaskAdminQueryDto();
        DataResult expected = mock(DataResult.class);
        when(etaskDao.queryData(any())).thenReturn(expected);
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        DataResult actual = service.adminQuery(dto);

        assertSame(expected, actual);
        verify(etaskDao).queryData(captor.capture());
        //默认排序走 addDefaultSort 独立通道（不进 sorts，SQL 生成期 sorts 为空才生效）；
        //sorts 保持空且未注入任何 RATERKEY 属主规则（093 看全量，越权防护在点码层）
        assertEquals(0, captor.getValue().getSorts().size());
        assertTrue(captor.getValue().getRules().stream()
                .noneMatch(r -> r.toString().contains("RATERKEY")));
    }

    @Test
    void adminQuery_explicitSortsKeptAndNullSafe() {
        EtaskAdminQueryDto dto = new EtaskAdminQueryDto();
        dto.setSorts(List.of(new org.farm2.tools.db.commons.DBSort(
                "A.TSTATE", org.farm2.tools.db.commons.DBSort.SORT_TYPE.ASC)));
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        service.adminQuery(dto);
        verify(etaskDao).queryData(captor.capture());
        assertEquals(1, captor.getValue().getSorts().size());//显式排序不被默认排序覆盖

        //null 入参不炸，内部建空查询透传
        service.adminQuery(null);
        verify(etaskDao, org.mockito.Mockito.times(2)).queryData(any());
    }

    @Test
    void adminQuery_raterKeyword_anonymousExcludedAndParametrized() {
        EtaskAdminQueryDto dto = new EtaskAdminQueryDto();
        dto.setRaterKeyword("  张三  ");//trim 后包 %
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        service.adminQuery(dto);

        verify(etaskDao).queryData(captor.capture());
        String rulesText = captor.getValue().getRules().toString();
        //D-45：仅实名票参与匹配，匿名豁免条件与 RATERNAME/RATERKEY 双列模糊同规则
        assertTrue(rulesText.contains("ANONYMOUS = '0'"));
        assertTrue(rulesText.contains("RATERNAME"));
        assertTrue(rulesText.contains("RATERKEY"));
        assertTrue(rulesText.contains("%张三%"));
    }

    @Test
    void adminQuery_blankKeywords_ignored() {
        EtaskAdminQueryDto dto = new EtaskAdminQueryDto();
        dto.setRaterKeyword("   ");
        dto.setObjKeyword("");
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        service.adminQuery(dto);

        verify(etaskDao).queryData(captor.capture());
        //空白关键字不产生关键字规则，也不触发考核表反查；STATE='1' 硬条仍在（L1）
        String rulesText = captor.getValue().getRules().toString();
        assertFalse(rulesText.contains("RATERNAME"));
        assertFalse(rulesText.contains("SHEETID"));
        assertTrue(rulesText.contains("STATE = '1'"));
        verify(sheetMapper, never()).searchIdsByKeyword(anyString());
    }

    @Test
    void adminQuery_objKeyword_hitGoesInRule_emptyFallsBackNeverMatch() {
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        //命中：反查到两个考核表 ID，落 A.SHEETID IN 规则
        when(sheetMapper.searchIdsByKeyword("%郭%")).thenReturn(List.of("s1", "s2"));
        EtaskAdminQueryDto hit = new EtaskAdminQueryDto();
        hit.setObjKeyword("郭");
        service.adminQuery(hit);
        verify(etaskDao).queryData(captor.capture());
        String hitRules = captor.getValue().getRules().toString();
        assertTrue(hitRules.contains("A.SHEETID"));
        assertTrue(hitRules.contains("s1") && hitRules.contains("s2"));

        //空命中：WhereInRule 自动落 NONE 永假，不生成非法 IN ()
        when(sheetMapper.searchIdsByKeyword("%不存在%")).thenReturn(List.of());
        EtaskAdminQueryDto miss = new EtaskAdminQueryDto();
        miss.setObjKeyword("不存在");
        service.adminQuery(miss);
        verify(etaskDao, org.mockito.Mockito.times(2)).queryData(captor.capture());
        assertTrue(captor.getValue().getRules().toString().contains("NONE"));
    }

    @Test
    void adminQuery_tstates_threeStatesGoesInRule() {
        //D-52「应评」钻取：1/2/4 三态合集落 A.TSTATE IN 参数化规则，跳过态 3 不入合集
        EtaskAdminQueryDto dto = new EtaskAdminQueryDto();
        dto.setTstates(List.of("1", "2", "4"));
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        service.adminQuery(dto);

        verify(etaskDao).queryData(captor.capture());
        //两条规则：STATE='1' 硬条（L1）+ TSTATE 合集；只对合集做断言
        assertEquals(2, captor.getValue().getRules().size());
        WhereInRule rule = (WhereInRule) captor.getValue().getRules().stream()
                .filter(r -> r instanceof WhereInRule).map(r -> (WhereInRule) r).findFirst().orElseThrow();
        assertEquals(Set.of("1", "2", "4"), new HashSet<>(rule.getSafeValues().values()));
        assertTrue(rule.toString().contains("A.TSTATE"));
    }

    @Test
    void adminQuery_tstates_illegalAndBlankValuesFilteredAndDedup() {
        //白名单清洗：非法态/空白剔除，合法值去重保序（WhereInRule 入参为 LinkedHashSet）
        EtaskAdminQueryDto dto = new EtaskAdminQueryDto();
        dto.setTstates(List.of("2", "9", "x", "  ", "2", "1"));
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        service.adminQuery(dto);

        verify(etaskDao).queryData(captor.capture());
        WhereInRule rule = (WhereInRule) captor.getValue().getRules().stream()
                .filter(r -> r instanceof WhereInRule).map(r -> (WhereInRule) r).findFirst().orElseThrow();
        assertEquals(Set.of("1", "2"), new HashSet<>(rule.getSafeValues().values()));
        assertFalse(rule.toString().contains("9"));
    }

    @Test
    void adminQuery_reopenFlag_oneGoesInParameterizedRule() {
        //F3-4 D-61 待再关闭钻取：'1' 落 A.REOPENFLAG 参数化等值规则，与 STATE 硬条 AND 共存
        EtaskAdminQueryDto dto = new EtaskAdminQueryDto();
        dto.setReopenFlag("1");
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        service.adminQuery(dto);

        verify(etaskDao).queryData(captor.capture());
        assertEquals(2, captor.getValue().getRules().size());
        assertTrue(captor.getValue().getRules().toString().contains("A.REOPENFLAG"));
    }

    @Test
    void adminQuery_reopenFlag_illegalValueIgnored() {
        //白名单只收 '0'/'1'，注入串/空白不拼规则，只剩 STATE='1' 硬条，防注入且不误伤全量
        EtaskAdminQueryDto dto = new EtaskAdminQueryDto();
        dto.setReopenFlag("9'); DROP TABLE--");
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        service.adminQuery(dto);

        verify(etaskDao).queryData(captor.capture());
        assertEquals(1, captor.getValue().getRules().size());
        assertFalse(captor.getValue().getRules().toString().contains("REOPENFLAG"));
    }

    @Test
    void adminQuery_tstates_nullEmptyNoRule_allIllegalNeverMatch() {
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        //null/空列表：不产生 tstates 规则，仅 STATE='1' 硬条（L1）
        service.adminQuery(new EtaskAdminQueryDto());
        EtaskAdminQueryDto empty = new EtaskAdminQueryDto();
        empty.setTstates(List.of());
        service.adminQuery(empty);
        verify(etaskDao, times(2)).queryData(captor.capture());
        assertEquals(1, captor.getValue().getRules().size());
        assertTrue(captor.getValue().getRules().stream().noneMatch(r -> r instanceof WhereInRule));

        //全非法值：WhereInRule 空集自动落 NONE 永假，查零行而不是误放行全量
        EtaskAdminQueryDto illegal = new EtaskAdminQueryDto();
        illegal.setTstates(List.of("9", "x"));
        service.adminQuery(illegal);
        verify(etaskDao, times(3)).queryData(captor.capture());
        assertTrue(captor.getValue().getRules().toString().contains("NONE"));
    }

    @Test
    void adminQuery_tstates_coexistsWithStateRuleAndKeywordInRules() {
        //N2（D-52 单审）：tstates 合集 + rules 单值 TSTATE + objKeyword 三类条件 AND 共存，
        //两个 WhereInRule（SHEETID/TSTATE）参数命名空间隔离不碰撞，组合行为锁死防框架层重构破坏
        when(sheetMapper.searchIdsByKeyword("%郭%")).thenReturn(List.of("s1"));
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        EtaskAdminQueryDto dto = new EtaskAdminQueryDto();
        dto.setTstates(List.of("1", "2", "4"));
        dto.setObjKeyword("郭");
        dto.setRules(List.of(new org.farm2.tools.db.commons.DBRule("TSTATE", "2", "=")));
        service.adminQuery(dto);

        verify(etaskDao).queryData(captor.capture());
        String rulesText = captor.getValue().getRules().toString();
        assertTrue(rulesText.contains("STATE = '1'"));
        assertTrue(rulesText.contains("A.TSTATE"));
        assertTrue(rulesText.contains("A.SHEETID"));
        //两条 WhereInRule 并存（合集态 + 关键字反查的考核表集合）
        long inRuleCount = captor.getValue().getRules().stream()
                .filter(r -> r instanceof WhereInRule).count();
        assertEquals(2, inRuleCount);
    }

    @Test
    void adminQuery_exemptReason_filledFromFailLedger() {
        //NONE 跳过占位行：按 考核表|单元 成对键从 FSTATE=3 台账取跳过原因
        Map<String, Object> exemptRow = etaskRow("3", "NONE", UNIT, "0");
        Map<String, Object> todoRow = etaskRow("1", "user001", "u2", "0");
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(exemptRow, todoRow), 1, 10, 2));
        when(resolveFailMapper.listSkippedReasons(CYCLE)).thenReturn(List.of(
                Map.of("SID", SHEET, "UID", UNIT, "RSN", "360 评价人组无选中评价人")));

        DataResult actual = service.adminQuery(new EtaskAdminQueryDto());

        assertEquals("360 评价人组无选中评价人", actual.getData().get(0).get("EXEMPTREASON"));
        //非跳过行不补该列
        assertFalse(actual.getData().get(1).containsKey("EXEMPTREASON"));
        verify(resolveFailMapper).listSkippedReasons(CYCLE);
    }

    @Test
    void adminQuery_exemptReason_missingLedgerLeavesNullAndNoCallWithoutExemptRows() {
        //台账空集合：原因置 null 交前端兜底，不报错
        Map<String, Object> exemptRow = etaskRow("3", "NONE", UNIT, "0");
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(exemptRow), 1, 10, 1));
        when(resolveFailMapper.listSkippedReasons(CYCLE)).thenReturn(List.of());

        DataResult actual = service.adminQuery(new EtaskAdminQueryDto());
        assertNull(actual.getData().get(0).get("EXEMPTREASON"));

        //页内无跳过行时根本不查台账（短路）
        when(etaskDao.queryData(any()))
                .thenReturn(new DataResult(List.of(etaskRow("1", "user001", UNIT, "0")), 1, 10, 1));
        service.adminQuery(new EtaskAdminQueryDto());
        verify(resolveFailMapper, org.mockito.Mockito.times(1)).listSkippedReasons(anyString());
    }

    /** 构造 /query 大写列行（DataResult 动态列形态） */
    private Map<String, Object> etaskRow(String tstate, String raterkey, String unitId, String forceflag) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", "et-" + unitId + "-" + raterkey);
        row.put("CYCLEID", CYCLE);
        row.put("SHEETID", SHEET);
        row.put("GROUPID", GROUP);
        row.put("UNITID", unitId);
        row.put("RATERKEY", raterkey);
        row.put("TSTATE", tstate);
        row.put("FORCEFLAG", forceflag);
        return row;
    }

    @Test
    void adminQuery_prereqBlocked_markedByGuardStateAndSnapshotCached() {
        //同周期两条待评真人票：u1 护栏就绪、u2 被护栏拦截
        Map<String, Object> readyRow = etaskRow("1", "user001", UNIT, "0");
        Map<String, Object> blockedRow = etaskRow("1", "user002", "u2", "0");
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(readyRow, blockedRow), 1, 10, 2));
        when(prereqGuard.check(any(), any())).thenAnswer(inv -> {
            PerfEtask probe = inv.getArgument(0);
            return "u2".equals(probe.getUnitid())
                    ? new PrereqGuard.Result(false, List.of("本人"))
                    : new PrereqGuard.Result(true, List.of());
        });

        DataResult actual = service.adminQuery(new EtaskAdminQueryDto());

        assertEquals("0", actual.getData().get(0).get("PREREQBLOCKED"));
        assertEquals("1", actual.getData().get(1).get("PREREQBLOCKED"));
        //同周期快照只装配一次（缓存生效，禁逐行重载）
        verify(schemeAssembler, times(1)).assemble(any(PerfCycle.class), any());
        verify(prereqGuard, times(2)).check(any(), any());
    }

    @Test
    void adminQuery_prereqBlocked_skipsNonePlaceholderAndNonTodoWithoutGuard() {
        //NONE 跳过票（TSTATE=3）与已交票（TSTATE=2）直接置 0，不进护栏；仅待评真人票进一次
        Map<String, Object> noneRow = etaskRow("3", "NONE", UNIT, "0");
        Map<String, Object> submittedRow = etaskRow("2", "user002", UNIT, "0");
        Map<String, Object> todoRow = etaskRow("1", "user001", UNIT, "0");
        when(etaskDao.queryData(any()))
                .thenReturn(new DataResult(List.of(noneRow, submittedRow, todoRow), 1, 10, 3));

        service.adminQuery(new EtaskAdminQueryDto());

        assertEquals("0", noneRow.get("PREREQBLOCKED"));
        assertEquals("0", submittedRow.get("PREREQBLOCKED"));
        assertEquals("0", todoRow.get("PREREQBLOCKED"));//setUp 默认桩=就绪
        verify(prereqGuard, times(1)).check(any(), any());
        //NONE/已交票不触发快照装配
        verify(schemeAssembler, times(1)).assemble(any(PerfCycle.class), any());
    }

    @Test
    void adminQuery_prereqBlocked_forceFlagPassedToGuardProbe() {
        //行内 FORCEFLAG=1 必须透传给护栏探针（Guard 内据此旁路），已放行票结果列=0 不显示按钮
        Map<String, Object> forcedRow = etaskRow("1", "user001", UNIT, "1");
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(forcedRow), 1, 10, 1));
        ArgumentCaptor<PerfEtask> captor = ArgumentCaptor.forClass(PerfEtask.class);

        service.adminQuery(new EtaskAdminQueryDto());

        verify(prereqGuard).check(captor.capture(), any());
        assertEquals("1", captor.getValue().getForceflag());
        assertEquals(SHEET, captor.getValue().getSheetid());
        assertEquals(UNIT, captor.getValue().getUnitid());
        assertEquals("0", forcedRow.get("PREREQBLOCKED"));
    }

    @Test
    void adminQuery_enrichesGroupTypeAndFillModeWithSingleBatchLookup() {
        //F7-S3 刀6：管理列表同补 GROUPTYPE/FILLMODE，整页一次 IN 批量查零 N+1；名称富化仍不下沉本端点
        Map<String, Object> sharedRow = etaskRow("1", "user001", UNIT, "0");
        sharedRow.put("GROUPID", "g-shared");
        Map<String, Object> envRow = etaskRow("1", "user002", "u2", "0");
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(sharedRow, envRow), 1, 10, 2));
        when(groupDao.findByIds(anyList())).thenReturn(List.of(
                groupNamed("g-shared", "民主测评共评组", "4"),
                groupNamed(GROUP, "上级评价组", "2")));

        DataResult actual = service.adminQuery(new EtaskAdminQueryDto());

        assertEquals("4", actual.getData().get(0).get("GROUPTYPE"));
        assertEquals("shared", actual.getData().get(0).get("FILLMODE"));
        assertEquals("2", actual.getData().get(1).get("GROUPTYPE"));
        assertEquals("ticket", actual.getData().get(1).get("FILLMODE"));
        verify(groupDao, times(1)).findByIds(anyList());
        assertFalse(actual.getData().get(0).containsKey("GROUPNAME"));
    }

    @Test
    void adminQuery_groupCancelled_typeNullAndFillModeTicketFallback() {
        //组注销查不到：null+ticket 兜底，不拖垮整页
        Map<String, Object> row = etaskRow("1", "user001", UNIT, "0");
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(row), 1, 10, 1));
        when(groupDao.findByIds(anyList())).thenReturn(List.of());

        DataResult actual = service.adminQuery(new EtaskAdminQueryDto());

        assertNull(actual.getData().get(0).get("GROUPTYPE"));
        assertEquals("ticket", actual.getData().get(0).get("FILLMODE"));
    }

    /*--------------------------------- mine 富化与 keyword（M3） ---------------------------------*/

    @Test
    void mine_noKeyword_sqlPagedRowsEnrichedWithFourNames() {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("ID", ETASK);
        row.put("CYCLEID", CYCLE);
        row.put("SHEETID", SHEET);
        row.put("GROUPID", GROUP);
        row.put("UNITID", UNIT);
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(row), 1, new DataQuery()));
        PerfCycle cycle = new PerfCycle();
        cycle.setId(CYCLE);
        cycle.setName("2026 下半年考核");
        when(cycleDao.findByIds(anyList())).thenReturn(List.of(cycle));
        PerfSheet sheet = new PerfSheet();
        sheet.setId(SHEET);
        sheet.setObjname("张三");
        when(sheetDao.findByIds(anyList())).thenReturn(List.of(sheet));
        when(groupDao.findByIds(anyList())).thenReturn(List.of(groupNamed(GROUP, "上级评价组")));
        PerfEunit unit = new PerfEunit();
        unit.setId(UNIT);
        unit.setName("主管评价");
        when(eunitDao.findByIds(anyList())).thenReturn(List.of(unit));

        DataResult out = service.mine(new MyTaskQuery(), LOGIN);

        Map<String, Object> enriched = out.getData().get(0);
        assertEquals("2026 下半年考核", enriched.get("CYCLENAME"));
        assertEquals("张三", enriched.get("OBJNAME"));
        assertEquals("上级评价组", enriched.get("GROUPNAME"));
        assertEquals("主管评价", enriched.get("UNITNAME"));
        //F7-S3 刀6：老夹具组无组型，GROUPTYPE=null 且 FILLMODE 兜底 ticket
        assertNull(enriched.get("GROUPTYPE"));
        assertEquals("ticket", enriched.get("FILLMODE"));
        //无 keyword 走 SQL 分页，不拉全量
        verify(cycleDao).findByIds(anyList());
    }

    @Test
    void mine_sharedGroup_enrichedWithGroupType4AndSharedFillMode() {
        //F7-S3 刀6：共评组（GROUPTYPE=4）行带组型与 shared 填写模式，供前端分流共填窗
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", ETASK);
        row.put("CYCLEID", CYCLE);
        row.put("SHEETID", SHEET);
        row.put("GROUPID", GROUP);
        row.put("UNITID", UNIT);
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(row), 1, new DataQuery()));
        when(cycleDao.findByIds(anyList())).thenReturn(List.of(cycleNamed(CYCLE, "2026 下半年考核")));
        when(sheetDao.findByIds(anyList())).thenReturn(List.of(sheetNamed(SHEET, "张三")));
        when(groupDao.findByIds(anyList())).thenReturn(List.of(groupNamed(GROUP, "民主测评共评组", "4")));
        when(eunitDao.findByIds(anyList())).thenReturn(List.of(unitNamed(UNIT, "同事评价")));

        DataResult out = service.mine(new MyTaskQuery(), LOGIN);

        Map<String, Object> enriched = out.getData().get(0);
        assertEquals("4", enriched.get("GROUPTYPE"));
        assertEquals("shared", enriched.get("FILLMODE"));
        //组名富化不回退
        assertEquals("民主测评共评组", enriched.get("GROUPNAME"));
    }

    @Test
    void mine_groupCancelled_typeNullAndFillModeTicketFallback() {
        //组已物理注销（findByIds 仅回有效组）：GROUPTYPE 落 null 不炸，FILLMODE 兜底 ticket
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", ETASK);
        row.put("CYCLEID", CYCLE);
        row.put("SHEETID", SHEET);
        row.put("GROUPID", GROUP);
        row.put("UNITID", UNIT);
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(row), 1, new DataQuery()));
        when(cycleDao.findByIds(anyList())).thenReturn(List.of(cycleNamed(CYCLE, "2026 下半年考核")));
        when(sheetDao.findByIds(anyList())).thenReturn(List.of(sheetNamed(SHEET, "张三")));
        when(groupDao.findByIds(anyList())).thenReturn(List.of());
        when(eunitDao.findByIds(anyList())).thenReturn(List.of(unitNamed(UNIT, "主管评价")));

        DataResult out = service.mine(new MyTaskQuery(), LOGIN);

        Map<String, Object> enriched = out.getData().get(0);
        assertNull(enriched.get("GROUPTYPE"));
        assertEquals("ticket", enriched.get("FILLMODE"));
    }

    @Test
    void mine_scopeAll_ruleAdmitsTstate4OnlyForSharedGroups() {
        //N16：历史档 4 态只给共评组（子查询锁 PERF_GROUP.GROUPTYPE='4'），环评 1/2 老口径保留
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        MyTaskQuery query = new MyTaskQuery();
        query.setScope("all");

        service.mine(query, LOGIN);

        verify(etaskDao).queryData(captor.capture());
        String rulesText = captor.getValue().getRules().toString();
        assertTrue(rulesText.contains("A.TSTATE IN ('1','2')"));
        assertTrue(rulesText.contains("A.TSTATE = '4'"));
        assertTrue(rulesText.contains("GROUPTYPE = '4'"));
        assertTrue(rulesText.contains("PERF_GROUP"));
    }

    @Test
    void mine_defaultTodo_scopeRuleStaysTstate1Only() {
        //默认待办档维持单态硬条，4 态子查询不得渗入
        when(etaskDao.queryData(any())).thenReturn(mock(DataResult.class));
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);

        service.mine(new MyTaskQuery(), LOGIN);

        verify(etaskDao).queryData(captor.capture());
        String rulesText = captor.getValue().getRules().toString();
        assertTrue(rulesText.contains("A.TSTATE = '1'"));
        assertFalse(rulesText.contains("TSTATE = '4'"));
        assertFalse(rulesText.contains("PERF_GROUP"));
    }

    @Test
    void mine_keyword_matchesGroupName() {
        //组名参与 keyword 内存过滤：周期/被评人/单元都不含该词，仅组名命中
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(
                taskRow("t1", "张三", "主管评价", "2026 下半年考核")), 1, new DataQuery()));
        when(cycleDao.findByIds(anyList())).thenReturn(List.of(cycleNamed(CYCLE, "2026 下半年考核")));
        when(sheetDao.findByIds(anyList())).thenReturn(List.of(sheetNamed(SHEET, "张三")));
        when(groupDao.findByIds(anyList())).thenReturn(List.of(groupNamed(GROUP, "上级评价组")));
        when(eunitDao.findByIds(anyList())).thenReturn(List.of(unitNamed(UNIT, "主管评价")));

        MyTaskQuery query = new MyTaskQuery();
        query.setKeyword("评价组");
        DataResult hit = service.mine(query, LOGIN);
        assertEquals(1, hit.getTotalSize());

        query.setKeyword("互评组");
        DataResult miss = service.mine(query, LOGIN);
        assertEquals(0, miss.getTotalSize());
        assertTrue(miss.getData().isEmpty());
    }

    @Test
    void mine_keyword_inMemoryFilterAndManualPaging() {
        //全量 3 行（setPageSizeAll 路径），keyword 命中 2 行，页大小 2 手工分页
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(
                taskRow("t1", "张三", "主管评价", "2026 下半年考核"),
                taskRow("t2", "李四", "主管评价", "2026 下半年考核"),
                taskRow("t3", "张三", "同事互评", "2026 下半年考核")), 3, new DataQuery()));
        when(cycleDao.findByIds(anyList())).thenReturn(List.of(cycleNamed(CYCLE, "2026 下半年考核")));
        when(sheetDao.findByIds(anyList())).thenReturn(List.of(
                sheetNamed("s1", "张三"), sheetNamed("s2", "李四"), sheetNamed("s3", "张三")));
        when(eunitDao.findByIds(anyList())).thenReturn(List.of(
                unitNamed(UNIT, "主管评价"), unitNamed("u2", "同事互评")));
        when(groupDao.findByIds(anyList())).thenReturn(List.of(groupNamed(GROUP, "上级评价组")));

        MyTaskQuery query = new MyTaskQuery();
        query.setKeyword("张三");
        query.setPagesize(2);
        query.setPage(1);
        DataResult page1 = service.mine(query, LOGIN);
        assertEquals(2, page1.getTotalSize());//过滤后总数，非全量 3
        assertEquals(2, page1.getData().size());
        assertEquals(1, page1.getTotalPage());

        query.setPage(2);
        DataResult page2 = service.mine(query, LOGIN);
        assertTrue(page2.getData().isEmpty());//第二页空，下标不越界
    }

    @Test
    void mine_keywordNoMatch_emptyResultWithZeroTotal() {
        when(etaskDao.queryData(any())).thenReturn(new DataResult(List.of(
                taskRow("t1", "张三", "主管评价", "2026 下半年考核")), 1, new DataQuery()));
        when(cycleDao.findByIds(anyList())).thenReturn(List.of(cycleNamed(CYCLE, "2026 下半年考核")));
        when(sheetDao.findByIds(anyList())).thenReturn(List.of(sheetNamed(SHEET, "张三")));
        when(eunitDao.findByIds(anyList())).thenReturn(List.of(unitNamed(UNIT, "主管评价")));
        when(groupDao.findByIds(anyList())).thenReturn(List.of(groupNamed(GROUP, "上级评价组")));

        MyTaskQuery query = new MyTaskQuery();
        query.setKeyword("不存在的关键词");
        DataResult out = service.mine(query, LOGIN);
        assertEquals(0, out.getTotalSize());
        assertTrue(out.getData().isEmpty());
    }

    /*--------------------------------- getTicket 三字段（M3，D-40） ---------------------------------*/

    @Test
    void getTicket_populatesValidVotesMinRaterAndTotalScore() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN));
        PerfSheet sheet = new PerfSheet();
        sheet.setTotalscore(new java.math.BigDecimal("87.5000"));
        when(sheetDao.findById(SHEET)).thenReturn(sheet);
        PerfCycle cycle = new PerfCycle();
        cycle.setCstate("6");
        when(cycleDao.findById(CYCLE)).thenReturn(cycle);
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(new PerfCycleWindow());
        Scheme sch = scheme();
        sch.getUnits().get(0).setMinrater(3);
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(sch);
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());
        when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        when(etaskMapper.countValidVotes(SHEET, UNIT)).thenReturn(2);

        TicketView view = service.getTicket(ETASK, LOGIN);

        assertEquals(2, view.getValidVotes());
        assertEquals(3, view.getMinRater());
        assertEquals(new java.math.BigDecimal("87.5000"), view.getTotalScore());
    }

    @Test
    void getTicket_totalScoreHiddenInCalibrationAndStoppedCycles() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN));
        PerfSheet sheet = new PerfSheet();
        sheet.setTotalscore(new java.math.BigDecimal("87.5000"));
        when(sheetDao.findById(SHEET)).thenReturn(sheet);
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(new PerfCycleWindow());
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());
        when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        for (String cstate : List.of("5", "8")) {
            PerfCycle cycle = new PerfCycle();
            cycle.setCstate(cstate);
            when(cycleDao.findById(CYCLE)).thenReturn(cycle);

            TicketView view = service.getTicket(ETASK, LOGIN);

            assertNull(view.getTotalScore(), "CSTATE=" + cstate + " 不得借取票旁路泄漏综合分");
        }
    }

    /*--------------------------------- D-42 etag 锁内比对 ---------------------------------*/

    @Test
    void saveDraft_blankEtagWithExistingVotes_rejected() {
        PerfScore saved = new PerfScore();
        saved.setEtime("20261107120000");
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(saved));
        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.saveDraft(dto, LOGIN));
        assertTrue(ex.getMessage().contains("内容已在他处修改"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void saveDraft_staleEtag_rejected() {
        PerfScore saved = new PerfScore();
        saved.setEtime("20261107120000");
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(saved));
        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);
        dto.setEtag("stale-etag");

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.saveDraft(dto, LOGIN));
        assertTrue(ex.getMessage().contains("内容已在他处修改"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void saveDraft_blankEtagWithoutVotes_acceptedAsFirstSave() {
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());
        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);

        service.saveDraft(dto, LOGIN);
        verify(draftWriter).write(any(), any(), any(), any());
    }

    /*--------------------------------- D-50 指定/改派评价人 ---------------------------------*/

    @Test
    void listUnitRaters_filtersNonePlaceholderAndClosed() {
        when(etaskDao.findById(ETASK)).thenReturn(etaskEntity(ETASK, LOGIN, "1"));
        when(etaskMapper.listByKeys(eq(CYCLE), anyList())).thenReturn(List.of(
                etaskEntity("ph1", PerfEtaskFactory.NONE_RATER, "3"),
                etaskEntity("t1", "lisi", "1"),
                etaskEntity("t2", "zhangsan", "2"),
                etaskEntity("t3", "wangwu", "4")));

        List<UnitRaterView> views = service.listUnitRaters(ETASK);

        assertEquals(2, views.size());
        assertEquals(List.of("lisi", "zhangsan"),
                views.stream().map(UnitRaterView::getRaterKey).toList());
        //姓名缺失兜底登录名
        assertEquals("lisi", views.get(0).getRaterName());
    }

    @Test
    void listUnitRaters_missingAnchor_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.listUnitRaters(ETASK));
    }

    @Test
    void assign_blankEditor_rejected() {
        assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("lisi"), "  "));
        verify(etaskMapper, never()).deleteByIds(anyList());
    }

    @Test
    void assign_emptyKeys_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etaskEntity(ETASK, LOGIN, "1"));
        assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, null, "admin1"));
        assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of(), "admin1"));
        assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("  "), "admin1"));
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
    }

    @Test
    void assign_missingAnchor_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("lisi"), "admin1"));
    }

    @Test
    void assign_cycleTerminalStates_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etaskEntity(ETASK, LOGIN, "1"));
        PerfCycle stopped = new PerfCycle();
        stopped.setState("1");
        stopped.setCstate("8");
        PerfCycle published = new PerfCycle();
        published.setState("1");
        published.setCstate("7");
        when(cycleDao.findById(CYCLE)).thenReturn(stopped, published);

        assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("lisi"), "admin1"));
        assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("lisi"), "admin1"));
        verify(windowMapper, never()).lockOpenUnitWindows(anyString(), anyList());
    }

    @Test
    void assign_windowClosed_rejected() {
        stubAssignBasics();
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList())).thenReturn(List.of());
        PerfCycleWindow closed = new PerfCycleWindow();
        closed.setWstate("3");
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(closed);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("lisi"), "admin1"));
        assertTrue(ex.getMessage().contains("窗口已关闭"));
        verify(etaskMapper, never()).deleteByIds(anyList());
    }

    @Test
    void assign_unitMissingInSnapshot_rejected() {
        stubAssignBasics();
        Scheme empty = new Scheme();
        empty.setUnits(List.of());
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(empty);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("lisi"), "admin1"));
        assertTrue(ex.getMessage().contains("快照中不存在"));
    }

    @Test
    void assign_sheetMissing_rejected() {
        stubAssignBasics();
        when(sheetDao.findById(SHEET)).thenReturn(null);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("lisi"), "admin1"));
        assertTrue(ex.getMessage().contains("考核表不存在"));
    }

    @Test
    void assign_disabledAccount_rejected() {
        stubAssignBasics();
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenReturn(List.of());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("ghost"), "admin1"));
        assertTrue(ex.getMessage().contains("停用"));
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
    }

    @Test
    void assign_placeholderFilled_fullDiffAndFailSettled() {
        stubAssignBasics();
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etaskEntity("ph1", PerfEtaskFactory.NONE_RATER, "3")));
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(etaskFactory.buildTask(eq(CYCLE), any(), any(), eq("wangwu")))
                .thenReturn(etaskEntity("new1", "wangwu", "1"));
        when(etaskFactory.fillNames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(etaskFactory.loadNameMap(any())).thenReturn(Map.of("wangwu", "王五"));
        when(etaskMapper.deleteByIds(anyList())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());
        when(resolveFailMapper.settleAssignedByKey(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(sheetDao.advanceToPendingEval(anyList(), anyString())).thenReturn(1);

        EtaskAssignResult r = service.assignUnitRaters(ETASK, List.of("wangwu"), "admin1");

        assertEquals(1, r.getEtaskAdded());
        assertEquals(1, r.getPlaceholderRemoved());
        assertEquals(0, r.getEtaskRemoved());
        assertEquals(1, r.getFailsSettled());
        assertEquals(1, r.getSheetsAdvanced());
        verify(etaskMapper).deleteByIds(List.of("ph1"));
        verify(runtimeWriter).insertEtasks(anyList(), any());
        //SYSTEM 死路打通：同键台账 1/2/3 态统一收口，首人落 ASSIGNKEY
        verify(resolveFailMapper).settleAssignedByKey(eq(CYCLE), eq(SHEET), eq(UNIT),
                eq("wangwu"), eq("王五"), anyString(), eq("admin1"));
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("ETASK_ASSIGN"),
                anyMap(), anyMap(), any());
    }

    @Test
    void assign_replaceTodoRater_removeOldAndInsertNew() {
        stubAssignBasics();
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etaskEntity("old1", "lisi", "1")));
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(etaskFactory.buildTask(anyString(), any(), any(), eq("wangwu")))
                .thenReturn(etaskEntity("new1", "wangwu", "1"));
        when(etaskFactory.fillNames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(etaskFactory.loadNameMap(any())).thenReturn(Map.of("wangwu", "王五"));
        when(etaskMapper.deleteByIds(anyList())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());

        EtaskAssignResult r = service.assignUnitRaters(ETASK, List.of("wangwu"), "admin1");

        assertEquals(1, r.getEtaskAdded());
        assertEquals(1, r.getEtaskRemoved());
        assertEquals(0, r.getPlaceholderRemoved());
        verify(etaskMapper).deleteByIds(List.of("old1"));
        verify(runtimeWriter).insertEtasks(anyList(), any());
    }

    @Test
    void assign_removeTodoRater_cancelsAttachmentsAndDeletesDraftsBeforeEtaskDelete() {
        //F3-3 审查 M1：D-50 移除待评评价人，附件注销+草稿清理必须先于 etask 物理删（同 runReconcile 编排）
        stubAssignBasics();
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etaskEntity("old1", "lisi", "1")));
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(etaskFactory.buildTask(anyString(), any(), any(), eq("wangwu")))
                .thenReturn(etaskEntity("new1", "wangwu", "1"));
        when(etaskFactory.fillNames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(etaskFactory.loadNameMap(any())).thenReturn(Map.of("wangwu", "王五"));
        when(etaskMapper.deleteByIds(anyList())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());
        when(attachmentService.collectFileValueKeys(any())).thenReturn(Set.of("v001"));
        PerfScore draft = new PerfScore();
        draft.setId("sc1");
        when(scoreMapper.listDraftByTask(SHEET, UNIT, "lisi")).thenReturn(List.of(draft));

        service.assignUnitRaters(ETASK, List.of("wangwu"), "admin1");

        verify(attachmentService).cancelByRows(eq(List.of(draft)), eq(Set.of("v001")));
        verify(scoreMapper).deleteDraftByTask(SHEET, UNIT, "lisi");
        verify(etaskMapper).deleteByIds(List.of("old1"));
    }

    @Test
    void assign_submittedRaterRemoved_hardRejectedWithoutAnyWrite() {
        stubAssignBasics();
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etaskEntity("s1", "lisi", "2")));
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenAnswer(inv -> inv.getArgument(0));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("wangwu"), "admin1"));
        assertTrue(ex.getMessage().contains("已提交评价"));
        verify(etaskMapper, never()).deleteByIds(anyList());
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
        verify(resolveFailMapper, never()).settleAssignedByKey(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void assign_closedRaterInWanted_reopened() {
        stubAssignBasics();
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etaskEntity("c1", "lisi", "4")));
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(etaskFactory.loadNameMap(any())).thenReturn(Map.of("lisi", "李四"));
        when(sheetDao.advanceToPendingEval(anyList(), anyString())).thenReturn(1);

        EtaskAssignResult r = service.assignUnitRaters(ETASK, List.of("lisi"), "admin1");

        assertEquals(1, r.getEtaskReopened());
        assertEquals(0, r.getEtaskAdded());
        verify(etaskMapper).reopenByIds(eq(List.of("c1")), anyString(), eq("admin1"));
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
    }

    @Test
    void assign_manualClosedTaskNotAutoReopened_namedRollback() {
        stubAssignBasics();
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etaskEntity("c1", "lisi", "4")));
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(etaskFactory.loadNameMap(any())).thenReturn(Map.of("lisi", "李四"));
        //F3-4 N8：人工关闭票（CLOSESOURCE=2）被 SQL 过滤，返 0 < 入参 1，点名整笔回滚防假成功
        when(etaskMapper.reopenByIds(anyList(), anyString(), anyString())).thenReturn(0);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("lisi"), "admin1"));
        assertTrue(ex.getMessage().contains("人工关闭任务未自动恢复"));
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
    }

    @Test
    void assign_idempotentSameSet_zeroDiffButFailSettled() {
        stubAssignBasics();
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etaskEntity("a1", "lisi", "1")));
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(etaskFactory.loadNameMap(any())).thenReturn(Map.of("lisi", "李四"));

        EtaskAssignResult r = service.assignUnitRaters(ETASK, List.of("lisi"), "admin1");

        assertEquals(0, r.getEtaskAdded());
        assertEquals(0, r.getEtaskRemoved());
        assertEquals(0, r.getEtaskReopened());
        assertEquals(0, r.getSheetsAdvanced());
        verify(etaskMapper, never()).deleteByIds(anyList());
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
        //台账收口仍执行（可能存在历史挂账需要随真人票落位核销）
        verify(resolveFailMapper).settleAssignedByKey(anyString(), anyString(), anyString(),
                eq("lisi"), eq("李四"), anyString(), anyString());
    }

    /** D-50 成功路径公共桩：有效周期/锚点票/考核表（开窗桩与快照桩在 setUp 已 lenient 兜底） */
    private void stubAssignBasics() {
        when(etaskDao.findById(ETASK)).thenReturn(etaskEntity(ETASK, LOGIN, "1"));
        PerfCycle cycle = new PerfCycle();
        cycle.setId(CYCLE);
        cycle.setState("1");
        when(cycleDao.findById(CYCLE)).thenReturn(cycle);
        PerfSheet sheet = new PerfSheet();
        sheet.setId(SHEET);
        sheet.setState("1");
        when(sheetDao.findById(SHEET)).thenReturn(sheet);
    }

    /*--------------------------------- helpers ---------------------------------*/

    private Map<String, Object> taskRow(String id, String objName, String unitName, String cycleName) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("ID", id);
        row.put("CYCLEID", CYCLE);
        row.put("SHEETID", "s" + id.substring(1));
        row.put("GROUPID", GROUP);
        row.put("UNITID", "u2".equals(unitName) || "同事互评".equals(unitName) ? "u2" : UNIT);
        return row;
    }

    private org.farm2.perf.domain.PerfGroup groupNamed(String id, String name) {
        org.farm2.perf.domain.PerfGroup g = new org.farm2.perf.domain.PerfGroup();
        g.setId(id);
        g.setName(name);
        return g;
    }

    /** F7-S3 刀6：带组型的组夹具（1聚合/2环评/3引用/4共评） */
    private org.farm2.perf.domain.PerfGroup groupNamed(String id, String name, String groupType) {
        org.farm2.perf.domain.PerfGroup g = groupNamed(id, name);
        g.setGrouptype(groupType);
        return g;
    }

    private PerfCycle cycleNamed(String id, String name) {
        PerfCycle c = new PerfCycle();
        c.setId(id);
        c.setName(name);
        return c;
    }

    private PerfSheet sheetNamed(String id, String objName) {
        PerfSheet s = new PerfSheet();
        s.setId(id);
        s.setObjname(objName);
        return s;
    }

    private PerfEunit unitNamed(String id, String name) {
        PerfEunit u = new PerfEunit();
        u.setId(id);
        u.setName(name);
        return u;
    }

    private PerfEtask etask(String raterKey) {
        PerfEtask e = new PerfEtask();
        e.setId(ETASK);
        e.setState("1");
        e.setCycleid(CYCLE);
        e.setSheetid(SHEET);
        e.setGroupid(GROUP);
        e.setUnitid(UNIT);
        e.setRaterkey(raterKey);
        e.setTstate("1");
        e.setAnonymous("0");
        return e;
    }

    /** D-50：可指定 id/评价人/任务态的实体票构造 */
    private PerfEtask etaskEntity(String id, String raterKey, String tstate) {
        PerfEtask e = new PerfEtask();
        e.setId(id);
        e.setState("1");
        e.setCycleid(CYCLE);
        e.setSheetid(SHEET);
        e.setGroupid(GROUP);
        e.setUnitid(UNIT);
        e.setRaterkey(raterKey);
        e.setRatername(raterKey);
        e.setTstate(tstate);
        e.setAnonymous("0");
        return e;
    }

    private Scheme scheme() {
        Scheme scheme = new Scheme();
        Scheme.Group g = new Scheme.Group();
        g.setId(GROUP);
        scheme.setGroups(List.of(g));
        Scheme.Unit u = new Scheme.Unit();
        u.setId(UNIT);
        u.setName("主管评价");
        scheme.setUnits(List.of(u));
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId("gi1");
        gi.setGroupId(GROUP);
        gi.setIndkey("ind1");
        gi.setDynamicadd("1");
        scheme.setGitems(List.of(gi));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    private PerfDynitem dyn(String id, String rowstate, String raterKey) {
        PerfDynitem d = new PerfDynitem();
        d.setId(id);
        d.setIndkey("ind1");
        d.setRowstate(rowstate);
        d.setRaterkey(raterKey);
        return d;
    }

    /*--------------------------------- P6-4 门户 E1 myPendingTasks ---------------------------------*/

    @Test
    void myPendingTasks_mapsCountAndDerivesFillMode() {
        Map<String, Object> evalRow = new HashMap<>();
        evalRow.put("ETASKID", "e1");
        evalRow.put("GROUPTYPE", "2");
        Map<String, Object> sharedRow = new HashMap<>();
        sharedRow.put("ETASKID", "e2");
        sharedRow.put("GROUPTYPE", "4");
        Map<String, Object> orphanRow = new HashMap<>();
        orphanRow.put("ETASKID", "e3");
        //组注销 GROUPTYPE 缺失：fillModeOf 兜底 ticket，不抛异常
        when(etaskMapper.countMyPendingEtask(LOGIN)).thenReturn(3);
        when(etaskMapper.listMyPendingEtask(LOGIN)).thenReturn(List.of(evalRow, sharedRow, orphanRow));

        MyPendingEtaskView view = service.myPendingTasks(LOGIN);

        assertEquals(3, view.getPendingCount());
        assertEquals(3, view.getRows().size());
        assertEquals("ticket", view.getRows().get(0).get("FILLMODE"));
        assertEquals("shared", view.getRows().get(1).get("FILLMODE"));
        assertEquals("ticket", view.getRows().get(2).get("FILLMODE"));
    }

    @Test
    void myPendingTasks_blankLoginRejected() {
        assertThrows(RuntimeException.class, () -> service.myPendingTasks(" "));
        verify(etaskMapper, never()).countMyPendingEtask(anyString());
    }
}
