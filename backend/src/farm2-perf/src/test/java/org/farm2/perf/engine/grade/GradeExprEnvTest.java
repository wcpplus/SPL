package org.farm2.perf.engine.grade;

import org.farm2.perf.engine.fn.PerfGradeFunctions;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Vote;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F7-S2：分档树 env 的 __rawItems 合并老票与共评合成票（opt_value 对 4 型组选项生效）。
 * GradeExprEnv 包级可见，测试同包直调 build。
 */
class GradeExprEnvTest {

    private Vote voteWith(String indkey, String valuekey, Object value) {
        Vote.RowValue row = new Vote.RowValue();
        row.setDynId("NONE");
        row.setValues(Map.of(valuekey, value));
        Vote.ItemVote iv = new Vote.ItemVote();
        iv.setIndkey(indkey);
        iv.setGitemId("gid_" + indkey);
        iv.setRows(List.of(row));
        Vote v = new Vote();
        v.setGroupId("g_any");
        v.setUnitId("NONE");
        v.setItems(List.of(iv));
        return v;
    }

    private RosterGradeContext.Member memberWith(List<Vote> votes, List<Vote> shared) {
        EngineInput.Person p = new EngineInput.Person();
        p.setObjkey("u1");
        p.setCoef(BigDecimal.ONE);
        EngineOutput out = new EngineOutput();
        out.setComputable(true);
        out.setWarnings(new ArrayList<>());
        out.setVetoFlags(new ArrayList<>());
        out.setItemScores(new ArrayList<>());
        out.setTicketScores(new ArrayList<>());
        RosterGradeContext.Member m = new RosterGradeContext.Member();
        m.setPerson(p);
        m.setOutput(out);
        m.setEvents(new ArrayList<>());
        m.setVotes(votes);
        m.setSharedVotes(shared);
        return m;
    }

    @Test
    @SuppressWarnings("unchecked")
    void rawItemsMergesVotesAndSharedVotes() {
        //老票 ind_a 选 "x"；共评票同 indkey 选 "y" → opt_value 任一命中语义，两值都在
        Vote envVote = voteWith("ind_a", "grade", "x");
        Vote sharedVote = voteWith("ind_a", "grade", "y");
        RosterGradeContext.Member m = memberWith(List.of(envVote), List.of(sharedVote));

        Map<String, Object> env = GradeExprEnv.build(m, 1L, 10, Map.of(), false);
        Map<String, Map<String, List<String>>> raw =
                (Map<String, Map<String, List<String>>>) env.get(PerfGradeFunctions.ENV_RAW_ITEMS);

        assertTrue(raw.containsKey("ind_a"));
        List<String> grades = raw.get("ind_a").get("grade");
        assertEquals(2, grades.size());
        assertTrue(grades.contains("x") && grades.contains("y"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sharedVotesOnlyAndNullSafety() {
        //只有共评票（纯 4 型方案）：正常装配；数字值不进 rawItems（仅选项字符串）
        Vote sharedVote = voteWith("ind_s", "grade", "a");
        Vote numericVote = voteWith("ind_n", "score", new BigDecimal("90"));
        RosterGradeContext.Member m = memberWith(List.of(), List.of(sharedVote, numericVote));

        Map<String, Object> env = GradeExprEnv.build(m, 1L, 10, Map.of(), false);
        Map<String, Map<String, List<String>>> raw =
                (Map<String, Map<String, List<String>>>) env.get(PerfGradeFunctions.ENV_RAW_ITEMS);

        assertEquals(List.of("a"), raw.get("ind_s").get("grade"));
        //数字型值不入 opt_value 原始项表（外层 indkey 可能有空 map，断言值键不存在）
        assertFalse(raw.getOrDefault("ind_n", Map.of()).containsKey("score"));

        //老装配路径 sharedVotes=null 不炸
        RosterGradeContext.Member legacy = memberWith(List.of(sharedVote), null);
        Map<String, Object> legacyEnv = GradeExprEnv.build(legacy, 1L, 10, Map.of(), false);
        Map<String, Map<String, List<String>>> legacyRaw =
                (Map<String, Map<String, List<String>>>) legacyEnv.get(PerfGradeFunctions.ENV_RAW_ITEMS);
        assertEquals(List.of("a"), legacyRaw.get("ind_s").get("grade"));
    }
}
