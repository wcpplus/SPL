package org.farm2.perf.constant;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F6-4 池级聚合词汇校验：裸词八词、trimmean 百分比 n、count_ratio rate、
 * 选项型白名单与规范化稳定性。
 */
class PerfAggrEnumTest {

    @Test
    void bareWordsRoundTrip() {
        for (String code : List.of("sum", "avg", "max", "min", "first", "last", "count", "median")) {
            PerfAggrEnum.Spec spec = PerfAggrEnum.parse(code);
            assertEquals(code, spec.toCanonical());
            assertEquals(PerfAggrEnum.normalize(code), spec.toCanonical());
        }
    }

    @Test
    void unknownBareWordRejected() {
        assertThrows(IllegalArgumentException.class, () -> PerfAggrEnum.parse("weighted_sum"));
        assertThrows(IllegalArgumentException.class, () -> PerfAggrEnum.parse(""));
        assertThrows(IllegalArgumentException.class, () -> PerfAggrEnum.parse(null));
    }

    @Test
    void parameterizedWordsRejectBareForm() {
        assertThrows(IllegalArgumentException.class, () -> PerfAggrEnum.parse("trimmean"));
        assertThrows(IllegalArgumentException.class, () -> PerfAggrEnum.parse("count_ratio"));
    }

    @Test
    void trimmeanPercentageBounds() {
        assertEquals(0, PerfAggrEnum.parse("{\"fn\":\"trimmean\",\"n\":0}").trimPct());
        assertEquals(20, PerfAggrEnum.parse("{\"fn\":\"trimmean\",\"n\":20}").trimPct());
        assertEquals(50, PerfAggrEnum.parse("{\"fn\":\"trimmean\",\"n\":50}").trimPct());
        assertThrows(IllegalArgumentException.class,
                () -> PerfAggrEnum.parse("{\"fn\":\"trimmean\",\"n\":-1}"));
        assertThrows(IllegalArgumentException.class,
                () -> PerfAggrEnum.parse("{\"fn\":\"trimmean\",\"n\":51}"));
        assertThrows(IllegalArgumentException.class,
                () -> PerfAggrEnum.parse("{\"fn\":\"trimmean\",\"n\":2.5}"));
        assertThrows(IllegalArgumentException.class,
                () -> PerfAggrEnum.parse("{\"fn\":\"trimmean\"}"));
    }

    @Test
    void countRatioRateBoundsAndScale() {
        PerfAggrEnum.Spec spec = PerfAggrEnum.parse("{\"fn\":\"count_ratio\",\"rate\":0.8}");
        assertTrue(spec.isCountRatio());
        assertEquals(new BigDecimal("0.8"), spec.rate());
        //边界 1 合法（100% 达标）；0 与越界非法
        PerfAggrEnum.parse("{\"fn\":\"count_ratio\",\"rate\":1}");
        assertThrows(IllegalArgumentException.class,
                () -> PerfAggrEnum.parse("{\"fn\":\"count_ratio\",\"rate\":0}"));
        assertThrows(IllegalArgumentException.class,
                () -> PerfAggrEnum.parse("{\"fn\":\"count_ratio\",\"rate\":1.2}"));
        //小数位 ≤2
        assertThrows(IllegalArgumentException.class,
                () -> PerfAggrEnum.parse("{\"fn\":\"count_ratio\",\"rate\":0.855}"));
        assertThrows(IllegalArgumentException.class,
                () -> PerfAggrEnum.parse("{\"fn\":\"count_ratio\"}"));
    }

    @Test
    void normalizeIsCanonicalAndStable() {
        String canonical = PerfAggrEnum.normalize("{ \"fn\":\"trimmean\", \"n\": 10 }");
        assertEquals("{\"fn\":\"trimmean\",\"n\":10}", canonical);
        //幂等：规范化串再归一不变
        assertEquals(canonical, PerfAggrEnum.normalize(canonical));
        String ratio = PerfAggrEnum.normalize("{\"fn\":\"count_ratio\",\"rate\":0.8}");
        assertEquals(ratio, PerfAggrEnum.normalize(ratio));
    }

    @Test
    void optionAllowedVocabulary() {
        assertTrue(PerfAggrEnum.allowedForOption(PerfAggrEnum.LAST));
        assertTrue(PerfAggrEnum.allowedForOption(PerfAggrEnum.COUNT_RATIO));
        assertFalse(PerfAggrEnum.allowedForOption(PerfAggrEnum.SUM));
        assertFalse(PerfAggrEnum.allowedForOption(PerfAggrEnum.AVG));
        assertFalse(PerfAggrEnum.allowedForOption(PerfAggrEnum.MEDIAN));
        assertFalse(PerfAggrEnum.allowedForOption(PerfAggrEnum.TRIMMEAN));
    }

    @Test
    void bareFnRejectsParameterJson() {
        //裸词不支持参数形态
        assertThrows(IllegalArgumentException.class,
                () -> PerfAggrEnum.parse("{\"fn\":\"sum\"}"));
        assertThrows(IllegalArgumentException.class,
                () -> PerfAggrEnum.parse("{\"fn\":\"last\"}"));
    }
}
