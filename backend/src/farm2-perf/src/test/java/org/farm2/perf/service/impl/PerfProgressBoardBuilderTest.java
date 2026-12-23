package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfDataValueMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfCycleDetailView;
import org.farm2.perf.dto.cycle.PerfCycleDetailView.BlockedDetail;
import org.farm2.perf.dto.cycle.PerfCycleDetailView.ProgressRow;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * F2a-3 进度看板组装：条件聚合列映射、应评=真人三态之和、待处理台账只取 FSTATE=1、
 * 无运行时数据的单元显 0 行（快照左连接）。F6-5 起 7 型数据提取单元同行展示四态：
 * 已采/缺采（已开窗预期−实际差异）/默认值（SRCIDS 空）/跳过（FAILTYPE=7）/定格来源失效。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfProgressBoardBuilderTest {

    @Mock PerfEtaskMapper etaskMapper;
    @Mock PerfResolveFailMapper failMapper;
    @Mock PerfSheetMapper sheetMapper;
    @Mock PerfScoreMapper scoreMapper;
    @Mock PerfDataValueMapper dataValueMapper;
    @Mock org.farm2.perf.dao.PerfSharedScoreDao sharedScoreDao;
    @InjectMocks PerfProgressBoardBuilder builder;

    @Test
    void build_maps_manual_counts_and_includes_extraction_row() {
        when(etaskMapper.statsProgressByCycle(anyString())).thenReturn(List.of(
                row("eg1", "un1", 3, 2, 0, 1),   //待评3/已交2/关闭0/跳过1
                row("eg1", "un2", 0, 0, 0, 1))); //纯占位单元
        Map<String, Object> pendingFail = new LinkedHashMap<>();
        pendingFail.put("GID", "eg1");
        pendingFail.put("UID", "un1");
        pendingFail.put("FS", "1");
        pendingFail.put("CNT", 2);
        Map<String, Object> skippedFail = new LinkedHashMap<>();
        skippedFail.put("GID", "eg1");
        skippedFail.put("UID", "un1");
        skippedFail.put("FS", "3");
        skippedFail.put("CNT", 9);
        when(failMapper.statsByUnit(anyString())).thenReturn(List.of(pendingFail, skippedFail));

        List<ProgressRow> rows = builder.build(snapshot(), "cy1");

        //un1/un2/un7 三行：F6-5 起 7 型不再被排除
        assertEquals(3, rows.size());
        ProgressRow un1 = rows.get(0);
        assertEquals("直属上级评价", un1.getUnitName());
        assertEquals(5, un1.getExpected()); //3+2+0
        assertEquals(3, un1.getPending());
        assertEquals(2, un1.getSubmitted());
        assertEquals(1, un1.getExempt());
        assertEquals(2, un1.getPendingFails()); //只计 FSTATE=1，9 条跳过不入
        ProgressRow un2 = rows.get(1);
        assertEquals(0, un2.getExpected());
        assertEquals(1, un2.getExempt());
        //7 型行存在但人工列全 0，采集态留给专用用例
        ProgressRow un7 = rows.get(2);
        assertEquals("un7", un7.getUnitId());
        assertEquals("7", un7.getEvaltype());
        assertEquals(0, un7.getExpected());
        assertEquals(0, un7.getPending());
    }

    @Test
    void build_zero_rows_when_no_runtime_data() {
        when(etaskMapper.statsProgressByCycle(anyString())).thenReturn(List.of());
        when(failMapper.statsByUnit(anyString())).thenReturn(List.of());

        List<ProgressRow> rows = builder.build(snapshot(), "cy1");

        assertEquals(3, rows.size()); //快照单元仍显 0 行（含 7 型）
        assertEquals(0, rows.get(0).getExpected());
        assertEquals(0, rows.get(0).getPendingFails());
    }

    @Test
    void build_reopenCnt_mapped_and_missing_column_defaults_zero() {
        //F3-4 D-61：待再关闭计数随统计列透传；SQL 已带 TSTATE='1' 护栏（文本归冒烟），缺列安全置 0
        Map<String, Object> withReopen = row("eg1", "un1", 1, 0, 0, 0);
        withReopen.put("REOPEN_CNT", 2);
        when(etaskMapper.statsProgressByCycle(anyString())).thenReturn(List.of(withReopen));
        when(failMapper.statsByUnit(anyString())).thenReturn(List.of());

        List<ProgressRow> rows = builder.build(snapshot(), "cy1");

        assertEquals(2, rows.get(0).getReopenCnt());
        //un2 无统计行（快照左连接缺省）→ 0
        assertEquals(0, rows.get(1).getReopenCnt());
    }

    @Test
    void build_extract_row_derives_four_states_and_stale_frozen() {
        //预期接管三指标：i001/i002/i003；两张已开窗考核表 s1(张三)/s2(王五)，一张未开窗 s3(李四)
        when(sheetMapper.listByCycle("cy1")).thenReturn(List.of(
                sheet("s1", "张三", "3"), sheet("s2", "王五", "4"), sheet("s3", "李四", "2")));
        when(scoreMapper.listSystemTicketsByCycle("cy1")).thenReturn(List.of(
                //i001：定格票且来源 pv1 已作废 → 已采 1 + 定格来源失效 1
                systemTicket("s1", "un7", "i001", "1", "pv1", "20261205090000"),
                //i002：默认值票（SRCIDS 空串），ETIME 故意最大——默认值票同为取数产物，应贡献最近取数
                systemTicket("s1", "un7", "i002", "0", "", "20261205093000"),
                //王五的 i001 正常已采
                systemTicket("s2", "un7", "i001", "0", "pv2", "20261205090230")));
        //pv1 作废（STATE=9）；pv2 有效（STATE=1）。物理删除行直接不返回=悬空，同判失效
        when(dataValueMapper.mapStatesByIds(anyList())).thenReturn(List.of(
                Map.of("ID", "pv1", "STATE", "9"),
                Map.of("ID", "pv2", "STATE", "1")));
        Map<String, Object> skipStat = new LinkedHashMap<>();
        skipStat.put("GID", "eg1");
        skipStat.put("UID", "un7");
        skipStat.put("CNT", 2);
        when(failMapper.statsExtractSkipByUnit("cy1")).thenReturn(List.of(skipStat));

        List<ProgressRow> rows = builder.build(snapshot(), "cy1");
        ProgressRow un7 = rows.stream().filter(r -> "un7".equals(r.getUnitId())).findFirst().orElseThrow();

        assertEquals(2, un7.getExtractedTickets()); //pv1/pv2 两张真实来源票
        assertEquals(1, un7.getDefvalTickets());    //i002 空 SRCIDS
        //缺采：s1 缺 i002 有票不缺、缺 i003；s2 缺 i002、i003；s3 未开窗不计 → 共 3 个票位
        assertEquals(3, un7.getBlockedTickets());
        assertEquals(3, un7.getBlockedDetails().size());
        BlockedDetail first = un7.getBlockedDetails().get(0);
        assertEquals("s1", first.getSheetId());
        assertEquals("张三", first.getSheetName());
        assertEquals("i003", first.getIndkey());
        assertEquals("指标3", first.getIndname());
        assertTrue(un7.getBlockedDetails().stream().noneMatch(d -> "s3".equals(d.getSheetId())));
        assertEquals(2, un7.getSkippedLedgers());   //FAILTYPE=7/FSTATE=3 聚合
        assertEquals(1, un7.getStaleFrozenTickets()); //定格票 pv1 来源已作废
        //最近取数=系统票 ETIME 最大值；默认值票的 09:30 最大，证明它同样参与、且 max 正确
        assertEquals("20261205093000", un7.getLastExtractTime());
        //人工列恒 0
        assertEquals(0, un7.getExpected());
        assertEquals(0, un7.getPendingFails());
    }

    @Test
    void build_extract_blocked_ignores_unopened_sheets() {
        //全部考核表未开窗（SSTATE=2）：即使一张系统票都没有，也不判缺采（还没到取数环节）
        when(sheetMapper.listByCycle("cy1")).thenReturn(List.of(sheet("s3", "李四", "2")));
        when(scoreMapper.listSystemTicketsByCycle("cy1")).thenReturn(List.of());

        List<ProgressRow> rows = builder.build(snapshot(), "cy1");
        ProgressRow un7 = rows.stream().filter(r -> "un7".equals(r.getUnitId())).findFirst().orElseThrow();

        assertEquals(0, un7.getBlockedTickets());
        assertTrue(un7.getBlockedDetails().isEmpty());
        assertEquals(0, un7.getExtractedTickets());
        assertNull(un7.getLastExtractTime()); //无系统票=从未取数，前端兜底显"待开窗取数"
    }

    @Test
    void build_includesSharedGroupWithManualCounts() {
        //F7-S3 刀6：共评组（GROUPTYPE=4）纳入看板，人工单元（EVALTYPE 1~5）走与环评同构的任务态计数
        when(etaskMapper.statsProgressByCycle(anyString())).thenReturn(List.of(
                row("sg1", "su1", 2, 1, 1, 0))); //待评2/已交1/关闭1/跳过0
        when(failMapper.statsByUnit(anyString())).thenReturn(List.of());

        List<ProgressRow> rows = builder.build(sharedSnapshot(), "cy1");

        assertEquals(1, rows.size());
        ProgressRow r = rows.get(0);
        assertEquals("sg1", r.getGroupId());
        assertEquals("民主测评共评组", r.getGroupName());
        assertEquals("su1", r.getUnitId());
        assertEquals("同事评价人", r.getUnitName());
        assertEquals(4, r.getExpected());  //2+1+1，应评=真人三态之和
        assertEquals(2, r.getPending());
        assertEquals(1, r.getSubmitted());
        assertEquals(1, r.getClosed());
        assertEquals(0, r.getExempt());
        assertEquals(0, r.getPendingFails()); //共评无失败台账行，缺省 0
    }

    @Test
    void build_excludesNonEvalLikeGroups() {
        //F7-S3 刀6：只纳评价类叶组（2/4），聚合组 1、引用组 3 即便挂了单元也不出看板行
        when(etaskMapper.statsProgressByCycle(anyString())).thenReturn(List.of());
        when(failMapper.statsByUnit(anyString())).thenReturn(List.of());
        ConfSnapshot snapshot = new ConfSnapshot();
        Scheme.Group agg = new Scheme.Group();
        agg.setId("g-agg");
        agg.setName("聚合根");
        agg.setGrouptype("1");
        Scheme.Group ref = new Scheme.Group();
        ref.setId("g-ref");
        ref.setName("引用组");
        ref.setGrouptype("3");
        snapshot.setGroups(List.of(agg, ref));
        Scheme.Unit u = new Scheme.Unit();
        u.setId("u-x");
        u.setGroupId("g-agg");
        u.setName("误入单元");
        u.setEvaltype("1");
        snapshot.setUnits(List.of(u));
        snapshot.setGitems(List.of());

        List<ProgressRow> rows = builder.build(snapshot, "cy1");

        assertTrue(rows.isEmpty());
    }

    @Test
    void build_sharedExtractRow_derivesStatesFromSharedScoreModJson() {
        //F7-S4：共评组 7 型单元从 perf_shared_score 槽级痕迹现算，不查 perf_score
        when(sheetMapper.listByCycle("cy1")).thenReturn(List.of(
                sheet("s1", "张三", "3"), sheet("s2", "王五", "4")));
        when(scoreMapper.listSystemTicketsByCycle("cy1")).thenReturn(List.of());
        when(sharedScoreDao.listByCycle("cy1")).thenReturn(List.of(
                //张三 i001：系统已采（真实池行 pv1）；MODJSON 结构={valuekey:mark}
                sharedRow("s1", "sg4", "i001", "0", "2", "pv1",
                        "{\"value\":{\"unitId\":\"ux7\",\"loginname\":\"SYSTEM\",\"name\":\"系统采集\","
                                + "\"time\":\"20261204100000\",\"source\":\"system\",\"srcIds\":[\"pv1\"]}}"),
                //张三 i002：系统默认值（srcIds 空）
                sharedRow("s1", "sg4", "i002", "0", "2", "",
                        "{\"value\":{\"unitId\":\"ux7\",\"loginname\":\"SYSTEM\",\"name\":\"系统采集\","
                                + "\"time\":\"20261204090000\",\"source\":\"system\",\"srcIds\":[]}}"),
                //王五 i001：人工覆盖（系统槽被人工修正）
                sharedRow("s2", "sg4", "i001", "0", "2", "pv2",
                        "{\"value\":{\"unitId\":\"su1\",\"loginname\":\"lisi\",\"name\":\"李四\","
                                + "\"time\":\"20261204110000\",\"source\":\"manual\"}}")));
        //王五 i002 无共评行→缺采；pv1/pv2 池行均有效
        when(dataValueMapper.mapStatesByIds(anyList())).thenReturn(List.of(
                Map.of("ID", "pv1", "STATE", "1"),
                Map.of("ID", "pv2", "STATE", "1")));

        List<ProgressRow> rows = builder.build(sharedExtractSnapshot(), "cy1");
        ProgressRow ux7 = rows.stream().filter(r -> "ux7".equals(r.getUnitId())).findFirst().orElseThrow();

        assertEquals(1, ux7.getExtractedTickets());      //张三 i001
        assertEquals(1, ux7.getDefvalTickets());         //张三 i002 默认值
        assertEquals(1, ux7.getManualOverrideTickets()); //王五 i001 人工覆盖
        assertEquals(1, ux7.getBlockedTickets());        //王五 i002 缺采
        assertEquals("s2", ux7.getBlockedDetails().get(0).getSheetId());
        assertEquals("i002", ux7.getBlockedDetails().get(0).getIndkey());
        assertEquals("20261204100000", ux7.getLastExtractTime());
        //共评不写 FAILTYPE=7 台账，跳过恒 0；人工列恒 0
        assertEquals(0, ux7.getSkippedLedgers());
        assertEquals(0, ux7.getExpected());
        assertEquals(0, ux7.getStaleFrozenTickets());
    }

    @Test
    void build_sharedExtractRow_staleFrozenWhenPoolRowCancelled() {
        when(sheetMapper.listByCycle("cy1")).thenReturn(List.of(sheet("s1", "张三", "4")));
        when(scoreMapper.listSystemTicketsByCycle("cy1")).thenReturn(List.of());
        when(sharedScoreDao.listByCycle("cy1")).thenReturn(List.of(
                sharedRow("s1", "sg4", "i001", "1", "2", "pv1",
                        "{\"value\":{\"unitId\":\"ux7\",\"loginname\":\"SYSTEM\",\"name\":\"系统采集\","
                                + "\"time\":\"20261204100000\",\"source\":\"system\",\"srcIds\":[\"pv1\"]}}")));
        //定格行来源池行已作废
        when(dataValueMapper.mapStatesByIds(anyList())).thenReturn(List.of(
                Map.of("ID", "pv1", "STATE", "9")));

        List<ProgressRow> rows = builder.build(sharedExtractSnapshot(), "cy1");
        ProgressRow ux7 = rows.stream().filter(r -> "ux7".equals(r.getUnitId())).findFirst().orElseThrow();

        assertEquals(1, ux7.getStaleFrozenTickets());
        assertEquals(1, ux7.getExtractedTickets());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfSharedScore sharedRow(String sheetId, String groupId, String indkey, String frozen,
                                      String srctype, String srcids, String modjson) {
        PerfSharedScore r = new PerfSharedScore();
        r.setSheetid(sheetId);
        r.setGroupid(groupId);
        r.setIndkey(indkey);
        r.setDynid("NONE");
        r.setFrozen(frozen);
        r.setSrctype(srctype);
        r.setSrcids(srcids == null || srcids.isEmpty() ? null : srcids);
        r.setModjson(modjson);
        r.setState("1");
        return r;
    }

    /** F7-S4：共评组（4 型）+ 7 型提取单元，接管 gi1/gi2 的 value 槽 */
    private ConfSnapshot sharedExtractSnapshot() {
        ConfSnapshot snapshot = new ConfSnapshot();
        Scheme.Group g = new Scheme.Group();
        g.setId("sg4");
        g.setName("客户满意度共评组");
        g.setGrouptype("4");
        g.setSortcode(1);
        snapshot.setGroups(List.of(g));

        Scheme.Unit ux7 = new Scheme.Unit();
        ux7.setId("ux7");
        ux7.setGroupId("sg4");
        ux7.setName("满意度取数");
        ux7.setEvaltype("7");
        ux7.setSortcode(1);
        ux7.setEvalref("{\"name\":\"满意度取数\",\"items\":{"
                + "\"gi1\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}},"
                + "\"gi2\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}}}}");
        snapshot.setUnits(List.of(ux7));

        Scheme.Gitem gi1 = new Scheme.Gitem();
        gi1.setId("gi1");
        gi1.setGroupId("sg4");
        gi1.setIndid("ind-i001");
        gi1.setIndkey("i001");
        gi1.setIndname("指标1");
        Scheme.Gitem gi2 = new Scheme.Gitem();
        gi2.setId("gi2");
        gi2.setGroupId("sg4");
        gi2.setIndid("ind-i002");
        gi2.setIndkey("i002");
        gi2.setIndname("指标2");
        snapshot.setGitems(List.of(gi1, gi2));
        return snapshot;
    }

    private Map<String, Object> row(String gid, String uid, int pending, int submitted,
                                    int closed, int exempt) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("GID", gid);
        m.put("UID", uid);
        m.put("PENDING_CNT", pending);
        m.put("SUBMITTED_CNT", submitted);
        m.put("CLOSED_CNT", closed);
        m.put("EXEMPT_CNT", exempt);
        return m;
    }

    private PerfSheet sheet(String id, String objName, String sstate) {
        PerfSheet s = new PerfSheet();
        s.setId(id);
        s.setObjname(objName);
        s.setSstate(sstate);
        return s;
    }

    private PerfScore systemTicket(String sheetId, String unitId, String indkey,
                                   String frozen, String srcids, String etime) {
        PerfScore t = new PerfScore();
        t.setSheetid(sheetId);
        t.setGroupid("eg1");
        t.setUnitid(unitId);
        t.setIndkey(indkey);
        t.setFrozen(frozen);
        t.setSrcids(srcids);
        t.setEtime(etime);
        return t;
    }

    private ConfSnapshot snapshot() {
        ConfSnapshot snapshot = new ConfSnapshot();
        Scheme.Group g = new Scheme.Group();
        g.setId("eg1");
        g.setName("本职工作");
        g.setGrouptype("2");
        g.setSortcode(1);
        snapshot.setGroups(List.of(g));

        Scheme.Unit un1 = new Scheme.Unit();
        un1.setId("un1");
        un1.setGroupId("eg1");
        un1.setName("直属上级评价");
        un1.setEvaltype("2");
        un1.setSortcode(1);
        Scheme.Unit un2 = new Scheme.Unit();
        un2.setId("un2");
        un2.setGroupId("eg1");
        un2.setName("本人自评");
        un2.setEvaltype("1");
        un2.setSortcode(2);
        Scheme.Unit un7 = new Scheme.Unit();
        un7.setId("un7");
        un7.setGroupId("eg1");
        un7.setName("数据提取");
        un7.setEvaltype("7");
        un7.setSortcode(3);
        un7.setEvalref("{\"name\":\"数据提取\",\"items\":{"
                + "\"gi1\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}},"
                + "\"gi2\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}},"
                + "\"gi3\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}}}}");
        snapshot.setUnits(List.of(un1, un2, un7));

        snapshot.setGitems(List.of(gitem("gi1", "i001", "指标1"),
                gitem("gi2", "i002", "指标2"), gitem("gi3", "i003", "指标3")));
        return snapshot;
    }

    /** F7-S3 刀6：共评组（4 型）快照，单人工单元，无 7 型/挂接 */
    private ConfSnapshot sharedSnapshot() {
        ConfSnapshot snapshot = new ConfSnapshot();
        Scheme.Group g = new Scheme.Group();
        g.setId("sg1");
        g.setName("民主测评共评组");
        g.setGrouptype("4");
        g.setSortcode(1);
        snapshot.setGroups(List.of(g));

        Scheme.Unit su1 = new Scheme.Unit();
        su1.setId("su1");
        su1.setGroupId("sg1");
        su1.setName("同事评价人");
        su1.setEvaltype("2");
        su1.setSortcode(1);
        snapshot.setUnits(List.of(su1));
        snapshot.setGitems(List.of());
        return snapshot;
    }

    private Scheme.Gitem gitem(String id, String indkey, String indname) {
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId(id);
        gi.setGroupId("eg1");
        gi.setIndid("ind-" + indkey);
        gi.setIndkey(indkey);
        gi.setIndname(indname);
        return gi;
    }
}
