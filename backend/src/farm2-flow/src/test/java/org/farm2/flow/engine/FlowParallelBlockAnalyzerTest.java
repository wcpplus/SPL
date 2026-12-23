package org.farm2.flow.engine;

import org.farm2.flow.engine.model.FlowGraphEdge;
import org.farm2.flow.engine.model.ParallelBlock;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FlowParallelBlockAnalyzer 密封块识别与校验测试（纯内存图，v0.10.0 修正算法）。
 * 覆盖：块识别（末段入 join 必须实线）/零长支路/join 可作 END/单实线不建块/
 * F4 回归（join 后退回重填再入块）/虚线进 join 拒/中途实线汇合自动成 join/
 * 无公共汇合/支路内环/出边密封/嵌套（支路内+join 链式）/入边密封（join 块外入线放行）/
 * 系统边/重复目标/上限/条件实线+虚线兜底。
 */
class FlowParallelBlockAnalyzerTest {

    private static final Map<String, String> TITLES = titles();

    private static Map<String, String> titles() {
        Map<String, String> map = new LinkedHashMap<>();
        String[] ids = {"start", "f", "b1", "b2", "b3", "shared", "j", "end", "end2",
                "r", "outside", "x", "p", "y"};
        for (String id : ids) {
            map.put(id, id.toUpperCase());
        }
        return map;
    }

    /** 虚线边 */
    private static FlowGraphEdge edge(String id, String source, String target) {
        return new FlowGraphEdge(id, source, target, "", "");
    }

    /** 实线边（并行） */
    private static FlowGraphEdge solid(String id, String source, String target) {
        return new FlowGraphEdge(id, source, target, "", "", true);
    }

    /** 带条件实线边 */
    private static FlowGraphEdge solidCond(String id, String source, String target, String cond) {
        return new FlowGraphEdge(id, source, target, cond, "", true);
    }

    private static List<FlowGraphEdge> graph(FlowGraphEdge... edges) {
        return List.of(edges);
    }

    @Test
    void twoBranchesJoinIdentified() {
        //start→f；f 实线×2 → b1/b2；进入 j 的连线也为实线；j→end 虚线
        Map<String, ParallelBlock> blocks = FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                edge("e0", "start", "f"),
                solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                solid("m1", "b1", "j"), solid("m2", "b2", "j"),
                edge("e3", "j", "end")));
        assertEquals(1, blocks.size());
        ParallelBlock block = blocks.get("f");
        assertEquals("j", block.joinId());
        assertEquals(2, block.solidEdges().size());
        assertEquals(java.util.Set.of("b1", "b2"), block.branchNodes());
        assertEquals(java.util.Set.of("b1"), block.branchNodesByEdge().get("s1"));
        assertEquals(java.util.Set.of("b2"), block.branchNodesByEdge().get("s2"));
    }

    @Test
    void joinCanBeEndOrUserForm() {
        //join=END（两路实线直汇 END）
        Map<String, ParallelBlock> blocks = FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                solid("m1", "b1", "end"), solid("m2", "b2", "end")));
        assertEquals("end", blocks.get("f").joinId());
    }

    @Test
    void zeroLengthBranchAllowed() {
        //零长支路：f→j 实线直连（支路首节点即 join）+ 正常支路
        Map<String, ParallelBlock> blocks = FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                solid("s1", "f", "j"), solid("s2", "f", "b2"),
                solid("m2", "b2", "j"), edge("e3", "j", "end")));
        assertEquals("j", blocks.get("f").joinId());
        assertTrue(blocks.get("f").branchNodesByEdge().get("s1").isEmpty());
    }

    @Test
    void noSolidEdgesReturnsEmpty() {
        //全虚线图：无块
        Map<String, ParallelBlock> blocks = FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                edge("e1", "start", "b1"), edge("e2", "b1", "end")));
        assertTrue(blocks.isEmpty());
    }

    @Test
    void singleSolidEdgeReturnsEmpty() {
        //仅 1 条实线出边：不建块（运行时退化为普通单选边）
        Map<String, ParallelBlock> blocks = FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                solid("s1", "f", "b1"), edge("e1", "b1", "end")));
        assertTrue(blocks.isEmpty());
    }

    @Test
    void joinThenLoopBackToForkAllowed() {
        //F4 回归：j 后虚线经 r 退回 f（重填再入块）——候选 join 不展开使其合法
        Map<String, ParallelBlock> blocks = FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                solid("m1", "b1", "j"), solid("m2", "b2", "j"),
                edge("e3", "j", "r"), edge("e4", "r", "f")));
        assertEquals("j", blocks.get("f").joinId());
    }

    @Test
    void dashedIntoJoinRejected() {
        //零长实支路 f→j + 两支路以虚线进 j：j 实入仅 1 不成候选，
        //交集膨胀 {b1?, j}... 实为多公共汇合/无候选口径下拒
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b2"), solid("s3", "f", "j"),
                        edge("m1", "b1", "j"), edge("m2", "b2", "j"),
                        edge("e4", "j", "end"))));
        //j 是可明确识别的最先相遇点：直接指明"进入 j 的连线开实线"，不再报笼统的多汇合
        assertTrue(ex.getMessage().contains("开启并行开关"), ex.getMessage());
        assertTrue(ex.getMessage().contains("J"), ex.getMessage());
    }

    @Test
    void midSharedSolidBecomesJoin() {
        //两支路实线汇到中途 x（x 实入=2 自动成为 join），x→j 虚线续接
        Map<String, ParallelBlock> blocks = FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                solid("m1", "b1", "x"), solid("m2", "b2", "x"),
                edge("e5", "x", "j"), edge("e6", "j", "end")));
        assertEquals("x", blocks.get("f").joinId());
    }

    @Test
    void sharedMiddleNodeDashedRejected() {
        //两支路虚线共经 shared 再虚线到 j：无任何节点实入 ≥2、候选集空，
        //全量展开后交集 {shared,j,end} ≥2 → 拒"多个公共汇合/中途交叉"
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                        edge("e1", "b1", "shared"), edge("e2", "b2", "shared"),
                        edge("e3", "shared", "j"), edge("e4", "j", "end"))));
        //shared 即最先相遇点（开 shared 进入线实线即可让它成为 join），直接指明修法
        assertTrue(ex.getMessage().contains("开启并行开关"), ex.getMessage());
        assertTrue(ex.getMessage().contains("SHARED"), ex.getMessage());
    }

    @Test
    void dashedFinalLegsBeforeSharedTailNamesIntendedJoin() {
        //联调截图同款：支路A 虚线直入 j；支路B 经 b3 虚线入 j；j→r→end
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                        edge("e1", "b1", "j"), edge("e2", "b2", "b3"),
                        edge("e3", "b3", "j"), edge("e4", "j", "r"),
                        edge("e5", "r", "end"))));
        assertTrue(ex.getMessage().contains("开启并行开关"), ex.getMessage());
        assertTrue(ex.getMessage().contains("J"), ex.getMessage());
    }

    @Test
    void trueMultipleCrossingsKeepsGenericMessage() {
        //真正的多次交叉：b1 虚叉到 x/p，b2 虚叉到 x/y，p→y；x→end、y→end2。
        //公共节点 {x,y,end,end2}：x 到不了 y 一侧、y 到不了 x 一侧 → 无最先相遇点，通用报错
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                        edge("e1", "b1", "x"), edge("e2", "b1", "p"),
                        edge("e3", "b2", "x"), edge("e4", "b2", "y"),
                        edge("e5", "p", "y"), edge("e6", "x", "end"),
                        edge("e7", "y", "end2"))));
        assertTrue(ex.getMessage().contains("多个公共汇合"), ex.getMessage());
    }

    @Test
    void cyclicCommonNodeNotNamedIntendedJoin() {
        //两支路虚线共经 x（实入=0），x↔p 成环、p 续到 end：修复前沿环 BFS 使 x
        //"可达其余全部公共节点"被误报为最先相遇点（"汇合点应为 X"）；
        //修复后环上节点 x/p 排除，end 到不了 x/p → 无最先相遇点，通用报错
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                        edge("e1", "b1", "x"), edge("e2", "b2", "x"),
                        edge("e3", "x", "p"), edge("e4", "p", "x"),
                        edge("e5", "p", "end"))));
        assertTrue(ex.getMessage().contains("多个公共汇合"), ex.getMessage());
        assertFalse(ex.getMessage().contains("开启并行开关"), ex.getMessage());
    }

    @Test
    void noCommonJoinRejected() {
        //两支路各以虚线奔向不同 END（END 实入=0 不成候选）→ 无公共汇合点
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                        edge("e1", "b1", "end"), edge("e2", "b2", "end2"))));
        assertTrue(ex.getMessage().contains("没有公共汇合点"), ex.getMessage());
    }

    @Test
    void cycleInsideBranchRejected() {
        //支路内 b1↔b2 虚线环（末段仍实线进 join）→ 拒"循环"
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b3"),
                        edge("e1", "b1", "b2"), edge("e2", "b2", "b1"),
                        solid("m1", "b1", "j"), solid("m3", "b3", "j"),
                        edge("e5", "j", "end"))));
        assertTrue(ex.getMessage().contains("循环"), ex.getMessage());
    }

    @Test
    void branchEdgeOutOfBlockRejected() {
        //b1 实线进 j 之外另有虚线岔到 outside（outside 到不了 j）：
        //join 经块内集识别后，出边密封拒"绕过汇合点"
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                        solid("m1", "b1", "j"), edge("e1", "b1", "outside"),
                        edge("e3", "outside", "end2"),
                        solid("m2", "b2", "j"), edge("e4", "j", "end"))));
        assertTrue(ex.getMessage().contains("绕过汇合点"), ex.getMessage());
    }

    @Test
    void nestedSolidInsideBlockRejected() {
        //支路内 b1 再拉实线到 x（嵌套并行；x 仅虚线进 join）→ 拒
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                        solid("s3", "b1", "x"), solid("m1", "b1", "j"),
                        edge("e3", "x", "j"), solid("m2", "b2", "j"),
                        edge("e4", "j", "end"))));
        assertTrue(ex.getMessage().contains("嵌套"), ex.getMessage());
    }

    @Test
    void joinWithSolidOutEdgeRejected() {
        //join 自身拉实线开下一块（链式块）→ 拒，要求加中间节点
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                        solid("m1", "b1", "j"), solid("m2", "b2", "j"),
                        solid("s3", "j", "x"), edge("e3", "x", "end"))));
        assertTrue(ex.getMessage().contains("链式"), ex.getMessage());
    }

    @Test
    void outsideEdgeIntoBranchNodeRejected() {
        //块外虚线进入支路节点 b1 → 入边密封拒
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        edge("e0", "start", "f"), edge("e5", "start", "outside"),
                        solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                        edge("e6", "outside", "b1"),
                        solid("m1", "b1", "j"), solid("m2", "b2", "j"),
                        edge("e3", "j", "end"))));
        assertTrue(ex.getMessage().contains("块外"), ex.getMessage());
    }

    @Test
    void outsideEdgeIntoJoinAllowed() {
        //块外虚线直入 join：入边密封对 join 放行（块外路径只在未开块时执行，运行时安全）
        Map<String, ParallelBlock> blocks = FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                edge("e0", "start", "f"), edge("e5", "start", "outside"),
                solid("s1", "f", "b1"), solid("s2", "f", "b2"),
                solid("m1", "b1", "j"), solid("m2", "b2", "j"),
                edge("e6", "outside", "j"), edge("e3", "j", "end")));
        assertEquals("j", blocks.get("f").joinId());
    }

    @Test
    void systemEdgeMarkedSolidRejected() {
        //error 系统边标实线 → 拒
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        new FlowGraphEdge("s1", "f", "b1", "", "error", true),
                        edge("e1", "b1", "end"))));
        assertTrue(ex.getMessage().contains("系统分支"), ex.getMessage());
        //noassignee 同口径
        assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        new FlowGraphEdge("s1", "f", "b1", "", "noassignee", true),
                        edge("e1", "b1", "end"))));
    }

    @Test
    void duplicateSolidTargetRejected() {
        //两条实线指向同一首节点 → 拒
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solid("s1", "f", "b1"), solid("s2", "f", "b1"),
                        edge("e1", "b1", "end"))));
        assertTrue(ex.getMessage().contains("同一节点"), ex.getMessage());
    }

    @Test
    void tooManyBranchesRejected() {
        //支路数超上限 10 → 拒（11 条实线指向不同占位）
        List<FlowGraphEdge> edges = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            edges.add(solid("s" + i, "f", "n" + i));
        }
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, edges));
        assertTrue(ex.getMessage().contains("上限"), ex.getMessage());
    }

    @Test
    void allConditionalSolidWithoutDashedDefaultRejected() {
        //2 条实线全带条件且无虚线兜底出线 → 拒（0 命中无路可走）
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                        solidCond("s1", "f", "b1", "form.x=='1'"),
                        solidCond("s2", "f", "b2", "form.x=='2'"),
                        edge("e1", "b1", "end"), edge("e2", "b2", "end"))));
        assertTrue(ex.getMessage().contains("兜底"), ex.getMessage());
    }

    @Test
    void conditionalSolidWithDashedDefaultAllowed() {
        //2 条实线（1 条带条件）+ 无条件虚线兜底 f→b3；b1/b2 实线汇 end、b3 虚线到 end
        Map<String, ParallelBlock> blocks = FlowParallelBlockAnalyzer.analyze(TITLES, graph(
                solidCond("s1", "f", "b1", "form.x=='1'"),
                solid("s2", "f", "b2"),
                edge("d1", "f", "b3"),
                solid("m1", "b1", "end"), solid("m2", "b2", "end"),
                edge("e3", "b3", "end")));
        assertEquals("end", blocks.get("f").joinId());
    }
}
