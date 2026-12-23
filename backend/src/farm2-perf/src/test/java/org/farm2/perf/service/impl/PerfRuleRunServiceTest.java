package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfR4Constants;
import org.farm2.perf.dao.PerfRrunDao;
import org.farm2.perf.dao.PerfRuleHistoryMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfRrun;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.rrun.PerfRuleRunPage;
import org.farm2.perf.dto.rrun.PerfRuleRunView;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DuplicateKeyException;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 结果规则求值编排单测（P5-R4b）。纯判定边界在 PerfRuleHistoryEvaluatorTest，
 * 本类钉 Service 的快照解析、历史重组接线、rrun 幂等落库、参与口径与白名单转换。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfRuleRunServiceTest {

    @Mock PerfRuleHistoryMapper historyMapper;
    @Mock PerfRrunDao rrunDao;
    @Mock PerfSheetDao sheetDao;
    @Mock ConfSnapshotParser snapshotParser;

    private PerfRuleRunService service;

    @BeforeEach
    void setUp() {
        service = new PerfRuleRunService(historyMapper, rrunDao, sheetDao, snapshotParser);
    }

    private ConfSnapshot snapshotWith(ConfSnapshot.ResultRule... rules) {
        ConfSnapshot snapshot = new ConfSnapshot();
        ConfSnapshot.Project project = new ConfSnapshot.Project();
        project.setNoGrade(false);
        snapshot.setProject(project);
        snapshot.setRrules(rules.length == 0 ? List.of() : Arrays.asList(rules));
        return snapshot;
    }

    private ConfSnapshot.ResultRule rule(String grade, String triggerType, Integer n) {
        ConfSnapshot.ResultRule r = new ConfSnapshot.ResultRule();
        r.setId("rule-1");
        r.setGrade(grade);
        r.setTriggerType(triggerType);
        r.setTrigNum(n);
        r.setActionType("PERF_RESULT.HONOR");
        r.setParasJson("{\"k\":\"v\"}");
        return r;
    }

    private PerfCycle cycle() {
        PerfCycle c = new PerfCycle();
        c.setId("c1");
        c.setName("2026Q1");
        c.setState("1");
        c.setCstate("7");
        c.setProjectid("p1");
        c.setEnddate("20260331");
        c.setPublishtime("20260405120000");
        return c;
    }

    private PerfSheet sheet(String sstate, String exemptType, String grade, String resultJson) {
        PerfSheet s = new PerfSheet();
        s.setId("s1");
        s.setCycleid("c1");
        s.setState("1");
        s.setSstate(sstate);
        s.setExempttype(exemptType);
        s.setGrade(grade);
        s.setObjkey("u1");
        s.setObjname("张三");
        s.setResultjson(resultJson);
        return s;
    }

    @Test
    void generate_noRules_returnsZeroWithoutHistoryQuery() {
        when(snapshotParser.parse(any())).thenReturn(snapshotWith());
        assertEquals(0, service.generateForCycle(cycle()));
        verify(historyMapper, never()).listHistoryRows(anyString(), anyString(), anyString(), anyString());
        verify(rrunDao, never()).insert(any());
    }

    @Test
    void generate_noGradeProject_skipped() {
        ConfSnapshot snapshot = snapshotWith(rule("A", "1", null));
        snapshot.getProject().setNoGrade(true);
        when(snapshotParser.parse(any())).thenReturn(snapshot);
        assertEquals(0, service.generateForCycle(cycle()));
        verify(rrunDao, never()).insert(any());
    }

    @Test
    void generate_emptySheets_returnsZero() {
        when(snapshotParser.parse(any())).thenReturn(snapshotWith(rule("A", "1", null)));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of());
        assertEquals(0, service.generateForCycle(cycle()));
        verify(rrunDao, never()).insert(any());
    }

    @Test
    void generate_currentGradeHit_insertsPendingRrun() {
        when(snapshotParser.parse(any())).thenReturn(snapshotWith(rule("A", "1", null)));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("7", "0", "A", null)));
        when(historyMapper.listHistoryRows(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        when(rrunDao.findByExecKey(anyString())).thenReturn(null);

        int created = service.generateForCycle(cycle());

        assertEquals(1, created);
        ArgumentCaptor<PerfRrun> cap = ArgumentCaptor.forClass(PerfRrun.class);
        verify(rrunDao).insert(cap.capture());
        PerfRrun run = cap.getValue();
        assertEquals(PerfR4Constants.RSTATE_PENDING, run.getRstate());
        assertEquals(Integer.valueOf(0), run.getAttempts());
        assertEquals("rule-1:c1:s1", run.getExeckey());
        assertEquals("PERF_RESULT.HONOR", run.getActiontype());
        assertEquals("rule-1", run.getRuleid());
        assertEquals("c1", run.getCycleid());
        assertEquals("s1", run.getSheetid());
        assertEquals("{\"k\":\"v\"}", run.getParasjson());
        assertTrue(run.getMatchjson().contains("CURRENT"));
        assertEquals("1", run.getState());
    }

    @Test
    void generate_existingExecKey_skipsInsertIdempotently() {
        when(snapshotParser.parse(any())).thenReturn(snapshotWith(rule("A", "1", null)));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("7", "0", "A", null)));
        when(historyMapper.listHistoryRows(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        when(rrunDao.findByExecKey(anyString())).thenReturn(new PerfRrun());

        assertEquals(0, service.generateForCycle(cycle()));
        verify(rrunDao, never()).insert(any());
    }

    @Test
    void generate_duplicateKeyException_treatedAsIdempotentSkip() {
        when(snapshotParser.parse(any())).thenReturn(snapshotWith(rule("A", "1", null)));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("7", "0", "A", null)));
        when(historyMapper.listHistoryRows(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        when(rrunDao.findByExecKey(anyString())).thenReturn(null);
        org.mockito.Mockito.doThrow(new DuplicateKeyException("uk"))
                .when(rrunDao).insert(any(PerfRrun.class));

        assertEquals(0, service.generateForCycle(cycle()));
    }

    @Test
    void generate_resignedNormalSheet_notParticipant_noHit() {
        //正常表 SSTATE=7 但 RESULTJSON.resigned=true，不算有效参与，当次规则不命中
        String resignedJson = "{\"resigned\":true,\"expectedResult\":true}";
        when(snapshotParser.parse(any())).thenReturn(snapshotWith(rule("A", "1", null)));
        when(sheetDao.listByCycle("c1"))
                .thenReturn(List.of(sheet("7", "0", "A", resignedJson)));
        when(historyMapper.listHistoryRows(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());

        assertEquals(0, service.generateForCycle(cycle()));
        verify(rrunDao, never()).insert(any());
    }

    @Test
    void generate_specialExemptSheet_hitsExemptRule() {
        //特殊处理表 SSTATE=9 + EXEMPT 规则命中
        when(snapshotParser.parse(any()))
                .thenReturn(snapshotWith(rule(org.farm2.perf.utils.PerfRruleUtils.EXEMPT, "1", null)));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("9", "1", null, null)));
        when(historyMapper.listHistoryRows(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        when(rrunDao.findByExecKey(anyString())).thenReturn(null);

        assertEquals(1, service.generateForCycle(cycle()));
        verify(rrunDao).insert(any(PerfRrun.class));
    }

    @Test
    void generate_historyGapBreaksContinuousButCumulativeStillHits() {
        //两条不同 ID 的规则：rule-c 连续 2 次、rule-s 累计 2 次
        ConfSnapshot.ResultRule continuous = rule("A", "2", 2);
        continuous.setId("rule-c");
        ConfSnapshot.ResultRule cumulative = rule("A", "3", 2);
        cumulative.setId("rule-s");
        when(snapshotParser.parse(any())).thenReturn(snapshotWith(continuous, cumulative));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("7", "0", "A", null)));
        //时序（早→晚）：hc1=A 参与（最早）→ hc2=空档（中间，OBJKEY null）→ 当前 c1=A（末尾）
        Map<String, Object> hit = new LinkedHashMap<>();
        hit.put("CYCLEID", "hc1");
        hit.put("CYCLENAME", "2025Q3");
        hit.put("ENDDATE", "20250930");
        hit.put("PUBLISHTIME", "20251005120000");
        hit.put("OBJKEY", "u1");
        hit.put("GRADE", "A");
        hit.put("EXEMPTTYPE", "0");
        hit.put("SSTATE", "7");
        Map<String, Object> gap = new LinkedHashMap<>();
        gap.put("CYCLEID", "hc2");
        gap.put("CYCLENAME", "2025Q4-空档");
        gap.put("ENDDATE", "20251231");
        gap.put("PUBLISHTIME", "20260105120000");
        gap.put("OBJKEY", null);
        when(historyMapper.listHistoryRows(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(hit, gap));
        when(rrunDao.findByExecKey(anyString())).thenReturn(null);

        int created = service.generateForCycle(cycle());

        //连续 2 次被中间空档断开（末尾 streak 仅 1）不命中；累计 2 次（历史 hc1 + 当前）命中 → 仅 1 条 rrun
        assertEquals(1, created);
        ArgumentCaptor<PerfRrun> cap = ArgumentCaptor.forClass(PerfRrun.class);
        verify(rrunDao).insert(cap.capture());
        assertEquals("rule-s", cap.getValue().getRuleid(), "只有累计规则应插入，连续规则被空档断开");
        assertEquals("rule-s:c1:s1", cap.getValue().getExeckey());
    }

    @Test
    void queryRuns_mapsJoinedRowsToWhiteListView() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", "run1");
        row.put("CYCLEID", "c1");
        row.put("CYCLENAME", "2026Q1");
        row.put("SHEETID", "s1");
        row.put("OBJNAME", "张三");
        row.put("ORGNAME", "研发部");
        row.put("RULEID", "rule-1");
        row.put("EXECKEY", "rule-1:c1:s1");
        row.put("ACTIONTYPE", "PERF_RESULT.HONOR");
        row.put("RSTATE", "2");
        row.put("ATTEMPTS", 3L);
        row.put("MATCHJSON", "{\"triggerType\":\"CURRENT\"}");
        row.put("PARASJSON", "{\"k\":\"v\"}");
        row.put("CLAIMTIME", "20260405120000");
        row.put("EMITTIME", "20260405120100");
        row.put("LASTERROR", null);
        row.put("CTIME", "20260405120000");
        when(rrunDao.queryRuns(any(DataQuery.class)))
                .thenReturn(new DataResult(List.of(row), 1, 10, 1));

        PerfRuleRunPage page = service.queryRuns(DataQuery.getInstance());

        assertEquals(1, page.getTotalSize());
        PerfRuleRunView v = page.getRows().get(0);
        assertEquals("run1", v.getId());
        assertEquals("张三", v.getObjName());
        assertEquals("研发部", v.getOrgName());
        assertEquals("2026Q1", v.getCycleName());
        assertEquals("2", v.getRState());
        assertEquals(Integer.valueOf(3), v.getAttempts());
        assertEquals("PERF_RESULT.HONOR", v.getActionType());

        //白名单反射：钉死对外字段集合，防实体/internal 列泄漏
        Set<String> allowed = Set.of("id", "cycleId", "cycleName", "sheetId", "objName", "orgName",
                "ruleId", "execKey", "actionType", "rState", "attempts", "matchJson", "parasJson",
                "claimTime", "emitTime", "lastError", "ctime");
        Set<String> actual = Arrays.stream(PerfRuleRunView.class.getDeclaredFields())
                .map(java.lang.reflect.Field::getName).collect(Collectors.toSet());
        assertEquals(allowed, actual);
    }

    @Test
    void queryRuns_emptyData_returnsEmptyPage() {
        when(rrunDao.queryRuns(any(DataQuery.class)))
                .thenReturn(new DataResult(List.of(), 1, 10, 0));
        PerfRuleRunPage page = service.queryRuns(DataQuery.getInstance());
        assertTrue(page.getRows().isEmpty());
        assertFalse(page.getTotalSize() > 0);
    }
}
