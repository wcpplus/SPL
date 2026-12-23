package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.sheet.PerfExtractCurrentQuery;
import org.farm2.perf.dto.sheet.PerfExtractCurrentView;
import org.farm2.perf.dto.sheet.PerfRefetchDto;
import org.farm2.perf.dto.sheet.PerfRefetchResult;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F6-5 重新采集服务单测：破冻结→同源取数→台账联动→SCORE_REFETCH 审计→afterCommit 重算，
 * 含周期态门禁、单组过滤、无提取单元拒绝、skip/恢复/撤票计数。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfRefetchServiceTest {

    @Mock
    private PerfSheetDao sheetDao;
    @Mock
    private PerfCycleDao cycleDao;
    @Mock
    private PerfScoreDao scoreDao;
    @Mock
    private PerfResolveFailMapper resolveFailMapper;
    @Mock
    private PerfRuntimeWriter runtimeWriter;
    @Mock
    private CycleSchemeAssembler cycleSchemeAssembler;
    @Mock
    private ExtractionResolver extractionResolver;
    @Mock
    private SharedExtractionWriter sharedExtractionWriter;
    @Mock
    private org.farm2.perf.dao.PerfSharedScoreDao sharedScoreDao;
    @Mock
    private PerfRecalcService recalcService;
    @Mock
    private PerfAuditServiceInter auditService;

    private PerfRefetchService service;

    @BeforeEach
    void setUp() {
        service = new PerfRefetchService(sheetDao, cycleDao, scoreDao, resolveFailMapper,
                runtimeWriter, cycleSchemeAssembler, extractionResolver, sharedExtractionWriter,
                sharedScoreDao, recalcService, auditService);
        when(resolveFailMapper.listSkippedReasons(anyString())).thenReturn(List.of());
        when(cycleDao.lockById(anyString())).thenAnswer(inv -> cycleDao.findById(inv.getArgument(0)));
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfSheet sheet(String state) {
        PerfSheet s = new PerfSheet();
        s.setId("s1");
        s.setCycleid("c1");
        s.setState(state);
        return s;
    }

    private PerfCycle cycle(String cstate) {
        PerfCycle c = new PerfCycle();
        c.setId("c1");
        c.setCstate(cstate);
        c.setBegindate("20260101");
        c.setEnddate("20260131");
        return c;
    }

    private Scheme.Unit extractUnit(String unitId, String groupId, String indid) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId(unitId);
        u.setName("数据提取单元-" + unitId);
        u.setGroupId(groupId);
        u.setEvaltype("7");
        u.setEvalref(PerfEvalRefUtils.normalize(
                "{\"name\":\"ERP 推送\",\"items\":{\"gi1\":{\"values\":{"
                        + "\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}}}}", "7"));
        return u;
    }

    private Scheme schemeWith(Scheme.Unit... units) {
        Scheme scheme = new Scheme();
        scheme.setUnits(List.of(units));
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId("gi1");
        gi.setGroupId("g1");
        gi.setIndid("ind1");
        gi.setIndkey("i001");
        scheme.setGitems(List.of(gi));
        scheme.ensureIndexes();
        return scheme;
    }

    private PerfScore systemTicket(String id, String frozen) {
        PerfScore t = new PerfScore();
        t.setId(id);
        t.setUnitid("eu1");
        t.setIndkey("i001");
        t.setRaterkey("NONE");
        t.setDynid("NONE");
        t.setFrozen(frozen);
        t.setValuesjson("{\"value\":30}");
        t.setSrcids("pv1,pv2");
        return t;
    }

    private ExtractionResolver.ExtractResult ticketResult(int retracted) {
        return new ExtractionResolver.ExtractResult("eu1",
                List.of(systemTicket("sc-new", "0")), List.of(), false, retracted);
    }

    private void stubBase(String cstate, Scheme scheme) {
        when(sheetDao.findById("s1")).thenReturn(sheet("1"));
        when(cycleDao.findById("c1")).thenReturn(cycle(cstate));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme);
    }

    private PerfRefetchDto dto(String groupId) {
        PerfRefetchDto d = new PerfRefetchDto();
        d.setSheetId("s1");
        d.setGroupId(groupId);
        return d;
    }

    /*--------------------------------- 用例 ---------------------------------*/

    @Test
    void happyPath_unfreezesResolvesAuditsAndRecalcs() {
        stubBase("4", schemeWith(extractUnit("eu1", "g1", "ind1")));
        when(scoreDao.listSystemTicketsByUnit("s1", "eu1"))
                .thenReturn(List.of(systemTicket("sc-old", "1")))
                .thenReturn(List.of(systemTicket("sc-new", "0")));
        when(scoreDao.unfreezeSystemByUnit(eq("s1"), eq("eu1"), anyString())).thenReturn(1);
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(ticketResult(0));

        PerfRefetchResult r = service.refetch(dto(null));

        assertEquals(1, r.getUnitsProcessed());
        assertEquals(1, r.getUnfrozenTickets());
        assertEquals(1, r.getTicketsBefore());
        assertEquals(1, r.getTicketsAfter());
        assertEquals(0, r.getRetracted());
        verify(scoreDao).unfreezeSystemByUnit(eq("s1"), eq("eu1"), anyString());
        verify(extractionResolver).resolve(any(), any(), any(), any());
        //无事务同步上下文：afterCommit 兜底直调重算
        verify(recalcService).recalc("s1");
        //逐单元 SCORE_REFETCH 前后值审计，定格旧票在 before 快照里留痕
        ArgumentCaptor<Map<String, Object>> beforeCap = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("SCORE"), eq("s1"), eq("SCORE_REFETCH"),
                beforeCap.capture(), any(Map.class), org.mockito.ArgumentMatchers.isNull());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> beforeTickets =
                (List<Map<String, Object>>) beforeCap.getValue().get("tickets");
        assertEquals("1", beforeTickets.get(0).get("frozen"));
    }

    @Test
    void groupFilterOnlyProcessesMatchingUnits() {
        Scheme scheme = schemeWith(
                extractUnit("eu1", "g1", "ind1"),
                extractUnit("eu2", "g2", "ind2"));
        stubBase("3", scheme);
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(ticketResult(0));

        PerfRefetchResult r = service.refetch(dto("g2"));

        assertEquals(1, r.getUnitsProcessed());
        verify(scoreDao).unfreezeSystemByUnit(eq("s1"), eq("eu2"), anyString());
        verify(scoreDao, never()).unfreezeSystemByUnit(eq("s1"), eq("eu1"), anyString());
    }

    @Test
    void sharedGroupRefetch_unfreezesSharedRowsAndForceWrites() {
        //F7-S4：共评 7 型走共评行链路，不碰 perf_score 系统票/失败台账
        Scheme scheme = new Scheme();
        Scheme.Group g4 = new Scheme.Group();
        g4.setId("g4");
        g4.setGrouptype("4");
        Scheme.Unit eu4 = extractUnit("eu4", "g4", "ind4");
        Scheme.Gitem gi4 = new Scheme.Gitem();
        gi4.setId("gi1");//extractUnit 的 EVALREF 接管 gi1
        gi4.setGroupId("g4");
        gi4.setIndid("ind4");
        gi4.setIndkey("i004");
        scheme.setGroups(List.of(g4));
        scheme.setUnits(List.of(eu4));
        scheme.setGitems(List.of(gi4));
        scheme.ensureIndexes();
        stubBase("4", scheme);

        org.farm2.perf.domain.PerfSharedScore before = new org.farm2.perf.domain.PerfSharedScore();
        before.setSheetid("s1");
        before.setGroupid("g4");
        before.setIndkey("i004");
        before.setDynid("NONE");
        before.setFrozen("1");
        org.farm2.perf.domain.PerfSharedScore after = new org.farm2.perf.domain.PerfSharedScore();
        after.setSheetid("s1");
        after.setGroupid("g4");
        after.setIndkey("i004");
        after.setDynid("NONE");
        after.setFrozen("0");
        when(sharedScoreDao.listBySheet("s1")).thenReturn(List.of(before), List.of(after));
        when(sharedScoreDao.unfreezeBySheetGroup(eq("s1"), eq("g4"), anyString())).thenReturn(1);
        when(sharedExtractionWriter.forceWrite(any(), any(), any(), any())).thenReturn(
                new SharedExtractionWriter.SharedExtractResult(true, 1, 0, 0, 0, 0));

        PerfRefetchResult r = service.refetch(dto("g4"));

        assertEquals(1, r.getUnitsProcessed());
        assertEquals(1, r.getUnfrozenTickets());
        assertEquals(1, r.getTicketsBefore());
        assertEquals(1, r.getTicketsAfter());
        //共评链路：forceWrite 而非环评 resolver
        verify(sharedExtractionWriter).forceWrite(any(), any(), any(), any());
        verify(extractionResolver, never()).resolve(any(), any(), any(), any());
        verify(scoreDao, never()).unfreezeSystemByUnit(anyString(), anyString(), anyString());
        //审计快照标明共评表来源
        ArgumentCaptor<Map<String, Object>> beforeCap = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("SCORE"), eq("s1"), eq("SCORE_REFETCH"),
                beforeCap.capture(), any(Map.class), org.mockito.ArgumentMatchers.isNull());
        assertEquals("perf_shared_score", beforeCap.getValue().get("table"));
        verify(recalcService).recalc("s1");
    }

    @Test
    void unitIdFilterTargetsSingleExtractUnit() {
        //F7-S4：dto.unitId 支持看板行内单单元「立即取数」
        Scheme scheme = schemeWith(
                extractUnit("eu1", "g1", "ind1"),
                extractUnit("eu2", "g1", "ind2"));
        stubBase("3", scheme);
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(ticketResult(0));
        PerfRefetchDto d = dto(null);
        d.setUnitId("eu2");

        PerfRefetchResult r = service.refetch(d);

        assertEquals(1, r.getUnitsProcessed());
        verify(scoreDao).unfreezeSystemByUnit(eq("s1"), eq("eu2"), anyString());
        verify(scoreDao, never()).unfreezeSystemByUnit(eq("s1"), eq("eu1"), anyString());
    }

    @Test
    void noExtractUnitRejected() {
        Scheme.Unit manual = extractUnit("mu1", "g1", "ind1");
        manual.setEvaltype("1");
        stubBase("4", schemeWith(manual));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.refetch(dto(null)));
        assertTrue(ex.getMessage().contains("数据提取单元"));
        verify(extractionResolver, never()).resolve(any(), any(), any(), any());
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void sheetMissingOrDeletedRejected() {
        when(sheetDao.findById("s1")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.refetch(dto(null)));

        when(sheetDao.findById("s1")).thenReturn(sheet("9"));
        assertThrows(RuntimeException.class, () -> service.refetch(dto(null)));
        verify(cycleDao, never()).findById(anyString());
    }

    @Test
    void cycleStateGate_stoppedAndNotStartedRejected() {
        Scheme scheme = schemeWith(extractUnit("eu1", "g1", "ind1"));
        stubBase("8", scheme);
        RuntimeException stopped = assertThrows(RuntimeException.class, () -> service.refetch(dto(null)));
        assertTrue(stopped.getMessage().contains("周期状态"));

        stubBase("1", scheme);
        assertThrows(RuntimeException.class, () -> service.refetch(dto(null)));
        verify(scoreDao, never()).unfreezeSystemByUnit(anyString(), anyString(), anyString());
    }

    @Test
    void publishedCycleRejected() {
        //P5 起已发布结果只能读，旧重采旁路彻底关闭。
        stubBase("7", schemeWith(extractUnit("eu1", "g1", "ind1")));

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.refetch(dto(null)));

        assertTrue(error.getMessage().contains("不允许重新采集"));
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void skipOutcomePersistsLedger() {
        stubBase("4", schemeWith(extractUnit("eu1", "g1", "ind1")));
        ExtractionResolver.ExtractResult skip = new ExtractionResolver.ExtractResult(
                "eu1", List.of(), List.of(new PerfResolveFail()), true, 2);
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(skip);

        PerfRefetchResult r = service.refetch(dto(null));

        verify(runtimeWriter).insertResolveFails(anyList(), any());
        assertEquals(1, r.getSkipLedgerAdded());
        assertEquals(2, r.getRetracted());
        verify(recalcService).recalc("s1");
    }

    @Test
    void existingSkipLedgerNotDuplicated() {
        stubBase("4", schemeWith(extractUnit("eu1", "g1", "ind1")));
        when(resolveFailMapper.listSkippedReasons("c1"))
                .thenReturn(List.of(Map.of("SID", "s1", "UID", "eu1", "RSN", "零行跳过")));
        ExtractionResolver.ExtractResult skip = new ExtractionResolver.ExtractResult(
                "eu1", List.of(), List.of(new PerfResolveFail()), true, 0);
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(skip);

        service.refetch(dto(null));

        verify(runtimeWriter, never()).insertResolveFails(anyList(), any());
        verify(resolveFailMapper, never()).discardAutoSkippedByKeys(anyList(), anyString(), anyString());
    }

    @Test
    void dataRecoveryDiscardsAutoSkipLedger() {
        stubBase("4", schemeWith(extractUnit("eu1", "g1", "ind1")));
        when(resolveFailMapper.listSkippedReasons("c1"))
                .thenReturn(List.of(Map.of("SID", "s1", "UID", "eu1", "RSN", "零行跳过")));
        when(extractionResolver.resolve(any(), any(), any(), any())).thenReturn(ticketResult(0));

        PerfRefetchResult r = service.refetch(dto(null));

        verify(resolveFailMapper).discardAutoSkippedByKeys(anyList(), anyString(), eq("SYSTEM"));
        assertEquals(1, r.getSkipLedgerRecovered());
    }

    @Test
    void blankSheetIdRejected() {
        PerfRefetchDto blank = new PerfRefetchDto();
        blank.setSheetId("  ");
        assertThrows(RuntimeException.class, () -> service.refetch(blank));
    }

    /*--------------------------------- S4-6 当前值预览 ---------------------------------*/

    /** 双槽（数字+选项）7 型单元，EVALREF 接管 gi1 的 value/level */
    private Scheme.Unit twoSlotUnit() {
        Scheme.Unit u = new Scheme.Unit();
        u.setId("eu4");
        u.setName("自动取数");
        u.setGroupId("g4");
        u.setEvaltype("7");
        u.setEvalref(PerfEvalRefUtils.normalize(
                "{\"name\":\"自动取数\",\"items\":{\"gi1\":{\"values\":{"
                        + "\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null},"
                        + "\"level\":{\"aggr\":\"last\",\"missing\":\"defval\",\"defval\":\"opt_a\"}}}}}", "7"));
        return u;
    }

    private Scheme.Gitem twoSlotGitem() {
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId("gi1");
        gi.setGroupId("g4");
        gi.setIndid("ind4");
        gi.setIndkey("i004");
        gi.setIndname("工作热情");
        Scheme.ValueDef v1 = new Scheme.ValueDef();
        v1.setValuekey("value");
        v1.setName("分值");
        v1.setValuetype("3");
        v1.setUnit("分");
        Scheme.ValueDef v2 = new Scheme.ValueDef();
        v2.setValuekey("level");
        v2.setName("档位");
        v2.setValuetype("11");
        Scheme.OptionDef oa = new Scheme.OptionDef();
        oa.setLabel("A档");
        oa.setValue("opt_a");
        Scheme.OptionDef ob = new Scheme.OptionDef();
        ob.setLabel("B档");
        ob.setValue("opt_b");
        v2.setOptions(List.of(oa, ob));
        gi.setValues(List.of(v1, v2));
        return gi;
    }

    private Scheme sharedPreviewScheme() {
        Scheme scheme = new Scheme();
        Scheme.Group g4 = new Scheme.Group();
        g4.setId("g4");
        g4.setGrouptype("4");
        scheme.setGroups(List.of(g4));
        scheme.setUnits(List.of(twoSlotUnit()));
        scheme.setGitems(List.of(twoSlotGitem()));
        scheme.ensureIndexes();
        return scheme;
    }

    private org.farm2.perf.domain.PerfSharedScore sharedRow(String sheetId, String groupId, String dynId,
                                                             String indkey, String valuesJson, String modJson) {
        org.farm2.perf.domain.PerfSharedScore r = new org.farm2.perf.domain.PerfSharedScore();
        r.setSheetid(sheetId);
        r.setGroupid(groupId);
        r.setIndkey(indkey);
        r.setDynid(dynId);
        r.setValuesjson(valuesJson);
        r.setModjson(modJson);
        return r;
    }

    private String mark(String source, String srcIdsJson, String loginname, String name, String time) {
        return "{\"unitId\":\"eu4\",\"loginname\":\"" + loginname + "\",\"name\":\"" + name + "\","
                + "\"time\":\"" + time + "\",\"source\":\"" + source + "\",\"srcIds\":" + srcIdsJson + "}";
    }

    private PerfExtractCurrentQuery currentQuery() {
        PerfExtractCurrentQuery q = new PerfExtractCurrentQuery();
        q.setCycleId("c1");
        q.setGroupId("g4");
        q.setUnitId("eu4");
        return q;
    }

    private PerfExtractCurrentView.SlotMark findMark(PerfExtractCurrentView.SheetCurrent sheet, String vk) {
        return sheet.getMarks().stream().filter(m -> vk.equals(m.getValuekey())).findFirst().orElseThrow();
    }

    @Test
    void currentExtract_buildsMetasAndFourStatesWithFilters() {
        when(cycleDao.findById("c1")).thenReturn(cycle("4"));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(sharedPreviewScheme());
        String modS1 = "{\"value\":" + mark("system", "[\"pv1\",\"pv2\"]", "NONE", "系统采集", "20260105101010")
                + ",\"level\":" + mark("system", "[]", "NONE", "系统采集", "20260105101010") + "}";
        String modS2 = "{\"value\":" + mark("manual", "null", "zhangsan", "张三", "20260106110000") + "}";
        when(sharedScoreDao.listByCycle("c1")).thenReturn(List.of(
                //s1：value 系统已采、level 系统默认值
                sharedRow("s1", "g4", "NONE", "i004", "{\"value\":92,\"level\":\"opt_a\"}", modS1),
                //s2：value 人工修正，level 无痕迹=缺采（不出项）
                sharedRow("s2", "g4", "NONE", "i004", "{\"value\":85}", modS2),
                //动态行：系统取数不产动态行，必须过滤
                sharedRow("s1", "g4", "dyn-1", "i004", "{\"value\":1}", modS1),
                //他组共评行：必须过滤
                sharedRow("s1", "g5", "NONE", "i004", "{\"value\":2}", modS1)));

        PerfExtractCurrentView view = service.currentExtract(currentQuery());

        assertEquals("eu4", view.getUnitId());
        assertEquals("自动取数", view.getUnitName());
        //列定义：顺序=挂接→EVALREF 值槽序，元数据含单位与选项标签
        assertEquals(2, view.getSlots().size());
        PerfExtractCurrentView.SlotMeta metaValue = view.getSlots().get(0);
        assertEquals("gi1", metaValue.getGitemId());
        assertEquals("工作热情", metaValue.getIndname());
        assertEquals("value", metaValue.getValuekey());
        assertEquals("分值", metaValue.getValuename());
        assertEquals("3", metaValue.getValuetype());
        assertEquals("分", metaValue.getUnit());
        assertTrue(metaValue.getOptions().isEmpty());
        PerfExtractCurrentView.SlotMeta metaLevel = view.getSlots().get(1);
        assertEquals("level", metaLevel.getValuekey());
        assertEquals(2, metaLevel.getOptions().size());
        assertEquals("A档", metaLevel.getOptions().get(0).getLabel());
        assertEquals("opt_b", metaLevel.getOptions().get(1).getValue());

        //仅两张静态考核表出项，动态行/他组行不产生 SheetCurrent
        assertEquals(2, view.getSheets().size());
        PerfExtractCurrentView.SheetCurrent sheet1 = view.getSheets().get(0);
        assertEquals("s1", sheet1.getSheetId());
        PerfExtractCurrentView.SlotMark m1 = findMark(sheet1, "value");
        assertEquals("collected", m1.getState());
        assertEquals(2, m1.getSrcCount());
        assertEquals(new java.math.BigDecimal("92"), m1.getValue());
        assertEquals("系统采集", m1.getName());
        PerfExtractCurrentView.SlotMark m2 = findMark(sheet1, "level");
        assertEquals("defval", m2.getState());
        assertEquals(0, m2.getSrcCount());
        assertEquals("opt_a", m2.getValue());
        PerfExtractCurrentView.SheetCurrent sheet2 = view.getSheets().get(1);
        assertEquals("s2", sheet2.getSheetId());
        assertEquals(1, sheet2.getMarks().size());//level 缺采不出项
        PerfExtractCurrentView.SlotMark m3 = findMark(sheet2, "value");
        assertEquals("manual", m3.getState());
        assertEquals("zhangsan", m3.getLoginname());
        assertEquals("20260106110000", m3.getTime());
    }

    @Test
    void currentExtract_legacyMarkWithoutSourceDefaultsManual() {
        when(cycleDao.findById("c1")).thenReturn(cycle("4"));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(sharedPreviewScheme());
        //历史 MODJSON 无 source 字段：读取侧兜底人工
        String legacyMod = "{\"value\":{\"unitId\":\"mu1\",\"loginname\":\"lisi\",\"name\":\"李四\","
                + "\"time\":\"20260107090000\"}}";
        when(sharedScoreDao.listByCycle("c1")).thenReturn(List.of(
                sharedRow("s1", "g4", "NONE", "i004", "{\"value\":77}", legacyMod)));

        PerfExtractCurrentView view = service.currentExtract(currentQuery());

        assertEquals(1, view.getSheets().size());
        assertEquals("manual", findMark(view.getSheets().get(0), "value").getState());
    }

    @Test
    void currentExtract_rejectsBadScope() {
        //三参缺失
        assertThrows(RuntimeException.class, () -> service.currentExtract(new PerfExtractCurrentQuery()));
        //周期不存在
        when(cycleDao.findById("c1")).thenReturn(null);
        RuntimeException noCycle = assertThrows(RuntimeException.class,
                () -> service.currentExtract(currentQuery()));
        assertTrue(noCycle.getMessage().contains("周期不存在"));

        //单元不存在
        when(cycleDao.findById("c1")).thenReturn(cycle("4"));
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(sharedPreviewScheme());
        PerfExtractCurrentQuery wrongUnit = currentQuery();
        wrongUnit.setUnitId("eu-x");
        assertTrue(assertThrows(RuntimeException.class, () -> service.currentExtract(wrongUnit))
                .getMessage().contains("数据提取单元不存在"));

        //组不匹配
        PerfExtractCurrentQuery wrongGroup = currentQuery();
        wrongGroup.setGroupId("g9");
        assertTrue(assertThrows(RuntimeException.class, () -> service.currentExtract(wrongGroup))
                .getMessage().contains("不属于指定评价组"));
    }

    @Test
    void currentExtract_rejectsNonExtractUnitAndBadEvalref() {
        when(cycleDao.findById("c1")).thenReturn(cycle("4"));
        //非 7 型单元
        Scheme manualScheme = sharedPreviewScheme();
        manualScheme.getUnits().get(0).setEvaltype("1");
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(manualScheme);
        assertTrue(assertThrows(RuntimeException.class, () -> service.currentExtract(currentQuery()))
                .getMessage().contains("不是数据提取类型"));

        //7 型但 EVALREF 坏形状
        Scheme badScheme = sharedPreviewScheme();
        badScheme.getUnits().get(0).setEvalref("{坏 json");
        when(cycleSchemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(badScheme);
        assertTrue(assertThrows(RuntimeException.class, () -> service.currentExtract(currentQuery()))
                .getMessage().contains("EVALREF"));
        verify(sharedScoreDao, never()).listByCycle(anyString());
    }
}
