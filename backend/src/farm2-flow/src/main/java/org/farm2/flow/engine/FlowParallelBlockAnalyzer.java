package org.farm2.flow.engine;

import org.farm2.flow.engine.model.FlowGraphEdge;
import org.farm2.flow.engine.model.ParallelBlock;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 并行块结构分析与密封校验（v0.10.0）：识别 fork（实线出边 ≥2 的源节点）→ N 条实线
 * 支路 → 同一 join（公共汇聚点）的块结构，并执行密封规则；发布校验与运行时图加载
 * 共用同一实现，保证"发布校验通过=运行时必可解析"。
 *
 * <p>密封规则（违反抛 {@link IllegalArgumentException}，消息面向用户、含节点名）：
 * <ol>
 * <li>系统边（result=error/noassignee）不得标实线；</li>
 * <li>fork=实线出边 ≥2 的节点（单条实线不构成块——运行时退化为普通单选边，
 * 发布阶段给"建议改普通连线"警告）；候选 join=实线入边 ≥2 的节点
 * （支路首节点天然只有 1 条实入被排除；零长支路直连 join 时 join 实入 ≥2 成立）；</li>
 * <li>同一 fork 的全部实线支路必须汇合到<b>同一</b> join（无公共点/多公共点均拒）；
 * 支路互斥：各支路块内节点集两两交集恰为 {join}；</li>
 * <li>支路内无环；</li>
 * <li>出边密封：支路内节点出边只能指向块内或 join（不得绕过汇合点跳块外）；</li>
 * <li>入边密封：支路内节点的入线只能来自块内或本 fork（join 的块外入线放行——
 * 块外路径只在 0 条实线命中即未开块时才会执行，运行时安全）；</li>
 * <li>不嵌套：支路内节点指向 join 之外的实线出边拒（指向 join 的实线是支路末段、
 * 豁免）；join 自身任何实线出边拒（链式开下一块也拒，需经普通节点衔接）；</li>
 * <li>单 fork 支路数上限 {@value #MAX_BRANCHES}；</li>
 * <li>兜底：fork 全部实线带条件且无任何无条件虚线出线 → 拒（条件全不满足时无路可走）。</li>
 * </ol>
 *
 * <p>每支路的块内节点集 = 正向可达（遇候选 join 停）∩ 反向可达（自 join 沿入边）——
 * 只含真正落在"支路 → join"路径上的节点；中途岔出又回不到 join 的旁路由出边密封拦截。
 *
 * <p>语义定位（对标）：实线分裂=BPMN 活动级条件出边（包容分裂）；join 按"本轮激活的
 * 实线入边"计数等待=Camunda 7 式令牌计数包容汇聚；密封块=以结构可判定性替代
 * OR-join 全局可达性的不可判定问题。
 *
 * @author SPL
 */
public final class FlowParallelBlockAnalyzer {

    /** 单 fork 支路数上限（扇出护栏：一次 FINISH 事务插 N token+N 作业） */
    public static final int MAX_BRANCHES = 10;

    /** 不得标实线的系统边结果标记 */
    private static final Set<String> SYSTEM_RESULTS = Set.of("error", "noassignee");

    private FlowParallelBlockAnalyzer() {
    }

    /**
     * 分析图中的实线并行块。
     *
     * @param nodeTitles 节点 id → 展示名（错误消息用）
     * @param edges      全部连线（含虚实）
     * @return fork 节点 id → 块结构（保持 fork 首次出现序）；无并行块返回空 Map
     * @throws IllegalArgumentException 密封规则违反
     */
    public static Map<String, ParallelBlock> analyze(Map<String, String> nodeTitles,
                                                     List<FlowGraphEdge> edges) {
        //邻接索引（保持边序）
        Map<String, List<FlowGraphEdge>> out = new LinkedHashMap<>();
        Map<String, List<FlowGraphEdge>> in = new LinkedHashMap<>();
        for (FlowGraphEdge edge : edges) {
            out.computeIfAbsent(edge.getSource(), k -> new ArrayList<>()).add(edge);
            in.computeIfAbsent(edge.getTarget(), k -> new ArrayList<>()).add(edge);
        }

        //系统边禁实线（全部边扫描，不限于 fork 出边）
        for (FlowGraphEdge edge : edges) {
            if (edge.isParallel() && SYSTEM_RESULTS.contains(edge.getResult())) {
                throw new IllegalArgumentException("连线「" + name(nodeTitles, edge.getSource())
                        + " → " + name(nodeTitles, edge.getTarget())
                        + "」是系统分支（失败/无人），不能设为并行连线");
            }
        }

        Map<String, ParallelBlock> blocks = new LinkedHashMap<>();
        for (Map.Entry<String, List<FlowGraphEdge>> entry : out.entrySet()) {
            List<FlowGraphEdge> solid = entry.getValue().stream()
                    .filter(FlowGraphEdge::isParallel).toList();
            //fork=实线出边 ≥2（单条实线不构成块，运行时按普通单选边处理）
            if (solid.size() < 2) {
                continue;
            }
            blocks.put(entry.getKey(),
                    analyzeBlock(nodeTitles, out, in, entry.getKey(), solid));
        }
        return blocks;
    }

    /** 单个 fork 的块分析与全套密封校验 */
    private static ParallelBlock analyzeBlock(Map<String, String> nodeTitles,
                                              Map<String, List<FlowGraphEdge>> out,
                                              Map<String, List<FlowGraphEdge>> in,
                                              String forkId, List<FlowGraphEdge> solid) {
        String forkTitle = name(nodeTitles, forkId);

        //支路数上限
        if (solid.size() > MAX_BRANCHES) {
            throw new IllegalArgumentException("节点「" + forkTitle + "」并行支路数 " + solid.size()
                    + " 超过上限 " + MAX_BRANCHES + "，请收敛分支或拆分流程");
        }

        //支路首节点两两不同
        Set<String> firsts = new HashSet<>();
        for (FlowGraphEdge edge : solid) {
            if (!firsts.add(edge.getTarget())) {
                throw new IllegalArgumentException("节点「" + forkTitle
                        + "」有多条并行连线指向同一节点「" + name(nodeTitles, edge.getTarget()) + "」");
            }
        }

        //兜底：全部实线带条件且无任何无条件虚线出线 → 0 命中时无路可走
        boolean allSolidConditional = solid.stream().allMatch(e ->
                e.getCondition() != null && !e.getCondition().trim().isEmpty());
        if (allSolidConditional) {
            boolean hasDefaultDashed = out.getOrDefault(forkId, List.of()).stream()
                    .anyMatch(e -> !e.isParallel()
                            && (e.getCondition() == null || e.getCondition().trim().isEmpty())
                            && !SYSTEM_RESULTS.contains(e.getResult()));
            if (!hasDefaultDashed) {
                throw new IllegalArgumentException("节点「" + forkTitle
                        + "」的并行连线全部带条件且缺少无条件兜底连线，条件全不满足时流程将无路可走");
            }
        }

        //候选 join 集：实线入边 ≥2 的节点（BFS 展开的停止点；首节点实入=1 天然排除）
        Set<String> joinCandidates = nodesWithSolidInDegree(in, 2);

        //全量受限 BFS 求 R(p)：候选 join 只入集不展开（钉死此停止条件，
        //"join 之后退回重填再入块"的合法环才不会被误判为中途交叉）
        List<Set<String>> reaches = new ArrayList<>();
        for (FlowGraphEdge edge : solid) {
            reaches.add(bfsForward(edge.getTarget(), joinCandidates, out));
        }

        //公共汇合点：交集必须恰为 1 个
        Set<String> intersection = new LinkedHashSet<>(reaches.get(0));
        for (Set<String> reach : reaches) {
            intersection.retainAll(reach);
        }
        if (intersection.isEmpty()) {
            throw new IllegalArgumentException("节点「" + forkTitle
                    + "」的并行支路没有公共汇合点，请将各支路最终连到同一节点"
                    + "（进入汇合点的连线请一并设为并行连线）");
        }
        if (intersection.size() >= 2) {
            //优先识别"末段没开实线"的最常见踩坑：公共节点里存在一个最先相遇点
            //（实线入边不足2、且能到达其余公共节点——其余只是汇合后的下游共享），
            //直接指明该点与修法；真正的支路多次交叉才报通用错误
            Set<String> cyclic = new CycleDetector(out).run(allNodes(out, in));
            String intendedJoin = findIntendedJoin(intersection, cyclic, out, in);
            if (intendedJoin != null) {
                throw new IllegalArgumentException("节点「" + forkTitle
                        + "」的支路汇合点应为「" + name(nodeTitles, intendedJoin)
                        + "」：请将各支路进入该节点的连线开启并行开关（实线）后再发布");
            }
            throw new IllegalArgumentException("节点「" + forkTitle
                    + "」的并行支路存在多个公共汇合/中途交叉（"
                    + names(nodeTitles, intersection) + "），请明确唯一汇合节点或拆分节点");
        }
        String joinId = intersection.iterator().next();
        if (joinId.equals(forkId)) {
            throw new IllegalArgumentException("节点「" + forkTitle
                    + "」的并行支路汇合点不能是分支节点自身");
        }

        //每支路块内节点集 B(p)：正向可达（遇 join 停）∩ 反向可达（自 join 沿入边）
        Set<String> joinOnly = Set.of(joinId);
        Set<String> canReachJoin = bfsBackward(joinId, in);
        Map<String, Set<String>> branchNodesByEdge = new LinkedHashMap<>();
        for (FlowGraphEdge edge : solid) {
            Set<String> forward = bfsForward(edge.getTarget(), joinOnly, out);
            Set<String> nodesOfEdge = new LinkedHashSet<>(forward);
            nodesOfEdge.retainAll(canReachJoin);
            nodesOfEdge.remove(joinId);
            branchNodesByEdge.put(edge.getId(), nodesOfEdge);
        }

        //支路互斥：B(p) ∩ B(q) 必须为空（join 已剔除）
        List<String> edgeIds = new ArrayList<>(branchNodesByEdge.keySet());
        for (int p = 0; p < edgeIds.size(); p++) {
            for (int q = p + 1; q < edgeIds.size(); q++) {
                Set<String> shared = new LinkedHashSet<>(branchNodesByEdge.get(edgeIds.get(p)));
                shared.retainAll(branchNodesByEdge.get(edgeIds.get(q)));
                if (!shared.isEmpty()) {
                    throw new IllegalArgumentException("节点「" + forkTitle + "」的并行支路存在共享节点「"
                            + names(nodeTitles, shared) + "」：共享节点会形成隐式中途汇合，"
                            + "请将各支路分别连到汇合点，或拆分为独立节点");
                }
            }
        }

        //块内节点集（各支路并集）
        Set<String> blockNodes = new LinkedHashSet<>();
        branchNodesByEdge.values().forEach(blockNodes::addAll);

        //块内无环（只看块内子图的边：源与目标都在 blockNodes）
        String cycleNode = findCycleNode(blockNodes, out);
        if (cycleNode != null) {
            throw new IllegalArgumentException("节点「" + name(nodeTitles, cycleNode)
                    + "」所在的并行支路内存在循环：并行块内不允许环，"
                    + "请将回退连线移到汇合点「" + name(nodeTitles, joinId) + "」之后");
        }

        //出边密封：块内节点出边只能指向块内或 join
        for (String nodeId : blockNodes) {
            for (FlowGraphEdge edge : out.getOrDefault(nodeId, List.of())) {
                if (!blockNodes.contains(edge.getTarget()) && !joinId.equals(edge.getTarget())) {
                    throw new IllegalArgumentException("并行支路节点「" + name(nodeTitles, nodeId)
                            + "」的连线绕过汇合点指向块外节点「" + name(nodeTitles, edge.getTarget())
                            + "」：支路内节点只能连向块内或汇合点「" + name(nodeTitles, joinId) + "」");
                }
            }
        }

        //不嵌套：①块内节点的实线出边若指向 join 之外的目标 → 拒（指向 join 的实线是
        //支路自身末段，候选 join 判定要求其必须为实线，豁免）；②join 自身的任何实线
        //出边 → 拒（链式开下一块也拒，需经普通节点衔接）
        for (String nodeId : blockNodes) {
            for (FlowGraphEdge edge : out.getOrDefault(nodeId, List.of())) {
                if (edge.isParallel() && !joinId.equals(edge.getTarget())) {
                    throw new IllegalArgumentException("并行块内节点「" + name(nodeTitles, nodeId)
                            + "」存在并行连线：暂不支持嵌套并行，"
                            + "如需连续并行请在汇合点「" + name(nodeTitles, joinId)
                            + "」之后经普通节点再开新的并行分支");
                }
            }
        }
        for (FlowGraphEdge edge : out.getOrDefault(joinId, List.of())) {
            if (edge.isParallel()) {
                throw new IllegalArgumentException("汇合点「" + name(nodeTitles, joinId)
                        + "」自身存在并行连线：暂不支持链式并行，"
                        + "请在汇合点之后经普通节点再开新的并行分支");
            }
        }

        //入边密封：块内节点的入线只能来自块内或本 fork（join 的块外入线放行：
        //块外路径只在 0 条实线命中即未开块时执行，运行时安全）
        Set<String> allowedSources = new HashSet<>(blockNodes);
        allowedSources.add(forkId);
        for (String nodeId : blockNodes) {
            for (FlowGraphEdge edge : in.getOrDefault(nodeId, List.of())) {
                if (!allowedSources.contains(edge.getSource())) {
                    throw new IllegalArgumentException("节点「" + name(nodeTitles, nodeId)
                            + "」位于并行支路内，但其入线来自块外节点「" + name(nodeTitles, edge.getSource())
                            + "」：块外连线不得进入支路内部，请经汇合点「"
                            + name(nodeTitles, joinId) + "」衔接");
                }
            }
        }

        return new ParallelBlock(forkId, joinId, solid, blockNodes, branchNodesByEdge);
    }

    /**
     * 多公共节点中识别"最先相遇点"（末段没开实线的误报场景）：
     * 实线入边不足 2（没成候选 join）且沿出边能到达其余全部公共节点；
     * 两个公共节点互不相达（真正的多次交叉）→ 返回 null，走通用报错。
     */
    private static String findIntendedJoin(Set<String> commonNodes, Set<String> cyclicNodes,
                                           Map<String, List<FlowGraphEdge>> out,
                                           Map<String, List<FlowGraphEdge>> in) {
        for (String node : commonNodes) {
            if (cyclicNodes.contains(node)) {
                continue;//环上节点：沿环可达其余公共节点，外形与最先相遇点相同，不能采信
            }
            if (solidInDegree(node, in) >= 2) {
                continue;//实线入边≥2 本应是候选（交集不会落到此），防御跳过
            }
            if (bfsForward(node, Set.of(), out).containsAll(commonNodes)) {
                return node;
            }
        }
        return null;
    }

    /** 全图节点集（仅有入边、无出边的节点不在 out 中） */
    private static Set<String> allNodes(Map<String, List<FlowGraphEdge>> out,
                                        Map<String, List<FlowGraphEdge>> in) {
        Set<String> all = new LinkedHashSet<>(out.keySet());
        all.addAll(in.keySet());
        return all;
    }

    /**
     * 环上节点识别（Tarjan 强连通分量）：大小 ≥2 的 SCC 成员、或存在自环的单点，
     * 都在环上。流程图规模小，递归实现。
     */
    private static final class CycleDetector {
        private final Map<String, List<FlowGraphEdge>> out;
        private final Map<String, Integer> index = new HashMap<>();
        private final Map<String, Integer> low = new HashMap<>();
        private final Deque<String> stack = new ArrayDeque<>();
        private final Set<String> onStack = new HashSet<>();
        private final Set<String> cyclic = new HashSet<>();
        private int counter = 0;

        private CycleDetector(Map<String, List<FlowGraphEdge>> out) {
            this.out = out;
        }

        /** 遍历全部节点求 SCC；返回环上节点集 */
        private Set<String> run(Set<String> allNodes) {
            for (String node : allNodes) {
                if (!index.containsKey(node)) {
                    connect(node);
                }
            }
            return cyclic;
        }

        private void connect(String v) {
            index.put(v, counter);
            low.put(v, counter);
            counter++;
            stack.push(v);
            onStack.add(v);
            for (FlowGraphEdge edge : out.getOrDefault(v, List.of())) {
                String w = edge.getTarget();
                Integer wIndex = index.get(w);
                if (wIndex == null) {
                    connect(w);
                    low.put(v, Math.min(low.get(v), low.get(w)));
                } else if (onStack.contains(w)) {
                    low.put(v, Math.min(low.get(v), wIndex));
                }
            }
            if (low.get(v).equals(index.get(v))) {
                Set<String> component = new LinkedHashSet<>();
                String w;
                do {
                    w = stack.pop();
                    onStack.remove(w);
                    component.add(w);
                } while (!w.equals(v));
                //分量 ≥2 即有环；单点分量需查 v→v 自环
                if (component.size() >= 2
                        || out.getOrDefault(v, List.of()).stream()
                                .anyMatch(e -> v.equals(e.getTarget()))) {
                    cyclic.addAll(component);
                }
            }
        }
    }

    /** 节点的实线入边数 */
    private static int solidInDegree(String nodeId, Map<String, List<FlowGraphEdge>> in) {
        int count = 0;
        for (FlowGraphEdge edge : in.getOrDefault(nodeId, List.of())) {
            if (edge.isParallel()) {
                count++;
            }
        }
        return count;
    }

    /** 实线入边数 ≥ threshold 的节点集（候选 join 判定） */
    private static Set<String> nodesWithSolidInDegree(Map<String, List<FlowGraphEdge>> in,
                                                      int threshold) {
        Map<String, Integer> counts = new HashMap<>();
        for (Map.Entry<String, List<FlowGraphEdge>> entry : in.entrySet()) {
            int count = 0;
            for (FlowGraphEdge edge : entry.getValue()) {
                if (edge.isParallel()) {
                    count++;
                }
            }
            if (count >= threshold) {
                counts.put(entry.getKey(), count);
            }
        }
        return new LinkedHashSet<>(counts.keySet());
    }

    /**
     * 正向受限 BFS：从 start 沿出边展开；遇 stopNodes 成员只入集不展开（停止条件）。
     * 零长支路（start 本身是停止点）返回 {start}。
     */
    private static Set<String> bfsForward(String start, Set<String> stopNodes,
                                          Map<String, List<FlowGraphEdge>> out) {
        Set<String> visited = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        visited.add(start);
        if (!stopNodes.contains(start)) {
            queue.add(start);
        }
        while (!queue.isEmpty()) {
            String current = queue.poll();
            for (FlowGraphEdge edge : out.getOrDefault(current, List.of())) {
                if (visited.add(edge.getTarget()) && !stopNodes.contains(edge.getTarget())) {
                    queue.add(edge.getTarget());
                }
            }
        }
        return visited;
    }

    /** 反向 BFS：自 start 沿入边回走（求"能到达 start 的节点集"） */
    private static Set<String> bfsBackward(String start, Map<String, List<FlowGraphEdge>> in) {
        Set<String> visited = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            for (FlowGraphEdge edge : in.getOrDefault(current, List.of())) {
                if (visited.add(edge.getSource())) {
                    queue.add(edge.getSource());
                }
            }
        }
        return visited;
    }

    /** 块内子图环检测（三色 DFS）；有环返回环上任意节点名，无环返回 null */
    private static String findCycleNode(Set<String> blockNodes,
                                        Map<String, List<FlowGraphEdge>> out) {
        Map<String, Integer> color = new LinkedHashMap<>();//0 未访 1 在栈 2 完成
        for (String nodeId : blockNodes) {
            if (color.getOrDefault(nodeId, 0) == 0) {
                String hit = dfs(nodeId, blockNodes, out, color);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    private static String dfs(String nodeId, Set<String> blockNodes,
                              Map<String, List<FlowGraphEdge>> out, Map<String, Integer> color) {
        color.put(nodeId, 1);
        for (FlowGraphEdge edge : out.getOrDefault(nodeId, List.of())) {
            if (!blockNodes.contains(edge.getTarget())) {
                continue;//指向 join/块外的边不构成块内环
            }
            int state = color.getOrDefault(edge.getTarget(), 0);
            if (state == 1) {
                return edge.getTarget();
            }
            if (state == 0) {
                String hit = dfs(edge.getTarget(), blockNodes, out, color);
                if (hit != null) {
                    return hit;
                }
            }
        }
        color.put(nodeId, 2);
        return null;
    }

    private static String name(Map<String, String> nodeTitles, String nodeId) {
        return nodeTitles.getOrDefault(nodeId, nodeId);
    }

    /** 集合内节点名拼接（错误消息用，最多列 3 个） */
    private static String names(Map<String, String> nodeTitles, Set<String> nodeIds) {
        List<String> titles = nodeIds.stream()
                .limit(3).map(id -> name(nodeTitles, id)).toList();
        return String.join("、", titles) + (nodeIds.size() > 3 ? " 等" : "");
    }
}
