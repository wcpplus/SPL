package org.farm2.flow.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.domain.FlowNode;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.FlowGraphEdge;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.flow.enums.FlowNodeType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 发布流程图加载器（M4.2）：flow_version.FLOWJSON（vue-flow 拓扑）+
 * flow_node.PARAS（节点业务参数）解析为 {@link FlowGraph}。
 *
 * <p>发布即冻结，解析结果按 VERSIONID 缓存（拓扑/参数均不可变），
 * 每次办理无需重复解析 JSON。
 *
 * @author SPL
 */
@Component
public class FlowGraphLoader {
    private static final Logger log = LoggerFactory.getLogger(FlowGraphLoader.class);

    private final ObjectMapper objectMapper;
    private final FlowNodeDao flowNodeDao;
    private final Map<String, FlowGraph> cache = new ConcurrentHashMap<>();

    @Autowired
    public FlowGraphLoader(ObjectMapper objectMapper, FlowNodeDao flowNodeDao) {
        this.objectMapper =objectMapper;
        this.flowNodeDao = flowNodeDao;
    }

    /** 按版本行加载流程图（缓存命中免解析） */
    public FlowGraph load(FlowVersion version) {
        if (version == null || version.getId() == null) {
            throw new RuntimeException("流程版本不存在");
        }
        return cache.computeIfAbsent(version.getId(), id -> parse(version));
    }

    private FlowGraph parse(FlowVersion version) {
        JsonNode root;
        try {
            root = objectMapper.readTree(version.getFlowjson() == null ? "" : version.getFlowjson());
        } catch (Exception e) {
            throw new RuntimeException("流程图数据不是合法 JSON，版本:" + version.getId());
        }
        JsonNode nodesNode = root.get("nodes");
        JsonNode edgesNode = root.get("edges");

        FlowGraph graph = null;
        if (nodesNode != null && nodesNode.isArray()) {
            for (JsonNode n : nodesNode) {
                String id = text(n.get("id"));
                if (id.isEmpty()) {
                    throw new RuntimeException("流程图存在无 ID 节点，版本:" + version.getId());
                }
                String type = nodeType(n);
                FlowGraphNode node = new FlowGraphNode();
                node.setId(id);
                node.setType(type);
                node.setTitle(nodeTitle(n, id));
                if (FlowNodeType.START.equals(type) && graph == null) {
                    graph = new FlowGraph(id);
                }
                if (graph != null) {
                    graph.putNode(node);
                }
            }
        }
        if (graph == null) {
            throw new RuntimeException("流程图缺少启动节点，版本:" + version.getId());
        }

        //节点业务参数：flow_node 按版本取行
        for (FlowNode row : flowNodeDao.findByVersionid(version.getId())) {
            FlowGraphNode node = graph.node(row.getNodeid());
            if (node == null || row.getParas() == null || row.getParas().trim().isEmpty()) {
                continue;
            }
            try {
                node.setParas(objectMapper.readValue(row.getParas(), NodeParas.class));
            } catch (Exception e) {
                log.warn("节点 PARAS 解析失败，按无参数处理: version={} node={} {}",
                        version.getId(), row.getNodeid(), e.getMessage());
            }
        }

        if (edgesNode != null && edgesNode.isArray()) {
            for (JsonNode e : edgesNode) {
                String source = text(e.get("source"));
                String target = text(e.get("target"));
                if (!graph.getNodes().containsKey(source) || !graph.getNodes().containsKey(target)) {
                    throw new RuntimeException("流程图存在指向不存在节点的连线，版本:" + version.getId());
                }
                JsonNode data = e.get("data");
                String condition = data == null ? "" : text(data.get("condition"));
                //失败分支标记：顶层 result → data.result 回退（口径与 FlowPublishReview.isDefaultEdge 一致）
                String result = text(e.get("result"));
                if (data != null && result.isEmpty()) {
                    result = text(data.get("result"));
                }
                //并行边标记（v0.10.0 实线）：顶层 parallel → data.parallel 回退，同 result 容错口径
                boolean parallel = "true".equalsIgnoreCase(text(e.get("parallel")));
                if (!parallel && data != null) {
                    parallel = "true".equalsIgnoreCase(text(data.get("parallel")));
                }
                graph.addEdge(new FlowGraphEdge(text(e.get("id")), source, target, condition, result, parallel));
            }
        }

        //并行块识别与密封校验（与发布校验共用分析器；发布期已拦，此处为防御性再验——
        //旧版本数据/直接改库等途径进入的非法结构在加载期明确报错，不带入运行时）
        Map<String, String> titles = new LinkedHashMap<>();
        graph.getNodes().values().forEach(n -> titles.put(n.getId(), n.getTitle()));
        List<FlowGraphEdge> allEdges = new ArrayList<>();
        graph.getOutEdges().values().forEach(allEdges::addAll);
        try {
            FlowParallelBlockAnalyzer.analyze(titles, allEdges)
                    .values().forEach(graph::putParallelBlock);
        } catch (IllegalArgumentException e) {
            throw new RuntimeException(e.getMessage() + "，版本:" + version.getId());
        }
        return graph;
    }

    private String text(JsonNode node) {
        return node == null || node.isNull() ? "" : node.asText("");
    }

    /** 节点业务类型：顶层 type；'default'/空时回退 data.nodetype（与发布校验同口径） */
    private String nodeType(JsonNode node) {
        String type = text(node.get("type"));
        if (!type.isEmpty() && !"default".equals(type)) {
            return type;
        }
        JsonNode data = node.get("data");
        return data == null ? type : text(data.get("nodetype"));
    }

    /** 节点展示名：data.title → data.label → id */
    private String nodeTitle(JsonNode node, String fallback) {
        JsonNode data = node.get("data");
        if (data != null) {
            String title = text(data.get("title"));
            if (!title.isEmpty()) {
                return title;
            }
            String label = text(data.get("label"));
            if (!label.isEmpty()) {
                return label;
            }
        }
        return fallback;
    }
}
