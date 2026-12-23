package org.farm2.flow.engine.model;

import lombok.Getter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 发布版本解析后的流程图（不可变快照视图）。
 * 版本发布即冻结，故按 VERSIONID 缓存解析结果安全。
 *
 * @author SPL
 */
@Getter
public class FlowGraph {
    /** START 节点 ID */
    private final String startId;
    /** 节点索引（id → 节点），保持 FLOWJSON 节点顺序 */
    private final Map<String, FlowGraphNode> nodes = new LinkedHashMap<>();
    /** 邻接表：节点 id → 出边（保持 FLOWJSON 边顺序） */
    private final Map<String, List<FlowGraphEdge>> outEdges = new LinkedHashMap<>();
    /** 并行块索引（fork 节点 id → 块结构，v0.10.0；FlowParallelBlockAnalyzer 产出，解析后填充） */
    private final Map<String, ParallelBlock> parallelBlocks = new LinkedHashMap<>();

    public FlowGraph(String startId) {
        this.startId = startId;
    }

    public FlowGraphNode node(String id) {
        return nodes.get(id);
    }

    /** 节点出边；无出边返回空列表 */
    public List<FlowGraphEdge> outOf(String nodeId) {
        return outEdges.getOrDefault(nodeId, List.of());
    }

    /** 按连线 ID 查边（崩溃重放/待消费边定位；图小，遍历邻接表）；无则 null */
    public FlowGraphEdge edge(String id) {
        if (id == null) {
            return null;
        }
        for (List<FlowGraphEdge> list : outEdges.values()) {
            for (FlowGraphEdge e : list) {
                if (id.equals(e.getId())) {
                    return e;
                }
            }
        }
        return null;
    }

    public void putNode(FlowGraphNode node) {
        nodes.put(node.getId(), node);
    }

    public void addEdge(FlowGraphEdge edge) {
        outEdges.computeIfAbsent(edge.getSource(), k -> new ArrayList<>()).add(edge);
    }

    /** 注册并行块（fork 激活/支路到达判定用）；Loader 解析后由分析器填充 */
    public void putParallelBlock(ParallelBlock block) {
        parallelBlocks.put(block.forkId(), block);
    }

    /** fork 节点所属并行块；非 fork 返回 null */
    public ParallelBlock parallelBlockOf(String forkId) {
        return parallelBlocks.get(forkId);
    }
}
