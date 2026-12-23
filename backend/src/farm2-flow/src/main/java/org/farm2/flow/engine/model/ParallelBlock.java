package org.farm2.flow.engine.model;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 并行块结构（{@code FlowParallelBlockAnalyzer} 产出，发布校验与运行时共用）：
 * 一个 fork（实线出边源节点）→ N 条实线支路 → 同一 join（公共汇聚点）。
 *
 * <p>密封块保证：各支路可达集两两交集恰为 {join}，块内无环、出入边密封、不嵌套——
 * "本轮激活集=可能到达集"在结构上成立，隐式 and-join 的等待判定因此可判定。
 *
 * @author SPL
 */
public record ParallelBlock(
        /** fork 节点 ID（实线出边的源节点） */
        String forkId,
        /** join 节点 ID（全部支路的公共汇聚点） */
        String joinId,
        /** 实线支路边（保持 FLOWJSON 边序） */
        List<FlowGraphEdge> solidEdges,
        /** 块内节点集（各支路内部节点并集；不含 join、不含 fork） */
        Set<String> branchNodes,
        /** 各支路各自的块内节点集（实线边 ID → 该支路可达节点；发布校验变量写冲突警告用） */
        Map<String, Set<String>> branchNodesByEdge) {
}
