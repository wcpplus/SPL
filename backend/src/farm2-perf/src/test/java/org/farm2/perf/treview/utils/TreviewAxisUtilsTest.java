package org.farm2.perf.treview.utils;

import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 轴配置工具单测（P6-1）：档数边界、绑定三纪律（TR-6）、落格映射、纯命名轴归一。
 */
class TreviewAxisUtilsTest {

    private AxisConfig.AxisBin bin(String id, String name, List<String> grades) {
        AxisConfig.AxisBin b = new AxisConfig.AxisBin();
        b.setBinId(id);
        b.setBinName(name);
        b.setBindGrades(new ArrayList<>(grades));
        return b;
    }

    private AxisConfig axis(boolean bindCycle, String cycleId, List<AxisConfig.AxisBin> bins) {
        AxisConfig c = new AxisConfig();
        c.setBindCycle(bindCycle);
        c.setCycleId(cycleId);
        c.setBins(bins);
        return c;
    }

    @Test
    void validate_binCountBoundary_twoToSixPass() {
        assertEquals(2, TreviewAxisUtils.validate(axis(false, "NONE",
                List.of(bin("b1", "高", List.of()), bin("b2", "低", List.of())))).getBins().size());
        List<AxisConfig.AxisBin> six = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            six.add(bin("b" + i, "档" + i, List.of()));
        }
        assertEquals(6, TreviewAxisUtils.validate(axis(false, "NONE", six)).getBins().size());
    }

    @Test
    void validate_tooFewOrTooManyBins_rejected() {
        RuntimeException ex1 = assertThrows(RuntimeException.class, () ->
                TreviewAxisUtils.validate(axis(false, "NONE", List.of(bin("b1", "单档", List.of())))));
        assertTrue(ex1.getMessage().contains("轴档数量"));
        List<AxisConfig.AxisBin> seven = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            seven.add(bin("b" + i, "档" + i, List.of()));
        }
        assertThrows(RuntimeException.class, () -> TreviewAxisUtils.validate(axis(false, "NONE", seven)));
    }

    @Test
    void validate_blankOrDuplicateBinName_rejected() {
        assertThrows(RuntimeException.class, () -> TreviewAxisUtils.validate(axis(false, "NONE",
                List.of(bin("b1", "  ", List.of()), bin("b2", "低", List.of())))));
        assertThrows(RuntimeException.class, () -> TreviewAxisUtils.validate(axis(false, "NONE",
                List.of(bin("b1", "同名", List.of()), bin("b2", "同名", List.of())))));
    }

    @Test
    void validate_sameGradeBoundToTwoBins_rejected() {
        // TR-6：同一等次同轴最多绑一个轴档，否则一人算出两个坐标
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                TreviewAxisUtils.validate(axis(true, "cyc1",
                        List.of(bin("b1", "高", List.of("S", "A")), bin("b2", "中", List.of("A"))))));
        assertTrue(ex.getMessage().contains("绑定了多个轴档"));
    }

    @Test
    void validate_fillsDefaults_binIdSortCodeQuotaType() {
        AxisConfig.AxisBin noId = bin("", "高", List.of());
        AxisConfig c = TreviewAxisUtils.validate(axis(false, "NONE",
                List.of(noId, bin("b2", "低", List.of()))));
        assertNotNull(c.getBins().get(0).getBinId());
        assertEquals(1, c.getBins().get(0).getSortCode());
        assertEquals(2, c.getBins().get(1).getSortCode());
        assertEquals(PerfTreviewConstants.QUOTA_NONE, c.getBins().get(0).getQuotaType());
    }

    @Test
    void validate_manualAxis_normalizesCycleToNoneAndClearsPool() {
        AxisConfig c = axis(false, "should-be-cleared",
                List.of(bin("b1", "高", List.of()), bin("b2", "低", List.of())));
        c.setGradePool(new ArrayList<>(List.of(new AxisConfig.GradeOption())));
        TreviewAxisUtils.validate(c);
        assertEquals(PerfTreviewConstants.NONE, c.getCycleId());
        assertTrue(c.getGradePool().isEmpty());
    }

    @Test
    void validate_boundAxisWithoutCycle_rejected() {
        assertThrows(RuntimeException.class, () -> TreviewAxisUtils.validate(axis(true, "NONE",
                List.of(bin("b1", "高", List.of()), bin("b2", "低", List.of())))));
    }

    @Test
    void locateBin_gradeMappingAndUnboundReturnsNone() {
        AxisConfig c = TreviewAxisUtils.validate(axis(true, "cyc1",
                List.of(bin("b1", "高", List.of("S", "A")), bin("b2", "低", List.of("B")))));
        assertEquals("b1", TreviewAxisUtils.locateBin(c, "S"));
        assertEquals("b2", TreviewAxisUtils.locateBin(c, "B"));
        // 漏绑等次 C 不在任何轴档 → NONE（人进待归置）
        assertEquals(PerfTreviewConstants.NONE, TreviewAxisUtils.locateBin(c, "C"));
        assertEquals(PerfTreviewConstants.NONE, TreviewAxisUtils.locateBin(c, null));
    }

    @Test
    void unboundGrades_detectsPoolGradesNotBound() {
        AxisConfig c = axis(true, "cyc1",
                List.of(bin("b1", "高", List.of("S")), bin("b2", "低", List.of())));
        c.setGradePool(List.of(grade("S"), grade("A"), grade("B")));
        List<String> unbound = TreviewAxisUtils.unboundGrades(c);
        assertEquals(List.of("A", "B"), unbound);
    }

    @Test
    void gradeToBinMap_reflectsBinding() {
        AxisConfig c = TreviewAxisUtils.validate(axis(true, "cyc1",
                List.of(bin("b1", "高", List.of("S", "A")), bin("b2", "低", List.of("B")))));
        Map<String, String> map = TreviewAxisUtils.gradeToBinMap(c);
        assertEquals("b1", map.get("S"));
        assertEquals("b1", map.get("A"));
        assertEquals("b2", map.get("B"));
    }

    @Test
    void newBinId_uniqueAcrossCalls() {
        assertNotEquals(TreviewAxisUtils.newBinId(), TreviewAxisUtils.newBinId());
        assertTrue(TreviewAxisUtils.newBinId().startsWith("b"));
    }

    @Test
    void parse_illegalJson_throwsChineseMessage() {
        RuntimeException ex = assertThrows(RuntimeException.class, () -> TreviewAxisUtils.parse("{bad"));
        assertTrue(ex.getMessage().contains("合法 JSON"));
    }

    private AxisConfig.GradeOption grade(String key) {
        AxisConfig.GradeOption g = new AxisConfig.GradeOption();
        g.setGradeKey(key);
        g.setGradeName(key + "名");
        return g;
    }
}
