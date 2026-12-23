package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.tdata.PerfTdataExtractDto;
import org.farm2.perf.dto.tdata.PerfTdataExtractResult;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F7-S4 试算模拟取数服务测试：最小 Scheme 装配、collector 结果转换、入参防御。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfTdataExtractServiceTest {

    @Mock private ExtractionValueCollector collector;
    @Mock private PerfEunitDao eunitDao;
    @Mock private PerfGitemDao gitemDao;
    @Mock private PerfIndicatorDao indicatorDao;
    @Mock private PerfIvalueDao ivalueDao;
    @Mock private org.farm2.perf.dao.PerfDataRegisterDao registerDao;

    private PerfTdataExtractService service;

    private static final String EVALREF = "{\"name\":\"ERP 推送\",\"items\":{"
            + "\"gi1\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}}}}";

    @BeforeEach
    void setUp() {
        service = new PerfTdataExtractService(collector, eunitDao, gitemDao, indicatorDao, ivalueDao, registerDao);

        PerfEunit unit = new PerfEunit();
        unit.setId("u7");
        unit.setGroupid("g4");
        unit.setEvaltype("7");
        unit.setEvalref(EVALREF);
        unit.setFailsafe("1");
        when(eunitDao.findById("u7")).thenReturn(unit);

        PerfGitem gi = new PerfGitem();
        gi.setId("gi1");
        gi.setGroupid("g4");
        gi.setIndid("ind1");
        when(gitemDao.findById("gi1")).thenReturn(gi);

        PerfIndicator indicator = new PerfIndicator();
        indicator.setId("ind1");
        indicator.setIndkey("i001");
        when(indicatorDao.findById("ind1")).thenReturn(indicator);

        PerfIvalue iv = new PerfIvalue();
        iv.setIndid("ind1");
        iv.setValuekey("value");
        iv.setName("得分");
        iv.setValuetype("3");
        when(ivalueDao.findByIndid("ind1")).thenReturn(List.of(iv));

        org.farm2.perf.domain.PerfDataRegister reg = new org.farm2.perf.domain.PerfDataRegister();
        reg.setRegname("ERP 销售数据");
        reg.setRegkey("reg_erp");
        reg.setSubjecttype("1");
        when(registerDao.listEnabledByIndAndValue("ind1", "value")).thenReturn(List.of(reg));
    }

    private PerfTdataExtractDto dto() {
        PerfTdataExtractDto d = new PerfTdataExtractDto();
        d.setUnitId("u7");
        d.setObjkey("zhangsan");
        d.setBeginDate("20260101");
        d.setEndDate("20260131");
        return d;
    }

    @Test
    void extract_mapsCollectedSlotsAndPassesDateRange() {
        when(collector.collect(any(), any(), any(), any())).thenAnswer(inv -> {
            PerfCycle cycle = inv.getArgument(0);
            PerfSheet sheet = inv.getArgument(1);
            //虚拟周期/考核表带入试算日期范围与被评人
            assertEquals("20260101", cycle.getBegindate());
            assertEquals("20260131", cycle.getEnddate());
            assertEquals("zhangsan", sheet.getObjkey());
            Scheme.Unit u = inv.getArgument(2);
            Scheme s = inv.getArgument(3);
            Scheme.Gitem gitem = s.gitemById.get("gi1");
            return new ExtractionValueCollector.CollectedUnit(u.getId(), false, List.of(),
                    List.of(new ExtractionValueCollector.Collected(gitem,
                            Map.of("value", new ExtractionValueCollector.SlotValue(
                                    new BigDecimal("30"), List.of("pv1", "pv2"))))));
        });

        PerfTdataExtractResult r = service.extract(dto());

        assertEquals("u7", r.getUnitId());
        assertEquals(1, r.getItems().size());
        PerfTdataExtractResult.Item item = r.getItems().get(0);
        assertEquals("collected", item.getState());
        assertEquals("i001", item.getIndkey());
        PerfTdataExtractResult.Slot slot = item.getSlots().get("value");
        assertEquals(new BigDecimal("30"), slot.getValue());
        assertEquals(2, slot.getSrcCount());
        assertTrue(!slot.isDefaultValue());
        //诊断回显：注册行/主体/聚合/池行数/零行策略
        PerfTdataExtractResult.SlotDiag diag = item.getDiagnostics().get("value");
        assertEquals(List.of("ERP 销售数据"), diag.getRegNames());
        assertEquals(List.of("reg_erp"), diag.getRegKeys());
        assertEquals(List.of("人"), diag.getSubjectTypes());
        assertEquals(List.of("zhangsan"), diag.getSubjectKeys());
        assertEquals("sum", diag.getAggr());
        assertEquals("block", diag.getMissing());
        assertEquals(2, diag.getPoolRowCount());
        //顶层回显取数参数
        assertEquals("zhangsan", r.getObjkey());
        assertEquals("20260101", r.getBeginDate());
        assertEquals("20260131", r.getEndDate());
    }

    @Test
    void extract_mapsBlockedOutcome() {
        when(collector.collect(any(), any(), any(), any())).thenAnswer(inv -> {
            Scheme.Unit u = inv.getArgument(2);
            Scheme s = inv.getArgument(3);
            return new ExtractionValueCollector.CollectedUnit(u.getId(), false, List.of(),
                    List.of(new ExtractionValueCollector.Blocked(s.gitemById.get("gi1"),
                            java.util.Set.of("value"))));
        });

        PerfTdataExtractResult r = service.extract(dto());

        PerfTdataExtractResult.Item item = r.getItems().get(0);
        assertEquals("blocked", item.getState());
        assertTrue(item.getSlots().isEmpty());
        //缺采也要能定位：诊断仍回填，池行数为 0
        PerfTdataExtractResult.SlotDiag diag = item.getDiagnostics().get("value");
        assertEquals(0, diag.getPoolRowCount());
        assertEquals("block", diag.getMissing());
        assertEquals(List.of("ERP 销售数据"), diag.getRegNames());
        assertEquals(List.of("zhangsan"), diag.getSubjectKeys());
    }

    @Test
    void extract_rejectsNonExtractUnit() {
        PerfEunit manual = new PerfEunit();
        manual.setId("u1");
        manual.setEvaltype("1");
        when(eunitDao.findById("u1")).thenReturn(manual);
        PerfTdataExtractDto d = dto();
        d.setUnitId("u1");

        assertThrows(RuntimeException.class, () -> service.extract(d));
    }

    @Test
    void extract_rejectsBlankSubjectAndReversedRange() {
        PerfTdataExtractDto noPerson = dto();
        noPerson.setObjkey(" ");
        assertThrows(RuntimeException.class, () -> service.extract(noPerson));

        PerfTdataExtractDto reversed = dto();
        reversed.setBeginDate("20260201");
        reversed.setEndDate("20260101");
        assertThrows(RuntimeException.class, () -> service.extract(reversed));
    }

    @Test
    void extract_passesSkipFlagThrough() {
        when(collector.collect(any(), any(), any(), any())).thenAnswer(inv -> {
            Scheme.Unit u = inv.getArgument(2);
            return new ExtractionValueCollector.CollectedUnit(u.getId(), true, List.of(), List.of());
        });

        PerfTdataExtractResult r = service.extract(dto());

        assertTrue(r.isSkipped());
        assertTrue(r.getItems().isEmpty());
        ArgumentCaptor<Scheme> schemeCaptor = ArgumentCaptor.forClass(Scheme.class);
        verify(collector).collect(any(PerfCycle.class), any(PerfSheet.class), any(), schemeCaptor.capture());
        //最小 Scheme 装配出 gitem 且值定义带 valuetype
        assertEquals("3", schemeCaptor.getValue().gitemById.get("gi1").getValues().get(0).getValuetype());
    }
}
