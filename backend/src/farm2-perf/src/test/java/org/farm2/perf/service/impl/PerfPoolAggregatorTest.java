package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfAggrEnum;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfDataValue;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F6-4 池级折叠器黄金值：十聚合的数值口径、确定性排序、截尾降级、达标率 0~1、选项 A10。
 */
class PerfPoolAggregatorTest {

    private PerfDataRegister numberRegister(BigDecimal maxval, Integer scale) {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg1");
        r.setValuetype("3");
        r.setMaxval(maxval);
        r.setScale(scale);
        return r;
    }

    private PerfDataRegister optionRegister() {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg2");
        r.setValuetype("11");
        r.setOptionsjson("[{\"label\":\"满意\",\"value\":\"opt_a\",\"score\":100},"
                + "{\"label\":\"一般\",\"value\":\"opt_b\",\"score\":60}]");
        return r;
    }

    /** 数字池行（id/发生日/接收时间/值） */
    private PerfDataValue numRow(String id, String occur, String receive, String val) {
        PerfDataValue v = new PerfDataValue();
        v.setId(id);
        v.setOccurdate(occur);
        v.setReceivetime(receive);
        v.setNumval(new BigDecimal(val));
        return v;
    }

    private PerfDataValue optRow(String id, String occur, String receive, String opt) {
        PerfDataValue v = new PerfDataValue();
        v.setId(id);
        v.setOccurdate(occur);
        v.setReceivetime(receive);
        v.setOptval(opt);
        return v;
    }

    private List<PerfDataValue> numRows(int... vals) {
        List<PerfDataValue> rows = new ArrayList<>();
        for (int i = 0; i < vals.length; i++) {
            rows.add(numRow("id" + (i + 1), "2026010" + (i + 1), "2026010" + (i + 1) + "100000",
                    String.valueOf(vals[i])));
        }
        return rows;
    }

    private PerfPoolAggregator.Fold fold(List<PerfDataValue> rows, PerfDataRegister reg, String aggr) {
        return PerfPoolAggregator.fold(rows, reg, PerfAggrEnum.parse(aggr));
    }

    @Test
    void numericBasicAggregations() {
        List<PerfDataValue> rows = numRows(10, 20, 30, 40);
        PerfDataRegister reg = numberRegister(new BigDecimal("100"), 2);
        assertEquals(new BigDecimal("100"), fold(rows, reg, "sum").value());
        assertEquals(new BigDecimal("25.000000"), fold(rows, reg, "avg").value());
        assertEquals(new BigDecimal("40"), fold(rows, reg, "max").value());
        assertEquals(new BigDecimal("10"), fold(rows, reg, "min").value());
        assertEquals(new BigDecimal("4"), fold(rows, reg, "count").value());
        assertEquals(new BigDecimal("10"), fold(rows, reg, "first").value());
        assertEquals(new BigDecimal("40"), fold(rows, reg, "last").value());
        //SRCIDS 按时序全量携带
        assertEquals(List.of("id1", "id2", "id3", "id4"), fold(rows, reg, "sum").srcIds());
    }

    @Test
    void firstLastDeterministicOnTies() {
        //同发生日按接收时间、再按 ID 确定性排序：a(09:00) → m(12:00) → z(12:00，ID 序在后)
        List<PerfDataValue> rows = List.of(
                numRow("z", "20260101", "20260101120000", "20"),
                numRow("a", "20260101", "20260101090000", "10"),
                numRow("m", "20260101", "20260101120000", "30"));
        PerfDataRegister reg = numberRegister(new BigDecimal("100"), 2);
        assertEquals(new BigDecimal("10"), fold(rows, reg, "first").value());
        //末位是同接收时间下 ID 最大的 z（值 20），不是 m 的 30
        assertEquals(new BigDecimal("20"), fold(rows, reg, "last").value());
        assertEquals(List.of("a", "m", "z"), fold(rows, reg, "last").srcIds());
    }

    @Test
    void medianOddAndEven() {
        PerfDataRegister reg = numberRegister(new BigDecimal("100"), 2);
        assertEquals(new BigDecimal("20"), fold(numRows(10, 20, 30), reg, "median").value());
        assertEquals(new BigDecimal("25.000000"), fold(numRows(10, 20, 30, 40), reg, "median").value());
    }

    @Test
    void trimmeanTrimsByPercentageAndDegrades() {
        PerfDataRegister reg = numberRegister(new BigDecimal("100"), 2);
        //10 行 1..10，n=20%：k=2，截去 1,2 与 9,10，剩余 3..8 均值=33/6=5.5
        List<PerfDataValue> ten = numRows(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        PerfPoolAggregator.Fold f = fold(ten, reg, "{\"fn\":\"trimmean\",\"n\":20}");
        assertEquals(new BigDecimal("5.500000"), f.value());
        assertFalse(f.degraded());
        //5 行，n=50%：k=2，剩余 1 行<3 → 降级全量 avg=3
        PerfPoolAggregator.Fold degraded = fold(numRows(1, 2, 3, 4, 5), reg,
                "{\"fn\":\"trimmean\",\"n\":50}");
        assertEquals(new BigDecimal("3.000000"), degraded.value());
        assertTrue(degraded.degraded());
        //n=0 不截，等同全量均值
        assertEquals(new BigDecimal("5.500000"), fold(ten, reg, "{\"fn\":\"trimmean\",\"n\":0}").value());
    }

    @Test
    void numericCountRatioOutputsZeroToOne() {
        PerfDataRegister reg = numberRegister(new BigDecimal("100"), 2);
        //阈值=100×0.8=80；90/80/100 达标，70 不达标 → 3/4=0.75
        List<PerfDataValue> rows = numRows(90, 80, 70, 100);
        PerfPoolAggregator.Fold f = fold(rows, reg, "{\"fn\":\"count_ratio\",\"rate\":0.8}");
        assertEquals(new BigDecimal("0.750000"), f.value());
        //全达标=1
        assertEquals(new BigDecimal("1.000000"),
                fold(numRows(80, 100), reg, "{\"fn\":\"count_ratio\",\"rate\":0.8}").value());
    }

    @Test
    void optionLastPicksLatestRow() {
        PerfDataRegister reg = optionRegister();
        //A10：同发生日按接收时间取最新选项值（输出字符串，不是档分）
        List<PerfDataValue> rows = List.of(
                optRow("o1", "20260101", "20260101090000", "opt_a"),
                optRow("o2", "20260101", "20260101150000", "opt_b"));
        PerfPoolAggregator.Fold f = fold(rows, reg, "last");
        assertEquals("opt_b", f.value());
        assertEquals(List.of("o1", "o2"), f.srcIds());
    }

    @Test
    void optionCountRatioByOptionScore() {
        PerfDataRegister reg = optionRegister();
        //满分 100，rate=0.8 → 阈值 80；opt_a(100) 达标、opt_b(60) 不达标
        List<PerfDataValue> rows = List.of(
                optRow("o1", "20260101", "20260101090000", "opt_a"),
                optRow("o2", "20260102", "20260102090000", "opt_b"),
                optRow("o3", "20260103", "20260103090000", "opt_a"));
        PerfPoolAggregator.Fold f = fold(rows, reg, "{\"fn\":\"count_ratio\",\"rate\":0.8}");
        assertEquals(new BigDecimal("0.666667"), f.value());
        //清单外选项按不达标计，不抛异常
        List<PerfDataValue> dirty = new ArrayList<>(rows);
        dirty.add(optRow("o4", "20260104", "20260104090000", "opt_gone"));
        assertEquals(new BigDecimal("0.500000"),
                fold(dirty, reg, "{\"fn\":\"count_ratio\",\"rate\":0.8}").value());
    }

    @Test
    void numericCountRatioMissingMaxvalThrowsChinese() {
        //L2 纵深防御：保存期已拦，运行期快照漂移时给中文语义异常而非裸 NPE
        PerfDataRegister noMax = numberRegister(null, 2);
        assertThrows(IllegalArgumentException.class,
                () -> fold(numRows(90, 80), noMax, "{\"fn\":\"count_ratio\",\"rate\":0.8}"));
    }

    @Test
    void emptyInputRejected() {
        //零行必须由空值三策在调用前消化，折叠器不兜底
        assertThrows(IllegalArgumentException.class,
                () -> PerfPoolAggregator.fold(List.of(), numberRegister(new BigDecimal("100"), 2),
                        PerfAggrEnum.parse("sum")));
    }
}
