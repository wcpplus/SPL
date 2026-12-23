package org.farm2.perf.service;

import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfGitemSaveDto;
import org.farm2.perf.service.impl.PerfGitemServiceImpl;
import org.farm2.tools.db.commons.FarmUUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfGitemServiceImpl F4a 规则分支测试（Mockito，无需 DB）：
 * 只挂评价组/指标须 STATE=1/同组同指标查重/PROJECTID 回填/位次末位与重排/
 * 七项可清空字段 SET NULL（本批三项接线，SCOPEJSON 已废除）。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfGitemServiceImplTest {

    @Mock
    private PerfGitemDao perfGitemDao;
    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfIndicatorDao perfIndicatorDao;
    @Mock
    private PerfIvalueDao perfIvalueDao;
    @Mock
    private PerfEunitDao perfEunitDao;
    @Mock
    private PerfProjectPubstateServiceInter pubstateService;

    @InjectMocks
    private PerfGitemServiceImpl service;

    private PerfGroup evalGroup;

    @BeforeEach
    void setUp() {
        PerfProject project = new PerfProject();
        project.setId("p1");
        project.setState("1");
        evalGroup = new PerfGroup();
        evalGroup.setId("g1");
        evalGroup.setState("1");
        evalGroup.setProjectid("p1");
        evalGroup.setGrouptype("2");
        evalGroup.setName("业绩");

        when(perfProjectDao.findById("p1")).thenReturn(project);
        when(perfGroupDao.findById("g1")).thenReturn(evalGroup);
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of()));
        when(perfIndicatorDao.findById("ind1")).thenReturn(indicator("ind1", "1"));
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(List.of(numValue("value", 2)));
        when(perfEunitDao.findByGroup("g1")).thenReturn(List.of());
        doAnswer(inv -> {
            FarmUUID.to(inv.getArgument(0), "id");
            return null;
        }).when(perfGitemDao).insert(any());
    }

    private PerfIndicator indicator(String id, String state) {
        PerfIndicator i = new PerfIndicator();
        i.setId(id);
        i.setIndkey("sales_amount");
        i.setName("销售额");
        i.setState(state);
        return i;
    }

    private PerfIvalue numValue(String key, Integer scale) {
        PerfIvalue v = new PerfIvalue();
        v.setIndid("ind1");
        v.setValuekey(key);
        v.setName(key);
        v.setValuetype("3");
        v.setScale(scale);
        return v;
    }

    private PerfGitemSaveDto saveDto() {
        PerfGitemSaveDto dto = new PerfGitemSaveDto();
        dto.setGroupid("g1");
        dto.setIndid("ind1");
        dto.setDynamicadd("0");
        return dto;
    }

    private PerfGitem item(String id) {
        PerfGitem g = new PerfGitem();
        g.setId(id);
        g.setState("1");
        g.setProjectid("p1");
        g.setGroupid("g1");
        g.setIndid("ind1");
        g.setDynamicadd("0");
        g.setVeto("0");
        g.setSortcode(1);
        return g;
    }

    /*------------ 新建 ------------*/

    @Test
    void addSucceedsWithProjectBackfillAndTailSort() {
        PerfGitem saved = service.addItem(saveDto());
        assertEquals("p1", saved.getProjectid());
        assertEquals("g1", saved.getGroupid());
        assertEquals("ind1", saved.getIndid());
        assertEquals(1, saved.getSortcode());
        assertEquals("0", saved.getVeto());
        assertNull(saved.getWeight());
        assertNull(saved.getTargetjson());
    }

    @Test
    void addRejectsNonEvalGroup() {
        PerfGroup agg = new PerfGroup();
        agg.setId("g0");
        agg.setState("1");
        agg.setProjectid("p1");
        agg.setGrouptype("1");
        agg.setName("聚合");
        when(perfGroupDao.findById("g0")).thenReturn(agg);
        PerfGitemSaveDto dto = saveDto();
        dto.setGroupid("g0");
        assertThrows(RuntimeException.class, () -> service.addItem(dto));
        verify(perfGitemDao, never()).insert(any());
    }

    @Test
    void addRejectsDisabledIndicator() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(indicator("ind1", "0"));
        assertThrows(RuntimeException.class, () -> service.addItem(saveDto()));
        verify(perfGitemDao, never()).insert(any());
    }

    @Test
    void addRejectsDuplicateIndInGroup() {
        when(perfGitemDao.findByGroupAndInd("g1", "ind1")).thenReturn(item("x1"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addItem(saveDto()));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("重复挂接"));
        verify(perfGitemDao, never()).insert(any());
    }

    /*------------ 编辑（清空 SET NULL/锁定字段/位次） ------------*/

    @Test
    void editClearsFieldsViaSetNull() {
        PerfGitem exist = item("i1");
        exist.setWeight(new BigDecimal("50"));
        exist.setDynamicadd("1");
        exist.setAggrfunc("sum");
        exist.setTargetjson("{\"value\":{\"target\":80}}");
        when(perfGitemDao.findById("i1")).thenReturn(exist);

        PerfGitemSaveDto dto = saveDto();
        dto.setWeight(null);
        dto.setTargetjson(null);
        service.editItem("i1", dto);

        verify(perfGitemDao).clearWeight("i1");
        verify(perfGitemDao).clearAggrfunc("i1");
        verify(perfGitemDao).clearTargetjson("i1");
    }

    @Test
    void editIgnoresLockedIndid() {
        PerfGitem exist = item("i1");
        when(perfGitemDao.findById("i1")).thenReturn(exist);
        PerfGitemSaveDto dto = saveDto();
        dto.setIndid("ind_evil");//绕传锁定字段
        dto.setWeight(new BigDecimal("60"));
        service.editItem("i1", dto);
        assertEquals("ind1", exist.getIndid());
        assertEquals("g1", exist.getGroupid());
        assertEquals(new BigDecimal("60"), exist.getWeight());
    }

    @Test
    void editRejectsOverScaleWeight() {
        PerfGitem exist = item("i1");
        when(perfGitemDao.findById("i1")).thenReturn(exist);
        PerfGitemSaveDto dto = saveDto();
        dto.setWeight(new BigDecimal("33.333"));
        assertThrows(RuntimeException.class, () -> service.editItem("i1", dto));
    }

    @Test
    void editReordersWithinGroup() {
        PerfGitem a = item("i1");
        PerfGitem b = item("i2");
        b.setSortcode(2);
        PerfGitem c = item("i3");
        c.setSortcode(3);
        when(perfGitemDao.findById("i1")).thenReturn(a);
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(a, b, c)));
        PerfGitemSaveDto dto = saveDto();
        dto.setSortcode(3);
        service.editItem("i1", dto);
        assertEquals(3, a.getSortcode());
        verify(perfGitemDao, org.mockito.Mockito.atLeastOnce()).update(any());
    }

    /*------------ 删除 ------------*/

    @Test
    void deleteRenumberSiblings() {
        PerfGitem a = item("i1");
        PerfGitem b = item("i2");
        b.setSortcode(2);
        when(perfGitemDao.findById("i1")).thenReturn(a);
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(b)));
        service.deleteItem("i1");
        verify(perfGitemDao).deleteById("i1");
        assertEquals(1, b.getSortcode(), "删除后同组位次应收编");
    }

    /*------------ F4b：MAPJSON/否决接线 ------------*/

    private PerfIvalue optionValue(String key) {
        PerfIvalue v = new PerfIvalue();
        v.setIndid("ind1");
        v.setValuekey(key);
        v.setName(key);
        v.setValuetype("11");
        v.setOptions("[{\"label\":\"优\",\"value\":\"opt_a\",\"score\":100},"
                + "{\"label\":\"差\",\"value\":\"opt_b\",\"score\":60}]");
        return v;
    }

    @Test
    void addWithOptionIndicatorValidatesMapjson() {
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(List.of(optionValue("grade")));
        //档分漏配（活选项未全覆盖）拒绝
        PerfGitemSaveDto partial = saveDto();
        partial.setMapjson("{\"grade\":{\"opt_a\":{\"score\":100}}}");
        assertThrows(RuntimeException.class, () -> service.addItem(partial));
        verify(perfGitemDao, never()).insert(any());
        //全量落键通过并保存
        PerfGitemSaveDto full = saveDto();
        full.setMapjson("{\"grade\":{\"opt_a\":{\"score\":100},\"opt_b\":{\"score\":55}}}");
        PerfGitem saved = service.addItem(full);
        org.junit.jupiter.api.Assertions.assertTrue(saved.getMapjson().contains("opt_b"));
    }

    @Test
    void editRejectsMapjsonClearOnOptionIndicator() {
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(List.of(optionValue("grade")));
        PerfGitem exist = item("i1");
        exist.setMapjson("{\"grade\":{\"opt_a\":{\"score\":100},\"opt_b\":{\"score\":60}}}");
        when(perfGitemDao.findById("i1")).thenReturn(exist);
        PerfGitemSaveDto dto = saveDto();
        dto.setMapjson("");//清空
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.editItem("i1", dto));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("不可清空"));
    }

    @Test
    void editSkipsMapjsonValidationWhenUnchanged() {
        //未改动（含同空）不校验：批量挂接默认行编辑他字段不被打回（F4a L5 同口径）
        PerfGitem exist = item("i1");
        when(perfGitemDao.findById("i1")).thenReturn(exist);
        PerfGitemSaveDto dto = saveDto();
        dto.setWeight(new BigDecimal("60"));
        service.editItem("i1", dto);
        assertEquals(new BigDecimal("60"), exist.getWeight());
        assertNull(exist.getMapjson());
    }

    @Test
    void vetoWiringValidatesTriggerAndNormalizes() {
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(List.of(optionValue("grade")));
        //祖先链：g1（本组，PARENTID=NONE 即根）——单组链覆盖多数用例
        evalGroup.setParentid("NONE");
        //veto 空=0 归一，vetojson 恒空
        PerfGitem saved = service.addItem(saveDto());
        assertEquals("0", saved.getVeto());
        assertNull(saved.getVetojson());
        //触发选项不存在拒绝（作用域=本组 g1）
        PerfGitemSaveDto bad = saveDto();
        bad.setVeto("1");
        bad.setVetojson("{\"trigger\":{\"type\":\"option\",\"valueKey\":\"grade\",\"optValue\":\"opt_z\"},"
                + "\"action\":{\"scope\":\"g1\",\"op\":\"add\",\"value\":-10}}");
        assertThrows(RuntimeException.class, () -> service.addItem(bad));
        //开启+空配置拒绝（审查 M1：不被"未改动跳过"短路）
        PerfGitemSaveDto empty = saveDto();
        empty.setVeto("1");
        empty.setVetojson("");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addItem(empty));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("必须配置规则"));
        //编辑同口径：存量空+开启+空串也拦
        PerfGitem exist = item("i1");
        exist.setVeto("1");
        when(perfGitemDao.findById("i1")).thenReturn(exist);
        PerfGitemSaveDto editEmpty = saveDto();
        editEmpty.setVeto("1");
        editEmpty.setVetojson("");
        assertThrows(RuntimeException.class, () -> service.editItem("i1", editEmpty));
        //合法配置归一落库（选项触发+置为 0=扣到 0）
        PerfGitemSaveDto ok = saveDto();
        ok.setVeto("1");
        ok.setVetojson("{\"trigger\":{\"type\":\"option\",\"valueKey\":\"grade\",\"optValue\":\"opt_a\"},"
                + "\"action\":{\"scope\":\"g1\",\"op\":\"setto\",\"value\":0}}");
        PerfGitem saved2 = service.addItem(ok);
        assertEquals("1", saved2.getVeto());
        org.junit.jupiter.api.Assertions.assertTrue(saved2.getVetojson().contains("setto"));
    }

    @Test
    void deleteBlockedWhenReferencedByUnitFormulaItem() {
        //P4-F0：指标汇总公式已下沉单元——{ind.<indkey>} 引用本挂接指标时拒删
        PerfGitem a = item("i1");
        when(perfGitemDao.findById("i1")).thenReturn(a);
        PerfEunit u = new PerfEunit();
        u.setId("u1");
        u.setName("领导评");
        u.setFormulaItem("{ind.sales_amount} * 0.6");
        when(perfEunitDao.findByGroup("g1")).thenReturn(List.of(u));
        PerfIndicator ind = new PerfIndicator();
        ind.setIndkey("sales_amount");
        when(perfIndicatorDao.findById("ind1")).thenReturn(ind);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteItem("i1"));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("公式"));
        verify(perfGitemDao, never()).deleteById(anyString());
    }

    @Test
    void deleteBlockedWhenLegacyCoordinateReferenced() {
        //保险口径：旧六段式坐标中段（.{indkey}.，废止文法误写在单元 FORMULAITEM）命中同样拒删
        PerfGitem a = item("i1");
        when(perfGitemDao.findById("i1")).thenReturn(a);
        PerfEunit u = new PerfEunit();
        u.setId("u1");
        u.setName("领导评");
        u.setFormulaItem("{grp.u001.sales_amount.value}");
        when(perfEunitDao.findByGroup("g1")).thenReturn(List.of(u));
        PerfIndicator ind = new PerfIndicator();
        ind.setIndkey("sales_amount");
        when(perfIndicatorDao.findById("ind1")).thenReturn(ind);
        assertThrows(RuntimeException.class, () -> service.deleteItem("i1"));
        verify(perfGitemDao, never()).deleteById(anyString());
    }

    @Test
    void deleteCleansUnitRatableKeys() {
        //P2-22：同事务清理同组单元 RATABLEJSON 本键——残留他键的整列更新、清空的置 NULL
        PerfGitem a = item("i1");
        when(perfGitemDao.findById("i1")).thenReturn(a);
        PerfEunit keeper = new PerfEunit();
        keeper.setId("u1");
        keeper.setRatablejson("{\"i1\":{\"echo\":true,\"values\":[\"v\"]},\"i2\":{\"echo\":false,\"values\":[\"v\"]}}");
        PerfEunit emptier = new PerfEunit();
        emptier.setId("u2");
        emptier.setRatablejson("{\"i1\":{\"echo\":false,\"values\":[\"v\"]}}");
        PerfEunit untouched = new PerfEunit();
        untouched.setId("u3");
        untouched.setRatablejson(null);
        when(perfEunitDao.findByGroup("g1")).thenReturn(List.of(keeper, emptier, untouched));
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of()));
        service.deleteItem("i1");
        verify(perfEunitDao).updateRatablejson("u1", "{\"i2\":{\"echo\":false,\"values\":[\"v\"]}}");
        verify(perfEunitDao).clearRatablejson("u2");
        verify(perfGitemDao).deleteById("i1");
    }

    /*--------------------------------- F7 共评组（GROUPTYPE=4）定义层 ---------------------------------*/

    private PerfGroup sharedGroup() {
        PerfGroup g = new PerfGroup();
        g.setId("g4");
        g.setState("1");
        g.setProjectid("p1");
        g.setGrouptype("4");
        g.setName("共评");
        when(perfGroupDao.findById("g4")).thenReturn(g);
        return g;
    }

    private PerfGitemSaveDto sharedItemDto(String aggrfunc) {
        PerfGitemSaveDto dto = new PerfGitemSaveDto();
        dto.setGroupid("g4");
        dto.setIndid("ind1");
        dto.setDynamicadd("1");
        dto.setAggrfunc(aggrfunc);
        return dto;
    }

    @Test
    void sharedGroupRejectsEchoInRowExpr() {
        sharedGroup();
        //含 {echo.*} 的动态行 expr 模板：结构本身合法，但共评组不做来源回显（N19），保存期硬拦
        String withEcho = "{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"{row.value}+{echo.value}\"}";
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.addItem(sharedItemDto(withEcho)));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("共评组"),
                "实际=" + ex.getMessage());
        verify(perfGitemDao, never()).insert(any());
    }

    @Test
    void sharedGroupAllowsPlainRowExpr() {
        sharedGroup();
        //对照：不含 echo 的正常行模板在共评组应放行（echo 阻断不误伤 {row.*}/{rows.*}）
        String plain = "{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"{row.value}\"}";
        PerfGitem saved = service.addItem(sharedItemDto(plain));
        assertEquals("g4", saved.getGroupid());
    }

    @Test
    void deleteSharedItemBlockedByGroupFormula() {
        //共评组指标汇总公式在组级 FORMULA（ITEM 域），删挂接扫 {ind.*} 命中即拒
        PerfGroup shared = sharedGroup();
        shared.setFormula("{ind.sales_amount}");
        PerfGitem sharedItem = item("i1");
        sharedItem.setGroupid("g4");
        when(perfGitemDao.findById("i1")).thenReturn(sharedItem);
        when(perfEunitDao.findByGroup("g4")).thenReturn(List.of());
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteItem("i1"));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("共评组"),
                "实际=" + ex.getMessage());
        verify(perfGitemDao, never()).deleteById(anyString());
    }

    /*------------ F7-S2 加固：覆盖公式组内存在性与环 ------------*/

    private PerfIndicator indicator2() {
        PerfIndicator i = new PerfIndicator();
        i.setId("ind2");
        i.setIndkey("profit_amount");
        i.setName("利润额");
        i.setState("1");
        return i;
    }

    private PerfIvalue valueOf(String indid, String key) {
        PerfIvalue v = new PerfIvalue();
        v.setIndid(indid);
        v.setValuekey(key);
        v.setName(key);
        v.setValuetype("3");
        v.setScale(2);
        return v;
    }

    private PerfGitem siblingItem(String id, String indid, String scoreFormula) {
        PerfGitem g = item(id);
        g.setIndid(indid);
        g.setScoreformula(scoreFormula);
        return g;
    }

    /**装配同组两指标上下文（findByGroup/findByIds/findByIndids/findById 四桩）*/
    private void stubTwoIndicatorGroup(PerfGitem... siblings) {
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(siblings)));
        when(perfIndicatorDao.findByIds(any())).thenReturn(List.of(indicator("ind1", "1"), indicator2()));
        when(perfIvalueDao.findByIndids(any())).thenReturn(
                List.of(valueOf("ind1", "value"), valueOf("ind2", "v2")));
        when(perfIndicatorDao.findById("ind1")).thenReturn(indicator("ind1", "1"));
    }

    @Test
    void addRejectsScoreFormulaReferencingUnknownIndicator() {
        stubTwoIndicatorGroup();
        PerfGitemSaveDto dto = saveDto();
        dto.setScoreformula("{grp.unit.item.i_gone.value}");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addItem(dto));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("不存在的指标"),
                "实际=" + ex.getMessage());
        verify(perfGitemDao, never()).insert(any());
    }

    @Test
    void addRejectsScoreFormulaReferencingUnknownValueKey() {
        //同组挂着 profit_amount（值槽 v2），引用其不存在的 nope 槽
        stubTwoIndicatorGroup(siblingItem("gi2", "ind2", null));
        PerfGitemSaveDto dto = saveDto();
        dto.setScoreformula("{grp.unit.item.profit_amount.nope}");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addItem(dto));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("不存在值槽"),
                "实际=" + ex.getMessage());
        verify(perfGitemDao, never()).insert(any());
    }

    @Test
    void addAcceptsValidCrossIndicatorFormula() {
        stubTwoIndicatorGroup(siblingItem("gi2", "ind2", null));
        PerfGitemSaveDto dto = saveDto();
        dto.setScoreformula("{grp.unit.item.profit_amount.v2} * 2");
        PerfGitem saved = service.addItem(dto);
        assertEquals("{grp.unit.item.profit_amount.v2} * 2", saved.getScoreformula());
        verify(perfGitemDao).insert(any());
    }

    @Test
    void addAcceptsSelfReferencingIndicatorFormula() {
        //自引（本指标值槽→本指标得分，R23 合法形态）：环检测跳过自引边，值槽存在性由公式校验负责
        stubTwoIndicatorGroup();
        PerfGitemSaveDto dto = saveDto();
        dto.setScoreformula("{grp.unit.item.sales_amount.value} * 100");
        PerfGitem saved = service.addItem(dto);
        assertEquals("{grp.unit.item.sales_amount.value} * 100", saved.getScoreformula());
        verify(perfGitemDao).insert(any());
    }

    @Test
    void addRejectsMultiNodeFormulaCycle() {
        //同组他项 gi2 引用本指标，本指标又引用 gi2 → A→B→A 环
        PerfGitem gi2 = siblingItem("gi2", "ind2", "{grp.unit.item.sales_amount.value}");
        stubTwoIndicatorGroup(gi2);
        PerfGitemSaveDto dto = saveDto();
        dto.setScoreformula("{grp.unit.item.profit_amount.v2}");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addItem(dto));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("循环引用"),
                "实际=" + ex.getMessage());
        verify(perfGitemDao, never()).insert(any());
    }

    /*---------------- 设计期覆盖公式试编译 checkScoreFormula（2026-11-27 编辑器推广） ----------------*/

    /**试编译床：本指标 sales_amount（值 value）+同组他指标 profit_amount（值 v2，gi2 已挂接）*/
    private void stubScoreCheckBed() {
        PerfGitem gi2 = siblingItem("gi2", "ind2", null);
        stubTwoIndicatorGroup(gi2);
        when(perfIndicatorDao.findByIndkey("sales_amount")).thenReturn(indicator("ind1", "1"));
    }

    @Test
    void checkScoreFormulaAcceptsOwnAndCrossIndicatorRefs() {
        stubScoreCheckBed();
        //本指标五段式坐标
        assertNull(service.checkScoreFormula("g1", "sales_amount",
                "{grp.unit.item.sales_amount.value} * 100"));
        //同组他指标跨指标引用（保存闸 checkGitemFormula 同口径支持）
        assertNull(service.checkScoreFormula("g1", "sales_amount",
                "sum({grp.unit.item.sales_amount.value}, {grp.unit.item.profit_amount.v2})"));
        //数字型值的目标值属性
        assertNull(service.checkScoreFormula("g1", "sales_amount",
                "{grp.unit.item.sales_amount.value.targetval}"));
    }

    @Test
    void checkScoreFormulaRejectsBadRefsAndFunctionsAndSyntax() {
        stubScoreCheckBed();
        //引用同组未挂接的指标
        assertTrue(service.checkScoreFormula("g1", "sales_amount",
                "{grp.unit.item.i_gone.value}").contains("不存在的指标"));
        //本指标不存在的值槽
        assertTrue(service.checkScoreFormula("g1", "sales_amount",
                "{grp.unit.item.sales_amount.nope}").contains("不存在的值"));
        //未注册函数（白名单闸，Aviator compile 不校函数存在性）
        assertTrue(service.checkScoreFormula("g1", "sales_amount",
                "foo({grp.unit.item.sales_amount.value})").contains("不支持的函数"));
        //残缺表达式：静态形态过后由 Aviator 真编译兜底
        String compileErr = service.checkScoreFormula("g1", "sales_amount",
                "{grp.unit.item.sales_amount.value} +");
        assertTrue(compileErr != null && !compileErr.isBlank(), "残缺表达式必须被真编译拦截");
    }

    @Test
    void checkScoreFormulaDeletedGroupOrIndicatorReturnsMessage() {
        //组查无：回错误消息不抛（保持端点恒 200）
        String goneGroup = service.checkScoreFormula("gone", "sales_amount",
                "{grp.unit.item.sales_amount.value}");
        assertTrue(goneGroup.contains("不存在") || goneGroup.contains("刷新"), "实际=" + goneGroup);
        //指标查无
        String goneInd = service.checkScoreFormula("g1", "ghost",
                "{grp.unit.item.ghost.value}");
        assertTrue(goneInd.contains("指标不存在") || goneInd.contains("刷新"), "实际=" + goneInd);
    }

    @Test
    void checkScoreFormulaStateNineReturnsMessageNotThrow() {
        //组已逻辑删除（state=9）：回消息不抛
        PerfGroup deletedGroup = new PerfGroup();
        deletedGroup.setId("g9");
        deletedGroup.setState("9");
        when(perfGroupDao.findById("g9")).thenReturn(deletedGroup);
        String groupMsg = service.checkScoreFormula("g9", "sales_amount",
                "{grp.unit.item.sales_amount.value}");
        assertTrue(groupMsg.contains("不存在") || groupMsg.contains("刷新"), "实际=" + groupMsg);

        //指标已逻辑删除（state=9）：findByIndkey 命中但状态判定回消息
        PerfIndicator deletedInd = indicator("ind9", "9");
        when(perfIndicatorDao.findByIndkey("deleted_ind")).thenReturn(deletedInd);
        String indMsg = service.checkScoreFormula("g1", "deleted_ind",
                "{grp.unit.item.deleted_ind.value}");
        assertTrue(indMsg.contains("指标不存在") || indMsg.contains("刷新"), "实际=" + indMsg);
    }

    @Test
    void checkScoreFormulaRejectsBadShape() {
        //缺 groupId/indkey 属请求形状问题，直接抛由全局异常处理
        assertThrows(RuntimeException.class,
                () -> service.checkScoreFormula(" ", "sales_amount", "{grp.unit.item.sales_amount.value}"));
        assertThrows(RuntimeException.class,
                () -> service.checkScoreFormula("g1", " ", "{grp.unit.item.sales_amount.value}"));
    }

    /*---------------- 设计期行公式试编译 checkRowFormula（2026-11-27 编辑器推广第四站） ----------------*/

    /**行公式试编译床：g1 环评组 + sales_amount（数字值 value，setUp 已桩 findByIndid）*/
    private void stubRowCheckBed() {
        when(perfIndicatorDao.findByIndkey("sales_amount")).thenReturn(indicator("ind1", "1"));
    }

    @Test
    void checkRowFormulaAcceptsRowRowsAndEchoForms() {
        stubRowCheckBed();
        //本行值与三档属性
        assertNull(service.checkRowFormula("g1", "sales_amount", "{row.value} * 2"));
        assertNull(service.checkRowFormula("g1", "sales_amount",
                "if({row.value} >= {row.value.targetval}, 100, 0)"));
        //行间聚合（权重归一化类算法）
        assertNull(service.checkRowFormula("g1", "sales_amount",
                "{row.value}/{rows.value.sum}"));
        //echo 四形态：简写同行值/简写行间聚合/限定源同行值/限定源行间聚合
        assertNull(service.checkRowFormula("g1", "sales_amount", "{echo.value}"));
        assertNull(service.checkRowFormula("g1", "sales_amount", "{echo.rows.value.sum}"));
        assertNull(service.checkRowFormula("g1", "sales_amount", "{echo.self.value}"));
        assertNull(service.checkRowFormula("g1", "sales_amount", "{echo.self.rows.value.sum}"));
    }

    @Test
    void checkRowFormulaRejectsBadRefsFuncsAndSyntax() {
        stubRowCheckBed();
        //引用本指标不存在的数字值
        assertTrue(service.checkRowFormula("g1", "sales_amount", "{row.nope}")
                .contains("不存在的数字型值"));
        //未注册函数（白名单闸）
        assertTrue(service.checkRowFormula("g1", "sales_amount", "trimmean({row.value},1)")
                .contains("未注册函数"));
        //括号不配对（静态结构闸）
        assertTrue(service.checkRowFormula("g1", "sales_amount", "({row.value}*2")
                .contains("括号"));
        //残缺表达式：结构过后由 Aviator 真编译兜底
        String compileErr = service.checkRowFormula("g1", "sales_amount", "{row.value} +");
        assertTrue(compileErr != null && !compileErr.isBlank(), "残缺表达式必须被真编译拦截");
        //空模板回必填消息而非抛
        assertTrue(service.checkRowFormula("g1", "sales_amount", "  ").contains("不能为空"));
    }

    @Test
    void checkRowFormulaSharedGroupRejectsEcho() {
        stubRowCheckBed();
        //共评组（4）：保存闸禁 echo，试编译同尺子回消息；row/rows 方言不受影响
        evalGroup.setGrouptype("4");
        String echoErr = service.checkRowFormula("g1", "sales_amount",
                "{row.value} * {echo.value}");
        assertTrue(echoErr.contains("共评组"), "实际=" + echoErr);
        assertNull(service.checkRowFormula("g1", "sales_amount", "{row.value}/{rows.value.sum}"));
    }

    @Test
    void checkRowFormulaDeletedGroupOrIndicatorReturnsMessage() {
        stubRowCheckBed();
        //组查无：回错误消息不抛（保持端点恒 200）
        String goneGroup = service.checkRowFormula("gone", "sales_amount", "{row.value}");
        assertTrue(goneGroup.contains("不存在") || goneGroup.contains("刷新"), "实际=" + goneGroup);
        //指标查无
        String goneInd = service.checkRowFormula("g1", "ghost", "{row.value}");
        assertTrue(goneInd.contains("指标不存在") || goneInd.contains("刷新"), "实际=" + goneInd);
    }

    @Test
    void checkRowFormulaStateNineReturnsMessageNotThrow() {
        stubRowCheckBed();
        //组已逻辑删除（state=9）：回消息不抛
        PerfGroup deletedGroup = new PerfGroup();
        deletedGroup.setId("g9");
        deletedGroup.setState("9");
        when(perfGroupDao.findById("g9")).thenReturn(deletedGroup);
        String groupMsg = service.checkRowFormula("g9", "sales_amount", "{row.value}");
        assertTrue(groupMsg.contains("不存在") || groupMsg.contains("刷新"), "实际=" + groupMsg);

        //指标已逻辑删除（state=9）：findByIndkey 命中但状态判定回消息
        PerfIndicator deletedInd = indicator("ind9", "9");
        when(perfIndicatorDao.findByIndkey("deleted_ind")).thenReturn(deletedInd);
        String indMsg = service.checkRowFormula("g1", "deleted_ind", "{row.value}");
        assertTrue(indMsg.contains("指标不存在") || indMsg.contains("刷新"), "实际=" + indMsg);
    }

    @Test
    void checkRowFormulaRejectsBadShape() {
        //缺 groupId/indkey 属请求形状问题，直接抛由全局异常处理
        assertThrows(RuntimeException.class,
                () -> service.checkRowFormula(" ", "sales_amount", "{row.value}"));
        assertThrows(RuntimeException.class,
                () -> service.checkRowFormula("g1", " ", "{row.value}"));
    }
}
