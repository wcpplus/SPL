package org.farm2.flow.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.base.event.EventDefinition;
import org.farm2.base.event.EventKey;
import org.farm2.base.event.EventParamSpec;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.registry.EventDefinitionRegistry;
import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.flow.dto.FlowVarLeaf;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionRegistry;
import org.farm2.flow.node.FlowBizMapping;
import org.farm2.flow.node.FlowDynamicField;
import org.farm2.flow.node.FlowDynamicFieldRegistry;
import org.farm2.flow.engine.FlowAssigneeRule;
import org.farm2.flow.engine.FlowConditionEvaluator;
import org.farm2.flow.engine.FlowParallelBlockAnalyzer;
import org.farm2.flow.engine.FlowTimerTriggerResolver;
import org.farm2.flow.engine.model.AiOutputDecl;
import org.farm2.flow.engine.model.FlowGraphEdge;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.flow.engine.model.ParallelBlock;
import org.farm2.flow.enums.FlowNodeType;
import org.farm2.flow.enums.FlowVariableType;
import org.farm2.flow.face.AiAppRunFace;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 流程发布评审视图：同一份 FLOWJSON 只解析一次，结构校验与警告收集共用
 * 节点/边索引与并行块分析结果（v0.11 启动前发布链收敛重构）。
 *
 * <p>构造阶段只做 JSON 解析与节点/邻接索引（报错顺序与原
 * FlowPublishValidator 逐条一致）；并行块分析在结构校验走到该步时才
 * 懒加载执行，警告阶段复用同一份结果。
 *
 * <p>FLOWJSON 约定（vue-flow 序列化）：{nodes:[{id,type,...}],
 * edges:[{id,source,target,data:{condition}}]}；节点 type=业务类型
 * （START/USER_FORM/END…），'default'/空容错回退 data.nodetype；
 * 连线条件为空=无条件兜底边。
 *
 * @author SPL
 */
final class FlowPublishReview {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** AI 输出名/JSON 模板 key 合法标识（与 AiOutputExtractor.NAME_PATTERN 同口径） */
    private static final Pattern AI_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /** 动态映射写入模式（PARAS 缺省 OVERWRITE；APPEND 仅多值字段） */
    private static final String MODE_OVERWRITE = "OVERWRITE";
    private static final String MODE_APPEND = "APPEND";

    private final List<JsonNode> nodes;
    private final List<JsonNode> edges;
    private final Map<String, JsonNode> nodeById = new HashMap<>();
    private final List<String> startIds = new ArrayList<>();
    private final List<String> endIds = new ArrayList<>();
    private final Map<String, List<JsonNode>> outEdges = new HashMap<>();
    private final Map<String, List<JsonNode>> inEdges = new HashMap<>();

    /** 运行时边模型（喂 Analyzer；懒加载） */
    private List<FlowGraphEdge> modelEdges;
    /** Analyzer 块结构（懒加载；validate 与 warnings 共用） */
    private Map<String, ParallelBlock> blocks;

    private FlowPublishReview(List<JsonNode> nodes, List<JsonNode> edges) {
        this.nodes = nodes;
        this.edges = edges;
    }

    /**
     * 解析 FLOWJSON 并建节点/邻接索引；不合法抛 RuntimeException（message 面向用户）。
     */
    static FlowPublishReview of(String flowjson) {
        JsonNode root;
        try {
            root = MAPPER.readTree(flowjson == null ? "" : flowjson);
        } catch (Exception e) {
            throw new RuntimeException("流程图数据不是合法 JSON，无法发布");
        }
        JsonNode nodesNode = root.get("nodes");
        JsonNode edgesNode = root.get("edges");
        List<JsonNode> nodes = new ArrayList<>();
        List<JsonNode> edges = new ArrayList<>();
        if (nodesNode != null && nodesNode.isArray()) {
            nodesNode.forEach(nodes::add);
        }
        if (edgesNode != null && edgesNode.isArray()) {
            edgesNode.forEach(edges::add);
        }
        if (nodes.isEmpty()) {
            throw new RuntimeException("流程图为空，无法发布");
        }

        FlowPublishReview review = new FlowPublishReview(nodes, edges);

        //节点索引
        for (JsonNode node : nodes) {
            String id = review.text(node.get("id"));
            String type = review.typeOf(node);
            if (id.isEmpty()) {
                throw new RuntimeException("存在无 ID 的节点，无法发布");
            }
            review.nodeById.put(id, node);
            if (FlowNodeType.START.equals(type)) {
                review.startIds.add(id);
            }
            if (FlowNodeType.END.equals(type)) {
                review.endIds.add(id);
            }
        }
        if (review.startIds.size() != 1) {
            throw new RuntimeException("流程必须恰有 1 个启动节点，当前 "
                    + review.startIds.size() + " 个");
        }
        if (review.endIds.isEmpty()) {
            throw new RuntimeException("流程至少需要 1 个结束节点");
        }

        //邻接表（出/入）
        for (JsonNode edge : edges) {
            String source = review.text(edge.get("source"));
            String target = review.text(edge.get("target"));
            if (!review.nodeById.containsKey(source) || !review.nodeById.containsKey(target)) {
                throw new RuntimeException("存在指向不存在节点的连线，无法发布");
            }
            review.outEdges.computeIfAbsent(source, k -> new ArrayList<>()).add(edge);
            review.inEdges.computeIfAbsent(target, k -> new ArrayList<>()).add(edge);
        }
        return review;
    }

    /**
     * 结构校验：不合法抛 RuntimeException（message 面向用户）。
     *
     * @param knownLeaves 当前画布节点清单下可用变量叶子（key→类型；变量存在性与类型兼容校验；null=空）
     */
    void validate(FlowConditionEvaluator conditionEvaluator,
                  List<FlowNodeDto> nodeDtos, AiAppRunFace aiRunFace,
                  FlowBizActionRegistry bizRegistry,
                  FlowDynamicFieldRegistry dynamicRegistry,
                  Map<String, FlowVarLeaf> knownLeaves, boolean testMode) {
        if (knownLeaves == null) {
            knownLeaves = Map.of();
        }
        Set<String> knownVarKeys = knownLeaves.keySet();

        //START 无入线、END 无出线
        if (!inEdges.getOrDefault(startIds.get(0), List.of()).isEmpty()) {
            throw new RuntimeException("启动节点不允许有入线");
        }
        for (String endId : endIds) {
            if (!outEdges.getOrDefault(endId, List.of()).isEmpty()) {
                throw new RuntimeException("结束节点不允许有出线");
            }
        }

        //多出线节点必有 1 条无条件兜底线（连线上标记 result='error' 的失败分支不充当兜底；
        //实线无条件边同样充当兜底——0 条实线命中时按虚线规则走该边）
        for (Map.Entry<String, List<JsonNode>> entry : outEdges.entrySet()) {
            List<JsonNode> outs = entry.getValue();
            if (outs.size() >= 2) {
                boolean hasDefault = false;
                for (JsonNode edge : outs) {
                    if (isDefaultEdge(edge)) {
                        hasDefault = true;
                        break;
                    }
                }
                if (!hasDefault) {
                    throw new RuntimeException("节点「" + titleOf(nodeById.get(entry.getKey()))
                            + "」有多条出线但缺少无条件兜底连线");
                }
            }
        }

        //并行块密封校验（v0.10.0 实线）：与运行时图加载共用分析器，"发布校验通过=运行时必可解析"
        blocks();

        //条件表达式发布预编译（失败边条件运行时忽略，跳过）
        for (JsonNode edge : edges) {
            if ("error".equals(resultOf(edge))) {
                continue;
            }
            conditionEvaluator.validateSyntax(conditionOf(edge));
        }

        //AI 节点业务参数校验（PARAS 在 flow_node；face 非 null 时校验应用存在性）
        Map<String, FlowNodeDto> nodeDtoById = new HashMap<>();
        if (nodeDtos != null) {
            for (FlowNodeDto dto : nodeDtos) {
                if (dto != null && dto.getNodeid() != null) {
                    nodeDtoById.put(dto.getNodeid(), dto);
                }
            }
        }
        for (Map.Entry<String, JsonNode> entry : nodeById.entrySet()) {
            if (!FlowNodeType.AI_NODE.equals(typeOf(entry.getValue()))) {
                continue;
            }
            String title = titleOf(entry.getValue());
            FlowNodeDto dto = nodeDtoById.get(entry.getKey());
            if (dto == null || dto.getParas() == null || dto.getParas().isBlank()) {
                throw new RuntimeException("AI 节点「" + title + "」缺少业务参数，无法发布");
            }
            NodeParas aiParas;
            try {
                aiParas = MAPPER.readValue(dto.getParas(), NodeParas.class);
            } catch (Exception e) {
                throw new RuntimeException("AI 节点「" + title + "」业务参数不是合法 JSON，无法发布");
            }
            validateAiNode(title, aiParas, aiRunFace);
        }

        //v0.18.0 SLA：人工节点预警时长校验（两档可单配；双配时要求 warn≤due；0/空=未配置不预警）
        for (Map.Entry<String, JsonNode> entry : nodeById.entrySet()) {
            if (!FlowNodeType.USER_FORM.equals(typeOf(entry.getValue()))) {
                continue;
            }
            FlowNodeDto dto = nodeDtoById.get(entry.getKey());
            if (dto == null || dto.getParas() == null || dto.getParas().isBlank()) {
                continue;
            }
            NodeParas p;
            try {
                p = MAPPER.readValue(dto.getParas(), NodeParas.class);
            } catch (Exception e) {
                continue;//JSON 非法由既有节点参数校验口径拦截
            }
            double warn = p.getWarnHours() == null ? 0d : p.getWarnHours();
            double due = p.getDueHours() == null ? 0d : p.getDueHours();
            String title = titleOf(entry.getValue());
            if (warn < 0 || due < 0) {
                throw new RuntimeException("人工节点「" + title + "」预警/超期时长不能为负数");
            }
            if (warn > 0 && due > 0 && warn > due) {
                throw new RuntimeException("人工节点「" + title + "」预警时长（" + warn
                        + "小时）不能大于超期时长（" + due + "小时）");
            }
        }

        //变量工具节点：零规则放行（纯流转/接线柱）；有规则逐条校验完整性
        for (Map.Entry<String, JsonNode> entry : nodeById.entrySet()) {
            if (!FlowNodeType.VAR_SET.equals(typeOf(entry.getValue()))) {
                continue;
            }
            String title = titleOf(entry.getValue());
            FlowNodeDto dto = nodeDtoById.get(entry.getKey());
            if (dto == null || dto.getParas() == null || dto.getParas().isBlank()) {
                continue;//无参数=零规则纯流转，放行
            }
            NodeParas varParas;
            try {
                varParas = MAPPER.readValue(dto.getParas(), NodeParas.class);
            } catch (Exception e) {
                throw new RuntimeException("变量节点「" + title
                        + "」业务参数不是合法 JSON，无法发布");
            }
            validateVarRules(title, varParas.getVarRules());
        }

        //事件触发节点：事件身份/对象ID模板/参数绑定/人员变量/通知内容校验
        for (Map.Entry<String, JsonNode> entry : nodeById.entrySet()) {
            if (!FlowNodeType.EVENT_TRIGGER.equals(typeOf(entry.getValue()))) {
                continue;
            }
            String title = titleOf(entry.getValue());
            FlowNodeDto dto = nodeDtoById.get(entry.getKey());
            if (dto == null || dto.getParas() == null || dto.getParas().isBlank()) {
                throw new RuntimeException("事件触发节点「" + title + "」缺少业务参数，无法发布");
            }
            NodeParas eventNodeParas;
            try {
                eventNodeParas = MAPPER.readValue(dto.getParas(), NodeParas.class);
            } catch (Exception e) {
                throw new RuntimeException("事件触发节点「" + title
                        + "」业务参数不是合法 JSON，无法发布");
            }
            validateEventTrigger(title, eventNodeParas, knownVarKeys);
        }

        //业务动作节点：动作注册性/静态参数必填与类型/动态映射目标存在性、不重复、模式与 source 类型兼容
        for (Map.Entry<String, JsonNode> entry : nodeById.entrySet()) {
            if (!FlowNodeType.BIZ_ACTION.equals(typeOf(entry.getValue()))) {
                continue;
            }
            String title = titleOf(entry.getValue());
            FlowNodeDto dto = nodeDtoById.get(entry.getKey());
            if (dto == null || dto.getParas() == null || dto.getParas().isBlank()) {
                throw new RuntimeException("业务动作节点「" + title + "」缺少业务参数，无法发布");
            }
            NodeParas bizNodeParas;
            try {
                bizNodeParas = MAPPER.readValue(dto.getParas(), NodeParas.class);
            } catch (Exception e) {
                throw new RuntimeException("业务动作节点「" + title
                        + "」业务参数不是合法 JSON，无法发布");
            }
            validateBizAction(title, bizNodeParas, bizRegistry, dynamicRegistry, knownLeaves);
        }

        //定时等待节点：模式/单位/字段完整性；纯字面量做格式硬校验，含模板变量跳过（运行期再校验）
        for (Map.Entry<String, JsonNode> entry : nodeById.entrySet()) {
            if (!FlowNodeType.TIMER.equals(typeOf(entry.getValue()))) {
                continue;
            }
            String title = titleOf(entry.getValue());
            FlowNodeDto dto = nodeDtoById.get(entry.getKey());
            if (dto == null || dto.getParas() == null || dto.getParas().isBlank()) {
                throw new RuntimeException("定时等待节点「" + title + "」缺少业务参数，无法发布");
            }
            NodeParas timerNodeParas;
            try {
                timerNodeParas = MAPPER.readValue(dto.getParas(), NodeParas.class);
            } catch (Exception e) {
                throw new RuntimeException("定时等待节点「" + title
                        + "」业务参数不是合法 JSON，无法发布");
            }
            validateTimerNode(title, timerNodeParas, testMode);
        }

        //会签节点：USER_FORM 且 countersign=1——完成条件/按钮归类与保留字/办理人校验
        for (Map.Entry<String, JsonNode> entry : nodeById.entrySet()) {
            if (!FlowNodeType.USER_FORM.equals(typeOf(entry.getValue()))) {
                continue;
            }
            String title = titleOf(entry.getValue());
            FlowNodeDto dto = nodeDtoById.get(entry.getKey());
            if (dto == null || dto.getParas() == null || dto.getParas().isBlank()) {
                continue;//无 PARAS：prepareUserForm 运行时按缺参致命，发布期不重复拦
            }
            NodeParas userParas;
            try {
                userParas = MAPPER.readValue(dto.getParas(), NodeParas.class);
            } catch (Exception e) {
                throw new RuntimeException("人工节点「" + title + "」业务参数不是合法 JSON，无法发布");
            }
            if ("1".equals(userParas.getCountersign())) {
                validateCountersign(title, userParas, conditionEvaluator);
            }
        }

        //START 出发 BFS：全部节点可达
        Set<String> reachable = bfs(startIds.get(0), true);
        if (reachable.size() != nodeById.size()) {
            Set<String> unreachable = new HashSet<>(nodeById.keySet());
            unreachable.removeAll(reachable);
            throw new RuntimeException("节点「" + titleOf(nodeById.get(unreachable.iterator().next()))
                    + "」从启动节点不可达，无法发布");
        }

        //反向 BFS：每个节点均可达某个 END
        Set<String> canReachEnd = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>(endIds);
        canReachEnd.addAll(endIds);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            for (JsonNode edge : inEdges.getOrDefault(current, List.of())) {
                String source = text(edge.get("source"));
                if (canReachEnd.add(source)) {
                    queue.add(source);
                }
            }
        }
        for (String nodeId : nodeById.keySet()) {
            if (!canReachEnd.contains(nodeId)) {
                throw new RuntimeException("节点「" + titleOf(nodeById.get(nodeId))
                        + "」无法到达任何结束节点，无法发布");
            }
        }
    }

    /**
     * 收集非阻断发布警告：AI 节点无失败边；并行块相关（v0.10.0：仅 1 条支路、
     * 支路变量写冲突）。
     *
     * @param nodeDtos 节点参数清单（变量写冲突警告需要节点 PARAS；null=跳过该警告）
     * @param bizRegistry 业务动作注册表（零映射警告用；null=跳过该警告）
     */
    List<String> warnings(List<FlowNodeDto> nodeDtos, FlowBizActionRegistry bizRegistry) {
        List<String> warnings = new ArrayList<>();
        for (JsonNode node : nodes) {
            if (!FlowNodeType.AI_NODE.equals(typeOf(node))) {
                continue;
            }
            String id = text(node.get("id"));
            boolean hasErrorEdge = false;
            for (JsonNode edge : edges) {
                if (id.equals(text(edge.get("source")))
                        && "error".equals(resultOf(edge))) {
                    hasErrorEdge = true;
                    break;
                }
            }
            if (!hasErrorEdge) {
                warnings.add("AI 节点「" + titleOf(node)
                        + "」未配置失败分支：AI 调用失败（超时/结果无法解析）时实例将直接置异常，建议配置失败边");
            }
        }

        //各节点实线出边计数（单支路警告用）
        Map<String, Integer> solidOutCount = new HashMap<>();
        for (JsonNode edge : edges) {
            if (parallelOf(edge)) {
                solidOutCount.merge(text(edge.get("source")), 1, Integer::sum);
            }
        }

        //先分析并行块（结构不合法在 validate 阶段已抛错，此处防御性吞掉不重复报）
        Map<String, ParallelBlock> found = blocksQuiet();

        //支路末段豁免：支路节点的唯一实线出边【指向所属块的 join】——这是密封模型的
        //必需组成（进入 join 必须实线），不是"误开并行开关"；仅孤立单实线（不指向
        //任何 join，运行时退化为普通单选边的场景）才保留"建议改普通连线"警告
        Set<String> branchTailNodes = new HashSet<>();
        for (ParallelBlock block : found.values()) {
            for (String nodeId : block.branchNodes()) {
                for (JsonNode edge : edges) {
                    if (text(edge.get("source")).equals(nodeId)
                            && parallelOf(edge)
                            && block.joinId().equals(text(edge.get("target")))) {
                        branchTailNodes.add(nodeId);
                    }
                }
            }
        }
        for (Map.Entry<String, Integer> entry : solidOutCount.entrySet()) {
            if (entry.getValue() == 1 && !branchTailNodes.contains(entry.getKey())) {
                warnings.add("节点「" + titleOf(nodeById.get(entry.getKey()))
                        + "」仅配置 1 条并行连线：单条并行无并发效果，可直接改用普通连线");
            }
        }

        //变量写冲突警告
        if (nodeDtos != null && !found.isEmpty()) {
            warnings.addAll(collectVarConflictWarnings(found, nodeDtos));
        }

        //业务动作零映射警告：声明了动态 schema 但没有映射行=节点空跑不写任何档案字段
        if (bizRegistry != null && nodeDtos != null) {
            Map<String, String> parasByNode = new HashMap<>();
            for (FlowNodeDto d : nodeDtos) {
                if (d != null && d.getNodeid() != null) {
                    parasByNode.put(d.getNodeid(), d.getParas());
                }
            }
            for (JsonNode node : nodes) {
                if (!FlowNodeType.BIZ_ACTION.equals(typeOf(node))) {
                    continue;
                }
                String nodeId = text(node.get("id"));
                NodeParas bp = parseNodeParas(parasByNode.get(nodeId));
                if (bp == null || bp.getActionKey() == null || bp.getActionKey().isBlank()) {
                    continue;
                }
                FlowBizActionHandler handler = bizRegistry.get(bp.getActionKey());
                String schema = handler == null ? null : handler.getDynamicSchema();
                if (schema != null && !schema.isBlank()
                        && (bp.getDynamicMappings() == null || bp.getDynamicMappings().isEmpty())) {
                    warnings.add("业务动作节点「" + titleOf(node)
                            + "」未配置任何字段映射：执行时不写入档案字段，建议配置映射或移除该节点");
                }
            }
        }
        return warnings;
    }

    /** 节点 PARAS JSON → NodeParas（空/非法给 null） */
    private NodeParas parseNodeParas(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, NodeParas.class);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 并行块分析（懒加载）：结构不合法抛 IllegalArgumentException。
     * validate 与真实 publish 流程的 warnings 复用同一份结果。
     */
    private Map<String, ParallelBlock> blocks() {
        if (blocks == null) {
            blocks = FlowParallelBlockAnalyzer.analyze(titles(), modelEdges());
        }
        return blocks;
    }

    /**
     * 并行块分析（warnings 入口独立调用时用）：结构不合法防御性吞掉
     *（validate 阶段已抛错），返回空 Map；已缓存则直接复用。
     */
    private Map<String, ParallelBlock> blocksQuiet() {
        if (blocks == null) {
            try {
                blocks = FlowParallelBlockAnalyzer.analyze(titles(), modelEdges());
            } catch (RuntimeException e) {
                blocks = Map.of();
            }
        }
        return blocks;
    }

    /** 节点 id → 展示名索引（喂 Analyzer 错误消息） */
    private Map<String, String> titles() {
        Map<String, String> titles = new HashMap<>();
        for (JsonNode node : nodes) {
            titles.put(text(node.get("id")), titleOf(node));
        }
        return titles;
    }

    /**
     * 节点 id → data.title（空则回退 id；角色扇出警告原口径，不查 label）。
     */
    Map<String, String> dataTitleOrIds() {
        Map<String, String> titles = new HashMap<>();
        for (JsonNode node : nodes) {
            String id = text(node.get("id"));
            JsonNode data = node.get("data");
            String title = data == null ? "" : text(data.get("title"));
            titles.put(id, title.isEmpty() ? id : title);
        }
        return titles;
    }

    /** FLOWJSON 边集合 → 运行时边模型（喂共用分析器；懒加载） */
    private List<FlowGraphEdge> modelEdges() {
        if (modelEdges == null) {
            List<FlowGraphEdge> list = new ArrayList<>();
            for (JsonNode edge : edges) {
                list.add(new FlowGraphEdge(text(edge.get("id")), text(edge.get("source")),
                        text(edge.get("target")), conditionOf(edge), resultOf(edge),
                        parallelOf(edge)));
            }
            modelEdges = list;
        }
        return modelEdges;
    }

    /**
     * AI 节点业务参数硬校验（M4.4 B.5）：形态必填项、输出声明/JSON 模板、超时容错值。
     */
    private void validateAiNode(String title, NodeParas p, AiAppRunFace face) {
        String mode = p.getAiMode();
        if (!"APP".equals(mode) && !"CHAT".equals(mode)) {
            throw new RuntimeException("AI 节点「" + title + "」未选择有效类型（智能应用/简单问答）");
        }
        if ("APP".equals(mode)) {
            if (p.getAppId() == null || p.getAppId().isBlank()) {
                throw new RuntimeException("AI 节点「" + title + "」未选择智能应用");
            }
            String appId = p.getAppId().trim();
            if (face != null && !face.appExists(appId)) {
                throw new RuntimeException("AI 节点「" + title
                        + "」引用的智能应用不存在：" + appId);
            }
            //槽位输入：槽位仅允许 MSG_FROM_USER/BG_INFO_FROM_USER，模板内容必填（空模板不该出现）
            if (p.getInputs() != null) {
                for (Map.Entry<String, String> en : p.getInputs().entrySet()) {
                    String slot = en.getKey();
                    if (slot == null || (!"MSG_FROM_USER".equals(slot)
                            && !"BG_INFO_FROM_USER".equals(slot))) {
                        throw new RuntimeException("AI 节点「" + title
                                + "」输入的目标槽位非法（仅允许用户消息/背景信息）：" + slot);
                    }
                    if (en.getValue() == null || en.getValue().isBlank()) {
                        throw new RuntimeException("AI 节点「" + title
                                + "」槽位「" + slot + "」未填写模板内容");
                    }
                }
            }
        } else {
            if (p.getLlmClientId() == null || p.getLlmClientId().isBlank()) {
                throw new RuntimeException("AI 节点「" + title + "」未配置模型客户端");
            }
            if (p.getUserPrompt() == null || p.getUserPrompt().isBlank()) {
                throw new RuntimeException("AI 节点「" + title + "」未配置用户提示词");
            }
        }

        String outputMode = p.getOutputMode();
        if (!"TEXT".equals(outputMode) && !"JSON".equals(outputMode)) {
            throw new RuntimeException("AI 节点「" + title + "」未选择有效输出模式（纯文本/JSON）");
        }
        if ("TEXT".equals(outputMode)) {
            List<AiOutputDecl> outputs = p.getOutputs();
            if (outputs == null || outputs.isEmpty()) {
                throw new RuntimeException("AI 节点「" + title + "」纯文本模式未声明任何输出");
            }
            Set<String> names = new LinkedHashSet<>();
            for (AiOutputDecl o : outputs) {
                if (o.getName() == null || !AI_NAME.matcher(o.getName().trim()).matches()) {
                    throw new RuntimeException("AI 节点「" + title
                            + "」存在非法输出名：" + o.getName());
                }
                String name = o.getName().trim();
                if (!names.add(name)) {
                    throw new RuntimeException("AI 节点「" + title
                            + "」输出名重复：" + name);
                }
                if (!FlowVariableType.STRING.equals(o.getVtype())
                        && !FlowVariableType.NUMBER.equals(o.getVtype())
                        && !FlowVariableType.BOOLEAN.equals(o.getVtype())) {
                    throw new RuntimeException("AI 节点「" + title + "」输出「" + name
                            + "」类型非法（仅 S/N/B）：" + o.getVtype());
                }
            }
        } else {
            JsonNode template;
            try {
                template = MAPPER.readTree(p.getJsonTemplate() == null ? "" : p.getJsonTemplate());
            } catch (Exception e) {
                throw new RuntimeException("AI 节点「" + title + "」JSON 模板不是合法 JSON");
            }
            if (template == null || !template.isObject()) {
                throw new RuntimeException("AI 节点「" + title
                        + "」JSON 模板必须是 JSON 对象（{...}）");
            }
            Set<String> keys = new LinkedHashSet<>();
            Iterator<Map.Entry<String, JsonNode>> fields = template.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> f = fields.next();
                if (!AI_NAME.matcher(f.getKey()).matches()) {
                    throw new RuntimeException("AI 节点「" + title
                            + "」JSON 模板存在非法 key：" + f.getKey());
                }
                if (!keys.add(f.getKey())) {
                    throw new RuntimeException("AI 节点「" + title
                            + "」JSON 模板 key 重复：" + f.getKey());
                }
                JsonNode sample = f.getValue();
                if (!sample.isTextual() && !sample.isNumber() && !sample.isBoolean()
                        && !sample.isNull()) {
                    throw new RuntimeException("AI 节点「" + title
                            + "」JSON 模板 key「" + f.getKey()
                            + "」样例值类型不支持（仅字符串/数字/布尔）");
                }
            }
            if (keys.isEmpty()) {
                throw new RuntimeException("AI 节点「" + title
                        + "」JSON 模板未声明任何 key");
            }
        }

        //节点级超时：填了就必须正整数（运行时虽会降级，配置错误应当场修）
        if (p.getNodeTimeout() != null && !p.getNodeTimeout().isBlank()) {
            try {
                if (Long.parseLong(p.getNodeTimeout().trim()) <= 0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                throw new RuntimeException("AI 节点「" + title
                        + "」节点超时配置非法（须为正整数秒）：" + p.getNodeTimeout());
            }
        }
        //节点级容错档：填了就必须合法
        if (p.getTolerance() != null && !p.getTolerance().isBlank()) {
            String t = p.getTolerance().trim();
            if (!"strict".equals(t) && !"standard".equals(t) && !"lenient".equals(t)) {
                throw new RuntimeException("AI 节点「" + title
                        + "」容错档配置非法（strict/standard/lenient）：" + t);
            }
        }
    }

    /**
     * 变量工具节点规则校验：目标 key 合法（小写标识符/点号）且不重复；
     * 模式合法且按模式必填（COPY=源变量、TPL=模板、CONST=常量值）。
     */
    private void validateVarRules(String title,
                                  List<org.farm2.flow.engine.model.VarRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return;//零规则=纯流转
        }
        Set<String> targets = new LinkedHashSet<>();
        for (org.farm2.flow.engine.model.VarRule rule : rules) {
            if (rule == null) {
                continue;
            }
            String target = rule.getTargetKey() == null ? "" : rule.getTargetKey().trim();
            //允许大写/下划线开头：可选系统已有的大写表单 key 变量（如 FLOW_xxx.f001）
            if (!target.matches("^[A-Za-z_][A-Za-z0-9_]*(\\.[a-zA-Z0-9_]+)*$")) {
                throw new RuntimeException("变量节点「" + title
                        + "」目标变量 key 非法（字母开头，字母/数字/下划线/点号）：" + target);
            }
            if (!targets.add(target)) {
                throw new RuntimeException("变量节点「" + title
                        + "」目标变量重复：" + target);
            }
            //目标值类型：空=S 放行；非空须 S/N/B/U/P/O（U/P/O=类型标注，值按文本承载，运行时不做存在性校验）
            String vtype = rule.getVtype() == null ? "" : rule.getVtype().trim();
            if (!vtype.isEmpty() && !FlowVariableType.STRING.equals(vtype)
                    && !FlowVariableType.NUMBER.equals(vtype)
                    && !FlowVariableType.BOOLEAN.equals(vtype)
                    && !FlowVariableType.USER.equals(vtype)
                    && !FlowVariableType.POSITION.equals(vtype)
                    && !FlowVariableType.ORG.equals(vtype)) {
                throw new RuntimeException("变量节点「" + title
                        + "」目标变量类型非法（S 文本/N 数字/B 布尔/U 用户/P 岗位/O 机构）：" + vtype);
            }
            String mode = rule.getMode() == null ? "" : rule.getMode().trim();
            switch (mode) {
                case "COPY" -> {
                    if (rule.getSourceKey() == null || rule.getSourceKey().isBlank()) {
                        throw new RuntimeException("变量节点「" + title
                                + "」规则「" + target + "」为复制变量模式，未指定来源变量");
                    }
                }
                case "TPL" -> {
                    if (rule.getTpl() == null || rule.getTpl().isBlank()) {
                        throw new RuntimeException("变量节点「" + title
                                + "」规则「" + target + "」为模板模式，未填写模板内容");
                    }
                }
                case "CONST" -> {
                    if (rule.getValue() == null || rule.getValue().isBlank()) {
                        throw new RuntimeException("变量节点「" + title
                                + "」规则「" + target + "」为常量模式，未填写常量值");
                    }
                }
                default -> throw new RuntimeException("变量节点「" + title
                        + "」规则「" + target + "」模式非法（复制变量/模板/常量）：" + mode);
            }
        }
    }

    /**
     * 事件触发节点发布硬校验：
     * 事件必选（不再默认）；非排除的流程生命周期事件；对象ID模板按对象必填；
     * 操作人/归属人为模板（字面key或{变量}，不校验变量存在）；
     * 事件参数全部绑定且绑定变量存在；SYSTEM.NOTIFY 必须有内容模板。
     */
    private void validateEventTrigger(String title, NodeParas p, Set<String> knownVarKeys) {
        F2EObjectT eventObj = requireEventEnum(F2EObjectT.class, p.getEventObject());
        F2EActionT eventAct = requireEventEnum(F2EActionT.class, p.getEventAction());
        EventDefinition def = EventDefinitionRegistry.get(new EventKey(eventObj, eventAct));
        if (def == null) {
            throw new RuntimeException("事件触发节点「" + title + "」选择的事件不存在："
                    + eventObj.name() + "." + eventAct.name());
        }
        //排除：手动触发 FLOW_INSTANCE 生命周期事件语义混乱、可能重复通知
        if (eventObj == F2EObjectT.FLOW_INSTANCE
                && (eventAct == F2EActionT.WAIT_USER || eventAct == F2EActionT.FINISH
                        || eventAct == F2EActionT.STOP || eventAct == F2EActionT.ABORT)) {
            throw new RuntimeException("事件触发节点「" + title
                    + "」不允许触发流程生命周期事件：" + eventObj.name() + "." + eventAct.name());
        }
        //对象ID模板：FLOW_INSTANCE/SYSTEM 缺省取实例ID（仅作溯源），其余对象必填
        if (eventObj != F2EObjectT.FLOW_INSTANCE && eventObj != F2EObjectT.SYSTEM
                && (p.getObjectIdTpl() == null || p.getObjectIdTpl().isBlank())) {
            throw new RuntimeException("事件触发节点「" + title + "」对象为 "
                    + eventObj.name() + " 时必须配置对象ID模板");
        }
        //操作人/归属人为模板（字面key或{变量}），不做变量存在性校验；空白走缺省口径
        //事件参数：注册表中每个参数规格都必须绑定，且绑定变量存在
        Map<String, String> paramMap = p.getEventParamMap() == null
                ? Map.of() : p.getEventParamMap();
        for (EventParamSpec spec : def.getParamSpecs().values()) {
            String bound = paramMap.get(spec.getName());
            if (bound == null || bound.isBlank()) {
                throw new RuntimeException("事件触发节点「" + title + "」事件参数「"
                        + spec.getTitle() + "」未绑定上下文变量");
            }
            String boundKey = bound.trim();
            if (!knownVarKeys.contains(boundKey)) {
                throw new RuntimeException("事件触发节点「" + title + "」事件参数「"
                        + spec.getTitle() + "」绑定的变量不存在：" + boundKey);
            }
        }
        //SYSTEM.NOTIFY：无内容的通知在规则侧会被跳过，发布期提前报错
        if (eventObj == F2EObjectT.SYSTEM && eventAct == F2EActionT.NOTIFY
                && (p.getEventContentTpl() == null || p.getEventContentTpl().isBlank())) {
            throw new RuntimeException("事件触发节点「" + title
                    + "」预发送通知需要内容模板");
        }
    }

    /**
     * 业务动作节点发布硬校验：
     * 动作已注册；静态参数必填、绑定变量存在且类型兼容；
     * 动态映射目标存在、不重复、模式合法（APPEND 仅多值字段）、source 变量存在且类型兼容。
     */
    private void validateBizAction(String title, NodeParas p,
                                   FlowBizActionRegistry bizRegistry,
                                   FlowDynamicFieldRegistry dynamicRegistry,
                                   Map<String, FlowVarLeaf> knownLeaves) {
        //设计器允许未选动作先保存（先规划后配置，画布红字警示），发布期硬拦：先给空动作专属文案
        if (p.getActionKey() == null || p.getActionKey().isBlank()) {
            throw new RuntimeException("业务动作节点「" + title + "」未选择业务动作，无法发布");
        }
        FlowBizActionHandler handler = bizRegistry.get(p.getActionKey());
        if (handler == null) {
            throw new RuntimeException("业务动作节点「" + title
                    + "」选择的动作不存在或已注销：" + p.getActionKey());
        }
        //静态参数
        Map<String, String> paramMap = p.getParamMap() == null
                ? Map.of() : p.getParamMap();
        for (FlowBizActionParam declared : handler.getParams()) {
            String bound = paramMap.get(declared.getName());
            if (bound == null || bound.isBlank()) {
                if (declared.isRequired()) {
                    throw new RuntimeException("业务动作节点「" + title + "」参数「"
                            + declared.getNote() + "」未绑定变量");
                }
                continue;
            }
            String key = bound.trim();
            FlowVarLeaf leaf = knownLeaves.get(key);
            if (leaf == null) {
                throw new RuntimeException("业务动作节点「" + title + "」参数「"
                        + declared.getNote() + "」绑定的变量不存在：" + key);
            }
            checkParamSource(title, declared.getNote(), declared.getVtype(), declared.getMultiType(), leaf);
        }
        //动态映射
        String schema = handler.getDynamicSchema();
        if (schema == null || schema.isBlank()) {
            return;
        }
        if (!dynamicRegistry.isRegistered(schema)) {
            throw new RuntimeException("业务动作节点「" + title
                    + "」动态字段定义不存在：" + schema);
        }
        Map<String, FlowDynamicField> fieldMap = new LinkedHashMap<>();
        List<FlowDynamicField> fields = dynamicRegistry.getFields(schema);
        if (fields != null) {
            for (FlowDynamicField f : fields) {
                fieldMap.put(f.getFieldkey(), f);
            }
        }
        List<FlowBizMapping> mappings = p.getDynamicMappings() == null
                ? List.of() : p.getDynamicMappings();
        Set<String> targets = new LinkedHashSet<>();
        for (FlowBizMapping m : mappings) {
            if (m == null || m.getTarget() == null || m.getTarget().isBlank()) {
                continue;
            }
            String target = m.getTarget().trim();
            FlowDynamicField field = fieldMap.get(target);
            if (field == null) {
                throw new RuntimeException("业务动作节点「" + title
                        + "」映射目标字段不存在（档案表单可能已改版）：" + target);
            }
            if (!targets.add(target)) {
                throw new RuntimeException("业务动作节点「" + title
                        + "」目标字段重复映射：" + field.getName());
            }
            String mode = m.getMode() == null || m.getMode().isBlank()
                    ? MODE_OVERWRITE : m.getMode().trim();
            if (!MODE_OVERWRITE.equals(mode) && !MODE_APPEND.equals(mode)) {
                throw new RuntimeException("业务动作节点「" + title + "」字段「"
                        + field.getName() + "」写入模式非法：" + mode);
            }
            if (MODE_APPEND.equals(mode) && !field.isMulti()) {
                throw new RuntimeException("业务动作节点「" + title + "」字段「"
                        + field.getName() + "」不是多值字段，不支持追加");
            }
            String source = m.getSource() == null ? "" : m.getSource().trim();
            if (source.isEmpty()) {
                continue;//未绑定允许（不写入）
            }
            FlowVarLeaf leaf = knownLeaves.get(source);
            if (leaf == null) {
                throw new RuntimeException("业务动作节点「" + title + "」字段「"
                        + field.getName() + "」绑定的变量不存在：" + source);
            }
            checkMappingSource(title, field, leaf);
        }
    }

    /** 静态参数 source↔声明类型兼容（S 可接收 S/N；其余严格） */
    private void checkParamSource(String title, String what, String declared,
                                  String multiType, FlowVarLeaf leaf) {
        String vtype = leaf.getVtype();
        //多值参数（v0.16.0 multiType）：source 必须同类多值叶子（附件只能来附件、多选只能来同型多选）
        if (multiType != null && !multiType.isBlank()) {
            if (!(leaf.isMulti() && multiType.equals(leaf.getMultiType()))) {
                throw new RuntimeException("业务动作节点「" + title + "」参数「" + what
                        + "」绑定的变量类型不兼容（声明多值 " + multiType + "，实际须为同类多值字段）");
            }
            return;
        }
        boolean ok = switch (declared) {
            case FlowVariableType.NUMBER -> FlowVariableType.NUMBER.equals(vtype) && !leaf.isMulti();
            case FlowVariableType.BOOLEAN -> FlowVariableType.BOOLEAN.equals(vtype) && !leaf.isMulti();
            case FlowVariableType.USER -> FlowVariableType.USER.equals(vtype) && !leaf.isMulti();
            case FlowVariableType.POSITION -> FlowVariableType.POSITION.equals(vtype) && !leaf.isMulti();
            case FlowVariableType.ORG -> FlowVariableType.ORG.equals(vtype) && !leaf.isMulti();
            default -> !leaf.isMulti()
                    && (FlowVariableType.STRING.equals(vtype) || FlowVariableType.NUMBER.equals(vtype));
        };
        if (!ok) {
            throw new RuntimeException("业务动作节点「" + title + "」参数「" + what
                    + "」绑定的变量类型不兼容（声明 " + declared + "，实际 " + vtype + "）");
        }
    }

    /** 动态映射 source↔目标字段类型兼容矩阵 */
    private void checkMappingSource(String title, FlowDynamicField field, FlowVarLeaf leaf) {
        String targetType = field.getFieldtype();
        String vtype = leaf.getVtype();
        boolean ok;
        if (field.isMulti()) {
            //多值目标：source 必须同类多值叶子（附件只能来附件、多选只能来同型多选）
            ok = leaf.isMulti() && targetType.equals(leaf.getMultiType());
        } else {
            //标量目标：多值/明细结构源禁止；数字/用户/岗位严格；其余文本类目标接收 S/N
            ok = !leaf.isMulti() && !"A".equals(vtype) && switch (targetType) {
                case "3" -> FlowVariableType.NUMBER.equals(vtype);
                case "9" -> FlowVariableType.USER.equals(vtype);
                case "10" -> FlowVariableType.POSITION.equals(vtype);
                default -> FlowVariableType.STRING.equals(vtype)
                        || FlowVariableType.NUMBER.equals(vtype);
            };
        }
        if (!ok) {
            throw new RuntimeException("业务动作节点「" + title + "」字段「" + field.getName()
                    + "」绑定的变量类型不兼容（目标类型 " + targetType
                    + "，源 " + vtype + (leaf.isMulti() ? "/" + leaf.getMultiType() : "") + "）");
        }
    }

    /** 会签完成条件模式（与前端 flowTypes.ts 口径一致） */
    private static final String CS_VETO = "VETO";
    private static final String CS_ALL = "ALL";
    private static final String CS_ANY = "ANY";
    private static final String CS_RATIO = "RATIO";
    private static final String CS_CUSTOM = "CUSTOM";

    /**
     * 会签节点发布硬校验：完成条件模式 / RATIO 比例 / CUSTOM 表达式语法与变量根 /
     * 按钮归类（同意类≥1、VETO 须否决类、value 保留字与重复）/ 办理人静态规则。
     */
    private void validateCountersign(String title, NodeParas p,
                                     FlowConditionEvaluator conditionEvaluator) {
        //1.完成条件模式（空=默认 VETO）
        String mode = p.getCsMode() == null || p.getCsMode().isBlank()
                ? CS_VETO : p.getCsMode().trim();
        boolean validMode = CS_VETO.equals(mode) || CS_ALL.equals(mode) || CS_ANY.equals(mode)
                || CS_RATIO.equals(mode) || CS_CUSTOM.equals(mode);
        if (!validMode) {
            throw new RuntimeException("会签节点「" + title
                    + "」完成条件模式非法（一票否决/全员收齐/任一/比例/自定义）");
        }

        //2.RATIO：比例为 1~100 整数
        if (CS_RATIO.equals(mode)) {
            String r = p.getCsRatio() == null ? "" : p.getCsRatio().trim();
            int ratio;
            try {
                ratio = Integer.parseInt(r);
            } catch (NumberFormatException e) {
                throw new RuntimeException("会签节点「" + title
                        + "」比例必须为 1~100 的整数，当前值：" + r);
            }
            if (ratio < 1 || ratio > 100) {
                throw new RuntimeException("会签节点「" + title
                        + "」比例必须为 1~100，当前值：" + ratio);
            }
        }

        //3.CUSTOM：通过表达式必填+语法+变量根；否决表达式选填同校验
        if (CS_CUSTOM.equals(mode)) {
            if (p.getCsPassExpr() == null || p.getCsPassExpr().isBlank()) {
                throw new RuntimeException("会签节点「" + title
                        + "」自定义模式须配置通过表达式");
            }
            conditionEvaluator.validateSyntax(p.getCsPassExpr());
            validateCsExprRoots(title, p.getCsPassExpr(), conditionEvaluator);
            if (p.getCsRejectExpr() != null && !p.getCsRejectExpr().isBlank()) {
                conditionEvaluator.validateSyntax(p.getCsRejectExpr());
                validateCsExprRoots(title, p.getCsRejectExpr(), conditionEvaluator);
            }
        }

        //4.按钮：归类计数 + value 保留字/重复
        List<org.farm2.flow.engine.model.NodeAction> actions =
                p.getActions() == null ? List.of() : p.getActions();
        int approveN = 0;
        int rejectN = 0;
        Set<String> values = new HashSet<>();
        for (org.farm2.flow.engine.model.NodeAction a : actions) {
            String v = a.getValue() == null ? "" : a.getValue().trim();
            if (v.isEmpty()) {
                continue;
            }
            if ("TRANSFER".equals(v) || "VOID".equals(v) || "NONE".equals(v)) {
                throw new RuntimeException("会签节点「" + title
                        + "」按钮值不得使用保留字 TRANSFER/VOID/NONE：" + v);
            }
            //会签每个按钮必须归类，否则运行时计数抛"未归类决策"（把问题提前到发布期）
            if (!"approve".equals(a.getVote()) && !"reject".equals(a.getVote())) {
                String label = a.getLabel() == null || a.getLabel().isBlank() ? v : a.getLabel().trim();
                throw new RuntimeException("会签节点「" + title
                        + "」按钮「" + label + "」未归类，请选择同意类/否决类");
            }
            if (!values.add(v)) {
                throw new RuntimeException("会签节点「" + title
                        + "」按钮值重复：" + v);
            }
            if ("approve".equals(a.getVote())) {
                approveN++;
            } else if ("reject".equals(a.getVote())) {
                rejectN++;
            }
        }
        if (approveN == 0) {
            throw new RuntimeException("会签节点「" + title
                    + "」须至少配置 1 个同意类按钮");
        }
        //VETO 无否决类按钮永远无法触发否决 → 硬拒；其余模式无否决类=纯签署语义，放行
        if (rejectN == 0 && CS_VETO.equals(mode)) {
            throw new RuntimeException("会签节点「" + title
                    + "」一票否决模式须配置否决类按钮");
        }

        //5.办理人（动态规则发布期不可判定；USER/ROLE/POSITION 静态规则空 → 拒）
        String rule = FlowAssigneeRule.parse(p.getAssigneeRule()).name();
        if (("USER".equals(rule) || "ROLE".equals(rule) || "POSITION".equals(rule))
                && (p.getAssigneeKeys() == null || p.getAssigneeKeys().isEmpty())) {
            String what = "USER".equals(rule) ? "人员"
                    : "ROLE".equals(rule) ? "角色" : "岗位";
            throw new RuntimeException("会签节点「" + title
                    + "」办理人规则未配置" + what);
        }
    }

    /**
     * CUSTOM 完成表达式变量根白名单：编译 AST 取变量名，根（'.' 前段）仅限 cs/node/sys。
     */
    private void validateCsExprRoots(String title, String expr,
                                     FlowConditionEvaluator conditionEvaluator) {
        for (String full : conditionEvaluator.expressionVariables(expr)) {
            String root = full.contains(".") ? full.substring(0, full.indexOf('.')) : full;
            if (!"cs".equals(root) && !"node".equals(root) && !"sys".equals(root)) {
                throw new RuntimeException("会签节点「" + title
                        + "」完成表达式引用了不允许的变量：" + full
                        + "（仅允许 cs.*/node.*/sys.*）");
            }
        }
    }

    /**
     * 定时等待节点发布硬校验（与 FlowTimerTriggerResolver 同口径常量）。
     * 四种模式分别校验；开放式 TEMPLATE 含 {变量} 时跳过字面格式校验（运行期渲染后再校验），
     * 纯字面量必须为 14 位可解析时间。
     */
    private void validateTimerNode(String title, NodeParas p, boolean testMode) {
        String mode = p.getTimerMode();
        //模式有效性（引用 resolver 常量，避免口径漂移）
        boolean validMode = false;
        for (String m : new String[]{FlowTimerTriggerResolver.MODE_DELAY,
                FlowTimerTriggerResolver.MODE_DATETIME,
                FlowTimerTriggerResolver.MODE_DAILY,
                FlowTimerTriggerResolver.MODE_TEMPLATE}) {
            if (m.equals(mode)) {
                validMode = true;
            }
        }
        if (!validMode) {
            throw new RuntimeException("定时等待节点「" + title
                    + "」未选择有效定时模式（延时等待/指定日期时间/每日时刻/时间模板）");
        }

        if (FlowTimerTriggerResolver.MODE_DELAY.equals(mode)) {
            String unit = p.getDelayUnit();
            //秒单位：试运行放行（快进测试），正式发布拦截
            if (FlowTimerTriggerResolver.UNIT_SECONDS.equals(unit) && !testMode) {
                throw new RuntimeException("定时等待节点「" + title
                        + "」延时单位「秒」仅试运行有效，正式发布请改用分/时/天");
            }
            boolean unitOk = FlowTimerTriggerResolver.UNIT_MINUTES.equals(unit)
                    || FlowTimerTriggerResolver.UNIT_HOURS.equals(unit)
                    || FlowTimerTriggerResolver.UNIT_DAYS.equals(unit)
                    || (testMode && FlowTimerTriggerResolver.UNIT_SECONDS.equals(unit));
            if (!unitOk) {
                throw new RuntimeException("定时等待节点「" + title
                        + "」延时单位无效（支持秒/分/时/天），当前值：" + unit);
            }
            String value = p.getDelayTpl() == null ? "" : p.getDelayTpl().trim();
            if (value.isEmpty()) {
                throw new RuntimeException("定时等待节点「" + title
                        + "」请配置延时数值(delayTpl)");
            }
            if (!isTemplate(value)) {
                long amount;
                try {
                    amount = Long.parseLong(value);
                } catch (NumberFormatException e) {
                    throw new RuntimeException("定时等待节点「" + title
                            + "」延时数值(delayTpl)必须为整数，当前值：" + value);
                }
                if (amount <= 0) {
                    throw new RuntimeException("定时等待节点「" + title
                            + "」延时数值(delayTpl)必须为正数（>0），当前值：" + value);
                }
            }
        } else if (FlowTimerTriggerResolver.MODE_DATETIME.equals(mode)) {
            String value = p.getAtTimeTpl() == null ? "" : p.getAtTimeTpl().trim();
            if (value.isEmpty()) {
                throw new RuntimeException("定时等待节点「" + title
                        + "」请选择指定日期时间");
            }
            assertTime14(title, value, "指定日期时间");
        } else if (FlowTimerTriggerResolver.MODE_DAILY.equals(mode)) {
            String value = p.getDailyTime() == null ? "" : p.getDailyTime().trim();
            if (value.isEmpty()) {
                throw new RuntimeException("定时等待节点「" + title
                        + "」请选择每日时刻");
            }
            if (!FlowTimerTriggerResolver.DAILY_TIME_PATTERN.matcher(value).matches()) {
                throw new RuntimeException("定时等待节点「" + title
                        + "」每日时刻必须为 HHmm（0000~2359），当前值：" + value);
            }
        } else {
            //TEMPLATE：开放式输入；空拒，含 {变量} 跳过字面格式校验，纯字面量须 14 位可解析
            String value = p.getTimeTemplate() == null ? "" : p.getTimeTemplate().trim();
            if (value.isEmpty()) {
                throw new RuntimeException("定时等待节点「" + title
                        + "」请配置时间模板(timeTemplate)");
            }
            if (!isTemplate(value)) {
                assertTime14(title, value, "时间模板(timeTemplate)");
            }
        }
    }

    /** 14 位 STRICT 校验（指定日期时间/时间模板共用） */
    private void assertTime14(String title, String value, String fieldName) {
        if (!FlowTimerTriggerResolver.TIME14_PATTERN.matcher(value).matches()) {
            throw new RuntimeException("定时等待节点「" + title + "」" + fieldName
                    + "必须为 14 位数字时间编码 yyyyMMddHHmmss，当前值：" + value);
        }
        try {
            java.time.LocalDateTime.parse(value, FlowTimerTriggerResolver.TIME14_FMT);
        } catch (Exception e) {
            throw new RuntimeException("定时等待节点「" + title + "」" + fieldName
                    + "时间不可解析（年月日时分秒越界），当前值：" + value);
        }
    }

    /** 含 {变量} 占位即模板，字面格式留待运行期渲染后校验 */
    private boolean isTemplate(String text) {
        return text != null && text.contains("{");
    }

    /**
     * 解析事件身份码（事件必选、不再默认）：空白抛"请选择事件"，非法码抛"不存在"（拒绝发布）。
     */
    private <E extends Enum<E>> E requireEventEnum(Class<E> enumClass, String code) {
        if (code == null || code.isBlank()) {
            throw new RuntimeException("请选择事件");
        }
        String name = code.trim();
        for (E e : enumClass.getEnumConstants()) {
            if (e.name().equals(name)) {
                return e;
            }
        }
        throw new RuntimeException("选择的事件不存在，事件身份码：" + name);
    }

    /** 并行支路变量写冲突（警告级）：两支路写同一上下文 key，汇合后读值取决于支路完成顺序 */
    private List<String> collectVarConflictWarnings(Map<String, ParallelBlock> found,
                                                    List<FlowNodeDto> nodeDtos) {
        List<String> warnings = new ArrayList<>();
        Map<String, NodeParas> parasById = new HashMap<>();
        for (FlowNodeDto dto : nodeDtos) {
            if (dto == null || dto.getNodeid() == null
                    || dto.getParas() == null || dto.getParas().isBlank()) {
                continue;
            }
            try {
                parasById.put(dto.getNodeid(), MAPPER.readValue(dto.getParas(), NodeParas.class));
            } catch (Exception ignore) {
                //参数不合法在 validate 阶段抛错
            }
        }
        for (ParallelBlock block : found.values()) {
            Map<String, Set<String>> keysByEdge = new HashMap<>();
            for (Map.Entry<String, Set<String>> entry : block.branchNodesByEdge().entrySet()) {
                Set<String> keys = new HashSet<>();
                for (String nodeId : entry.getValue()) {
                    keys.addAll(varWriteKeys(nodeId, typeOf(nodeById.get(nodeId)),
                            parasById.get(nodeId)));
                }
                keysByEdge.put(entry.getKey(), keys);
            }
            List<String> edgeIds = new ArrayList<>(keysByEdge.keySet());
            for (int p = 0; p < edgeIds.size(); p++) {
                for (int q = p + 1; q < edgeIds.size(); q++) {
                    Set<String> shared = new LinkedHashSet<>(keysByEdge.get(edgeIds.get(p)));
                    shared.retainAll(keysByEdge.get(edgeIds.get(q)));
                    if (!shared.isEmpty()) {
                        warnings.add("节点「" + titleOf(nodeById.get(block.forkId()))
                                + "」的并行支路写同一上下文变量（" + String.join("、", shared)
                                + "）：支路并发写时汇合后读到的值取决于支路完成顺序，建议改绑不同变量");
                    }
                }
            }
        }
        return warnings;
    }

    /** 节点写出的上下文 key：字段绑定目标 / VAR_SET 目标 / AI 输出（ai.节点id.名） */
    private Set<String> varWriteKeys(String nodeId, String type, NodeParas paras) {
        Set<String> keys = new HashSet<>();
        if (paras == null) {
            return keys;
        }
        if (FlowNodeType.USER_FORM.equals(type) && paras.getFieldBinds() != null) {
            paras.getFieldBinds().values().forEach(bind -> {
                if (bind != null && bind.getBind() != null && !bind.getBind().isBlank()) {
                    keys.add(bind.getBind().trim());
                }
            });
        }
        if (FlowNodeType.VAR_SET.equals(type) && paras.getVarRules() != null) {
            paras.getVarRules().forEach(rule -> {
                if (rule != null && rule.getTargetKey() != null && !rule.getTargetKey().isBlank()) {
                    keys.add(rule.getTargetKey().trim());
                }
            });
        }
        if (FlowNodeType.AI_NODE.equals(type) && paras.getOutputs() != null) {
            paras.getOutputs().forEach(out -> {
                if (out != null && out.getName() != null && !out.getName().isBlank()) {
                    keys.add("ai." + nodeId + "." + out.getName().trim());
                }
            });
        }
        return keys;
    }

    /** 正向/反向 BFS（可达性校验；forward=true 沿出边） */
    private Set<String> bfs(String startId, boolean forward) {
        Map<String, List<JsonNode>> edgesMap = forward ? outEdges : inEdges;
        Set<String> visited = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        visited.add(startId);
        queue.add(startId);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            for (JsonNode edge : edgesMap.getOrDefault(current, List.of())) {
                String next = text(edge.get(forward ? "target" : "source"));
                if (visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        return visited;
    }

    private String text(JsonNode node) {
        return node == null || node.isNull() ? "" : node.asText("");
    }

    /** 节点业务类型：标准口径=顶层 type；'default'/空时回退 data.nodetype（容错客户端旧格式） */
    private String typeOf(JsonNode node) {
        String type = text(node.get("type"));
        if (!type.isEmpty() && !"default".equals(type)) {
            return type;
        }
        JsonNode data = node.get("data");
        return data == null ? type : text(data.get("nodetype"));
    }

    /** 节点展示名（优先 data.title/label，退化 id） */
    private String titleOf(JsonNode node) {
        if (node == null) {
            return "?";
        }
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
        return text(node.get("id"));
    }

    /** 无条件兜底边：无条件表达式 且 非失败分支（result='error'） */
    private boolean isDefaultEdge(JsonNode edge) {
        return conditionOf(edge).trim().isEmpty() && !"error".equals(resultOf(edge));
    }

    /** 读边条件：顶层 condition → data.condition 回退 */
    private String conditionOf(JsonNode edge) {
        String condition = text(edge.get("condition"));
        JsonNode data = edge.get("data");
        if (condition.isEmpty() && data != null) {
            condition = text(data.get("condition"));
        }
        return condition;
    }

    /** 读边结果标记：顶层 result → data.result 回退 */
    private String resultOf(JsonNode edge) {
        String result = text(edge.get("result"));
        JsonNode data = edge.get("data");
        if (result.isEmpty() && data != null) {
            result = text(data.get("result"));
        }
        return result;
    }

    /** 读边并行标记（v0.10.0 实线）：顶层 parallel → data.parallel 回退 */
    private boolean parallelOf(JsonNode edge) {
        if ("true".equalsIgnoreCase(text(edge.get("parallel")))) {
            return true;
        }
        JsonNode data = edge.get("data");
        return data != null && "true".equalsIgnoreCase(text(data.get("parallel")));
    }
}
