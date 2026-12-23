package org.farm2.perf.golden;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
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
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.engine.PerfScoreEngine;
import org.farm2.perf.engine.TicketNormalizer;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfRuntimeDataProvider;
import org.farm2.perf.service.impl.CycleRuntimeDataProvider;
import org.farm2.perf.service.impl.SchemeSnapshotLoader;
import org.farm2.perf.service.impl.TdataRuntimeDataProvider;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * F3-1 黄金值双源对照 canonical 夹具（P4-详设 §20.6，第四轮 A3 命名定稿）。
 *
 * <p>一套规范场景同时产出两种数据形态，分别喂两条装配通道，共享同一 Scheme 实例，
 * 经同一 {@link TicketNormalizer}+{@link PerfScoreEngine}，输出按白名单逐字段对照：
 * <ul>
 *   <li>A 源（试算）：tdata DATAJSON → {@link TdataRuntimeDataProvider}（纯对象构造，零 mock）；</li>
 *   <li>B 源（正式）：perf_score/etask/sheet 实体 + mock Mapper → {@link CycleRuntimeDataProvider}。</li>
 * </ul>
 *
 * <p><b>证明边界（§20.6 L5/N3，诚实声明）</b>：双源能证明两 Provider 塑形等价 + 引擎确定性；
 * 证不了 SQL（ORDER BY CTIME,ID、SUBMITTED 过滤、DISTINCT、sheet STATE/TYPE 过滤）、
 * 列名映射、真实 CONFJSON 反序列化、HR 分类器——这些归真机冒烟清单。P5 起外部实例
 * 可先构造同一事实包分别喂两侧，双源逐值对照；SQL 查询本身仍归真机验证。
 *
 * <p>已编码的评审纪律：①静态行两源都强制 "NONE"（tdata 侧 null dynId 会致打底静默失效）；
 * ②canonical 票即"合并后形状"（一 unit|rater 一票多 item，对齐正式侧 SQL 合并语义）；
 * ③正式侧 CTIME 全局递增固定序列，负面对照可反序证明 ORDER BY 承重；④Map 构造不用 Map.of 容纳 null；
 * ⑤BigDecimal 一律 new BigDecimal("字符串")，对照用 compareTo 禁用 equals。
 *
 * @author farm2-perf
 */
public class PerfGoldenFixture {

    public static final String CYCLE = "g-cycle";
    public static final String SHEET = "g-sheet";
    public static final String OBJ = "g-user1";
    public static final String RATER = "g-rater1";
    private static final String STATIC_DYN = "NONE";

    private Scheme scheme;
    private final List<CanonVote> votes = new ArrayList<>();
    /** 正式侧 etask TSTATE=3 口径的废弃单元 */
    private final Set<String> skippedFromEtask = new LinkedHashSet<>();
    /** 正式侧 resolve_fail FSTATE=3（含 FAILTYPE=7）口径的废弃单元 */
    private final Set<String> skippedFromFail = new LinkedHashSet<>();
    /** 正式侧固定 CTIME 序列起点（14 位时间串，逐行 +1；int 装不下必须 long） */
    private long ctimeSeq = 20261107100000L;

    private final PerfScoreEngine engine = new PerfScoreEngine();

    /*--------------------------------- 场景装载 ---------------------------------*/

    public PerfGoldenFixture scheme(Scheme scheme) {
        scheme.ensureIndexes();
        this.scheme = scheme;
        return this;
    }

    public Scheme scheme() {
        return scheme;
    }

    public PerfGoldenFixture vote(CanonVote vote) {
        votes.add(vote);
        return this;
    }

    public List<CanonVote> votes() {
        return votes;
    }

    public PerfGoldenFixture skipViaEtask(String unitId) {
        skippedFromEtask.add(unitId);
        return this;
    }

    public PerfGoldenFixture skipViaResolveFail(String unitId) {
        skippedFromFail.add(unitId);
        return this;
    }

    public Set<String> allSkipped() {
        Set<String> all = new LinkedHashSet<>(skippedFromEtask);
        all.addAll(skippedFromFail);
        return all;
    }

    /** 可评宇宙：buildUniverse 是纯函数（只读 Scheme.ratablejson），裸实例可调，不触 DAO */
    public Map<String, Map<String, Set<String>>> universe() {
        return new SchemeSnapshotLoader().buildUniverse(scheme);
    }

    /*--------------------------------- A 源：试算 tdata ---------------------------------*/

    public TdataRuntimeDataProvider tdataProvider() {
        PerfTdata set = new PerfTdata();
        set.setId("g-tdata");
        set.setProjectid("g-project");
        set.setState("1");
        set.setPersonjson(JSON.toJSONString(Map.of("persons", persons())));
        set.setParamvals(null);

        JSONObject groupJson = new JSONObject();
        groupJson.put("skippedUnitIds", new ArrayList<>(allSkipped()));
        //F7-S2：共评票显式空列表（老黄金方案无 4 型组，契约要求键显形而非缺省）
        groupJson.put("sharedTickets", new ArrayList<>());
        List<JSONObject> ticketArr = new ArrayList<>();
        for (CanonVote cv : votes) {
            //fastjson 按 RawTicket getter 出 camelCase，键名与 TdataRuntimeDataProvider 解析契约一致
            JSONObject t = (JSONObject) JSON.toJSON(cv.ticket());
            t.put("objkey", cv.objkey());
            //匿名：试算源同样置空 raterKey，与正式源 anonymize 后形状对齐
            if (cv.anonymous()) {
                t.put("raterKey", null);
            }
            ticketArr.add(t);
        }
        groupJson.put("tickets", ticketArr);

        PerfTdataGroup groupRow = new PerfTdataGroup();
        groupRow.setId("g-tdata-group");
        groupRow.setTdataid(set.getId());
        groupRow.setGroupid("g-tdata-group");
        groupRow.setDatajson(groupJson.toJSONString());
        return new TdataRuntimeDataProvider(set, List.of(groupRow));
    }

    private List<Map<String, Object>> persons() {
        Map<String, Object> person = new LinkedHashMap<>();
        person.put("objkey", OBJ);
        person.put("coef", BigDecimal.ONE);
        return List.of(person);
    }

    /*--------------------------------- B 源：正式运行期（mock Mapper） ---------------------------------*/

    public List<PerfScore> scoreRows() {
        List<PerfScore> rows = new ArrayList<>();
        for (CanonVote cv : votes) {
            String sheetId = sheetIdOf(cv.objkey());
            RawTicket t = cv.ticket();
            for (RawTicket.RawItem item : t.getItems()) {
                for (RawTicket.RawRow r : item.getRows()) {
                    PerfScore s = new PerfScore();
                    s.setId("g-score-" + rows.size());
                    s.setCtime(String.valueOf(++ctimeSeq));
                    s.setEtime(s.getCtime());
                    s.setCuserkey(RATER);
                    s.setEuserkey(RATER);
                    s.setCusername(RATER);
                    s.setEusername(RATER);
                    s.setState("1");
                    s.setCycleid(CYCLE);
                    s.setSheetid(sheetId);
                    s.setGroupid(t.getGroupId());
                    s.setUnitid(t.getUnitId());
                    s.setIndkey(item.getIndkey());
                    s.setRaterkey(t.getRaterKey());
                    //评审中等3：静态行强制 NONE，与 CycleRuntimeDataProvider.defaultIfBlank 同口径
                    s.setDynid(r.getDynId() == null || r.getDynId().isBlank() ? STATIC_DYN : r.getDynId());
                    s.setValuesjson(JSON.toJSONString(r.getValues()));
                    s.setSubmitted("1");
                    s.setFrozen("0");
                    rows.add(s);
                }
            }
        }
        return rows;
    }

    public List<PerfSheet> sheetRows() {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(SHEET);
        sheet.setCycleid(CYCLE);
        sheet.setState("1");
        sheet.setObjkey(OBJ);
        sheet.setObjname("黄金被评人");
        sheet.setCoef(BigDecimal.ONE);
        sheet.setExempttype("0");
        return List.of(sheet);
    }

    public List<PerfEtask> etaskRows() {
        List<PerfEtask> rows = new ArrayList<>();
        for (CanonVote cv : votes) {
            PerfEtask e = new PerfEtask();
            e.setId("g-etask-" + rows.size());
            e.setCycleid(CYCLE);
            e.setSheetid(sheetIdOf(cv.objkey()));
            e.setGroupid(cv.ticket().getGroupId());
            e.setUnitid(cv.ticket().getUnitId());
            e.setRaterkey(cv.ticket().getRaterKey());
            e.setRatername(cv.ticket().getRaterKey());
            e.setAnonymous(cv.anonymous() ? "1" : "0");
            e.setState("1");
            e.setTstate("2");
            rows.add(e);
        }
        return rows;
    }

    /**
     * 桩齐六个协作者并产出正式源 Provider。负面对照时可自行重桩
     * scoreMapper.listSubmittedBySheet 为反序列表后重建 Provider。
     */
    public CycleRuntimeDataProvider runtimeProvider(PerfSheetDao sheetDao, PerfScoreMapper scoreMapper,
                                                    PerfEtaskMapper etaskMapper,
                                                    PerfResolveFailMapper resolveFailMapper,
                                                    PerfKeyeventMapper keyeventMapper,
                                                    HrEmpStatusClassifier hrClassifier,
                                                    PerfSharedScoreDao sharedScoreDao) {
        return runtimeProvider(sheetDao, scoreMapper, etaskMapper, resolveFailMapper, keyeventMapper,
                hrClassifier, sharedScoreDao, PerfResultExternalFacts.empty());
    }

    public CycleRuntimeDataProvider runtimeProvider(PerfSheetDao sheetDao, PerfScoreMapper scoreMapper,
                                                    PerfEtaskMapper etaskMapper,
                                                    PerfResolveFailMapper resolveFailMapper,
                                                    PerfKeyeventMapper keyeventMapper,
                                                    HrEmpStatusClassifier hrClassifier,
                                                    PerfSharedScoreDao sharedScoreDao,
                                                    PerfResultExternalFacts externalFacts) {
        when(sheetDao.listByCycle(CYCLE)).thenReturn(sheetRows());
        when(etaskMapper.listByCycle(CYCLE)).thenReturn(etaskRows());
        when(etaskMapper.listSkippedUnitIds(CYCLE)).thenReturn(new ArrayList<>(skippedFromEtask));
        when(resolveFailMapper.listSkippedUnitIds(CYCLE)).thenReturn(new ArrayList<>(skippedFromFail));
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(scoreRows());
        when(keyeventMapper.listBySheet(CYCLE, SHEET)).thenReturn(List.of());

        HrEmpStatusClassifier.Snapshot snapshot = mock(HrEmpStatusClassifier.Snapshot.class);
        when(snapshot.statusCodes()).thenReturn(Map.of(OBJ, "2"));
        when(hrClassifier.load()).thenReturn(snapshot);

        when(sharedScoreDao.listBySheet(SHEET)).thenReturn(List.of());
        //动态行 SORTCODE 桩：还原真机每个评价单元各自从 10 起编的业务行序（跨单元行 ID 独立）
        PerfDynitemMapper dynitemMapper = mock(PerfDynitemMapper.class);
        when(dynitemMapper.listBySheet(CYCLE, SHEET)).thenReturn(dynitemRows());
        return new CycleRuntimeDataProvider(CYCLE, "4", scheme, sheetDao, scoreMapper, etaskMapper,
                resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao, dynitemMapper, externalFacts);
    }

    /**
     * 从正式侧评分行构造动态行桩：按（单元,组,指标）作用域内出现序给 SORTCODE=10,20…，
     * 与真机 perf_dynitem 每单元独立编号一致；静态 NONE 行不入动态行表。
     */
    private List<PerfDynitem> dynitemRows() {
        List<PerfDynitem> out = new ArrayList<>();
        Map<String, Integer> seqByScope = new LinkedHashMap<>();
        for (PerfScore s : scoreRows()) {
            if (s.getDynid() == null || "NONE".equals(s.getDynid())) {
                continue;
            }
            String scopeKey = s.getUnitid() + "|" + s.getGroupid() + "|" + s.getIndkey();
            int seq = seqByScope.merge(scopeKey, 1, Integer::sum);
            PerfDynitem d = new PerfDynitem();
            d.setId(s.getDynid());
            d.setSortcode(seq * 10);
            out.add(d);
        }
        return out;
    }

    /*--------------------------------- 驱动与对照 ---------------------------------*/

    public EvalOutcome evaluate(PerfRuntimeDataProvider provider, String objkey, boolean traceEnabled) {
        TicketNormalizer normalizer = new TicketNormalizer(scheme, universe());
        TicketNormalizer.Result nr = normalizer.normalize(provider.votesOf(objkey));
        EngineInput input = new EngineInput();
        input.setScheme(scheme);
        input.setPerson(provider.roster().stream()
                .filter(p -> objkey.equals(p.getObjkey())).findFirst()
                .orElseThrow(() -> new IllegalStateException("roster 缺少 " + objkey)));
        input.setParamValues(provider.paramValues(objkey));
        input.setVotes(nr.votes());
        input.setDroppedTickets(nr.dropped());
        //F7-S2：共评票/宇宙显式供给（老黄金方案为空，4 型专属用例另建）
        input.setSharedTickets(provider.sharedVotesOf(objkey));
        input.setSharedUniverse(Map.of());
        input.setEvents(provider.eventsOf(objkey));
        input.setTraceEnabled(traceEnabled);
        return new EvalOutcome(engine.evaluate(input), nr.dropped());
    }

    /** 双源白名单对照（评审阻塞 1）：traces 不参与（另开双 true 专例），grade 显式双 null */
    public static void assertDualEqual(EngineOutput a, EngineOutput b) {
        assertEqualsMsg("computable", a.isComputable(), b.isComputable());
        assertEqualsMsg("pendingReason", a.getPendingReason(), b.getPendingReason());
        assertEqualsMsg("personKey", a.getPersonKey(), b.getPersonKey());
        assertEqualsMsg("segmentKey", a.getSegmentKey(), b.getSegmentKey());
        assertBdNullSafe("totalScore", a.getTotalScore(), b.getTotalScore());
        assertBdNullSafe("coefApplied", a.getCoefApplied(), b.getCoefApplied());
        assertEqualsMsg("grade（F2 恒 null）", a.getGrade(), b.getGrade());

        assertEqualsMsg("groupTotals 键集", a.getGroupTotals().keySet(), b.getGroupTotals().keySet());
        for (Map.Entry<String, EngineOutput.GroupScore> e : a.getGroupTotals().entrySet()) {
            EngineOutput.GroupScore x = e.getValue();
            EngineOutput.GroupScore y = b.getGroupTotals().get(e.getKey());
            String p = "group[" + e.getKey() + "].";
            assertBdNullSafe(p + "raw", x.getRaw(), y.getRaw());
            assertBdNullSafe(p + "score", x.getScore(), y.getScore());
            assertBdNullSafe(p + "maxscore", x.getMaxscore(), y.getMaxscore());
            assertBdNullSafe(p + "initscore", x.getInitscore(), y.getInitscore());
            assertBdNullSafe(p + "plusDelta", x.getPlusDelta(), y.getPlusDelta());
            assertBdNullSafe(p + "minusDelta", x.getMinusDelta(), y.getMinusDelta());
            assertEqualsMsg(p + "settoMarked", x.isSettoMarked(), y.isSettoMarked());
            assertEqualsMsg(p + "vetoMark", x.isVetoMark(), y.isVetoMark());
        }

        assertEqualsMsg("unitScores 键集", a.getUnitScores().keySet(), b.getUnitScores().keySet());
        for (Map.Entry<String, EngineOutput.UnitScore> e : a.getUnitScores().entrySet()) {
            EngineOutput.UnitScore x = e.getValue();
            EngineOutput.UnitScore y = b.getUnitScores().get(e.getKey());
            String p = "unit[" + e.getKey() + "].";
            assertBdNullSafe(p + "score", x.getScore(), y.getScore());
            assertEqualsMsg(p + "voterCount", x.getVoterCount(), y.getVoterCount());
            assertEqualsMsg(p + "trimmedFallback", x.isTrimmedFallback(), y.isTrimmedFallback());
            assertEqualsMsg(p + "pendingReason", x.getPendingReason(), y.getPendingReason());
        }

        assertVetoFlags(a, b);
        assertItemScores(a, b);
        assertTicketScores(a, b);
        assertWarnings(a, b);
    }

    private static void assertVetoFlags(EngineOutput a, EngineOutput b) {
        List<EngineOutput.VetoFlag> x = a.getVetoFlags();
        List<EngineOutput.VetoFlag> y = b.getVetoFlags();
        assertEqualsMsg("vetoFlags 条数", x.size(), y.size());
        for (int i = 0; i < x.size(); i++) {
            String p = "veto[" + i + "].";
            assertEqualsMsg(p + "gitemId", x.get(i).getGitemId(), y.get(i).getGitemId());
            assertEqualsMsg(p + "scopeGrpkey", x.get(i).getScopeGrpkey(), y.get(i).getScopeGrpkey());
            assertEqualsMsg(p + "triggerDesc", x.get(i).getTriggerDesc(), y.get(i).getTriggerDesc());
            assertEqualsMsg(p + "reviewOnly", x.get(i).isReviewOnly(), y.get(i).isReviewOnly());
            assertEqualsMsg(p + "vetoMark", x.get(i).isVetoMark(), y.get(i).isVetoMark());
            assertEqualsMsg(p + "op", x.get(i).getOp(), y.get(i).getOp());
            assertBdNullSafe(p + "actionValue", x.get(i).getActionValue(), y.get(i).getActionValue());
            assertBdNullSafe(p + "actionValueRaw", x.get(i).getActionValueRaw(), y.get(i).getActionValueRaw());
        }
    }

    private static void assertItemScores(EngineOutput a, EngineOutput b) {
        List<EngineOutput.ItemScoreDetail> x = a.getItemScores();
        List<EngineOutput.ItemScoreDetail> y = b.getItemScores();
        assertEqualsMsg("itemScores 条数", x.size(), y.size());
        for (int i = 0; i < x.size(); i++) {
            String p = "item[" + i + "].";
            assertEqualsMsg(p + "groupId", x.get(i).getGroupId(), y.get(i).getGroupId());
            assertEqualsMsg(p + "unitId", x.get(i).getUnitId(), y.get(i).getUnitId());
            assertEqualsMsg(p + "seq", x.get(i).getSeq(), y.get(i).getSeq());
            assertEqualsMsg(p + "gitemId", x.get(i).getGitemId(), y.get(i).getGitemId());
            assertEqualsMsg(p + "indkey", x.get(i).getIndkey(), y.get(i).getIndkey());
            assertEqualsMsg(p + "dynId", x.get(i).getDynId(), y.get(i).getDynId());
            assertBdNullSafe(p + "score", x.get(i).getScore(), y.get(i).getScore());
        }
    }

    private static void assertTicketScores(EngineOutput a, EngineOutput b) {
        List<EngineOutput.TicketScoreDetail> x = a.getTicketScores();
        List<EngineOutput.TicketScoreDetail> y = b.getTicketScores();
        assertEqualsMsg("ticketScores 条数", x.size(), y.size());
        for (int i = 0; i < x.size(); i++) {
            String p = "ticket[" + i + "].";
            assertEqualsMsg(p + "unitId", x.get(i).getUnitId(), y.get(i).getUnitId());
            assertEqualsMsg(p + "seq", x.get(i).getSeq(), y.get(i).getSeq());
            //匿名单元 raterKey 双 null 是专门的对照点，null 安全相等
            assertEqualsMsg(p + "raterKey", x.get(i).getRaterKey(), y.get(i).getRaterKey());
            assertBdNullSafe(p + "score", x.get(i).getScore(), y.get(i).getScore());
        }
    }

    /** warnings 只比 code 有序列表与条数（message 含动态上下文，不逐字比） */
    private static void assertWarnings(EngineOutput a, EngineOutput b) {
        List<String> xa = a.getWarnings().stream().map(EngineOutput.Warning::getCode).toList();
        List<String> xb = b.getWarnings().stream().map(EngineOutput.Warning::getCode).toList();
        assertEqualsMsg("warnings code 序列", xa, xb);
    }

    private static void assertEqualsMsg(String field, Object x, Object y) {
        if (!java.util.Objects.equals(x, y)) {
            throw new AssertionError("双源字段[" + field + "]不一致：试算源=" + x + "，正式源=" + y);
        }
    }

    /** BigDecimal 数值比较（标度差异不视为不等），双 null 视为相等 */
    public static void assertBdNullSafe(String field, BigDecimal x, BigDecimal y) {
        if (x == null || y == null) {
            assertEqualsMsg(field, x, y);
            return;
        }
        if (x.compareTo(y) != 0) {
            throw new AssertionError("双源数值字段[" + field + "]不一致：试算源=" + x + "，正式源=" + y);
        }
    }

    /*--------------------------------- 规范模型与组件 builder ---------------------------------*/

    /** 一张规范票：被评人 objkey + 匿名标记 + RawTicket（raterKey 存真实登录名，匿名在出源时置空） */
    public record CanonVote(String objkey, boolean anonymous, RawTicket ticket) {
    }

    /** 一次求值结果：引擎输出 + 规范化丢弃票（残票断言用） */
    public record EvalOutcome(EngineOutput output, List<EngineInput.DroppedTicket> dropped) {
    }

    public static String sheetIdOf(String objkey) {
        return OBJ.equals(objkey) ? SHEET : "g-sheet-" + objkey;
    }

    public static Scheme.Group rootGroup(String id, String childaggr) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey("g001");
        g.setName("总分");
        g.setGrouptype("1");
        g.setParentId(null);
        g.setWeight(new BigDecimal("100"));
        g.setChildaggr(childaggr);
        return g;
    }

    public static Scheme.Group evalGroup(String id, String key, String parentId, String childaggr) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey(key);
        g.setName(key);
        g.setGrouptype("2");
        g.setParentId(parentId);
        g.setWeight(new BigDecimal("100"));
        g.setChildaggr(childaggr);
        return g;
    }

    public static Scheme.Unit unit(String id, String groupId, String unitkey) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId(id);
        u.setGroupId(groupId);
        u.setUnitkey(unitkey);
        u.setName(unitkey);
        u.setWeight(new BigDecimal("100"));
        u.setUnitaggr("avg");
        u.setSkipped(false);
        u.setEvaltype("1");
        u.setFailsafe("1");
        u.setAnonymous("0");
        return u;
    }

    public static Scheme.ValueDef num(String key, String name) {
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("3");
        v.setAssist(false);
        v.setScale(2);
        return v;
    }

    public static Scheme.Gitem gitem(String id, String groupId, String indkey, String dynamicadd,
                                     List<Scheme.ValueDef> values) {
        Scheme.Gitem g = new Scheme.Gitem();
        g.setId(id);
        g.setGroupId(groupId);
        g.setIndkey(indkey);
        g.setIndname(indkey);
        g.setWeight(new BigDecimal("100"));
        g.setDynamicadd(dynamicadd);
        g.setValues(values);
        Scheme.Indicator ind = new Scheme.Indicator();
        ind.setIndid("ind_" + id);
        ind.setIndkey(indkey);
        g.setIndicator(ind);
        return g;
    }

    public static RawTicket.RawRow noneRow(Map<String, Object> values) {
        RawTicket.RawRow r = new RawTicket.RawRow();
        r.setDynId(STATIC_DYN);
        r.setValues(new LinkedHashMap<>(values));
        return r;
    }

    public static RawTicket.RawRow dynRow(String dynId, Map<String, Object> values) {
        RawTicket.RawRow r = new RawTicket.RawRow();
        r.setDynId(dynId);
        r.setValues(new LinkedHashMap<>(values));
        return r;
    }

    public static RawTicket.RawItem item(String gitemId, String indkey, RawTicket.RawRow... rows) {
        RawTicket.RawItem it = new RawTicket.RawItem();
        it.setGitemId(gitemId);
        it.setIndkey(indkey);
        it.setRows(List.of(rows));
        return it;
    }

    public static RawTicket ticket(String groupId, String unitId, String raterKey,
                                   RawTicket.RawItem... items) {
        RawTicket t = new RawTicket();
        t.setGroupId(groupId);
        t.setUnitId(unitId);
        t.setRaterKey(raterKey);
        t.setItems(List.of(items));
        return t;
    }

    public static CanonVote vote(String objkey, boolean anonymous, RawTicket ticket) {
        return new CanonVote(objkey, anonymous, ticket);
    }

    public static Map<String, Object> vals(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    public static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
