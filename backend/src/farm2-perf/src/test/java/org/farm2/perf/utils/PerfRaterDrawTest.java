package org.farm2.perf.utils;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 确定性抽签（P4-F1-4，详设 §3.10②/§15 确定性重放）。
 */
class PerfRaterDrawTest {

    private List<String> candidates(int n) {
        return IntStream.rangeClosed(1, n)
                .mapToObj(i -> String.format("user%02d", i))
                .collect(Collectors.toList());
    }

    @Test
    void sameSeedSameResult_andStableAcrossInputOrder() {
        List<String> ordered = candidates(20);
        List<String> shuffled = Arrays.asList(
                "user13", "user02", "user20", "user07", "user01", "user15", "user09",
                "user04", "user18", "user11", "user03", "user16", "user08", "user05",
                "user19", "user06", "user10", "user12", "user14", "user17");
        List<String> a = PerfRaterDraw.winners(ordered, 5, "cyc1", "sheet1", "rg1");
        List<String> b = PerfRaterDraw.winners(shuffled, 5, "cyc1", "sheet1", "rg1");
        assertEquals(5, a.size());
        assertEquals(a, b);
        //输出有序
        assertEquals(a.stream().sorted().toList(), a);
        assertTrue(ordered.containsAll(a));
    }

    @Test
    void replayIsDeterministic() {
        List<String> first = PerfRaterDraw.winners(candidates(50), 7, "c", "s", "g");
        List<String> second = PerfRaterDraw.winners(candidates(50), 7, "c", "s", "g");
        assertEquals(first, second);
    }

    @Test
    void differentSheetOrGroupDrawsDifferently() {
        List<String> pool = candidates(30);
        List<String> a = PerfRaterDraw.winners(pool, 10, "c", "sheet1", "rg1");
        List<String> b = PerfRaterDraw.winners(pool, 10, "c", "sheet2", "rg1");
        //不同种子是不同洗牌（30选10 相同概率极低；断言存在差异）
        assertTrue(!a.equals(b));
    }

    @Test
    void nNotLessThanAll_returnsAll() {
        assertEquals(candidates(3), PerfRaterDraw.winners(candidates(3), 3, "c", "s", "g"));
        assertEquals(candidates(3), PerfRaterDraw.winners(candidates(3), 99, "c", "s", "g"));
    }

    @Test
    void edgeCases() {
        assertEquals(List.of(), PerfRaterDraw.winners(candidates(5), 0, "c", "s", "g"));
        assertEquals(List.of(), PerfRaterDraw.winners(Collections.emptyList(), 3, "c", "s", "g"));
        //重复候选去重
        List<String> dup = Arrays.asList("u1", "u2", "u2", "u1", "u3");
        assertEquals(3, PerfRaterDraw.winners(dup, 10, "c", "s", "g").size());
    }

    @Test
    void seedIsStableLong() {
        long s1 = PerfRaterDraw.seed("cyc", "sheet", "rg");
        long s2 = PerfRaterDraw.seed("cyc", "sheet", "rg");
        assertEquals(s1, s2);
    }

    @Test
    void seedLengthPrefixPreventsDelimiterCollision() {
        //无长度前缀时 ("a|b","c","") 与 ("a","b|c","") 同材料；定界后必须不同
        assertTrue(PerfRaterDraw.seed("a|b", "c", "") != PerfRaterDraw.seed("a", "b|c", ""));
    }

    @Test
    void returnedListIsImmutable() {
        List<String> won = PerfRaterDraw.winners(candidates(10), 3, "c", "s", "g");
        assertThrows(UnsupportedOperationException.class, won::clear);
        List<String> all = PerfRaterDraw.winners(candidates(3), 99, "c", "s", "g");
        assertThrows(UnsupportedOperationException.class, all::clear);
        List<String> none = PerfRaterDraw.winners(candidates(3), 0, "c", "s", "g");
        assertThrows(UnsupportedOperationException.class, none::clear);
    }

    @Test
    void inputCollectionNotMutated() {
        List<String> input = new java.util.ArrayList<>(candidates(10));
        PerfRaterDraw.winners(input, 4, "c", "s", "g");
        assertEquals(candidates(10), input, "抽签不得重排/改写调用方集合");
    }
}
