package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.dao.PerfScoreDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfDataValue;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F6-4 取数器测试（Mockito）：三主体解析、机构上溯、空值三策、A10 选项直取、
 * 多指标票粒度、skip 单元级原子性、系统票字段口径。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ExtractionResolverTest {

    @Mock
    private PerfDataRegisterDao registerDao;
    @Mock
    private PerfDataValueDao dataValueDao;
    @Mock
    private PerfScoreDao scoreDao;
    @Mock
    private LocalOrgServiceInter localOrgService;

    private ExtractionResolver resolver;

    private PerfCycle cycle;
    private PerfSheet sheet;

    @BeforeEach
    void setUp() {
        resolver = new ExtractionResolver(registerDao, dataValueDao, scoreDao, localOrgService);
        cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setBegindate("20260101");
        cycle.setEnddate("20260131");
        sheet = new PerfSheet();
        sheet.setId("s1");
        sheet.setObjkey("zhangsan");
        sheet.setOrgid("org1");
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfDataRegister register(String id, String subjectType, String valueType) {
        PerfDataRegister r = new PerfDataRegister();
        r.setId(id);
        r.setIndid("ind1");
        r.setValuekey("value");
        r.setSubjecttype(subjectType);
        r.setValuetype(valueType);
        r.setScale(2);
        if ("3".equals(valueType)) {
            r.setMinval(BigDecimal.ZERO);
            r.setMaxval(new BigDecimal("100"));
        } else {
            r.setOptionsjson("[{\"label\":\"满意\",\"value\":\"opt_a\",\"score\":100},"
                    + "{\"label\":\"一般\",\"value\":\"opt_b\",\"score\":60}]");
        }
        return r;
    }

    private PerfDataValue numRow(String id, String val) {
        PerfDataValue v = new PerfDataValue();
        v.setId(id);
        v.setRegisterid("r1");
        v.setNumval(new BigDecimal(val));
        v.setOptval(null);
        v.setOccurdate("20260110");
        v.setReceivetime("20260110100000");
        return v;
    }

    private PerfDataValue optRow(String id, String opt, String receive) {
        PerfDataValue v = new PerfDataValue();
        v.setId(id);
        v.setRegisterid("r1");
        v.setOptval(opt);
        v.setOccurdate("20260110");
        v.setReceivetime(receive);
        return v;
    }

    private Scheme schemeWith(String gitemId, String indkey) {
        Scheme scheme = new Scheme();
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId(gitemId);
        gitem.setIndid("ind1");
        gitem.setIndkey(indkey);
        gitem.setGroupId("g1");
        Scheme.ValueDef vd = new Scheme.ValueDef();
        vd.setValuekey("value");
        vd.setValuetype("3");
        gitem.setValues(List.of(vd));
        scheme.setGitems(List.of(gitem));
        scheme.ensureIndexes();
        return scheme;
    }

    private Scheme.Unit unit(String evalref) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId("unit1");
        u.setGroupId("g1");
        u.setEvaltype("7");
        u.setEvalref(evalref);
        u.setFailsafe("1");
        return u;
    }

    /** 单 gitem 单值 v3 配置（JSONObject 装配防引号损坏；先过归一化贴近真实存储形态） */
    private String evalRef(String aggr, String missing, Object defval) {
        com.alibaba.fastjson2.JSONObject conf =
                new com.alibaba.fastjson2.JSONObject(new java.util.LinkedHashMap<>());
        if (aggr.startsWith("{")) {
            conf.put("aggr", JSON.parse(aggr));
        } else {
            conf.put("aggr", aggr);
        }
        conf.put("missing", missing);
        conf.put("defval", defval);
        com.alibaba.fastjson2.JSONObject values =
                new com.alibaba.fastjson2.JSONObject(new java.util.LinkedHashMap<>());
        values.put("value", conf);
        com.alibaba.fastjson2.JSONObject entry =
                new com.alibaba.fastjson2.JSONObject(new java.util.LinkedHashMap<>());
        entry.put("values", values);
        com.alibaba.fastjson2.JSONObject items =
                new com.alibaba.fastjson2.JSONObject(new java.util.LinkedHashMap<>());
        items.put("gi1", entry);
        com.alibaba.fastjson2.JSONObject doc =
                new com.alibaba.fastjson2.JSONObject(new java.util.LinkedHashMap<>());
        doc.put("name", "ERP 推送");
        doc.put("items", items);
        return PerfEvalRefUtils.normalize(doc.toJSONString(), "7");
    }

    /*--------------------------------- 主体解析 ---------------------------------*/

    @Test
    void personSubjectWritesSystemTicket() {
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "3")));
        when(dataValueDao.listForExtract(eq("r1"), eq("zhangsan"), anyString(), anyString()))
                .thenReturn(List.of(numRow("pv1", "10"), numRow("pv2", "20")));

        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(evalRef("sum", "block", null)), schemeWith("gi1", "i001"));

        assertFalse(result.skipped());
        assertEquals(1, result.tickets().size());
        ArgumentCaptor<PerfScore> captor = ArgumentCaptor.forClass(PerfScore.class);
        verify(scoreDao).upsertSystemRow(captor.capture());
        PerfScore ticket = captor.getValue();
        assertEquals("NONE", ticket.getRaterkey());
        assertEquals("NONE", ticket.getDynid());
        assertEquals("1", ticket.getSubmitted());
        assertEquals("0", ticket.getFrozen());
        assertEquals("i001", ticket.getIndkey());
        assertEquals("pv1,pv2", ticket.getSrcids());
        assertEquals(new BigDecimal("30"), JSON.parseObject(ticket.getValuesjson()).getBigDecimal("value"));
    }

    @Test
    void companySubjectUsesNoneKey() {
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "3", "3")));
        when(dataValueDao.listForExtract(eq("r1"), eq("NONE"), anyString(), anyString()))
                .thenReturn(List.of(numRow("pv1", "10")));

        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(evalRef("sum", "block", null)), schemeWith("gi1", "i001"));

        assertEquals(1, result.tickets().size());
        verify(dataValueDao).listForExtract("r1", "NONE", "20260101", "20260131");
    }

    @Test
    void orgTraversalSelfEmptyParentHit() {
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "2", "3")));
        LocalOrg self = new LocalOrg();
        self.setId("org1");
        self.setTreecode("root00000000000000000000000000org1");//64 字符=两段
        LocalOrg root = new LocalOrg();
        root.setId("orgRoot");
        root.setTreecode("root00000000000000000000000000root");
        //故意打乱顺序，验证 treecode 长度降序自修复
        when(localOrgService.getOrgPath("org1")).thenReturn(List.of(root, self));
        when(dataValueDao.listForExtract(eq("r1"), eq("org1"), anyString(), anyString()))
                .thenReturn(List.of());
        when(dataValueDao.listForExtract(eq("r1"), eq("orgRoot"), anyString(), anyString()))
                .thenReturn(List.of(numRow("pv9", "40")));

        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(evalRef("sum", "block", null)), schemeWith("gi1", "i001"));

        assertEquals(1, result.tickets().size());
        assertEquals("pv9", result.tickets().get(0).getSrcids());
    }

    /*--------------------------------- 空值三策 ---------------------------------*/

    @Test
    void blockPolicyWritesNoTicket() {
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "3")));
        when(dataValueDao.listForExtract(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());

        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(evalRef("sum", "block", null)), schemeWith("gi1", "i001"));

        assertTrue(result.tickets().isEmpty());
        assertFalse(result.skipped());
        verify(scoreDao, never()).upsertSystemRow(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void defvalPolicyWritesTicketWithEmptySrcids() {
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "3")));
        when(dataValueDao.listForExtract(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());

        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(evalRef("avg", "defval", 50)), schemeWith("gi1", "i001"));

        assertEquals(1, result.tickets().size());
        PerfScore ticket = result.tickets().get(0);
        assertEquals(new BigDecimal("50"), JSON.parseObject(ticket.getValuesjson()).getBigDecimal("value"));
        assertEquals("", ticket.getSrcids());
    }

    @Test
    void skipPolicyRegistersFailType7AndWritesNothing() {
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "3")));
        when(dataValueDao.listForExtract(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());

        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(evalRef("sum", "skip", null)), schemeWith("gi1", "i001"));

        assertTrue(result.skipped());
        assertEquals(1, result.skipFails().size());
        PerfResolveFail fail = result.skipFails().get(0);
        assertEquals("7", fail.getFailtype());
        assertEquals("3", fail.getFstate());
        assertEquals("SYSTEM", fail.getHandlerkey());
        assertEquals("unit1", fail.getUnitid());
        verify(scoreDao, never()).upsertSystemRow(org.mockito.ArgumentMatchers.any());
    }

    /*--------------------------------- 选项 A10 与多指标 ---------------------------------*/

    @Test
    void optionLastPicksLatestByTime() {
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "11")));
        List<PerfDataValue> rows = List.of(
                optRow("pv1", "opt_a", "20260110090000"),
                optRow("pv2", "opt_b", "20260110150000"));
        when(dataValueDao.listForExtract(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(rows);

        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(evalRef("last", "block", null)), schemeWith("gi1", "i001"));

        assertEquals("opt_b", JSON.parseObject(result.tickets().get(0).getValuesjson()).getString("value"));
    }

    @Test
    void multipleGitemsProduceOneTicketPerIndicator() {
        Scheme scheme = schemeWith("gi1", "i001");
        Scheme.Gitem gi2 = new Scheme.Gitem();
        gi2.setId("gi2");
        gi2.setIndid("ind2");
        gi2.setIndkey("i002");
        gi2.setGroupId("g1");
        Scheme.ValueDef vd = new Scheme.ValueDef();
        vd.setValuekey("value");
        vd.setValuetype("3");
        gi2.setValues(List.of(vd));
        scheme.setGitems(List.of(scheme.getGitems().get(0), gi2));
        //ensureIndexes 有一次性守卫，追加 gitem 后须先清索引再重建
        scheme.groupById = null;
        scheme.ensureIndexes();

        PerfDataRegister reg2 = register("r2", "1", "3");
        reg2.setIndid("ind2");
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "3")));
        when(registerDao.listEnabledByIndAndValue("ind2", "value"))
                .thenReturn(List.of(reg2));
        when(dataValueDao.listForExtract(anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(inv -> List.of(numRow(inv.getArgument(0) + "v", "10")));

        String raw = "{\"name\":\"ERP 推送\",\"items\":{"
                + "\"gi1\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}},"
                + "\"gi2\":{\"values\":{\"value\":{\"aggr\":\"avg\",\"missing\":\"block\",\"defval\":null}}}}}";
        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(PerfEvalRefUtils.normalize(raw, "7")), scheme);

        assertEquals(2, result.tickets().size());
        assertEquals(List.of("i001", "i002"),
                result.tickets().stream().map(PerfScore::getIndkey).toList());
    }

    @Test
    void skipOnLaterGitemWritesNoTicketAtAll() {
        //gi1 有数据、gi2 零行且 skip：单元级跳过原子性，gi1 的票也不得落库
        Scheme scheme = schemeWith("gi1", "i001");
        Scheme.Gitem gi2 = new Scheme.Gitem();
        gi2.setId("gi2");
        gi2.setIndid("ind2");
        gi2.setIndkey("i002");
        gi2.setGroupId("g1");
        gi2.setValues(new ArrayList<>(List.of()));
        scheme.setGitems(List.of(scheme.getGitems().get(0), gi2));
        scheme.groupById = null;
        scheme.ensureIndexes();

        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "3")));
        when(registerDao.listEnabledByIndAndValue("ind2", "value"))
                .thenReturn(List.of(register("r2", "1", "3")));
        when(dataValueDao.listForExtract(eq("r1"), anyString(), anyString(), anyString()))
                .thenReturn(List.of(numRow("pv1", "10")));
        when(dataValueDao.listForExtract(eq("r2"), anyString(), anyString(), anyString()))
                .thenReturn(List.of());

        String raw = "{\"name\":\"ERP 推送\",\"items\":{"
                + "\"gi1\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}},"
                + "\"gi2\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"skip\",\"defval\":null}}}}}";
        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(PerfEvalRefUtils.normalize(raw, "7")), scheme);

        assertTrue(result.skipped());
        assertTrue(result.tickets().isEmpty());
        verify(scoreDao, never()).upsertSystemRow(org.mockito.ArgumentMatchers.any());
    }

    /*--------------------------------- F6-5 M2 撤票 ---------------------------------*/

    @Test
    void blockPolicyRetractsStaleSystemTicket() {
        //数据被作废光→零行 block：旧系统票必须物理撤，retracted 回传行数驱动调用方重算
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "3")));
        when(dataValueDao.listForExtract(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        when(scoreDao.retractSystemTicket("s1", "unit1", "i001")).thenReturn(1);

        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(evalRef("sum", "block", null)), schemeWith("gi1", "i001"));

        assertTrue(result.tickets().isEmpty());
        assertEquals(1, result.retracted());
        verify(scoreDao).retractSystemTicket("s1", "unit1", "i001");
        verify(scoreDao, never()).upsertSystemRow(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void normalResolveDoesNotRetractProducedTicket() {
        //有数据正常出票的指标不得误撤：retract 语句只对 block/skip 结局开火
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "3")));
        when(dataValueDao.listForExtract(eq("r1"), eq("zhangsan"), anyString(), anyString()))
                .thenReturn(List.of(numRow("pv1", "10")));

        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(evalRef("sum", "block", null)), schemeWith("gi1", "i001"));

        assertEquals(1, result.tickets().size());
        assertEquals(0, result.retracted());
        verify(scoreDao, never()).retractSystemTicket(anyString(), anyString(), anyString());
        verify(scoreDao, never()).retractSystemTicketsByUnit(anyString(), anyString());
    }

    @Test
    void skipPolicyRetractsWholeUnitStaleTickets() {
        //SKIP 整单元撤票：同单元历史系统票（可能跨多个指标）整组物理删，定格票由 SQL FROZEN='0' 豁免
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "3")));
        when(dataValueDao.listForExtract(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        when(scoreDao.retractSystemTicketsByUnit("s1", "unit1")).thenReturn(2);

        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(evalRef("sum", "skip", null)), schemeWith("gi1", "i001"));

        assertTrue(result.skipped());
        assertEquals(2, result.retracted());
        verify(scoreDao).retractSystemTicketsByUnit("s1", "unit1");
        verify(scoreDao, never()).retractSystemTicket(anyString(), anyString(), anyString());
    }

    @Test
    void mixedGitemsOnlyBlockedOneRetracted() {
        //同单元两指标：gi1 有数据正常出票，gi2 零行 block——只撤 gi2 的旧票，gi1 新票照写
        Scheme scheme = schemeWith("gi1", "i001");
        Scheme.Gitem gi2 = new Scheme.Gitem();
        gi2.setId("gi2");
        gi2.setIndid("ind2");
        gi2.setIndkey("i002");
        gi2.setGroupId("g1");
        Scheme.ValueDef vd = new Scheme.ValueDef();
        vd.setValuekey("value");
        vd.setValuetype("3");
        gi2.setValues(List.of(vd));
        scheme.setGitems(List.of(scheme.getGitems().get(0), gi2));
        scheme.groupById = null;
        scheme.ensureIndexes();

        PerfDataRegister reg2 = register("r2", "1", "3");
        reg2.setIndid("ind2");
        when(registerDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(register("r1", "1", "3")));
        when(registerDao.listEnabledByIndAndValue("ind2", "value"))
                .thenReturn(List.of(reg2));
        when(dataValueDao.listForExtract(eq("r1"), anyString(), anyString(), anyString()))
                .thenReturn(List.of(numRow("pv1", "10")));
        when(dataValueDao.listForExtract(eq("r2"), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        when(scoreDao.retractSystemTicket("s1", "unit1", "i002")).thenReturn(1);

        String raw = "{\"name\":\"ERP 推送\",\"items\":{"
                + "\"gi1\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}},"
                + "\"gi2\":{\"values\":{\"value\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}}}}";
        ExtractionResolver.ExtractResult result =
                resolver.resolve(cycle, sheet, unit(PerfEvalRefUtils.normalize(raw, "7")), scheme);

        assertEquals(1, result.tickets().size());
        assertEquals("i001", result.tickets().get(0).getIndkey());
        assertEquals(1, result.retracted());
        verify(scoreDao).retractSystemTicket("s1", "unit1", "i002");
        verify(scoreDao, never()).retractSystemTicket(eq("s1"), eq("unit1"), eq("i001"));
    }
}
