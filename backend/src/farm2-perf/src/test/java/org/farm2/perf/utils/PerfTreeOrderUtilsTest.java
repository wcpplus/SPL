package org.farm2.perf.utils;

import org.farm2.perf.utils.PerfTreeOrderUtils.TreeGroup;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 树路径排序单测：跨父分支同 sortcode 不穿插（F2c-2 详情窗交错 bug 回归）、
 * 兄弟听 sortcode 不听 ID、断链/环容错沉底、单元三级比较。
 */
class PerfTreeOrderUtilsTest {

    /*--------------------------------- 夹具 ---------------------------------*/

    /** 仿真机测试床：根-聚合-评价三层，协同/能力 sortcode 同为 2 但父分支不同 */
    private List<TreeGroup> treeBed() {
        return List.of(
                new TreeGroup("root", "NONE", 1),    //总分（根）
                new TreeGroup("agg", "root", 1),     //业绩评估（根下老大）
                new TreeGroup("main", "agg", 1),     //本职工作（agg 下老大）
                new TreeGroup("collab", "agg", 2),   //协同工作（agg 下老二）
                new TreeGroup("ability", "root", 2), //能力评估（根下老二，与 collab 同号不同父）
                new TreeGroup("att", "root", 3));    //态度评估（根下老三）
    }

    /** 单元夹具（泛型不绑业务模型） */
    private record U(String id, String groupId, Integer sortcode) {
    }

    /*--------------------------------- 路径索引 ---------------------------------*/

    @Test
    void pathIndex_builds_root_to_self_sortcode_chain() {
        Map<String, List<Integer>> idx = PerfTreeOrderUtils.buildGroupPathIndex(treeBed());
        assertEquals(List.of(1), idx.get("root"));
        assertEquals(List.of(1, 1), idx.get("agg"));
        assertEquals(List.of(1, 1, 1), idx.get("main"));
        assertEquals(List.of(1, 1, 2), idx.get("collab"));
        assertEquals(List.of(1, 2), idx.get("ability"));
        assertEquals(List.of(1, 3), idx.get("att"));
    }

    @Test
    void groupComparator_keeps_tree_preorder_when_sortcodes_duplicate_across_parents() {
        //bug 回归：旧裸 sortcode 比较下 collab 与 ability 同号 2，两组行穿插
        Map<String, List<Integer>> idx = PerfTreeOrderUtils.buildGroupPathIndex(treeBed());
        List<String> sorted = List.of("att", "ability", "collab", "main", "agg", "root").stream()
                .sorted(PerfTreeOrderUtils.groupComparator(idx))
                .toList();
        assertEquals(List.of("root", "agg", "main", "collab", "ability", "att"), sorted);
    }

    @Test
    void groupComparator_siblings_follow_sortcode_not_id() {
        //TREECODE 字符串排序会听随机 ID；本口径必须听 sortcode：z(1) 在 a(2) 前
        Map<String, List<Integer>> idx = PerfTreeOrderUtils.buildGroupPathIndex(List.of(
                new TreeGroup("root", "NONE", 1),
                new TreeGroup("z", "root", 1),
                new TreeGroup("a", "root", 2)));
        List<String> sorted = List.of("a", "z").stream()
                .sorted(PerfTreeOrderUtils.groupComparator(idx))
                .toList();
        assertEquals(List.of("z", "a"), sorted);
    }

    @Test
    void groupComparator_null_sortcode_sinks_within_siblings() {
        Map<String, List<Integer>> idx = PerfTreeOrderUtils.buildGroupPathIndex(List.of(
                new TreeGroup("root", "NONE", 1),
                new TreeGroup("normal", "root", 9),
                new TreeGroup("nul", "root", null)));
        List<String> sorted = List.of("nul", "normal").stream()
                .sorted(PerfTreeOrderUtils.groupComparator(idx))
                .toList();
        assertEquals(List.of("normal", "nul"), sorted);
    }

    @Test
    void groupComparator_broken_parent_chain_sinks_to_bottom() {
        Map<String, List<Integer>> idx = PerfTreeOrderUtils.buildGroupPathIndex(List.of(
                new TreeGroup("root", "NONE", 1),
                new TreeGroup("orphan", "ghost", 1))); //父 ghost 不在集合
        List<String> sorted = List.of("orphan", "root").stream()
                .sorted(PerfTreeOrderUtils.groupComparator(idx))
                .toList();
        assertEquals(List.of("root", "orphan"), sorted);
        assertEquals(PerfTreeOrderUtils.FALLBACK_ORDER, idx.get("orphan").get(0));
    }

    @Test
    void groupComparator_cyclic_parent_chain_terminates_and_sinks() {
        //异常环数据：a→b→a，必须终止（不挂死）且按断链沉底
        Map<String, List<Integer>> idx = PerfTreeOrderUtils.buildGroupPathIndex(List.of(
                new TreeGroup("root", "NONE", 1),
                new TreeGroup("a", "b", 1),
                new TreeGroup("b", "a", 2)));
        List<String> sorted = List.of("a", "b", "root").stream()
                .sorted(PerfTreeOrderUtils.groupComparator(idx))
                .toList();
        assertEquals("root", sorted.get(0));
        assertEquals(PerfTreeOrderUtils.FALLBACK_ORDER, idx.get("a").get(0));
        assertEquals(PerfTreeOrderUtils.FALLBACK_ORDER, idx.get("b").get(0));
    }

    /*--------------------------------- 单元比较器 ---------------------------------*/

    @Test
    void unitComparator_group_path_then_unit_sort_then_id() {
        Map<String, List<Integer>> idx = PerfTreeOrderUtils.buildGroupPathIndex(treeBed());
        Comparator<U> cmp = PerfTreeOrderUtils.unitComparator(idx,
                U::groupId, U::sortcode, U::id);
        List<U> units = List.of(
                new U("u_ability", "ability", 1), //路径 [1,2]
                new U("u_collab_2", "collab", 2), //路径 [1,1,2]
                new U("u_collab_1", "collab", 1));
        List<String> sorted = units.stream().sorted(cmp).map(U::id).toList();
        //组路径优先（collab 整组在 ability 前），组内再按单元位次
        assertEquals(List.of("u_collab_1", "u_collab_2", "u_ability"), sorted);
    }

    @Test
    void unitComparator_equal_group_and_sort_falls_back_to_id() {
        Map<String, List<Integer>> idx = PerfTreeOrderUtils.buildGroupPathIndex(treeBed());
        Comparator<U> cmp = PerfTreeOrderUtils.unitComparator(idx,
                U::groupId, U::sortcode, U::id);
        List<U> units = List.of(
                new U("z", "main", null),
                new U("a", "main", null));
        List<String> sorted = units.stream().sorted(cmp).map(U::id).toList();
        assertEquals(List.of("a", "z"), sorted); //同组同 null 位次→ID 兜底确定性
    }

    @Test
    void unitComparator_unknown_group_sinks() {
        Map<String, List<Integer>> idx = PerfTreeOrderUtils.buildGroupPathIndex(treeBed());
        Comparator<U> cmp = PerfTreeOrderUtils.unitComparator(idx,
                U::groupId, U::sortcode, U::id);
        List<U> units = List.of(
                new U("ghost_unit", "no_such_group", 1),
                new U("real_unit", "main", 99));
        List<String> sorted = units.stream().sorted(cmp).map(U::id).toList();
        assertEquals(List.of("real_unit", "ghost_unit"), sorted);
    }

    @Test
    void comparePaths_null_treated_as_fallback_and_prefix_shorter_first() {
        assertTrue(PerfTreeOrderUtils.comparePaths(null, List.of(1)) > 0);
        assertTrue(PerfTreeOrderUtils.comparePaths(List.of(1, 1), List.of(1, 1, 1)) < 0); //前缀短者在前
        assertEquals(0, PerfTreeOrderUtils.comparePaths(List.of(1, 2), List.of(1, 2)));
    }
}
