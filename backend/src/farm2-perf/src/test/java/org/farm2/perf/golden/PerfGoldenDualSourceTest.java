package org.farm2.perf.golden;

import com.alibaba.fastjson2.JSON;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.impl.CycleRuntimeDataProvider;
import org.farm2.perf.service.impl.TdataRuntimeDataProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.farm2.perf.golden.PerfGoldenFixture.OBJ;
import static org.farm2.perf.golden.PerfGoldenFixture.RATER;
import static org.farm2.perf.golden.PerfGoldenFixture.SHEET;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * F3-1 M4 黄金值双源对照（P4-详设 §20.6 头号风险防线）。
 * 同一 canonical 场景经试算源（TdataRuntimeDataProvider，零 mock）与正式源
 * （CycleRuntimeDataProvider，Mapper 全 mock）分别装配，过同一归一化器+引擎，
 * 按 {@link PerfGoldenFixture#assertDualEqual} 白名单逐字段对照并与手算期望值校验。
 *
 * <p>动态加行指标（dynamicadd=1）是一等公民：残票/多源打底/否决/折叠四例均含动态行，
 * 防 M3c-5 真机抓到的"静态行夹具盲区"复发。证明边界见夹具类 Javadoc（L5/N3）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfGoldenDualSourceTest {

    @Mock PerfSheetDao sheetDao;
    @Mock PerfScoreMapper scoreMapper;
    @Mock PerfEtaskMapper etaskMapper;
    @Mock PerfResolveFailMapper resolveFailMapper;
    @Mock PerfKeyeventMapper keyeventMapper;
    @Mock HrEmpStatusClassifier hrClassifier;
    @Mock PerfSharedScoreDao sharedScoreDao;

    private PerfGoldenFixture fx;

    @BeforeEach
    void setUp() {
        fx = new PerfGoldenFixture();
    }

    /*--------------------------------- G1 残票（动态行缺值整票丢弃） ---------------------------------*/

    @Test
    void g1_residualDynamicRowMissingValue_droppedBothSources() {
        Scheme.Gitem gi = PerfGoldenFixture.gitem("gi1", "g1", "i1", "1",
                List.of(PerfGoldenFixture.num("score", "评分")));
        gi.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"{row.score}\"}");
        fx.scheme(schemeWith(gi, PerfGoldenFixture.unit("u1", "g1", "uk1")))
                .vote(PerfGoldenFixture.vote(OBJ, false, PerfGoldenFixture.ticket("g1", "u1", RATER,
                        PerfGoldenFixture.item("gi1", "i1",
                                PerfGoldenFixture.dynRow("d1", PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("80"))),
                                //第二动态行缺必填 score：整票残票丢弃
                                PerfGoldenFixture.dynRow("d2", Map.of())))));

        Dual pair = runPair(false);
        PerfGoldenFixture.assertDualEqual(pair.tdata().output(), pair.runtime().output());
        assertEquals(1, pair.tdata().dropped().size(), "试算源应判残票丢弃");
        assertEquals(1, pair.runtime().dropped().size(), "正式源应判残票丢弃");
        assertFalse(pair.tdata().output().isComputable());
        assertEquals("NO_VOTE", pair.tdata().output().getPendingReason());
        assertNull(pair.tdata().output().getTotalScore());
    }

    /*--------------------------------- G2 跳过单元并集 + 匿名脱敏 ---------------------------------*/

    @Test
    void g2_skippedUnionAndAnonymous_raterKeyBlankedBothSources() {
        Scheme.Unit u1 = PerfGoldenFixture.unit("u1", "g1", "uk1");
        Scheme.Unit u2 = PerfGoldenFixture.unit("u2", "g1", "uk2");
        u2.setSkipped(true);
        Scheme.Unit u3 = PerfGoldenFixture.unit("u3", "g1", "uk3");
        u3.setSkipped(true);
        Scheme.Gitem gi = PerfGoldenFixture.gitem("gi1", "g1", "i1", "0",
                List.of(PerfGoldenFixture.num("score", "评分")));
        fx.scheme(schemeWith(gi, u1, u2, u3))
                .skipViaEtask("u2")
                .skipViaResolveFail("u3")
                //匿名票：raterKey 出库后两源都应为 null
                .vote(PerfGoldenFixture.vote(OBJ, true, PerfGoldenFixture.ticket("g1", "u1", RATER,
                        PerfGoldenFixture.item("gi1", "i1",
                                PerfGoldenFixture.noneRow(PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("80")))))));

        TdataRuntimeDataProvider tdata = fx.tdataProvider();
        CycleRuntimeDataProvider runtime = fx.runtimeProvider(sheetDao, scoreMapper, etaskMapper,
                resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao);

        //skipped 双路同桩：试算 JSON 并集 == 正式 Provider 懒加载并集（etask ∪ resolve_fail）
        assertEquals(fx.allSkipped(), tdata.skippedUnitIds());
        assertEquals(fx.allSkipped(), runtime.skippedUnitIds());

        PerfGoldenFixture.EvalOutcome a = fx.evaluate(tdata, OBJ, false);
        PerfGoldenFixture.EvalOutcome b = fx.evaluate(runtime, OBJ, false);
        PerfGoldenFixture.assertDualEqual(a.output(), b.output());
        assertEquals(0, PerfGoldenFixture.bd("80").compareTo(a.output().getTotalScore()));
        //废弃单元不产出单元分
        assertFalse(a.output().getUnitScores().containsKey("g1.uk2"));
        assertFalse(a.output().getUnitScores().containsKey("g1.uk3"));
        //匿名脱敏两源一致 null
        assertNull(a.output().getTicketScores().get(0).getRaterKey());
        assertNull(b.output().getTicketScores().get(0).getRaterKey());
    }

    /*--------------------------------- G3 多源打底（行序号对齐的 echo 合并，跨单元行 ID 不同） ---------------------------------*/

    @Test
    void g3_echoBottomFillByRowIndex_87_5BothSources() {
        Scheme.Unit self = PerfGoldenFixture.unit("u_self", "g1", "self");
        self.setSortcode(1);
        self.setWeight(PerfGoldenFixture.bd("0"));
        Scheme.Unit boss = PerfGoldenFixture.unit("u_boss", "g1", "boss");
        boss.setSortcode(2);
        boss.setShowUnits(List.of("self"));
        boss.setShowValues(Map.of("gi_w", new java.util.LinkedHashSet<>(List.of("weight", "score"))));
        //领导单元宇宙只圈 score；weight 非本单元义务，由自评票打底
        boss.setRatablejson(JSON.toJSONString(Map.of("gi_w", Map.of("values", List.of("score")))));

        Scheme.Gitem work = PerfGoldenFixture.gitem("gi_w", "g1", "i_w", "1",
                List.of(PerfGoldenFixture.num("score", "得分"), PerfGoldenFixture.num("weight", "权重")));
        work.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\","
                + "\"tpl\":\"{row.score} * {echo.weight} / {echo.rows.weight.sum}\"}");

        fx.scheme(schemeWith(work, self, boss))
                .vote(PerfGoldenFixture.vote(OBJ, false,
                        PerfGoldenFixture.ticket("g1", "u_self", "rater_self",
                                PerfGoldenFixture.item("gi_w", "i_w",
                                        PerfGoldenFixture.dynRow("d1", PerfGoldenFixture.vals(
                                                "score", PerfGoldenFixture.bd("85"), "weight", PerfGoldenFixture.bd("1"))),
                                        PerfGoldenFixture.dynRow("d2", PerfGoldenFixture.vals(
                                                "score", PerfGoldenFixture.bd("88"), "weight", PerfGoldenFixture.bd("3")))))))
                .vote(PerfGoldenFixture.vote(OBJ, false,
                        PerfGoldenFixture.ticket("g1", "u_boss", "rater_boss",
                                PerfGoldenFixture.item("gi_w", "i_w",
                                        //真机形态：主管单元动态行是独立 dynitem，行 ID 与自评不同，
                                        //只能按行序号对齐借自评 weight（旧实现按 DYNID 配对会静默打成 0 分）
                                        PerfGoldenFixture.dynRow("b1", PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("80"))),
                                        PerfGoldenFixture.dynRow("b2", PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("90")))))));

        Dual pair = runPair(false);
        PerfGoldenFixture.assertDualEqual(pair.tdata().output(), pair.runtime().output());
        //80×1/4 + 90×3/4 = 87.5（自评 weight 经行序号同行打底，跨单元行 ID 不同也必须成立）
        assertEquals(0, new java.math.BigDecimal("87.5").compareTo(pair.tdata().output().getTotalScore()),
                "实际=" + pair.tdata().output().getTotalScore());
    }

    /*--------------------------------- G4 否决由第二条动态行触发 ---------------------------------*/

    @Test
    void g4_vetoTriggeredBySecondDynamicRow_settoZeroBothSources() {
        Scheme.Unit u1 = PerfGoldenFixture.unit("u1", "g1", "uk1");
        Scheme.Gitem biz = PerfGoldenFixture.gitem("gi_biz", "g1", "i_biz", "0",
                List.of(PerfGoldenFixture.num("score", "业务分")));
        Scheme.Gitem rule = PerfGoldenFixture.gitem("gi_v", "g1", "i_v", "1",
                List.of(PerfGoldenFixture.num("score", "否决分")));
        rule.setWeight(PerfGoldenFixture.bd("0"));
        rule.setVeto("1");
        //score 落入 [0,60] 闭区间 → 根组 setto(0)
        rule.setVetojson("{\"trigger\":{\"type\":\"number\",\"valueKey\":\"score\",\"min\":0,\"max\":60},"
                + "\"action\":{\"scope\":\"g_root\",\"op\":\"setto\",\"value\":0},\"review\":false}");
        rule.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"{row.score}\"}");

        fx.scheme(schemeWithRoot(biz, rule, u1))
                .vote(PerfGoldenFixture.vote(OBJ, false, PerfGoldenFixture.ticket("g1", "u1", RATER,
                        PerfGoldenFixture.item("gi_biz", "i_biz",
                                PerfGoldenFixture.noneRow(PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("80")))),
                        PerfGoldenFixture.item("gi_v", "i_v",
                                //首行 90 不触发，次行 50 命中——动态行"任一行命中即触发"
                                PerfGoldenFixture.dynRow("d1", PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("90"))),
                                PerfGoldenFixture.dynRow("d2", PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("50")))))));

        Dual pair = runPair(false);
        PerfGoldenFixture.assertDualEqual(pair.tdata().output(), pair.runtime().output());
        EngineOutput out = pair.tdata().output();
        assertEquals(1, out.getVetoFlags().size(), "应产生一条否决标记");
        assertTrue(out.getVetoFlags().get(0).isVetoMark());
        assertEquals("setto", out.getVetoFlags().get(0).getOp());
        assertEquals(0, out.getGroupTotals().get("g001").getScore().compareTo(PerfGoldenFixture.bd("0")),
                "setto(0) 后根组分为 0，实际=" + out.getGroupTotals().get("g001").getScore());
        assertTrue(out.getGroupTotals().get("g001").isSettoMarked());
    }

    /*--------------------------------- G6 MIN_RATER 跌破诚实空分（D-28） ---------------------------------*/

    @Test
    void g6_minRaterNotMet_honestNullBothSources() {
        Scheme.Unit u1 = PerfGoldenFixture.unit("u1", "g1", "uk1");
        u1.setMinrater(2);//仅 1 票，低于下限
        Scheme.Gitem gi = PerfGoldenFixture.gitem("gi1", "g1", "i1", "0",
                List.of(PerfGoldenFixture.num("score", "评分")));
        fx.scheme(schemeWith(gi, u1))
                .vote(PerfGoldenFixture.vote(OBJ, false, PerfGoldenFixture.ticket("g1", "u1", RATER,
                        PerfGoldenFixture.item("gi1", "i1",
                                PerfGoldenFixture.noneRow(PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("80")))))));

        Dual pair = runPair(false);
        PerfGoldenFixture.assertDualEqual(pair.tdata().output(), pair.runtime().output());
        EngineOutput out = pair.tdata().output();
        assertFalse(out.isComputable());
        assertNull(out.getTotalScore(), "跌破 MIN_RATER 综合分诚实置空");
        EngineOutput.UnitScore us = out.getUnitScores().get("g1.uk1");
        assertNotNull(us);
        assertEquals("MIN_RATER", us.getPendingReason());
        assertEquals(1, us.getVoterCount());
    }

    /*--------------------------------- G7 动态行 aggrfunc 多行折叠 ---------------------------------*/

    @Test
    void g7_dynamicRowsFoldedByAggrfunc_87_5BothSources() {
        Scheme.Unit u1 = PerfGoldenFixture.unit("u1", "g1", "uk1");
        Scheme.Gitem work = PerfGoldenFixture.gitem("gi_w", "g1", "i_w", "1",
                List.of(PerfGoldenFixture.num("score", "得分"), PerfGoldenFixture.num("weight", "权重")));
        work.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\","
                + "\"tpl\":\"{row.score} * {row.weight} / {rows.weight.sum}\"}");
        fx.scheme(schemeWith(work, u1))
                .vote(PerfGoldenFixture.vote(OBJ, false, PerfGoldenFixture.ticket("g1", "u1", RATER,
                        PerfGoldenFixture.item("gi_w", "i_w",
                                PerfGoldenFixture.dynRow("d1", PerfGoldenFixture.vals(
                                        "score", PerfGoldenFixture.bd("80"), "weight", PerfGoldenFixture.bd("1"))),
                                PerfGoldenFixture.dynRow("d2", PerfGoldenFixture.vals(
                                        "score", PerfGoldenFixture.bd("90"), "weight", PerfGoldenFixture.bd("3")))))));

        Dual pair = runPair(false);
        PerfGoldenFixture.assertDualEqual(pair.tdata().output(), pair.runtime().output());
        assertEquals(0, new java.math.BigDecimal("87.5").compareTo(pair.tdata().output().getTotalScore()));
        //动态行身份不投影到 ItemScoreDetail.dynId（引擎只给折叠后的项分）
        pair.tdata().output().getItemScores().forEach(d -> assertNull(d.getDynId()));
    }

    /*--------------------------------- G9 负面对照：CTIME 序真实承重 ---------------------------------*/

    @Test
    void g9_shuffledMapperOrderBreaksSeqParity_provingOrderByContract() {
        Scheme.Unit u1 = PerfGoldenFixture.unit("u1", "g1", "uk1");
        Scheme.Gitem gi = PerfGoldenFixture.gitem("gi1", "g1", "i1", "0",
                List.of(PerfGoldenFixture.num("score", "评分")));
        fx.scheme(schemeWith(gi, u1))
                //同单元两评价人，canonical 序 rater1→rater2
                .vote(PerfGoldenFixture.vote(OBJ, false, PerfGoldenFixture.ticket("g1", "u1", "rater1",
                        PerfGoldenFixture.item("gi1", "i1",
                                PerfGoldenFixture.noneRow(PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("80")))))))
                .vote(PerfGoldenFixture.vote(OBJ, false, PerfGoldenFixture.ticket("g1", "u1", "rater2",
                        PerfGoldenFixture.item("gi1", "i1",
                                PerfGoldenFixture.noneRow(PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("90")))))));

        //正序：SQL ORDER BY CTIME,ID 与 canonical 序一致，双源相等
        Dual ordered = runPair(false);
        PerfGoldenFixture.assertDualEqual(ordered.tdata().output(), ordered.runtime().output());
        assertEquals("rater1", ordered.tdata().output().getTicketScores().get(0).getRaterKey());

        //反序重桩：模拟 SQL 排序失守，正式源 seq0 换人，双源不再相等——证明 ORDER BY 契约承重。
        //注意不能再调 fx.runtimeProvider()：其内部会用正序 scoreRows() 覆盖本桩（Mockito 后桩赢），
        //负面对照刻意绕过夹具规范接线，直接 new Provider。
        List<PerfScore> reversed = new ArrayList<>(fx.scoreRows());
        Collections.reverse(reversed);
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(reversed);
        //静态 NONE 行用例：动态行桩返空集即可，行序不受 SORTCODE 影响
        org.farm2.perf.dao.PerfDynitemMapper dynitemMapper =
                org.mockito.Mockito.mock(org.farm2.perf.dao.PerfDynitemMapper.class);
        org.mockito.Mockito.when(dynitemMapper.listBySheet(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(List.of());
        CycleRuntimeDataProvider shuffled = new CycleRuntimeDataProvider(
                PerfGoldenFixture.CYCLE, "4", fx.scheme(), sheetDao, scoreMapper, etaskMapper,
                resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao, dynitemMapper,
                PerfResultExternalFacts.empty());
        EngineOutput shuffledOut = fx.evaluate(shuffled, OBJ, false).output();

        assertEquals("rater2", shuffledOut.getTicketScores().get(0).getRaterKey(),
                "反序后正式源首张票应换人");
        assertEquals("rater1", ordered.tdata().output().getTicketScores().get(0).getRaterKey());
        //总分仍是 avg(80,90)=85 不变，漂移只发生在票序归属，正是排序契约要防的静默错位
        assertEquals(0, PerfGoldenFixture.bd("85").compareTo(shuffledOut.getTotalScore()));
    }

    /*--------------------------------- G10 留痕双开对等（traces 白名单外专例） ---------------------------------*/

    @Test
    void g10_traceEnabledBoth_sameStageSequence() {
        Scheme.Unit u1 = PerfGoldenFixture.unit("u1", "g1", "uk1");
        Scheme.Gitem gi = PerfGoldenFixture.gitem("gi1", "g1", "i1", "0",
                List.of(PerfGoldenFixture.num("score", "评分")));
        fx.scheme(schemeWith(gi, u1))
                .vote(PerfGoldenFixture.vote(OBJ, false, PerfGoldenFixture.ticket("g1", "u1", RATER,
                        PerfGoldenFixture.item("gi1", "i1",
                                PerfGoldenFixture.noneRow(PerfGoldenFixture.vals("score", PerfGoldenFixture.bd("88")))))));

        Dual pair = runPair(true);
        PerfGoldenFixture.assertDualEqual(pair.tdata().output(), pair.runtime().output());
        assertNotNull(pair.tdata().output().getTraces());
        assertNotNull(pair.runtime().output().getTraces());
        assertEquals(pair.tdata().output().getTraces().size(),
                pair.runtime().output().getTraces().size(), "留痕条数应相等");
        List<String> a = pair.tdata().output().getTraces().stream().map(t -> t.getStage()).toList();
        List<String> b = pair.runtime().output().getTraces().stream().map(t -> t.getStage()).toList();
        assertEquals(a, b, "留痕 stage 序列应逐位相等");
    }

    /*--------------------------------- G11 F7-S2 共评票双源等价 ---------------------------------*/

    @Test
    void g11_sharedTicketDualSource_equalScoreAndNoneUnitDetails() {
        Scheme s = new Scheme();
        Scheme.Group root = PerfGoldenFixture.rootGroup("g_root", "weighted_sum");
        Scheme.Group g4 = new Scheme.Group();
        g4.setId("g4");
        g4.setGrpkey("g4");
        g4.setName("同事共评");
        g4.setGrouptype("4");
        g4.setParentId("g_root");
        g4.setWeight(new java.math.BigDecimal("100"));
        g4.setChildaggr("weighted_sum");
        Scheme.Gitem gi = PerfGoldenFixture.gitem("gi1", "g4", "i1", "0",
                List.of(PerfGoldenFixture.num("value", "评分")));
        gi.setWeight(new java.math.BigDecimal("100"));
        s.setGroups(List.of(root, g4));
        s.setUnits(List.of());
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        fx.scheme(s);

        //A 源：试算 DATAJSON.sharedTickets
        org.farm2.perf.domain.PerfTdata set = new org.farm2.perf.domain.PerfTdata();
        set.setId("td1");
        set.setProjectid("p1");
        set.setState("1");
        set.setPersonjson(JSON.toJSONString(
                Map.of("persons", List.of(Map.of("objkey", OBJ, "coef", 1)))));
        String dataJson = "{\"sharedTickets\":[{\"objkey\":\"" + OBJ + "\",\"groupId\":\"g4\","
                + "\"unitId\":\"NONE\",\"raterKey\":\"SHARED\",\"items\":["
                + "{\"gitemId\":\"gi1\",\"indkey\":\"i1\",\"rows\":["
                + "{\"dynId\":\"NONE\",\"values\":{\"value\":85}}]}]}]}";
        org.farm2.perf.domain.PerfTdataGroup row = new org.farm2.perf.domain.PerfTdataGroup();
        row.setId("gr1");
        row.setTdataid("td1");
        row.setGroupid("g4");
        row.setDatajson(dataJson);
        TdataRuntimeDataProvider tdata = new TdataRuntimeDataProvider(set, List.of(row));

        //B 源：正式表 perf_shared_score 当前值
        CycleRuntimeDataProvider runtime = fx.runtimeProvider(sheetDao, scoreMapper, etaskMapper,
                resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao);
        org.farm2.perf.domain.PerfSharedScore ss = new org.farm2.perf.domain.PerfSharedScore();
        ss.setSheetid(SHEET);
        ss.setCycleid(PerfGoldenFixture.CYCLE);
        ss.setState("1");
        ss.setGroupid("g4");
        ss.setIndkey("i1");
        ss.setDynid("NONE");
        ss.setValuesjson("{\"value\":85}");
        when(sharedScoreDao.listBySheet(SHEET)).thenReturn(List.of(ss));

        PerfGoldenFixture.EvalOutcome a = fx.evaluate(tdata, OBJ, false);
        PerfGoldenFixture.EvalOutcome b = fx.evaluate(runtime, OBJ, false);
        PerfGoldenFixture.assertDualEqual(a.output(), b.output());
        assertTrue(a.output().isComputable());
        assertEquals(0, PerfGoldenFixture.bd("85").compareTo(a.output().getTotalScore()));
        //共评项分明细挂虚拟单元 NONE，两源一致（assertDualEqual 已逐字段比，这里显式断言语义）
        assertEquals("NONE", a.output().getItemScores().get(0).getUnitId());
        assertTrue(a.output().getUnitScores().isEmpty(), "共评组不产单元分");
    }

    @Test
    void p5ExternalFacts_tdataAndRuntimeSupplyIdenticalPersonalValues() {
        Scheme.Unit u1 = PerfGoldenFixture.unit("u1", "g1", "uk1");
        Scheme.Gitem gi = PerfGoldenFixture.gitem("gi1", "g1", "i1", "0",
                List.of(PerfGoldenFixture.num("score", "评分")));
        fx.scheme(schemeWith(gi, u1));
        PerfTdata set = new PerfTdata();
        set.setPersonjson("{\"persons\":[{\"objkey\":\"" + OBJ + "\",\"paramValues\":{\"history\":85}}]}");
        PerfTdataGroup group = new PerfTdataGroup();
        group.setDatajson("{\"refScores\":{\"" + OBJ + "\":{\"quarter\":[70,90]}}}");
        TdataRuntimeDataProvider tdata = new TdataRuntimeDataProvider(set, List.of(group));

        PerfResultExternalFacts facts = PerfResultExternalFacts.empty();
        PerfResultExternalFacts.PersonFacts person = new PerfResultExternalFacts.PersonFacts();
        PerfResultExternalFacts.ParamFact param = new PerfResultExternalFacts.ParamFact();
        param.setKey("history");
        param.setValue(new BigDecimal("85"));
        person.getParams().add(param);
        PerfResultExternalFacts.RefFact ref = new PerfResultExternalFacts.RefFact();
        ref.setProkey("quarter");
        for (String score : List.of("70", "90")) {
            PerfResultExternalFacts.Instance instance = new PerfResultExternalFacts.Instance();
            instance.setTotalScore(new BigDecimal(score));
            ref.getInstances().add(instance);
        }
        person.getRefs().add(ref);
        facts.getPersons().put(OBJ, person);
        CycleRuntimeDataProvider runtime = fx.runtimeProvider(sheetDao, scoreMapper, etaskMapper,
                resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao, facts);

        assertEquals(tdata.paramValues(OBJ), runtime.paramValues(OBJ));
        assertEquals(tdata.refScoresOf(OBJ), runtime.refScoresOf(OBJ));
    }

    /*--------------------------------- helpers ---------------------------------*/

    private Dual runPair(boolean traceEnabled) {
        TdataRuntimeDataProvider tdata = fx.tdataProvider();
        CycleRuntimeDataProvider runtime = fx.runtimeProvider(sheetDao, scoreMapper, etaskMapper,
                resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao);
        return new Dual(fx.evaluate(tdata, OBJ, traceEnabled),
                fx.evaluate(runtime, OBJ, traceEnabled));
    }

    private record Dual(PerfGoldenFixture.EvalOutcome tdata, PerfGoldenFixture.EvalOutcome runtime) {
    }

    /** 常规骨架：根组 weighted_sum + 评价组 g1 + 给定单元/指标 */
    private Scheme schemeWith(Scheme.Gitem gitem, Scheme.Unit... units) {
        Scheme s = new Scheme();
        s.setGroups(List.of(PerfGoldenFixture.rootGroup("g_root", "weighted_sum"),
                PerfGoldenFixture.evalGroup("g1", "g1", "g_root", "weighted_sum")));
        s.setUnits(List.of(units));
        s.setGitems(List.of(gitem));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        return s;
    }

    /** 否决骨架：根组 id=g_root（规则 scope 锚点） */
    private Scheme schemeWithRoot(Scheme.Gitem biz, Scheme.Gitem rule, Scheme.Unit unit) {
        Scheme s = new Scheme();
        s.setGroups(List.of(PerfGoldenFixture.rootGroup("g_root", "weighted_sum"),
                PerfGoldenFixture.evalGroup("g1", "g1", "g_root", "weighted_sum")));
        s.setUnits(List.of(unit));
        s.setGitems(List.of(biz, rule));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        return s;
    }
}
