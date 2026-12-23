package org.farm2.perf.utils;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 评价组树路径排序工具（F2c-2 善后）。
 *
 * <p>背景：perf_group.SORTCODE 的语义是「同一父节点下的位次」，跨分支重复（如 A 分支老二与
 * B 分支老二都是 2）。裸按 sortcode 排序会让不同父分支的评价组穿插，同组单元被拆散。
 * 本工具沿 PARENTID 上溯收集每级 sortcode，形成「根→自身」的祖先位次路径，按路径字典序排，
 * 口径严格等于设计器树顺序（TREECODE 预序），且尊重设计器内手动调整的位次——不像 TREECODE
 * 字符串排序那样听随机 ID。
 *
 * <p>快照模型 Scheme.Group 与域模型 PerfGroup 各自映射成 {@link TreeGroup} 后统一入算。
 *
 * @author farm2-perf
 */
public final class PerfTreeOrderUtils {

    /** 缺失排序号/父链断裂时的沉底位次（与旧比较器 Integer.MAX_VALUE 口径一致） */
    public static final int FALLBACK_ORDER = Integer.MAX_VALUE;

    /** 根组父 ID 占位值（perf_group.PARENTID='NONE'） */
    private static final String NO_PARENT = "NONE";

    private PerfTreeOrderUtils() {
    }

    /** 树节点适配器：快照组与域组各自映射一次 */
    public record TreeGroup(String id, String parentId, Integer sortcode) {
    }

    /**
     * 构建 组ID → 根起排序号路径 索引。
     * 路径=沿 parentId 上溯收集每级 sortcode 后反转为根→自身；
     * 父链断裂（父不在集合且非根）前置沉底位，环靠 visited 截断防死循环。
     */
    public static Map<String, List<Integer>> buildGroupPathIndex(Collection<TreeGroup> groups) {
        Map<String, TreeGroup> byId = new LinkedHashMap<>();
        for (TreeGroup g : groups) {
            if (g != null && g.id() != null) {
                byId.put(g.id(), g);
            }
        }
        Map<String, List<Integer>> paths = new LinkedHashMap<>();
        for (String id : byId.keySet()) {
            paths.put(id, pathOf(id, byId));
        }
        return paths;
    }

    private static List<Integer> pathOf(String rootId, Map<String, TreeGroup> byId) {
        LinkedList<Integer> reversed = new LinkedList<>();
        Set<String> visited = new HashSet<>();
        String cur = rootId;
        boolean broken = false;
        while (cur != null && !NO_PARENT.equals(cur) && !cur.isBlank()) {
            if (!visited.add(cur)) {
                //异常环数据：截断防死循环，按断链沉底
                broken = true;
                break;
            }
            TreeGroup node = byId.get(cur);
            if (node == null) {
                //父链断裂：父组不在快照集合内
                broken = true;
                break;
            }
            reversed.addFirst(node.sortcode() == null ? FALLBACK_ORDER : node.sortcode());
            cur = node.parentId();
        }
        if (broken) {
            reversed.addFirst(FALLBACK_ORDER);
        }
        return List.copyOf(reversed);
    }

    /** 两条根起路径字典序比较（逐位比，前缀短者在前；null 路径按沉底） */
    public static int comparePaths(List<Integer> a, List<Integer> b) {
        List<Integer> x = a == null ? List.of(FALLBACK_ORDER) : a;
        List<Integer> y = b == null ? List.of(FALLBACK_ORDER) : b;
        int n = Math.min(x.size(), y.size());
        for (int i = 0; i < n; i++) {
            int cmp = Integer.compare(x.get(i), y.get(i));
            if (cmp != 0) {
                return cmp;
            }
        }
        return Integer.compare(x.size(), y.size());
    }

    /** 组 ID 比较器（按树路径；索引外的未知组沉底；同路径以 ID 兜底保确定性） */
    public static Comparator<String> groupComparator(Map<String, List<Integer>> pathIndex) {
        return (g1, g2) -> {
            int cmp = comparePaths(pathIndex.get(g1), pathIndex.get(g2));
            if (cmp != 0) {
                return cmp;
            }
            return (g1 == null ? "" : g1).compareTo(g2 == null ? "" : g2);
        };
    }

    /**
     * 单元树序比较器：组树路径（主） → 单元 sortcode（null 沉底） → unitId 兜底保确定性。
     *
     * @param pathIndex      {@link #buildGroupPathIndex} 产物
     * @param groupGetter    单元→所属组 ID
     * @param unitSortGetter 单元→排序号（可空）
     * @param unitIdGetter   单元→ID（同序兜底，保证比较与 equals 一致）
     */
    public static <U> Comparator<U> unitComparator(
            Map<String, List<Integer>> pathIndex,
            Function<U, String> groupGetter,
            Function<U, Integer> unitSortGetter,
            Function<U, String> unitIdGetter) {
        return (u1, u2) -> {
            int cmp = comparePaths(pathIndex.get(groupGetter.apply(u1)),
                    pathIndex.get(groupGetter.apply(u2)));
            if (cmp != 0) {
                return cmp;
            }
            Integer s1 = unitSortGetter.apply(u1);
            Integer s2 = unitSortGetter.apply(u2);
            cmp = Integer.compare(s1 == null ? FALLBACK_ORDER : s1,
                    s2 == null ? FALLBACK_ORDER : s2);
            if (cmp != 0) {
                return cmp;
            }
            String id1 = unitIdGetter.apply(u1);
            String id2 = unitIdGetter.apply(u2);
            return (id1 == null ? "" : id1).compareTo(id2 == null ? "" : id2);
        };
    }
}
