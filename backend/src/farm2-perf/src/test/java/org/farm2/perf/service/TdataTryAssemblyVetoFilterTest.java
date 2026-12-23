package org.farm2.perf.service;

import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.impl.TdataTryAssembly;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R43 真机回归：trycalc 评价组卡只显示作用域在本子树内的 VETO 规则账本
 * （作用在根组「总分」的置 0/加减分不能漏到评价组卡，组头取不到分会显"原 — → —"）。
 *
 * @author farm2-perf
 */
class TdataTryAssemblyVetoFilterTest {

    private final TdataTryAssembly assembly = new TdataTryAssembly();

    private Scheme buildScheme() {
        Scheme s = new Scheme();
        s.setProjectId("p1");

        Scheme.Group root = new Scheme.Group();
        root.setId("gr");
        root.setGrpkey("g001");
        root.setName("总分");
        root.setGrouptype("1");
        root.setParentId("NONE");
        root.setTreecode("gr");
        root.setChildaggr("weighted_sum");

        Scheme.Group ge = new Scheme.Group();
        ge.setId("ge");
        ge.setGrpkey("ge");
        ge.setName("目标考评");
        ge.setGrouptype("2");
        ge.setParentId("gr");
        ge.setTreecode("grge");
        ge.setWeight(new BigDecimal("100"));
        ge.setChildaggr("weighted_sum");

        Scheme.Gitem g1 = new Scheme.Gitem();
        g1.setId("i1");
        g1.setGroupId("ge");
        g1.setIndkey("shide");
        g1.setIndname("师德底线");

        s.setGroups(new ArrayList<>(List.of(root, ge)));
        s.setGitems(new ArrayList<>(List.of(g1)));
        s.setRefs(new ArrayList<>());
        s.setParamDefs(new ArrayList<>());
        s.ensureIndexes();
        return s;
    }

    private EngineOutput.VetoFlag flag(String gitemId, String scopeGrpkey, boolean review) {
        EngineOutput.VetoFlag f = new EngineOutput.VetoFlag();
        f.setGitemId(gitemId);
        f.setScopeGrpkey(scopeGrpkey);
        f.setTriggerDesc("x");
        f.setReviewOnly(review);
        return f;
    }

    @SuppressWarnings("unchecked")
    @Test
    void evalGroupSubtreeHidesRootScopedRules() {
        Scheme s = buildScheme();
        EngineOutput out = new EngineOutput();
        out.setWarnings(new ArrayList<>());
        out.setVetoFlags(new ArrayList<>(List.of(
                flag("i1", "g001", false),   //作用根组总分→评价组卡不显示
                flag("i1", "ge", false),     //作用本组→保留
                flag("i1", null, true)       //review 打标挂本组 gitem→保留
        )));

        Map<String, Object> v = assembly.personResult(s, Set.of("ge"), "张三", out, List.of());
        List<EngineOutput.VetoFlag> shown = (List<EngineOutput.VetoFlag>) v.get("vetoFlags");
        assertEquals(2, shown.size());
        assertTrue(shown.stream().anyMatch(f -> "ge".equals(f.getScopeGrpkey())));
        assertTrue(shown.stream().noneMatch(f -> "g001".equals(f.getScopeGrpkey())));
        //作用根组的 1 条进 upstream 指引
        @SuppressWarnings("unchecked")
        List<EngineOutput.VetoFlag> upstream =
                (List<EngineOutput.VetoFlag>) v.get("upstreamVetoFlags");
        assertEquals(1, upstream.size());
        assertEquals("g001", upstream.get(0).getScopeGrpkey());
    }

    @SuppressWarnings("unchecked")
    @Test
    void wholeTreeSubtreeKeepsAll() {
        Scheme s = buildScheme();
        EngineOutput out = new EngineOutput();
        out.setWarnings(new ArrayList<>());
        out.setVetoFlags(new ArrayList<>(List.of(
                flag("i1", "g001", false),
                flag("i1", "ge", false),
                flag("i1", null, true))));

        Map<String, Object> v = assembly.personResult(s, Set.of("gr", "ge"), "张三", out, List.of());
        List<EngineOutput.VetoFlag> shown = (List<EngineOutput.VetoFlag>) v.get("vetoFlags");
        assertEquals(3, shown.size(), "根组卡=全树视图，账本完整");
        assertFalse(shown.isEmpty());
    }

    @SuppressWarnings("unchecked")
    @Test
    void reviewFlagOnOtherGroupHidden() {
        Scheme s = buildScheme();
        //规则挂在另一个评价组（不在子树）：review 打标也不显示
        Scheme.Gitem gOther = new Scheme.Gitem();
        gOther.setId("ix");
        gOther.setGroupId("gx");
        s.getGitems().add(gOther);
        s.ensureIndexes();
        EngineOutput out = new EngineOutput();
        out.setWarnings(new ArrayList<>());
        out.setVetoFlags(new ArrayList<>(List.of(flag("ix", null, true))));

        Map<String, Object> v = assembly.personResult(s, Set.of("ge"), "张三", out, List.of());
        List<EngineOutput.VetoFlag> shown = (List<EngineOutput.VetoFlag>) v.get("vetoFlags");
        assertTrue(shown.isEmpty());
    }
}
