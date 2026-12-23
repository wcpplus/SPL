package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.constant.PerfSharedSource;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F7-S4 共评取数写入器测试：新行插入、人工槽保护、系统槽覆写、block 只撤系统槽、
 * 空行清理、定格跳过、锁序（cycle→sheet→共评行）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SharedExtractionWriterTest {

    @Mock
    private ExtractionValueCollector collector;
    @Mock
    private PerfSharedScoreDao sharedScoreDao;
    @Mock
    private PerfCycleDao cycleDao;
    @Mock
    private PerfSheetDao sheetDao;

    private SharedExtractionWriter writer;

    private PerfCycle cycle;
    private PerfSheet sheet;
    private Scheme scheme;
    private Scheme.Unit unit;
    private Scheme.Gitem gitem;

    @BeforeEach
    void setUp() {
        writer = new SharedExtractionWriter(collector, sharedScoreDao, cycleDao, sheetDao);
        cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setState("1");
        sheet = new PerfSheet();
        sheet.setId("s1");
        sheet.setState("1");
        when(cycleDao.lockById("c1")).thenReturn(cycle);
        when(sheetDao.lockById("s1")).thenReturn(sheet);

        unit = new Scheme.Unit();
        unit.setId("u7");
        unit.setGroupId("g4");
        unit.setEvaltype("7");
        gitem = new Scheme.Gitem();
        gitem.setId("gi4");
        gitem.setGroupId("g4");
        gitem.setIndid("ind4");
        gitem.setIndkey("i004");
        scheme = new Scheme();
        scheme.setGroups(List.of());
        scheme.setUnits(List.of(unit));
        scheme.setGitems(List.of(gitem));
        scheme.ensureIndexes();
    }

    private ExtractionValueCollector.SlotValue slot(Object value, String... srcIds) {
        return new ExtractionValueCollector.SlotValue(value, List.of(srcIds));
    }

    private ExtractionValueCollector.CollectedUnit collected(
            Map<String, ExtractionValueCollector.SlotValue> slots) {
        return new ExtractionValueCollector.CollectedUnit("u7", false, List.of(),
                List.of(new ExtractionValueCollector.Collected(gitem, slots)));
    }

    private ExtractionValueCollector.CollectedUnit blocked(Set<String> managedSlots) {
        return new ExtractionValueCollector.CollectedUnit("u7", false, List.of(),
                List.of(new ExtractionValueCollector.Blocked(gitem, managedSlots)));
    }

    private JSONObject mark(String source, List<String> srcIds) {
        JSONObject m = new JSONObject(new LinkedHashMap<>());
        m.put("unitId", "u7");
        m.put("loginname", "manual".equals(source) ? "lisi" : "SYSTEM");
        m.put("name", "manual".equals(source) ? "李四" : PerfSharedSource.SYSTEM_MARK_NAME);
        m.put("time", "20261204100000");
        m.put(PerfSharedSource.MARK_SOURCE, source);
        if (srcIds != null) {
            m.put(PerfSharedSource.MARK_SRC_IDS, srcIds);
        }
        return m;
    }

    private PerfSharedScore existingRow(String valuesJson, JSONObject mod, String frozen) {
        PerfSharedScore row = new PerfSharedScore();
        row.setId("row1");
        row.setState("1");
        row.setCycleid("c1");
        row.setSheetid("s1");
        row.setGroupid("g4");
        row.setIndkey("i004");
        row.setDynid("NONE");
        row.setValuesjson(valuesJson);
        row.setModjson(mod.toJSONString());
        row.setFrozen(frozen);
        row.setSrctype(PerfSharedSource.ROW_SYSTEM);
        return row;
    }

    @Test
    void newRowInsertedWithSystemMarkAndRowSource2() {
        when(sharedScoreDao.lockByBiz("s1", "g4", "i004", "NONE")).thenReturn(null);
        when(collector.collect(cycle, sheet, unit, scheme)).thenReturn(collected(
                Map.of("v1", slot(new BigDecimal("85"), "pv1", "pv2"))));

        SharedExtractionWriter.SharedExtractResult r = writer.write(cycle, sheet, unit, scheme);

        assertTrue(r.touched());
        assertEquals(1, r.writtenSlots());
        ArgumentCaptor<PerfSharedScore> captor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).insertRow(captor.capture());
        PerfSharedScore row = captor.getValue();
        assertEquals("g4", row.getGroupid());
        assertEquals("i004", row.getIndkey());
        assertEquals("NONE", row.getDynid());
        assertEquals(PerfSharedSource.ROW_SYSTEM, row.getSrctype());
        assertEquals("pv1,pv2", row.getSrcids());
        assertEquals(new BigDecimal("85"), JSON.parseObject(row.getValuesjson()).getBigDecimal("v1"));
        JSONObject mod = JSON.parseObject(row.getModjson());
        assertEquals(PerfSharedSource.SYSTEM,
                mod.getJSONObject("v1").getString(PerfSharedSource.MARK_SOURCE));
        assertEquals("u7", mod.getJSONObject("v1").getString("unitId"));
    }

    @Test
    void autoRefreshOverwritesSystemSlotButKeepsManualSlot() {
        //现存行：v1 系统槽（旧值 80）、v2 人工槽（90）
        JSONObject mod = new JSONObject(new LinkedHashMap<>());
        mod.put("v1", mark(PerfSharedSource.SYSTEM, List.of("old")));
        mod.put("v2", mark(PerfSharedSource.MANUAL, null));
        when(sharedScoreDao.lockByBiz("s1", "g4", "i004", "NONE"))
                .thenReturn(existingRow("{\"v1\":80,\"v2\":90}", mod, "0"));
        when(sharedScoreDao.updateSystemRow(any())).thenReturn(1);
        //本轮系统只接管 v1，给出新值 88
        when(collector.collect(cycle, sheet, unit, scheme)).thenReturn(collected(
                Map.of("v1", slot(new BigDecimal("88"), "pv9"))));

        SharedExtractionWriter.SharedExtractResult r = writer.write(cycle, sheet, unit, scheme);

        assertEquals(1, r.writtenSlots());
        ArgumentCaptor<PerfSharedScore> captor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).updateSystemRow(captor.capture());
        PerfSharedScore row = captor.getValue();
        JSONObject values = JSON.parseObject(row.getValuesjson());
        assertEquals(new BigDecimal("88"), values.getBigDecimal("v1"));
        //人工槽原样保留
        assertEquals(new BigDecimal("90"), values.getBigDecimal("v2"));
        JSONObject newMod = JSON.parseObject(row.getModjson());
        assertEquals(PerfSharedSource.MANUAL, newMod.getJSONObject("v2").getString(PerfSharedSource.MARK_SOURCE));
        //行内仍有系统槽，行级来源保持 2
        assertEquals(PerfSharedSource.ROW_SYSTEM, row.getSrctype());
        assertEquals("pv9", row.getSrcids());
    }

    @Test
    void manualCorrectedSlotIsProtectedFromAutoRefresh() {
        //v1 已被人工修正（source=manual），本轮系统值不得覆盖
        JSONObject mod = new JSONObject(new LinkedHashMap<>());
        mod.put("v1", mark(PerfSharedSource.MANUAL, null));
        when(sharedScoreDao.lockByBiz("s1", "g4", "i004", "NONE"))
                .thenReturn(existingRow("{\"v1\":90}", mod, "0"));
        when(collector.collect(cycle, sheet, unit, scheme)).thenReturn(collected(
                Map.of("v1", slot(new BigDecimal("70"), "pv1"))));

        SharedExtractionWriter.SharedExtractResult r = writer.write(cycle, sheet, unit, scheme);

        assertEquals(1, r.manualProtected());
        assertEquals(0, r.writtenSlots());
        //无槽变更：不插不更
        verify(sharedScoreDao, never()).insertRow(any());
        verify(sharedScoreDao, never()).updateSystemRow(any());
        assertFalse(r.touched());
    }

    @Test
    void blockOnlyRetractsSystemSlotsAndKeepsManualOnes() {
        //现存行：v1 系统槽、v2 人工槽；block 接管两槽，只应撤 v1
        JSONObject mod = new JSONObject(new LinkedHashMap<>());
        mod.put("v1", mark(PerfSharedSource.SYSTEM, List.of("pv1")));
        mod.put("v2", mark(PerfSharedSource.MANUAL, null));
        when(sharedScoreDao.lockByBiz("s1", "g4", "i004", "NONE"))
                .thenReturn(existingRow("{\"v1\":80,\"v2\":90}", mod, "0"));
        when(sharedScoreDao.updateSystemRow(any())).thenReturn(1);
        when(collector.collect(cycle, sheet, unit, scheme))
                .thenReturn(blocked(Set.of("v1", "v2")));

        SharedExtractionWriter.SharedExtractResult r = writer.write(cycle, sheet, unit, scheme);

        assertEquals(1, r.retractedSlots());
        assertEquals(1, r.blockedGitems());
        ArgumentCaptor<PerfSharedScore> captor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).updateSystemRow(captor.capture());
        PerfSharedScore row = captor.getValue();
        JSONObject values = JSON.parseObject(row.getValuesjson());
        assertFalse(values.containsKey("v1"));
        assertEquals(new BigDecimal("90"), values.getBigDecimal("v2"));
        //系统槽撤尽，行级来源降级为纯人工
        assertEquals(PerfSharedSource.ROW_MANUAL, row.getSrctype());
        assertTrue(row.getSrcids() == null || row.getSrcids().isBlank());
    }

    @Test
    void blockRetractingLastSlotDeletesEmptyRow() {
        JSONObject mod = new JSONObject(new LinkedHashMap<>());
        mod.put("v1", mark(PerfSharedSource.SYSTEM, List.of("pv1")));
        when(sharedScoreDao.lockByBiz("s1", "g4", "i004", "NONE"))
                .thenReturn(existingRow("{\"v1\":80}", mod, "0"));
        when(collector.collect(cycle, sheet, unit, scheme))
                .thenReturn(blocked(Set.of("v1")));

        SharedExtractionWriter.SharedExtractResult r = writer.write(cycle, sheet, unit, scheme);

        assertTrue(r.touched());
        verify(sharedScoreDao).deleteStaticRowIfNotFrozen("s1", "g4", "i004");
        verify(sharedScoreDao, never()).updateSystemRow(any());
    }

    @Test
    void frozenRowSkipsWholeGitem() {
        when(sharedScoreDao.lockByBiz("s1", "g4", "i004", "NONE"))
                .thenReturn(existingRow("{\"v1\":80}", mark(PerfSharedSource.SYSTEM, List.of("pv1")), "1"));
        when(collector.collect(cycle, sheet, unit, scheme)).thenReturn(collected(
                Map.of("v1", slot(new BigDecimal("88"), "pv9"))));

        SharedExtractionWriter.SharedExtractResult r = writer.write(cycle, sheet, unit, scheme);

        assertEquals(1, r.frozenSkipped());
        assertFalse(r.touched());
        verify(sharedScoreDao, never()).insertRow(any());
        verify(sharedScoreDao, never()).updateSystemRow(any());
    }

    @Test
    void lockOrderIsCycleThenSheetThenSharedRow() {
        when(sharedScoreDao.lockByBiz("s1", "g4", "i004", "NONE")).thenReturn(null);
        when(collector.collect(cycle, sheet, unit, scheme)).thenReturn(collected(
                Map.of("v1", slot(new BigDecimal("85"), "pv1"))));

        writer.write(cycle, sheet, unit, scheme);

        InOrder inOrder = inOrder(cycleDao, sheetDao, sharedScoreDao);
        inOrder.verify(cycleDao).lockById("c1");
        inOrder.verify(sheetDao).lockById("s1");
        inOrder.verify(sharedScoreDao).lockByBiz("s1", "g4", "i004", "NONE");
    }

    @Test
    void skippedOutcomeDefensivelyTreatedAsBlocked() {
        //定义层已禁共评 skip；运行期防御：skipped 单元按全 block 撤系统槽
        JSONObject mod = new JSONObject(new LinkedHashMap<>());
        mod.put("v1", mark(PerfSharedSource.SYSTEM, List.of("pv1")));
        when(sharedScoreDao.lockByBiz("s1", "g4", "i004", "NONE"))
                .thenReturn(existingRow("{\"v1\":80}", mod, "0"));
        when(collector.collect(cycle, sheet, unit, scheme)).thenReturn(
                new ExtractionValueCollector.CollectedUnit("u7", true, List.of(), List.of()));
        //skip 防御需要从 EVALREF 解析接管槽
        unit.setEvalref("{\"name\":\"x\",\"items\":{\"gi4\":{\"values\":{\"v1\":"
                + "{\"aggr\":\"sum\",\"missing\":\"skip\",\"defval\":null}}}}}");

        SharedExtractionWriter.SharedExtractResult r = writer.write(cycle, sheet, unit, scheme);

        assertEquals(1, r.retractedSlots());
        verify(sharedScoreDao).deleteStaticRowIfNotFrozen("s1", "g4", "i004");
    }
}
