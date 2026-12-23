package org.farm2.flow.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowNode;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.dto.FlowAssigneeResolveDto;
import org.farm2.flow.dto.FlowAssigneeTestDto;
import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.flow.dto.FlowVarLeaf;
import org.farm2.flow.dto.FlowVarTreeDto;
import org.farm2.flow.engine.FlowAssigneeResolver;
import org.farm2.flow.engine.FlowAssigneeRule;
import org.farm2.flow.engine.FlowConditionEvaluator;
import org.farm2.flow.enums.FlowNodeType;
import org.farm2.flow.enums.FlowVariableType;
import org.farm2.flow.enums.FlowVersionState;
import org.farm2.flow.service.FlowNodeServiceInter;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.domain.LocalUser;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程节点参数
 *
 * @author SPL
 */
@Service
public class FlowNodeServiceImpl implements FlowNodeServiceInter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private FlowNodeDao flowNodeDao;
    @Autowired
    private FlowVersionDao flowVersionDao;
    @Autowired
    private FormDefineServiceInter formDefineServiceImpl;
    @Autowired
    private FormVersionServiceInter formVersionServiceImpl;
    @Autowired
    private FlowAssigneeResolver assigneeResolver;
    @Autowired
    private LocalUserDao localUserDao;
    @Autowired
    private org.farm2.flow.node.FlowBizActionRegistry bizActionRegistry;
    @Autowired
    private FlowConditionEvaluator conditionEvaluator;

    @Override
    public FlowAssigneeResolveDto resolveAssignees(FlowAssigneeTestDto req) {
        if (req == null) {
            throw new RuntimeException("缺少执行人测试参数");
        }
        //复用运行时同一解析器：规则改了测试结果不会失真（trace 版仅多记推导路径，结果同源）
        FlowAssigneeResolver.ResolvedAssignees resolved = assigneeResolver.resolveWithTrace(
                FlowAssigneeRule.parse(req.getRule()),
                req.getAssigneeKeys(), req.getDutyid(), req.getStarterKey(),
                req.getAnchorUserKey(), req.getAnchorPositionCode());
        List<FlowAssigneeResolveDto.Item> items = new ArrayList<>();
        for (String key : resolved.assignees()) {
            LocalUser user = localUserDao.findByLoginname(key);
            items.add(FlowAssigneeResolveDto.Item.of(key, user == null ? null : user.getName()));
        }
        FlowAssigneeResolveDto dto = new FlowAssigneeResolveDto(items);
        dto.setTrace(resolved.trace());
        return dto;
    }

    @Override
    public List<FlowNodeDto> loadNodes(String versionid) {
        List<FlowNodeDto> dtos = new ArrayList<>();
        for (FlowNode row : flowNodeDao.findByVersionid(versionid)) {
            FlowNodeDto dto = new FlowNodeDto();
            dto.setNodeid(row.getNodeid());
            dto.setNodetype(row.getNodetype());
            dto.setParas(row.getParas());
            dtos.add(dto);
        }
        return dtos;
    }

    @Transactional
    @Override
    public void saveNodes(String versionid, List<FlowNodeDto> nodes) {
        flowNodeDao.deleteByVersionid(versionid);
        if (nodes == null) {
            return;
        }
        for (FlowNodeDto dto : nodes) {
            if (dto.getNodeid() == null || dto.getNodeid().isEmpty()) {
                continue;
            }
            FlowNode row = new FlowNode();
            row.setVersionid(versionid);
            row.setNodeid(dto.getNodeid());
            row.setNodetype(dto.getNodetype());
            row.setParas(dto.getParas());
            FarmDbFields.initInsertBean(row, FarmUserContextLoader.getCurrentUser());
            row.setState("1");
            flowNodeDao.insert(row);
        }
    }

    @Transactional
    @Override
    public void copyNodes(String sourceVersionid, String targetVersionid) {
        copyNodes(sourceVersionid, targetVersionid, java.util.Map.of());
    }

    @Transactional
    @Override
    public void copyNodes(String sourceVersionid, String targetVersionid,
                          java.util.Map<String, String> parasOverrideByNodeid) {
        for (FlowNode source : flowNodeDao.findByVersionid(sourceVersionid)) {
            FlowNode row = new FlowNode();
            row.setVersionid(targetVersionid);
            row.setNodeid(source.getNodeid());
            row.setNodetype(source.getNodetype());
            String overrideParas = parasOverrideByNodeid == null ? null
                    : parasOverrideByNodeid.get(source.getNodeid());
            row.setParas(overrideParas != null ? overrideParas : source.getParas());
            FarmDbFields.initInsertBean(row, FarmUserContextLoader.getCurrentUser());
            row.setState("1");
            flowNodeDao.insert(row);
        }
    }

    @Override
    public List<Map<String, Object>> getNodeTypes() {
        //enabled=false 的类型前端不渲染；M4.3 起 BIZ_ACTION 放开（M4.1 只做 START/USER_FORM/END）
        List<Map<String, Object>> types = new ArrayList<>();
        types.add(nodeType(FlowNodeType.START, "启动", "VideoPlay", "start-node", true));
        types.add(nodeType(FlowNodeType.USER_FORM, "人工表单", "EditPen", "primary", true));
        types.add(nodeType(FlowNodeType.AI_NODE, "AI 节点", "MagicStick", "warning", true));
        types.add(nodeType(FlowNodeType.BIZ_ACTION, "业务动作", "Operation", "info", true));
        types.add(nodeType(FlowNodeType.EVENT_TRIGGER, "事件触发", "Bell", "event-trigger", true));
        types.add(nodeType(FlowNodeType.VAR_SET, "业务流转", "Connection", "var-tool", true));
        types.add(nodeType(FlowNodeType.TIMER, "定时等待", "Timer", "timer", true));
        types.add(nodeType(FlowNodeType.END, "结束", "CircleCheck", "end-node", true));
        return types;
    }

    private Map<String, Object> nodeType(String type, String title, String icon, String className, boolean enabled) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", type);
        map.put("title", title);
        map.put("icon", icon);
        map.put("className", className);
        map.put("enabled", enabled);
        return map;
    }

    /**
     * 连线条件长度上限（与前端 flowedge_expr_formula.CONDITION_EXPR_MAX_LEN 同值）：
     * 防直连端点灌入超长表达式撑大 Aviator 无界编译缓存（独立审查 L4）。
     */
    private static final int CONDITION_EXPR_MAX_LEN = 2048;

    @Override
    public String checkConditionSyntax(String expr) {
        //空表达式=无条件兜底边，与发布闸 validateSyntax 的空串跳过同口径
        if (StringUtils.isBlank(expr)) {
            return null;
        }
        if (expr.length() > CONDITION_EXPR_MAX_LEN) {
            return "条件表达式长度不能超过 " + CONDITION_EXPR_MAX_LEN + " 字符";
        }
        try {
            //与发布期 FlowPublishReview 同一沙箱实例同一方法，只编译不执行、不查变量存在性
            conditionEvaluator.validateSyntax(expr);
            return null;
        } catch (RuntimeException e) {
            return StringUtils.defaultIfBlank(e.getMessage(), "条件表达式语法错误，请检查表达式");
        }
    }

    @Override
    public Set<String> collectVarKeys(String defineid, List<FlowNodeDto> nodes) {
        Set<String> keys = new HashSet<>();
        for (FlowVarLeaf leaf : collectVarLeaves(defineid, nodes)) {
            keys.add(leaf.getKey());
        }
        return keys;
    }

    @Override
    public List<FlowVarLeaf> collectVarLeaves(String defineid, List<FlowNodeDto> nodes) {
        //复用画布实时聚合：与发布/试运行时的画布状态同源
        FlowVarTreeDto req = new FlowVarTreeDto();
        req.setDefineid(defineid);
        List<FlowVarTreeDto.Node> treeNodes = new ArrayList<>();
        if (nodes != null) {
            for (FlowNodeDto dto : nodes) {
                if (dto == null) {
                    continue;
                }
                FlowVarTreeDto.Node n = new FlowVarTreeDto.Node();
                n.setNodeid(dto.getNodeid());
                n.setNodetype(dto.getNodetype());
                n.setParas(dto.getParas());
                treeNodes.add(n);
            }
        }
        req.setNodes(treeNodes);
        List<FlowVarLeaf> leaves = new ArrayList<>();
        for (Map<String, Object> group : loadAllVars(req)) {
            if (!(group.get("children") instanceof List<?> list)) {
                continue;
            }
            for (Object child : list) {
                if (!(child instanceof Map<?, ?> map) || map.get("key") == null) {
                    continue;
                }
                Object vtype = map.get("vtype");
                leaves.add(new FlowVarLeaf(String.valueOf(map.get("key")),
                        vtype == null ? FlowVariableType.STRING : String.valueOf(vtype),
                        Boolean.TRUE.equals(map.get("multi")),
                        map.get("multiType") == null ? null : String.valueOf(map.get("multiType"))));
            }
        }
        return leaves;
    }

    @Override
    public List<Map<String, Object>> loadAllVars(String defineid) {
        //取数模式：从已存草稿（无草稿取当前发布）读节点清单（只读，不触发草稿复制）
        FlowVersion version = firstByState(defineid, FlowVersionState.DRAFT);
        if (version == null) {
            version = firstByState(defineid, FlowVersionState.PUBLISHED);
        }
        List<VarNode> nodes = new ArrayList<>();
        if (version != null) {
            Map<String, String> nodeTitles = parseNodeTitles(version.getFlowjson());
            for (FlowNode row : flowNodeDao.findByVersionid(version.getId())) {
                nodes.add(new VarNode(row.getNodeid(), row.getNodetype(),
                        nodeTitles.getOrDefault(row.getNodeid(), row.getNodeid()), row.getParas()));
            }
        }
        return aggregateVars(nodes);
    }

    @Override
    public List<Map<String, Object>> loadAllVars(FlowVarTreeDto req) {
        //画布实时模式：节点清单由前端内存图携带（标题/PARAS 均为最新值）
        List<VarNode> nodes = new ArrayList<>();
        if (req != null && req.getNodes() != null) {
            for (FlowVarTreeDto.Node node : req.getNodes()) {
                if (node.getNodeid() == null || node.getNodeid().isEmpty()) {
                    continue;
                }
                String title = node.getTitle() == null || node.getTitle().isEmpty()
                        ? node.getNodeid() : node.getTitle();
                nodes.add(new VarNode(node.getNodeid(), node.getNodetype(), title, node.getParas()));
            }
        }
        return aggregateVars(nodes);
    }

    /**聚合输入行（节点ID/类型/标题/PARAS JSON） */
    private record VarNode(String nodeid, String nodetype, String title, String paras) {
    }

    /**变量树聚合（取数模式/画布实时模式共用）：sys 系统变量 + 各节点决策变量与表单字段 */
    private List<Map<String, Object>> aggregateVars(List<VarNode> nodes) {
        List<Map<String, Object>> groups = new ArrayList<>();
        Map<String, Object> sysGroup = sysVarGroup();
        groups.add(sysGroup);
        //已被业务来源（sys/表单字段/AI输出/动作输出/决策变量）占有的 key：业务流转规则给已有变量
        //赋值时不重复挂出，避免变量树同名重复
        Set<String> knownKeys = new HashSet<>();
        for (Map<String, Object> v : castChildren(sysGroup)) {
            knownKeys.add((String) v.get("key"));
        }
        //业务流转规则目标延迟到全部业务 key 收齐后再判定（覆盖已有=不重复挂；新 key=挂出新变量）
        List<PendingVarTarget> pendingVarTargets = new ArrayList<>();
        List<Object[]> nodeEntries = new ArrayList<>();
        for (VarNode row : nodes) {
            JsonNode paras = parseJson(row.paras());
            String nodeTitle = row.title();
            List<Map<String, Object>> children = new ArrayList<>();
            //办理结果决策变量：USER_FORM 且按钮组≥2 时产出（node.<节点ID>.result=所点按钮返回值）
            boolean countersign = "1".equals(paras == null ? null : paras.path("countersign").asText(""));
            if ("USER_FORM".equals(row.nodetype())) {
                List<String> actionOptions = parseActionOptions(paras);
                if (countersign) {
                    //会签收口 result 恒为 1通过/2否决（与按钮值无关），并挂出票数供连线条件分流
                    Map<String, Object> resultVar = new LinkedHashMap<>();
                    resultVar.put("key", "node." + row.nodeid() + ".result");
                    resultVar.put("label", "会签结果（1通过/2否决）");
                    resultVar.put("vtype", "S");
                    resultVar.put("source", nodeTitle);
                    children.add(resultVar);
                    addCsCountLeaf(children, nodeTitle, row.nodeid(), "csTotal", "会签总人数");
                    addCsCountLeaf(children, nodeTitle, row.nodeid(), "csApproveCount", "同意人数");
                    addCsCountLeaf(children, nodeTitle, row.nodeid(), "csRejectCount", "否决人数");
                } else if (actionOptions.size() >= 2) {
                    Map<String, Object> var = new LinkedHashMap<>();
                    var.put("key", "node." + row.nodeid() + ".result");
                    var.put("label", "办理结果（" + String.join("/", actionOptions) + "）");
                    var.put("vtype", "S");
                    var.put("source", nodeTitle);
                    children.add(var);
                }
            }
            //业务动作节点：把动作声明的输出（返回值）加入变量树——连线条件/标题模板等可点选
            if ("BIZ_ACTION".equals(row.nodetype()) && paras != null) {
                //节点级失败原因：恒挂该动作节点下（与成功输出并列）；动作失败时引擎写 node.<id>.error，
                //失败分支的下游节点（如人工补救）即可绑定/展示本节点的失败原因
                Map<String, Object> errorVar = new LinkedHashMap<>();
                errorVar.put("key", "node." + row.nodeid() + ".error");
                errorVar.put("label", "失败原因");
                errorVar.put("vtype", "S");
                errorVar.put("source", nodeTitle);
                children.add(errorVar);
                JsonNode actionKeyNode = paras.get("actionKey");
                if (actionKeyNode != null && !actionKeyNode.isNull()) {
                    var handler = bizActionRegistry.get(actionKeyNode.asText());
                    if (handler != null) {
                        for (org.farm2.flow.node.FlowBizActionOutput out : handler.getOutputs()) {
                            Map<String, Object> var = new LinkedHashMap<>();
                            var.put("key", out.getName());
                            var.put("label", out.getNote());
                            var.put("vtype", out.getVtype());
                            var.put("source", nodeTitle);
                            children.add(var);
                        }
                    }
                }
            }
            //AI 节点：失败原因恒挂 + 按输出配置挂 ai.<节点id>.*（供下游条件/模板点选）
            if ("AI_NODE".equals(row.nodetype()) && paras != null) {
                Map<String, Object> errorVar = new LinkedHashMap<>();
                errorVar.put("key", "node." + row.nodeid() + ".error");
                errorVar.put("label", "失败原因");
                errorVar.put("vtype", FlowVariableType.STRING);
                errorVar.put("source", nodeTitle);
                children.add(errorVar);
                appendAiOutputVars(row, paras, nodeTitle, children);
            }
            //业务流转节点：规则目标进 pending（等全部业务 key 收齐：覆盖已有=不重复挂，新 key=挂出新变量）
            if ("VAR_SET".equals(row.nodetype()) && paras != null) {
                JsonNode rules = paras.get("varRules");
                if (rules != null && rules.isArray()) {
                    for (JsonNode rule : rules) {
                        String target = text(rule.get("targetKey"));
                        if (!target.isEmpty()) {
                            //vtype 按规则声明（空=S）
                            pendingVarTargets.add(new PendingVarTarget(target, nodeTitle, children,
                                    text(rule.get("vtype"))));
                        }
                    }
                }
            }
            JsonNode formKeyNode = paras == null ? null : paras.get("formKey");
            if (formKeyNode != null && !formKeyNode.isNull() && !formKeyNode.asText().isEmpty()) {
                String formKey = formKeyNode.asText();
                FormDefine formDefine = formDefineServiceImpl.getByKey(formKey);
                if (formDefine != null) {
                    //字段绑 bindKey 时变量 key 用绑定值（实现跨表单覆盖写；决策补充#5 默认=表单key.字段key）
                    Map<String, String> bindKeys = parseBindKeys(paras);
                    FormTreeDto tree = formVersionServiceImpl.getDraft(formDefine.getId());
                    if (tree != null && tree.getGroups() != null) {
                        for (FormGroupNodeDto g : tree.getGroups()) {
                            if (g.getFields() == null) {
                                continue;
                            }
                            //明细分组：整个明细=一个 JSON 数组变量（A）+ 派生聚合（count/sum），字段不出标量变量
                            if ("2".equals(g.getGtype()) && g.getGroupkey() != null && !g.getGroupkey().isEmpty()) {
                                addDetailGroupVars(children, g, formKey, nodeTitle);
                                continue;
                            }
                            for (FormFieldNodeDto f : g.getFields()) {
                                //静态文本无值不出变量
                                if ("8".equals(f.getFieldtype())) {
                                    continue;
                                }
                                Map<String, Object> var = new LinkedHashMap<>();
                                var.put("key", bindKeys.getOrDefault(f.getFieldkey(), formKey + "." + f.getFieldkey()));
                                var.put("label", f.getName());
                                var.put("vtype", switch (f.getFieldtype()) {
                                    case "3" -> "N";
                                    case "9" -> "U";
                                    case "10" -> "P";
                                    case "15" -> "O";
                                    default -> "S";
                                });
                                //多值叶子（字典多选6/附件7/选项多选12）：动态映射兼容口径
                                boolean leafMulti = "6".equals(f.getFieldtype())
                                        || "7".equals(f.getFieldtype())
                                        || "12".equals(f.getFieldtype());
                                var.put("multi", leafMulti);
                                var.put("multiType", leafMulti ? f.getFieldtype() : null);
                                var.put("source", nodeTitle);
                                children.add(var);
                            }
                        }
                    }
                }
            }
            //本节点业务变量 key 收进 knownKeys（须在 pending 判定之前）
            for (Map<String, Object> v : children) {
                knownKeys.add((String) v.get("key"));
            }
            nodeEntries.add(new Object[]{row, children});
        }
        //业务流转目标：key 已被业务来源占有=只赋值、不重复挂；新 key=挂出新变量（同一 key 仅首次）
        for (PendingVarTarget p : pendingVarTargets) {
            if (knownKeys.add(p.key())) {
                Map<String, Object> var = new LinkedHashMap<>();
                var.put("key", p.key());
                var.put("label", p.key());
                //类型按规则声明（S/N/B/U/P/O；空白默认文本 S）
                var.put("vtype", p.vtype() == null || p.vtype().isBlank()
                        ? FlowVariableType.STRING : p.vtype());
                var.put("source", p.title());
                p.children().add(var);
            }
        }
        //组装节点组（children 非空；pending 补入的新变量此时已在 children 内）
        for (Object[] entry : nodeEntries) {
            VarNode row = (VarNode) entry[0];
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> children = (List<Map<String, Object>>) entry[1];
            if (children.isEmpty()) {
                continue;
            }
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("key", "node:" + row.nodeid());
            group.put("label", row.title());
            group.put("children", children);
            groups.add(group);
        }
        return groups;
    }

    /** 业务流转规则待挂目标（延迟到全部业务 key 收齐后再判定是否重复） */
    private record PendingVarTarget(String key, String title, List<Map<String, Object>> children,
                                   String vtype) {
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> castChildren(Map<String, Object> group) {
        return (List<Map<String, Object>>) group.get("children");
    }

    /** 会签票数叶子（node.<节点ID>.cs*；仅会签节点挂出，收口时写入同键） */
    private void addCsCountLeaf(List<Map<String, Object>> children, String nodeTitle,
                                String nodeid, String leaf, String label) {
        Map<String, Object> var = new LinkedHashMap<>();
        var.put("key", "node." + nodeid + "." + leaf);
        var.put("label", label);
        var.put("vtype", "N");
        var.put("source", nodeTitle);
        children.add(var);
    }

    /** sys 系统变量组（常量清单；运行时 M4.2 落地取值） */
    private Map<String, Object> sysVarGroup() {
        Map<String, Object> group = new LinkedHashMap<>();
        group.put("key", "sys");
        group.put("label", "系统变量");
        List<Map<String, Object>> children = new ArrayList<>();
        children.add(sysVar("sys.starterKey", "发起人KEY"));
        children.add(sysVar("sys.starter", "发起人", "U"));
        children.add(sysVar("sys.currentOperator", "当前办理人", "U"));
        children.add(sysVar("sys.starterName", "发起人姓名"));
        children.add(sysVar("sys.startDate", "发起日期(yyyyMMdd)"));
        children.add(sysVar("sys.startTime", "发起时间(yyyyMMddHHmmss)"));
        children.add(sysVar("sys.flowName", "流程名称"));
        group.put("children", children);
        return group;
    }

    private Map<String, Object> sysVar(String key, String label) {
        return sysVar(key, label, "S");
    }

    private Map<String, Object> sysVar(String key, String label, String vtype) {
        Map<String, Object> var = new LinkedHashMap<>();
        var.put("key", key);
        var.put("label", label);
        var.put("vtype", vtype);
        var.put("source", "系统");
        return var;
    }

    private FlowVersion firstByState(String defineid, String state) {
        List<FlowVersion> rows = flowVersionDao.findByDefineidAndState(defineid, state);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 从 FLOWJSON 解析 节点ID→标题（节点组命名用；解析失败给空表） */
    private Map<String, String> parseNodeTitles(String flowjson) {
        Map<String, String> titles = new HashMap<>();
        JsonNode root = parseJson(flowjson);
        JsonNode nodes = root == null ? null : root.get("nodes");
        if (nodes != null && nodes.isArray()) {
            for (JsonNode node : nodes) {
                JsonNode id = node.get("id");
                JsonNode data = node.get("data");
                JsonNode title = data == null ? null : data.get("title");
                if (id != null && title != null) {
                    titles.put(id.asText(), title.asText());
                }
            }
        }
        return titles;
    }

    /**
     * 明细分组变量（决策补充四#7）：A 变量（key=表单key.分组key，整个明细=JSON 数组）
     * + 派生聚合 .count（行数，N）与 .sum.<数字列FIELDKEY>（列合计，N）。
     * 派生变量在条件构造器里按普通数字变量使用；运行时装配 env 时由 JSON 数组实时算出，不另存。
     */
    private void addDetailGroupVars(List<Map<String, Object>> children, FormGroupNodeDto group,
                                    String formKey, String nodeTitle) {
        String detailKey = formKey + "." + group.getGroupkey();
        List<String> colNames = new ArrayList<>();
        List<FormFieldNodeDto> numericCols = new ArrayList<>();
        for (FormFieldNodeDto f : group.getFields()) {
            colNames.add(f.getName());
            if ("3".equals(f.getFieldtype())) {
                numericCols.add(f);
            }
        }
        Map<String, Object> arrVar = new LinkedHashMap<>();
        arrVar.put("key", detailKey);
        arrVar.put("label", group.getName() + "（明细 " + colNames.size() + " 列：" + String.join("/", colNames) + "）");
        arrVar.put("vtype", "A");
        arrVar.put("source", nodeTitle);
        children.add(arrVar);
        Map<String, Object> countVar = new LinkedHashMap<>();
        countVar.put("key", detailKey + ".count");
        countVar.put("label", group.getName() + "·行数");
        countVar.put("vtype", "N");
        countVar.put("source", nodeTitle);
        children.add(countVar);
        for (FormFieldNodeDto col : numericCols) {
            Map<String, Object> sumVar = new LinkedHashMap<>();
            sumVar.put("key", detailKey + ".sum." + col.getFieldkey());
            sumVar.put("label", group.getName() + "·" + col.getName() + "合计");
            sumVar.put("vtype", "N");
            sumVar.put("source", nodeTitle);
            children.add(sumVar);
        }
    }

    /** 从节点参数解析办理按钮可选项列表（"按钮名=返回值"，如 同意=1；决策变量标注用，配条件时可见可选值） */
    private List<String> parseActionOptions(JsonNode paras) {
        List<String> options = new ArrayList<>();
        JsonNode actions = paras == null ? null : paras.get("actions");
        if (actions != null && actions.isArray()) {
            for (JsonNode action : actions) {
                JsonNode label = action.get("label");
                JsonNode value = action.get("value");
                if (value != null && !value.isNull() && !value.asText().isEmpty()) {
                    String labelText = label == null || label.isNull() || label.asText().isEmpty()
                            ? value.asText() : label.asText();
                    options.add(labelText + "=" + value.asText());
                }
            }
        }
        return options;
    }

    /** 从节点参数解析 fieldBinds：字段key→绑定变量 key */
    private Map<String, String> parseBindKeys(JsonNode paras) {
        Map<String, String> binds = new HashMap<>();
        JsonNode fieldBinds = paras == null ? null : paras.get("fieldBinds");
        if (fieldBinds != null && fieldBinds.isObject()) {
            fieldBinds.fields().forEachRemaining(entry -> {
                JsonNode bind = entry.getValue().get("bind");
                if (bind != null && !bind.isNull() && !bind.asText().isEmpty()) {
                    binds.put(entry.getKey(), bind.asText());
                }
            });
        }
        return binds;
    }

    private JsonNode parseJson(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * AI 节点输出变量挂树（M4.4 B.6）：
     * TEXT 按 outputs 声明、JSON 按模板 key（类型由样例值推断）；
     * key 统一加前缀 ai.节点id.；配置非法跳过（发布校验会硬拦）。
     */
    private void appendAiOutputVars(VarNode row, JsonNode paras, String nodeTitle,
                                    List<Map<String, Object>> children) {
        String prefix = "ai." + row.nodeid() + ".";
        String outputMode = text(paras.get("outputMode"));
        if ("TEXT".equals(outputMode)) {
            for (JsonNode o : paras.get("outputs") == null
                    ? MAPPER.createArrayNode() : paras.get("outputs")) {
                String name = text(o.get("name"));
                if (name.isEmpty()) {
                    continue;
                }
                Map<String, Object> var = new LinkedHashMap<>();
                var.put("key", prefix + name);
                var.put("label", text(o.get("note")).isEmpty()
                        ? name : text(o.get("note")));
                var.put("vtype", validVtype(text(o.get("vtype")))
                        ? text(o.get("vtype")) : FlowVariableType.STRING);
                var.put("source", nodeTitle);
                children.add(var);
            }
        } else if ("JSON".equals(outputMode)) {
            JsonNode template = parseJson(text(paras.get("jsonTemplate")));
            if (template == null || !template.isObject()) {
                return;
            }
            template.fields().forEachRemaining(entry -> {
                JsonNode sample = entry.getValue();
                String vtype = FlowVariableType.STRING;
                if (sample.isNumber()) {
                    vtype = FlowVariableType.NUMBER;
                } else if (sample.isBoolean()) {
                    vtype = FlowVariableType.BOOLEAN;
                } else if (!sample.isTextual() && !sample.isNull()) {
                    return;//样例值类型不支持（发布校验拦，变量树不挂）
                }
                Map<String, Object> var = new LinkedHashMap<>();
                var.put("key", prefix + entry.getKey());
                var.put("label", entry.getKey());
                var.put("vtype", vtype);
                var.put("source", nodeTitle);
                children.add(var);
            });
        }
    }

    private static boolean validVtype(String vtype) {
        return FlowVariableType.STRING.equals(vtype)
                || FlowVariableType.NUMBER.equals(vtype)
                || FlowVariableType.BOOLEAN.equals(vtype);
    }

    private static String text(JsonNode node) {
        return node == null || node.isNull() ? "" : node.asText("");
    }
}
