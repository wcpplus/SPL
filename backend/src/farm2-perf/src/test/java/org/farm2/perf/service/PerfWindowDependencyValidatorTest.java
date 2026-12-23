package org.farm2.perf.service;

import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/**
 * F2c-1 评价窗口依赖校验件黄金例（P4-详设 §19.3）：
 * 单窗形状/E1 单元边/E2 组边/REFGROUPS 环检测/空窗豁免，纯函数无需 Mock。
 *
 * @author farm2-perf
 */
class PerfWindowDependencyValidatorTest {

    private final PerfWindowDependencyValidator validator = new PerfWindowDependencyValidator();

    /*--------------------------------- 归一与形状 ---------------------------------*/

    @Test
    void normalize_blankToNullAndShapeValid() {
        assertNull(PerfWindowDependencyValidator.normalizeWindjson("  "));
        assertNull(PerfWindowDependencyValidator.normalizeWindjson(null));
        assertEquals("{\"start\":\"D-5\",\"end\":\"D+10\"}",
                PerfWindowDependencyValidator.normalizeWindjson("{\"start\":\"D-5\",\"end\":\"D+10\"}"));
        //边界 ±3650 合法
        assertEquals("{\"start\":\"D-3650\",\"end\":\"D+3650\"}",
                PerfWindowDependencyValidator.normalizeWindjson("{\"start\":\"D-3650\",\"end\":\"D+3650\"}"));
    }

    @Test
    void normalize_badShapeRejected() {
        assertThrows(RuntimeException.class,
                () -> PerfWindowDependencyValidator.normalizeWindjson("{\"start\":\"D-5\"}"));
        assertThrows(RuntimeException.class,
                () -> PerfWindowDependencyValidator.normalizeWindjson("not-json"));
        //起晚于止
        assertThrows(RuntimeException.class,
                () -> PerfWindowDependencyValidator.normalizeWindjson("{\"start\":\"D+10\",\"end\":\"D-5\"}"));
        //越界
        assertThrows(RuntimeException.class,
                () -> PerfWindowDependencyValidator.normalizeWindjson("{\"start\":\"D-5\",\"end\":\"D+99999\"}"));
        //偏移形状非法
        assertThrows(RuntimeException.class,
                () -> PerfWindowDependencyValidator.normalizeWindjson("{\"start\":\"5\",\"end\":\"D+10\"}"));
    }

    @Test
    void validate_unitBadWindjsonRecordedAsError() {
        PerfGroup g = group("g1", "gk1", "2", null);
        PerfEunit u = unit("u1", "g1", "u001", "自评", "{\"start\":\"D+10\",\"end\":\"D-5\"}", null);
        List<PerfWindowDependencyValidator.Issue> issues = validator.validate(List.of(g), List.of(u));
        PerfWindowDependencyValidator.Issue hit = issues.stream()
                .filter(i -> i.unitId().equals("u1") && i.message().contains("起偏移")).findFirst().orElseThrow();
        assertEquals(PerfWindowDependencyValidator.Severity.ERROR, hit.severity());
        assertEquals("E7", hit.code());
    }

    @Test
    void validateOrThrow_onlyErrorsBlockWarningsPass() {
        PerfGroup g = group("g1", "gk1", "2", null);
        //仅时序 WARNING：保存口放行
        PerfEunit self = unit("u1", "g1", "u001", "自评", "{\"start\":\"D-10\",\"end\":\"D-6\"}", null);
        PerfEunit leader = unit("u2", "g1", "u002", "领导评", "{\"start\":\"D-7\",\"end\":\"D-1\"}", "[\"u001\"]");
        assertDoesNotThrow(() -> validator.validateOrThrow(List.of(g), List.of(self, leader)));
        //形状 ERROR：保存口硬拦
        leader.setWindjson("{\"start\":\"D+10\",\"end\":\"D-5\"}");
        assertThrows(RuntimeException.class,
                () -> validator.validateOrThrow(List.of(g), List.of(self, leader)));
    }

    /*--------------------------------- E1 单元边（SHOWUNITS） ---------------------------------*/

    @Test
    void e1_violationWhenPreUnitClosesAfterSelfOpens() {
        //自评 v：D-10~D-6（止 -6）；领导评 u：D-5~D-1（起 -5），回显自评 → -6<=-5 合规
        PerfGroup g = group("g1", "gk1", "2", null);
        PerfEunit self = unit("u1", "g1", "u001", "自评", "{\"start\":\"D-10\",\"end\":\"D-6\"}", null);
        PerfEunit leader = unit("u2", "g1", "u002", "领导评", "{\"start\":\"D-5\",\"end\":\"D-1\"}", "[\"u001\"]");
        assertTrue(validator.validate(List.of(g), List.of(self, leader)).isEmpty());

        //领导评提前到 D-7 开（起 -7 < 自评止 -6）→ 时序冲突，D-25 起为 W14 警告不拦存
        leader.setWindjson("{\"start\":\"D-7\",\"end\":\"D-1\"}");
        List<PerfWindowDependencyValidator.Issue> issues = validator.validate(List.of(g), List.of(self, leader));
        assertEquals(1, issues.size());
        assertEquals("u2", issues.get(0).unitId());
        assertEquals(PerfWindowDependencyValidator.Severity.WARNING, issues.get(0).severity());
        assertEquals("W14", issues.get(0).code());
        assertTrue(issues.get(0).message().contains("空白回显"));
    }

    @Test
    void e1_exemptWhenEitherSideHasNoWindow() {
        PerfGroup g = group("g1", "gk1", "2", null);
        //前置单元无窗：豁免
        PerfEunit self = unit("u1", "g1", "u001", "自评", null, null);
        PerfEunit leader = unit("u2", "g1", "u002", "领导评", "{\"start\":\"D-5\",\"end\":\"D-1\"}", "[\"u001\"]");
        assertTrue(validator.validate(List.of(g), List.of(self, leader)).isEmpty());
        //本单元无窗：豁免
        self.setWindjson("{\"start\":\"D-10\",\"end\":\"D-6\"}");
        leader.setWindjson(null);
        assertTrue(validator.validate(List.of(g), List.of(self, leader)).isEmpty());
    }

    @Test
    void e1_parallelUnitsWithoutShowUnitsUnconstrained() {
        //无回显关系的两单元窗期重叠也合法（360 并行场景）
        PerfGroup g = group("g1", "gk1", "2", null);
        PerfEunit a = unit("u1", "g1", "u001", "自评", "{\"start\":\"D-10\",\"end\":\"D+5\"}", null);
        PerfEunit peer = unit("u2", "g1", "u002", "360互评", "{\"start\":\"D-9\",\"end\":\"D+4\"}", null);
        assertTrue(validator.validate(List.of(g), List.of(a, peer)).isEmpty());
    }

    /*--------------------------------- E2 组边（REFGROUPS 全对全） ---------------------------------*/

    @Test
    void e2_maxMinAggregationViolationAndPass() {
        //被引组 h：两单元最晚止 D-3；本组 g：最早起 D-5 → -3 > -5 违规
        PerfGroup h = group("h1", "hk1", "2", null);
        PerfGroup g = group("g1", "gk1", "2", "[\"hk1\"]");
        PerfEunit h1 = unit("h-u1", "h1", "hu1", "h自评", "{\"start\":\"D-20\",\"end\":\"D-10\"}", null);
        PerfEunit h2 = unit("h-u2", "h1", "hu2", "h领导", "{\"start\":\"D-9\",\"end\":\"D-3\"}", null);
        PerfEunit g1 = unit("g-u1", "g1", "gu1", "g领导", "{\"start\":\"D-5\",\"end\":\"D-1\"}", null);
        List<PerfGroup> groups = List.of(g, h);
        List<PerfEunit> units = List.of(h1, h2, g1);
        List<PerfWindowDependencyValidator.Issue> issues = validator.validate(groups, units);
        assertEquals(1, issues.size());
        assertEquals("g1", issues.get(0).groupId());
        assertNull(issues.get(0).unitId());
        assertEquals(PerfWindowDependencyValidator.Severity.WARNING, issues.get(0).severity());
        assertEquals("W14", issues.get(0).code());
        assertTrue(issues.get(0).message().contains("只读引用分组"));

        //本组最早起改 D-3（=被引最晚止，边界相等合法）
        g1.setWindjson("{\"start\":\"D-3\",\"end\":\"D+2\"}");
        assertTrue(validator.validate(groups, List.of(h1, h2, g1)).isEmpty());
    }

    @Test
    void e2_exemptWhenEitherSideHasNoWindowedUnit() {
        PerfGroup h = group("h1", "hk1", "2", null);
        PerfGroup g = group("g1", "gk1", "2", "[\"hk1\"]");
        //被引组无配窗单元：整条边豁免，本组窗任意
        PerfEunit g1 = unit("g-u1", "g1", "gu1", "g领导", "{\"start\":\"D-5\",\"end\":\"D-1\"}", null);
        PerfEunit h1 = unit("h-u1", "h1", "hu1", "h自评", null, null);
        assertTrue(validator.validate(List.of(g, h), List.of(g1, h1)).isEmpty());
    }

    @Test
    void e2_lateExtractUnitBecomesGate() {
        //7 型晚关窗单元进入 max() 成闸门
        PerfGroup h = group("h1", "hk1", "2", null);
        PerfGroup g = group("g1", "gk1", "2", "[\"hk1\"]");
        PerfEunit hManual = unit("h-u1", "h1", "hu1", "h自评", "{\"start\":\"D-20\",\"end\":\"D-10\"}", null);
        PerfEunit hExtract = unit("h-u2", "h1", "hu2", "数据提取", "{\"start\":\"D-20\",\"end\":\"D-2\"}", null);
        PerfEunit g1 = unit("g-u1", "g1", "gu1", "g领导", "{\"start\":\"D-5\",\"end\":\"D-1\"}", null);
        List<PerfWindowDependencyValidator.Issue> issues =
                validator.validate(List.of(g, h), List.of(hManual, hExtract, g1));
        assertTrue(issues.stream().anyMatch(i -> i.code().equals("W14") && i.message().contains("D-2")));
    }

    /*--------------------------------- 环检测 ---------------------------------*/

    @Test
    void cycle_directMutualReferenceDetected() {
        PerfGroup a = group("a1", "ak", "2", "[\"bk\"]");
        PerfGroup b = group("b1", "bk", "2", "[\"ak\"]");
        List<PerfWindowDependencyValidator.Issue> issues = validator.validate(List.of(a, b), List.of());
        PerfWindowDependencyValidator.Issue hit = issues.stream()
                .filter(i -> i.message().contains("循环依赖")).findFirst().orElseThrow();
        //D-25：环检测降为 W15 警告，不拦保存
        assertEquals(PerfWindowDependencyValidator.Severity.WARNING, hit.severity());
        assertEquals("W15", hit.code());
    }

    @Test
    void cycle_indirectThreeGroupDetectedOnce() {
        PerfGroup a = group("a1", "ak", "2", "[\"bk\"]");
        PerfGroup b = group("b1", "bk", "2", "[\"ck\"]");
        PerfGroup c = group("c1", "ck", "2", "[\"ak\"]");
        List<PerfWindowDependencyValidator.Issue> issues = validator.validate(List.of(a, b, c), List.of());
        long cycleCount = issues.stream().filter(i -> "W15".equals(i.code())).count();
        assertEquals(1, cycleCount, "同一环从不同入口只报一次");
    }

    @Test
    void cycle_acyclicGraphPasses() {
        PerfGroup a = group("a1", "ak", "2", "[\"bk\"]");
        PerfGroup b = group("b1", "bk", "2", "[\"ck\"]");
        PerfGroup c = group("c1", "ck", "2", null);
        assertFalse(validator.validate(List.of(a, b, c), List.of()).stream()
                .anyMatch(i -> "W15".equals(i.code())));
    }

    /*--------------------------------- 辅助 ---------------------------------*/

    private PerfGroup group(String id, String grpkey, String grouptype, String refgroups) {
        PerfGroup g = new PerfGroup();
        g.setId(id);
        g.setGrpkey(grpkey);
        g.setName(id + "-name");
        g.setGrouptype(grouptype);
        g.setRefgroups(refgroups);
        return g;
    }

    private PerfEunit unit(String id, String groupId, String unitkey, String name,
                           String windjson, String showunits) {
        PerfEunit u = new PerfEunit();
        u.setId(id);
        u.setGroupid(groupId);
        u.setUnitkey(unitkey);
        u.setName(name);
        u.setWindjson(windjson);
        u.setShowunits(showunits);
        u.setSortcode(1);
        return u;
    }
}
