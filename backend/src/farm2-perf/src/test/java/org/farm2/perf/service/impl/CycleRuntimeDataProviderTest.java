package org.farm2.perf.service.impl;

import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfKeyevent;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * F3-1 M2c：正式侧 Provider 单测（P4-详设 §7.4/§20.8）。
 * 全 Mockito 桩，SQL 行为归真机冒烟；与试算侧的逐位对照由 PerfGoldenFixture 承接。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CycleRuntimeDataProviderTest {

    private static final String CYCLE = "cyc1";
    private static final String SHEET = "sheet1";
    private static final String OBJ = "user001";

    @Mock
    private PerfSheetDao sheetDao;
    @Mock
    private PerfScoreMapper scoreMapper;
    @Mock
    private PerfEtaskMapper etaskMapper;
    @Mock
    private PerfResolveFailMapper resolveFailMapper;
    @Mock
    private PerfKeyeventMapper keyeventMapper;
    @Mock
    private HrEmpStatusClassifier hrClassifier;
    @Mock
    private PerfSharedScoreDao sharedScoreDao;
    @Mock
    private PerfDynitemMapper dynitemMapper;

    private CycleRuntimeDataProvider provider;

    @BeforeEach
    void setUp() {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(SHEET);
        sheet.setCycleid(CYCLE);
        sheet.setState("1");
        sheet.setObjkey(OBJ);
        sheet.setOrgid("org1");
        sheet.setPostid("post1");
        sheet.setExempttype("0");
        when(sheetDao.listByCycle(CYCLE)).thenReturn(List.of(sheet));
        when(etaskMapper.listByCycle(CYCLE)).thenReturn(List.of());
        when(etaskMapper.listSkippedUnitIds(CYCLE)).thenReturn(List.of());
        when(resolveFailMapper.listSkippedUnitIds(CYCLE)).thenReturn(List.of());

        HrEmpStatusClassifier.Snapshot snapshot = mock(HrEmpStatusClassifier.Snapshot.class);
        when(snapshot.statusCodes()).thenReturn(Map.of(OBJ, "2"));
        when(hrClassifier.load()).thenReturn(snapshot);

        provider = new CycleRuntimeDataProvider(CYCLE, "4", scheme(), sheetDao, scoreMapper,
                etaskMapper, resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao,
                dynitemMapper, PerfResultExternalFacts.empty());
    }

    @Test
    void roster_personFieldsAndCoefDefault() {
        List<EngineInput.Person> persons = provider.roster();
        assertEquals(1, persons.size());
        EngineInput.Person p = persons.get(0);
        assertEquals(OBJ, p.getObjkey());
        assertEquals("org1", p.getOrgid());
        assertEquals("post1", p.getPostid());
        assertEquals(0, BigDecimal.ONE.compareTo(p.getCoef()));
    }

    @Test
    void roster_resignedWhenHrStatusLeaveOrRetire() {
        HrEmpStatusClassifier.Snapshot snapshot = mock(HrEmpStatusClassifier.Snapshot.class);
        when(snapshot.statusCodes()).thenReturn(Map.of(OBJ, "3"));
        when(hrClassifier.load()).thenReturn(snapshot);
        CycleRuntimeDataProvider resignedProvider = new CycleRuntimeDataProvider(CYCLE, "4", scheme(),
                sheetDao, scoreMapper, etaskMapper, resolveFailMapper, keyeventMapper, hrClassifier,
                sharedScoreDao, dynitemMapper, PerfResultExternalFacts.empty());
        assertTrue(resignedProvider.roster().get(0).isResigned());
    }

    @Test
    void roster_afterBaselineReadsFrozenResignedInsteadOfLiveHr() {
        PerfSheet frozenSheet = sheetDao.listByCycle(CYCLE).get(0);
        org.farm2.perf.dto.cycle.PerfSheetResultSnapshot snapshot =
                new org.farm2.perf.dto.cycle.PerfSheetResultSnapshot();
        snapshot.setResigned(true);
        frozenSheet.setResultjson(com.alibaba.fastjson2.JSON.toJSONString(snapshot));
        CycleRuntimeDataProvider frozen = new CycleRuntimeDataProvider(CYCLE, "5", scheme(),
                sheetDao, scoreMapper, etaskMapper, resolveFailMapper, keyeventMapper, hrClassifier,
                sharedScoreDao, dynitemMapper, PerfResultExternalFacts.empty());

        assertTrue(frozen.roster().get(0).isResigned());
        org.mockito.Mockito.verify(hrClassifier, org.mockito.Mockito.never()).load();
    }

    @Test
    void votesOf_groupsByUnitAndRater_itemsAndRowsAggregated() {
        PerfScore staticRow = score("u1", "raterA", "g1", "gi1", "ind1", "NONE",
                "{\"score\":88,\"comment\":\"good\"}", "20261107100000");
        PerfScore dynRow = score("u1", "raterA", "g1", "gi1", "ind1", "dyn-1",
                "{\"score\":77}", "20261107100100");
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of(staticRow, dynRow));

        List<RawTicket> tickets = provider.votesOf(OBJ);
        assertEquals(1, tickets.size());
        RawTicket ticket = tickets.get(0);
        assertEquals("u1", ticket.getUnitId());
        assertEquals("raterA", ticket.getRaterKey());
        assertEquals(1, ticket.getItems().size());
        RawTicket.RawItem item = ticket.getItems().get(0);
        assertEquals("gi1", item.getGitemId());
        assertEquals("ind1", item.getIndkey());
        assertEquals(2, item.getRows().size());
        assertEquals("NONE", item.getRows().get(0).getDynId());
        assertEquals(new BigDecimal("88"), item.getRows().get(0).getValues().get("score"));
        assertEquals("good", item.getRows().get(0).getValues().get("comment"));
        assertEquals("dyn-1", item.getRows().get(1).getDynId());
    }

    @Test
    void votesOf_dynamicRowsSortedByDynitemSortcodeNotCtime() {
        //入库序 dyn-1 先、dyn-2 后（CTIME 升序），调序后 SORTCODE 反转：出口业务序必须是 dyn-2 在前。
        //这是跨单元回显按行序号对齐的前提——行序权威是 dynitem.SORTCODE，不是 perf_score.CTIME。
        PerfScore first = score("u1", "raterA", "g1", "gi1", "ind1", "dyn-1",
                "{\"score\":77}", "20261107100000");
        PerfScore second = score("u1", "raterA", "g1", "gi1", "ind1", "dyn-2",
                "{\"score\":88}", "20261107100100");
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of(first, second));
        PerfDynitem d1 = new PerfDynitem();
        d1.setId("dyn-1");
        d1.setSortcode(20);
        PerfDynitem d2 = new PerfDynitem();
        d2.setId("dyn-2");
        d2.setSortcode(10);
        when(dynitemMapper.listBySheet(CYCLE, SHEET)).thenReturn(List.of(d2, d1));

        RawTicket.RawItem item = provider.votesOf(OBJ).get(0).getItems().get(0);
        assertEquals("dyn-2", item.getRows().get(0).getDynId(),
                "SORTCODE=10 的行应排首位，即便它的 CTIME 更晚");
        assertEquals("dyn-1", item.getRows().get(1).getDynId());
    }

    @Test
    void votesOf_anonymousRaterKeyBlankedButSystemTicketKept() {
        PerfEtask anonymous = new PerfEtask();
        anonymous.setSheetid(SHEET);
        anonymous.setUnitid("u2");
        anonymous.setRaterkey("raterB");
        anonymous.setAnonymous("1");
        when(etaskMapper.listByCycle(CYCLE)).thenReturn(List.of(anonymous));

        PerfScore humanTicket = score("u2", "raterB", "g1", "gi1", "ind1", "NONE",
                "{\"score\":60}", "20261107100000");
        PerfScore systemTicket = score("u7", "NONE", "g1", "gi1", "ind1", "NONE",
                "{\"score\":90}", "20261107100001");
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of(humanTicket, systemTicket));
        //匿名索引在 Provider 构造期建立，须用含匿名任务的桩重建
        CycleRuntimeDataProvider anonymousProvider = new CycleRuntimeDataProvider(CYCLE, "4", scheme(),
                sheetDao, scoreMapper, etaskMapper, resolveFailMapper, keyeventMapper, hrClassifier,
                sharedScoreDao, dynitemMapper, PerfResultExternalFacts.empty());

        List<RawTicket> tickets = anonymousProvider.votesOf(OBJ);
        assertEquals(2, tickets.size());
        RawTicket human = tickets.stream().filter(t -> "u2".equals(t.getUnitId())).findFirst().orElseThrow();
        assertNull(human.getRaterKey());
        RawTicket system = tickets.stream().filter(t -> "u7".equals(t.getUnitId())).findFirst().orElseThrow();
        assertEquals("NONE", system.getRaterKey());
    }

    @Test
    void votesOf_gitemMissingInSnapshotSkipped() {
        PerfScore orphan = score("u1", "raterA", "g9", "gi-x", "indX", "NONE",
                "{\"score\":50}", "20261107100000");
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of(orphan));
        assertTrue(provider.votesOf(OBJ).isEmpty());
    }

    @Test
    void votesOf_unknownObjkeyReturnsEmpty() {
        assertEquals(List.of(), provider.votesOf("nobody"));
    }

    @Test
    void eventsOf_mappedToEventRows() {
        PerfKeyevent e = new PerfKeyevent();
        e.setEventtype("PUNISH");
        e.setEventkey("NONE");
        e.setEventlevel(2);
        e.setEventdate("20261001");
        when(keyeventMapper.listBySheet(CYCLE, SHEET)).thenReturn(List.of(e));

        List<EngineInput.EventRow> rows = provider.eventsOf(OBJ);
        assertEquals(1, rows.size());
        assertEquals("PUNISH", rows.get(0).getType());
        assertEquals(2, rows.get(0).getLevel());
        assertEquals("20261001", rows.get(0).getDate());
    }

    @Test
    void skippedUnitIds_unionOfTwoSources() {
        when(etaskMapper.listSkippedUnitIds(CYCLE)).thenReturn(List.of("u1", "u2"));
        when(resolveFailMapper.listSkippedUnitIds(CYCLE)).thenReturn(List.of("u2", "u3"));
        assertEquals(Set.of("u1", "u2", "u3"), provider.skippedUnitIds());
    }

    @Test
    void refAndParams_emptyWhenNoExternalFacts() {
        assertTrue(provider.paramValues(OBJ).isEmpty());
        assertTrue(provider.refScoresOf(OBJ).isEmpty());
    }

    @Test
    void refAndParams_readOnlyCurrentPersonFacts() {
        PerfResultExternalFacts facts = PerfResultExternalFacts.empty();
        PerfResultExternalFacts.PersonFacts person = new PerfResultExternalFacts.PersonFacts();
        PerfResultExternalFacts.ParamFact param = new PerfResultExternalFacts.ParamFact();
        param.setKey("history");
        param.setValue(new BigDecimal("85"));
        person.getParams().add(param);
        PerfResultExternalFacts.RefFact ref = new PerfResultExternalFacts.RefFact();
        ref.setProkey("quarter");
        ref.getInstances().add(instance("q1", "70"));
        ref.getInstances().add(instance("q2", "90"));
        person.getRefs().add(ref);
        facts.getPersons().put(OBJ, person);
        CycleRuntimeDataProvider supplied = new CycleRuntimeDataProvider(CYCLE, "4", scheme(), sheetDao,
                scoreMapper, etaskMapper, resolveFailMapper, keyeventMapper, hrClassifier,
                sharedScoreDao, dynitemMapper, facts);

        assertEquals(new BigDecimal("85"), supplied.paramValues(OBJ).get("history"));
        assertEquals(List.of(new BigDecimal("70"), new BigDecimal("90")),
                supplied.refScoresOf(OBJ).get("quarter"));
        assertTrue(supplied.paramValues("other").isEmpty());
    }

    private static PerfResultExternalFacts.Instance instance(String cycleId, String score) {
        PerfResultExternalFacts.Instance instance = new PerfResultExternalFacts.Instance();
        instance.setCycleId(cycleId);
        instance.setTotalScore(new BigDecimal(score));
        return instance;
    }

    /*--------------------------------- F7-S2 共评合成票 ---------------------------------*/

    @Test
    void sharedVotesOf_groupsRowsIntoSyntheticTickets() {
        CycleRuntimeDataProvider p = new CycleRuntimeDataProvider(CYCLE, "4", sharedScheme(), sheetDao,
                scoreMapper, etaskMapper, resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao,
                dynitemMapper, PerfResultExternalFacts.empty());
        PerfSharedScore staticRow = sharedScore("g4", "ind4", "NONE", "{\"qty\":10,\"grade\":\"a\"}");
        PerfSharedScore dynRow = sharedScore("g4", "ind4", "dyn-1", "{\"qty\":7}");
        PerfSharedScore orphan = sharedScore("g4", "indGone", "NONE", "{\"v\":1}");
        when(sharedScoreDao.listBySheet(SHEET)).thenReturn(List.of(staticRow, dynRow, orphan));

        List<RawTicket> tickets = p.sharedVotesOf(OBJ);

        assertEquals(1, tickets.size());
        RawTicket t = tickets.get(0);
        assertEquals("g4", t.getGroupId());
        assertEquals("NONE", t.getUnitId());
        assertEquals("SHARED", t.getRaterKey());
        //悬空指标（快照无挂接）剔除，同组同指标多动态行合到一个 RawItem
        assertEquals(1, t.getItems().size());
        RawTicket.RawItem item = t.getItems().get(0);
        assertEquals("gi4", item.getGitemId());
        assertEquals("ind4", item.getIndkey());
        assertEquals(2, item.getRows().size());
        assertEquals("NONE", item.getRows().get(0).getDynId());
        assertEquals(0, new BigDecimal("10")
                .compareTo((BigDecimal) item.getRows().get(0).getValues().get("qty")));
        assertEquals("a", item.getRows().get(0).getValues().get("grade"));
        assertEquals("dyn-1", item.getRows().get(1).getDynId());
    }

    @Test
    void sharedVotesOf_emptyWhenNoRowsOrUnknownObjkey() {
        when(sharedScoreDao.listBySheet(SHEET)).thenReturn(List.of());
        assertTrue(provider.sharedVotesOf(OBJ).isEmpty());
        assertEquals(List.of(), provider.sharedVotesOf("nobody"));
    }

    /*--------------------------------- helpers ---------------------------------*/

    private Scheme scheme() {
        Scheme scheme = new Scheme();
        Scheme.Group group = new Scheme.Group();
        group.setId("g1");
        scheme.setGroups(List.of(group));
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setGroupId("g1");
        gitem.setIndkey("ind1");
        scheme.setGitems(List.of(gitem));
        scheme.setUnits(List.of());
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    /** F7-S2 共评方案快照：4 型组 g4 + 挂接 gi4(ind4) */
    private Scheme sharedScheme() {
        Scheme scheme = new Scheme();
        Scheme.Group g4 = new Scheme.Group();
        g4.setId("g4");
        g4.setGrpkey("g4");
        g4.setGrouptype("4");
        g4.setParentId("g_root");
        Scheme.Gitem gi4 = new Scheme.Gitem();
        gi4.setId("gi4");
        gi4.setGroupId("g4");
        gi4.setIndkey("ind4");
        scheme.setGroups(List.of(g4));
        scheme.setUnits(List.of());
        scheme.setGitems(List.of(gi4));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    private PerfSharedScore sharedScore(String groupId, String indkey, String dynId, String valuesJson) {
        PerfSharedScore s = new PerfSharedScore();
        s.setSheetid(SHEET);
        s.setCycleid(CYCLE);
        s.setState("1");
        s.setGroupid(groupId);
        s.setIndkey(indkey);
        s.setDynid(dynId);
        s.setValuesjson(valuesJson);
        return s;
    }

    private PerfScore score(String unitId, String raterKey, String groupId, String gitemId,
                            String indkey, String dynId, String valuesJson, String ctime) {
        PerfScore s = new PerfScore();
        s.setSheetid(SHEET);
        s.setCycleid(CYCLE);
        s.setState("1");
        s.setSubmitted("1");
        s.setUnitid(unitId);
        s.setRaterkey(raterKey);
        s.setGroupid(groupId);
        s.setIndkey(indkey);
        s.setDynid(dynId);
        s.setValuesjson(valuesJson);
        s.setCtime(ctime);
        return s;
    }
}
