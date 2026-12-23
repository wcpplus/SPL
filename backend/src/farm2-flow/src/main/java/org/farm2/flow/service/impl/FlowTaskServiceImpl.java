package org.farm2.flow.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowRecordDao;
import org.farm2.flow.dao.FlowTaskDao;
import org.farm2.flow.dao.FlowVariableDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowRuntimeRecord;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.dto.FlowInstanceSummaryDto;
import org.farm2.flow.dto.FlowTaskCompleteDto;
import org.farm2.flow.dto.FileMetaView;
import org.farm2.flow.dto.FlowTransferDto;
import org.farm2.flow.dto.PortalFlowPageQuery;
import org.farm2.flow.face.FlowAssigneeFace;
import org.farm2.flow.dto.TaskFormDto;
import org.farm2.flow.dto.CsFormSummary;
import org.farm2.flow.dto.CsVoteRow;
import org.farm2.flow.engine.CsVoteAssessment;
import org.farm2.flow.engine.FlowAttachmentService;
import org.farm2.flow.engine.FlowContextVariableFactory;
import org.farm2.flow.engine.FlowDetailSpecFactory;
import org.farm2.flow.engine.FlowEnvBuilder;
import org.farm2.flow.engine.FlowFormValidator;
import org.farm2.flow.engine.FlowGraphLoader;
import org.farm2.flow.engine.FlowTitleRenderer;
import org.farm2.flow.engine.model.FieldBind;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.NodeAction;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.flow.service.FlowBiztypeServiceInter;
import org.farm2.flow.enums.FlowRecordAction;
import org.farm2.flow.enums.FlowTaskState;
import org.farm2.flow.service.FlowTaskServiceInter;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.WhereInRule;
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
 * 人工任务服务实现（M4.2）。
 *
 * @author SPL
 */
@Service
public class FlowTaskServiceImpl implements FlowTaskServiceInter {

    /** 无支路标识（主干） */
    private static final String EDGE_NONE = "NONE";

    @Autowired private FlowTaskDao taskDao;
    /** 支路护栏（令牌游标 CAS，v0.10.0） */
    @Autowired private org.farm2.flow.dao.FlowBranchDao branchDao;
    @Autowired private FlowInstanceDao instanceDao;
    @Autowired private FlowVersionDao versionDao;
    @Autowired private FlowDefineDao defineDao;
    @Autowired private FlowBiztypeServiceInter flowBiztypeService;
    @Autowired private FlowGraphLoader graphLoader;
    @Autowired private FormVersionServiceInter formVersionService;
    @Autowired private FlowFormValidator formValidator;
    @Autowired private FlowContextVariableFactory variableFactory;
    @Autowired private FlowTitleRenderer titleRenderer;
    @Autowired private FlowEnvBuilder envBuilder;
    @Autowired private FlowDetailSpecFactory detailSpecFactory;
    @Autowired private FlowVariableDao variableDao;
    @Autowired private FlowRecordDao recordDao;
    @Autowired private org.farm2.flow.service.FlowSegmentServiceInter segmentService;
    @Autowired private FlowAttachmentService attachmentService;
    @Autowired private LocalUserServiceInter localUserService;
    @Autowired private org.farm2.luser.dao.LocalOrgDao localOrgDao;
    /** 会签收口协议（批次锁/票批计数/完成条件，v0.11.0） */
    @Autowired private org.farm2.flow.engine.FlowCountersignRuntime countersignRuntime;
    @Autowired private ObjectMapper objectMapper;
    /** 岗位名称解析（快照人员/岗位值翻译）；face 缺席时回退显示编码 */
    @Autowired(required = false)
    private FlowAssigneeFace assigneeFace;
    /** 工作流事件发布器（人工待办事件，取代直连消息） */
    @Autowired
    private org.farm2.flow.event.FlowEventPublisher flowEventPublisher;
    /** 人工任务预警（v0.18.0 SLA）：派生任务重排 + 终结作废 */
    @Autowired
    private org.farm2.flow.taskwarn.FlowTaskWarnServiceInter taskWarnService;
    @Autowired
    private org.farm2.flow.dao.FlowTaskWarnDao taskWarnDao;
    @Autowired
    private org.farm2.flow.dao.FlowNodeDao flowNodeDao;

    @Override
    public DataResult getTodo(DataQuery query) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        query.addRule(new DBRule("A.STATE", "1", "="));
        query.addRule(new DBRule("A.ASSIGNEEKEY", user.getLoginname(), "="));
        query.addRule(new DBRule("B.DEBUG", "1", "!="));//试运行实例不出现在正式待办
        //实例必须仍在运行：停止(STATE=4)/异常/删除（LEFT JOIN 无 B 行）的待办一律不展示——
        //修现状"停止后孤儿待办永久挂列表"
        query.addRule(new DBRule("B.STATE", "1", "="));
        DataResult result = taskDao.todoQueryData(query);
        enrichTaskRows(result, true);
        return result;
    }

    @Override
    public DataResult getDone(DataQuery query) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        //已办口径：按任务归属人（我名下的待办被谁办掉都算我的已办）；代位办理归属原执行人
        query.addRule(new DBRule("A.STATE", "2", "="));
        query.addRule(new DBRule("A.ASSIGNEEKEY", user.getLoginname(), "="));
        query.addRule(new DBRule("B.DEBUG", "1", "!="));//试运行实例不进正式已办
        DataResult result = taskDao.todoQueryData(query);
        enrichTaskRows(result, false);//已办不带 SLA 时限字段（对已完成任务无意义）
        return result;
    }

    /** 任务行补流程名/节点名（待办/已办共用；批量查实例/版本/定义，避免逐行 N+1） */
    private void enrichTaskRows(DataResult result, boolean withSla) {
        List<Map<String, Object>> rows = result.getData();
        if (rows.isEmpty()) {
            return;
        }
        Set<String> instanceIds = new HashSet<>();
        for (Map<String, Object> row : rows) {
            instanceIds.add(str(row.get("INSTANCEID")));
        }
        Map<String, Map<String, Object>> instanceMap = new HashMap<>();
        for (Map<String, Object> inst : instanceDao.queryData(DataQuery.getInstance()
                        .addRule(new WhereInRule("ID", instanceIds))
                        .setCount(false).setPageSizeAll()).getData()) {
            instanceMap.put(str(inst.get("ID")), inst);
        }

        //实例 → 版本行；定义 id 只能从版本行取（flow_instance 无 DEFINEID 列）
        Set<String> versionIds = new HashSet<>();
        for (Map<String, Object> inst : instanceMap.values()) {
            versionIds.add(str(inst.get("VERSIONID")));
        }
        Set<String> defineIds = new HashSet<>();
        Map<String, FlowGraph> graphMap = new HashMap<>();
        /**版本 id → 定义 id（供 FLOWNAME 取值） */
        Map<String, String> versionDefineMap = new HashMap<>();
        for (String versionId : versionIds) {
            FlowVersion version = versionDao.findById(versionId);
            if (version != null) {
                graphMap.put(versionId, graphLoader.load(version));
                defineIds.add(version.getDefineid());
                versionDefineMap.put(versionId, version.getDefineid());
            }
        }
        //会签进度装饰：实例 → 批次轻量计数（分组 COUNT，不拉任务行/快照）
        Map<String, Map<String, long[]>> csTotalsByInstance = new HashMap<>();
        for (String iid : instanceIds) {
            csTotalsByInstance.put(iid, taskDao.countBatchTotals(iid));
        }

        Map<String, String> defineNames = new HashMap<>();
        if (!defineIds.isEmpty()) {
            for (Map<String, Object> defineRow : defineDao.queryData(DataQuery.getInstance()
                            .addRule(new WhereInRule("ID", defineIds))
                            .setCount(false).setPageSizeAll()).getData()) {
                defineNames.put(str(defineRow.get("ID")), str(defineRow.get("NAME")));
            }
        }

        for (Map<String, Object> row : rows) {
            Map<String, Object> inst = instanceMap.get(str(row.get("INSTANCEID")));
            if (inst != null) {
                //经实例的版本行拿定义 id，再取流程名
                String defineId = versionDefineMap.get(str(inst.get("VERSIONID")));
                row.put("FLOWNAME", defineNames.get(defineId));
                FlowGraph graph = graphMap.get(str(inst.get("VERSIONID")));
                var node = graph == null ? null : graph.node(str(row.get("NODEID")));
                row.put("NODENAME", node == null ? str(row.get("NODEID")) : node.getTitle());
                //决策翻译：按钮 value → 按钮 label（用户不该看代码）
                row.put("DECISIONNAME", decisionLabel(node, str(row.get("DECISION"))));
                //v0.18.0 SLA：按节点 warn/due 时长实时算（不冗余落库）；未配置不带字段（前端不显 pill）
                if (withSla) {
                    enrichWarnLevel(row, node);
                }
                //会签任务：本批 total/done（作废/转交原票不计；轻量分组 COUNT）
                String mikey = str(row.get("MIKEY"));
                if (mikey != null && !"NONE".equals(mikey) && !"null".equals(mikey)) {
                    long[] g = csTotalsByInstance
                            .getOrDefault(str(row.get("INSTANCEID")), Map.of())
                            .get(mikey);
                    if (g != null) {
                        row.put("CS_TOTAL", g[0]);
                        row.put("CS_DONE", g[1]);
                    }
                }
            }
        }
    }

    /**
     * v0.18.0 SLA 行装饰：DEADLINE（超期时刻 time14）/ WARNLEVEL（NORMAL|WARN|DUE）/
     * REMAINTEXT（剩余文案，随超期时刻）。按任务 CTIME+节点时长实时计算（纯函数见 FlowTaskWarnCalc）；
     * 未配置时长不带字段（前端不显时限列）。
     */
    private void enrichWarnLevel(Map<String, Object> row, FlowGraphNode node) {
        if (node == null || node.getParas() == null) {
            return;
        }
        NodeParas paras = node.getParas();
        Map<String, String> sla = org.farm2.flow.taskwarn.FlowTaskWarnCalc.decorate(
                str(row.get("CTIME")), paras.getWarnHours(), paras.getDueHours(),
                java.time.LocalDateTime.now());
        row.putAll(sla);
    }

    /**
     * 任务决策中文翻译：TRANSFER=转交（固定值非按钮）；
     * 其余按节点按钮配置 value→label 匹配，节点未配按钮时与办理同口径默认 提交=1；
     * 匹配不到（如按钮配置已变更）回退原值。
     */
    private String decisionLabel(FlowGraphNode node, String decision) {
        if (decision == null || decision.isBlank() || "NONE".equals(decision)) {
            return decision;
        }
        if (FlowTaskState.DECISION_TRANSFER.equals(decision)) {
            return "转交";
        }
        if (node == null || node.getParas() == null) {
            return decision;
        }
        List<NodeAction> actions = node.getParas().getActions();
        if (actions == null || actions.isEmpty()) {
            //未配按钮：办理时服务端按 '1' 处理并显示「提交」（normalizeActions 同口径）
            return "1".equals(decision) ? "提交" : decision;
        }
        for (NodeAction action : actions) {
            if (decision.equals(action.getValue())) {
                return action.getLabel();
            }
        }
        return decision;
    }

    @Override
    public TaskFormDto getTaskForm(String taskid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return buildTaskForm(loadOwnedTodo(taskid, user.getLoginname()));
    }

    @Override
    public TaskFormDto getTaskFormOnBehalf(String taskid) {
        //实例管理·代位办理：不校验归属（权限由 Controller flowInstance.proxy 把守）
        FlowRuntimeTask task = loadActiveTodo(taskid);
        assertNotDebug(task.getInstanceid(), "代位办理");
        return buildTaskForm(task);
    }

    /** 管理端守卫：试运行实例由设计器试运行为独立收口（其派单/清理语义与管理操作冲突） */
    private void assertNotDebug(String instanceid, String op) {
        FlowRuntimeInstance instance = instanceDao.findById(instanceid);
        if (instance != null && "1".equals(instance.getDebug())) {
            throw new RuntimeException("试运行实例请在流程设计器的试运行中处理，不支持管理端" + op);
        }
    }

    private TaskFormDto buildTaskForm(FlowRuntimeTask task) {
        FlowRuntimeInstance instance = instanceDao.findById(task.getInstanceid());
        if (instance == null || !"1".equals(instance.getState())) {
            throw new RuntimeException("流程实例已不在运行中");
        }

        FlowGraph graph = graphLoader.load(versionDao.findById(instance.getVersionid()));
        var node = graph.node(task.getNodeid());
        NodeParas paras = node.getParas();
        if (paras == null || paras.getFormDefineId() == null) {
            throw new RuntimeException("节点未绑定表单");
        }
        //试运行（DEBUG 实例）取节点表单草稿（测未发布设计）；正式实例取发布版。
        //空表单（无字段）合法：该节点为仅按钮审批，不渲染字段。
        boolean isDebug = "1".equals(instance.getDebug());
        FormTreeDto tree = isDebug
                ? formVersionService.getDraft(paras.getFormDefineId())
                : formVersionService.getPublished(paras.getFormDefineId());
        if (tree == null) {
            throw new RuntimeException(isDebug ? "节点表单定义不存在" : "节点表单尚未发布");
        }

        //上下文扁平索引
        Map<String, FlowRuntimeVariable> context = new HashMap<>();
        for (FlowRuntimeVariable v : variableDao.findValidByInstance(instance.getId())) {
            context.put(v.getVkey(), v);
        }

        boolean isCs = "1".equals(paras.getCountersign());
        //会签：本人已填字段在按任务命名空间；null=普通节点共享口径
        String perTaskPrefix = isCs
                ? "countersign." + node.getId() + "." + task.getId() + ".f." : null;
        Map<String, List<FileMetaView>> fileMetas = new HashMap<>();
        Map<String, Object> model = assembleModel(tree, paras, context, fileMetas,
                perTaskPrefix);
        TaskFormDto dto = new TaskFormDto();
        dto.setInstanceid(instance.getId());
        dto.setInstanceTitle(instance.getTitle());
        dto.setTaskid(task.getId());
        dto.setNodeid(node.getId());
        dto.setNodename(node.getTitle());
        dto.setFlowkey(instance.getFlowkey());
        FlowDefine define = defineDao.findById(versionDao.findById(
                instance.getVersionid()).getDefineid());
        dto.setFlowname(define == null ? instance.getFlowkey() : define.getName());
        dto.setFormTree(tree);
        dto.setModel(model);
        dto.setActions(normalizeActions(paras));
        dto.setFileMetas(fileMetas);
        dto.setAllowTransfer("1".equals(paras.getAllowTransfer()) ? "1" : "0");
        if (isCs) {
            dto.setCountersign(buildCsFormSummary(instance, node, paras, task.getMikey()));
        }
        return dto;
    }

    /** 会签进度装配：本 MIKEY 票行 → 计数（按按钮归类、TRANSFER 排除）+ 投票清单（姓名解析） */
    private CsFormSummary buildCsFormSummary(FlowRuntimeInstance instance, FlowGraphNode node,
                                            NodeParas paras, String mikey) {
        Map<String, String> decisionVote = new HashMap<>();
        if (paras.getActions() != null) {
            for (NodeAction a : paras.getActions()) {
                if (a.getValue() != null && a.getVote() != null) {
                    decisionVote.put(a.getValue(), a.getVote());
                }
            }
        }
        CsFormSummary s = new CsFormSummary();
        s.setMode(paras.getCsMode() == null || paras.getCsMode().isBlank()
                ? CsVoteAssessment.VETO : paras.getCsMode().trim());

        List<CsVoteRow> votes = new ArrayList<>();
        Map<String, String> nameCache = new HashMap<>();
        long approve = 0;
        long reject = 0;
        long pending = 0;
        for (FlowRuntimeTask t : taskDao.findByInstance(instance.getId())) {
            if (!mikey.equals(t.getMikey())) {
                continue;
            }
            CsVoteRow row = new CsVoteRow();
            row.setAssigneekey(t.getAssigneekey());
            row.setAssigneename(resolveUserName(t.getAssigneekey(), nameCache));
            row.setState(t.getState());
            row.setDecision(t.getDecision());
            row.setNote(t.getNote());
            row.setDonetime(t.getDonetime());
            votes.add(row);

            if ("1".equals(t.getState())) {
                pending++;
            } else if ("2".equals(t.getState())
                    && !"TRANSFER".equals(t.getDecision())) {
                String vote = decisionVote.get(t.getDecision());
                if ("approve".equals(vote)) {
                    approve++;
                } else if ("reject".equals(vote)) {
                    reject++;
                }
            }
        }
        s.setApproveCount(approve);
        s.setRejectCount(reject);
        s.setPending(pending);
        s.setTotal(approve + reject + pending);
        s.setVotes(votes);
        return s;
    }

    /** 按 5.5 口径装配预填模型；附件字段同时产出 fileMetas */
    private Map<String, Object> assembleModel(FormTreeDto tree, NodeParas paras,
                                              Map<String, FlowRuntimeVariable> context,
                                              Map<String, List<FileMetaView>> fileMetas,
                                              String perTaskPrefix) {
        Map<String, Object> model = new HashMap<>();
        for (FormGroupNodeDto group : tree.getGroups()) {
            boolean groupReadonly = "1".equals(group.getGreadonly());
            if ("2".equals(group.getGtype())) {
                String sourceKey = paras.getFormKey() + "." + group.getGroupkey();
                if (paras.getDetailBinds() != null) {
                    FieldBind bind = paras.getDetailBinds().get(group.getGroupkey());
                    if (bind != null && bind.getBind() != null && !bind.getBind().isBlank()) {
                        sourceKey = bind.getBind();
                    }
                }
                FlowRuntimeVariable rowsVar = context.get(sourceKey);
                //会签：本人明细优先按任务命名空间，无则共享值
                if (perTaskPrefix != null && context.containsKey(perTaskPrefix + sourceKey)) {
                    rowsVar = context.get(perTaskPrefix + sourceKey);
                }
                model.put(group.getGroupkey(), readRows(rowsVar));
                continue;
            }
            for (FormFieldNodeDto field : group.getFields() == null
                    ? List.<FormFieldNodeDto>of() : group.getFields()) {
                if ("8".equals(field.getFieldtype())) {
                    continue;
                }
                if ("13".equals(field.getFieldtype())) {
                    //用户详情按钮：模型值=关联变量所指上下文变量的当前值（一个用户登录名）
                    String bindKey = null;
                    if (paras.getFieldBinds() != null) {
                        FieldBind bind = paras.getFieldBinds().get(field.getFieldkey());
                        if (bind != null && bind.getBind() != null && !bind.getBind().isBlank()) {
                            bindKey = bind.getBind();
                        }
                    }
                    String loginname = "";
                    if (bindKey != null) {
                        FlowRuntimeVariable bound = context.get(bindKey);
                        if (bound != null && bound.getVvalue() != null) {
                            loginname = bound.getVvalue();
                        }
                    }
                    model.put(field.getFieldkey(), loginname);
                    continue;
                }
                boolean fieldReadonly = "1".equals(field.getReadonly());
                String formKey = paras.getFormKey();
                String sourceKey;
                boolean explicitDefault = false;
                if (fieldReadonly || groupReadonly) {
                    //只读：取绑定键，无绑定取默认键
                    sourceKey = formKey + "." + field.getFieldkey();
                    if (paras.getFieldBinds() != null) {
                        FieldBind bind = paras.getFieldBinds().get(field.getFieldkey());
                        if (bind != null && bind.getBind() != null && !bind.getBind().isBlank()) {
                            sourceKey = bind.getBind();
                        }
                    }
                } else {
                    //可编辑：初值优先取 default 指向上下文，无则取 bind 指向上下文，都无则默认键
                    sourceKey = formKey + "." + field.getFieldkey();
                    if (paras.getFieldBinds() != null) {
                        FieldBind bind = paras.getFieldBinds().get(field.getFieldkey());
                        if (bind != null) {
                            if (bind.getDefaultkey() != null && !bind.getDefaultkey().isBlank()) {
                                sourceKey = bind.getDefaultkey();
                                explicitDefault = true;//发起人共享默认，不按任务命名空间
                            } else if (bind.getBind() != null && !bind.getBind().isBlank()) {
                                sourceKey = bind.getBind();
                            }
                        }
                    }
                }
                FlowRuntimeVariable variable = context.get(sourceKey);
                //会签且非显式默认：本人已填值优先（按任务命名空间），无则退共享值
                if (perTaskPrefix != null && !explicitDefault) {
                    FlowRuntimeVariable own = context.get(perTaskPrefix + sourceKey);
                    if (own != null) {
                        variable = own;
                    }
                }
                if (variable != null) {
                    if ("7".equals(field.getFieldtype())) {
                        //附件：model=文件 id 数组；fileMetas=文件元数据（渲染组件据此显示名称/下载）
                        List<String> fileIds = parseFileIds(variable.getVvalue());
                        model.put(field.getFieldkey(), fileIds);
                        fileMetas.put(field.getFieldkey(), attachmentService.resolveFiles(fileIds));
                    } else {
                        model.put(field.getFieldkey(), readValue(variable, field.getFieldtype()));
                    }
                }
            }
        }
        return model;
    }

    /** 解析附件值：JSON 数组文本（发起存储口径）；容错裸 id/逗号分隔 */
    private List<String> parseFileIds(String raw) {
        List<String> ids = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return ids;
        }
        String text = raw.trim();
        try {
            if (text.startsWith("[")) {
                List<?> list = objectMapper.readValue(text, List.class);
                for (Object o : list) {
                    if (o != null && !o.toString().isBlank()) {
                        ids.add(o.toString());
                    }
                }
                return ids;
            }
        } catch (Exception e) {
            //解析失败，退化为逗号分隔处理
        }
        for (String token : text.split(",")) {
            if (!token.isBlank()) {
                ids.add(token.trim());
            }
        }
        return ids;
    }

    @Override
    @Transactional
    public FlowInstanceSummaryDto complete(FlowTaskCompleteDto dto) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (dto == null || dto.getTaskid() == null) {
            throw new RuntimeException("任务 ID 不能为空");
        }
        //1. 任务归属校验
        return doComplete(dto, loadOwnedTodo(dto.getTaskid(), user.getLoginname()), user, null);
    }

    @Override
    @Transactional
    public FlowInstanceSummaryDto completeOnBehalf(FlowTaskCompleteDto dto) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (dto == null || dto.getTaskid() == null) {
            throw new RuntimeException("任务 ID 不能为空");
        }
        //实例管理·代位办理：不校验归属（权限由 Controller flowInstance.proxy 把守）；留痕记管理员
        FlowRuntimeTask task = loadActiveTodo(dto.getTaskid());
        assertNotDebug(task.getInstanceid(), "代位办理");
        return doComplete(dto, task, user, "【管理员代位】");
    }

    /** 办理完成主体（归属校验由各入口各自完成；proxyNote 非空=代位办理备注进留痕） */
    private FlowInstanceSummaryDto doComplete(FlowTaskCompleteDto dto, FlowRuntimeTask task,
                                              FarmUserContext user, String proxyNote) {
        FlowRuntimeInstance instance = instanceDao.findById(task.getInstanceid());
        if (instance == null || !"1".equals(instance.getState())) {
            throw new RuntimeException("流程实例已不在运行中");
        }
        //试运行实例(DEBUG=1)：推进时继续强制派单给当前测试人；正式实例传 null
        String testRunnerKey = "1".equals(instance.getDebug()) ? user.getLoginname() : null;

        //2. 并发护栏（顺序不变式：guard 必须先于任务行 CAS——先锁"身份仍在该节点"，
        //   再做任务完成）：主干=实例游标条件更新；支路=令牌游标条件更新
        String be = task.getBranchedge() == null ? "NONE" : task.getBranchedge();
        boolean guardOk;
        if (EDGE_NONE.equals(be)) {
            guardOk = instanceDao.casTouchForComplete(instance.getId(), task.getNodeid());
        } else {
            guardOk = branchDao.casTouchBranch(instance.getId(), be, task.getNodeid()) == 1;
        }
        if (!guardOk) {
            throw new RuntimeException("任务状态已变化，请刷新待办列表");
        }

        FlowGraph graph = graphLoader.load(versionDao.findById(instance.getVersionid()));
        var node = graph.node(task.getNodeid());
        NodeParas paras = node.getParas();
        //试运行（DEBUG）提交取节点表单草稿（与 getTaskForm 同源，测未发布设计）；正式提交取发布版
        boolean isDebug = "1".equals(instance.getDebug());
        FormTreeDto tree = isDebug
                ? formVersionService.getDraft(paras.getFormDefineId())
                : formVersionService.getPublished(paras.getFormDefineId());
        if (tree == null) {
            throw new RuntimeException(isDebug ? "节点表单定义不存在" : "节点表单尚未发布");
        }
        Map<String, Object> formData = dto.getFormData() == null ? Map.of() : dto.getFormData();

        //3. 仅可编辑字段重校验（用户输入错误：字段级业务校验，非服务端故障——抛 FarmAppException，
        //   全局处理器只 warn 透传，不打堆栈、不产生 ERROR.ERROR 事件噪音）
        List<String> errors = formValidator.validate(tree, formData, true);
        if (!errors.isEmpty()) {
            throw new FarmAppException(String.join("；", errors));
        }

        String actionValue = dto.getActionValue() == null || dto.getActionValue().isBlank()
                ? "1" : dto.getActionValue();
        boolean isCountersign = "1".equals(paras.getCountersign());
        if (isCountersign) {
            return completeCountersign(instance, graph, node, paras, tree, formData,
                    task, actionValue, user, proxyNote);
        }

        //4. 可编辑字段写上下文（普通 or-sign 路径）
        List<FlowRuntimeVariable> writes = new ArrayList<>(
                variableFactory.create(tree, paras.getFormKey(), formData, paras));
        //5. 决策变量（单按钮也写）
        writes.add(contextVar("node." + node.getId() + ".result", actionValue));
        variableDao.upsert(instance.getId(), writes);

        //附件注册（归属本实例；仅可编辑附件字段会出现在 formData）
        attachmentService.register(tree, formData, instance.getId());

        //6. 任务完成（随任务落表单快照：办理时刻表单定义翻译，表单后续改版不影响历史）
        //   + 同节点其余候选作废
        if (taskDao.complete(task.getId(), actionValue, null,
                buildSnapshotJson(tree, formData)) != 1) {
            throw new RuntimeException("任务状态已变化，请刷新待办列表");
        }
        taskDao.voidOthers(instance.getId(), node.getId(), task.getId());
        //v0.18.0 SLA：节点已出结果且候选全部作废，本节点全部待发预警一并作废（不补发）
        taskWarnDao.cancelPendingByInstanceNode(instance.getId(), node.getId());

        //7. SUBMIT 留痕（意见在表单字段里，COMMENT 仅代位办理时留【管理员代位】）
        writeRecord(instance.getId(), FlowRecordAction.SUBMIT,
                node.getId(), null, user.getLoginname(), proxyNote);

        //7.1 按最新上下文重渲染标题（本次节点产生的变量/决策值此刻可替换进模板；
        //     取不到的占位留空，等后续节点完成）
        refreshTitle(instance, graph);

        //8. 入队异步推进（提交事务后 worker 推进；本请求不等待自动节点），透传支路身份
        segmentService.enqueue(instance.getId(), "COMPLETE", node.getId(),
                user.getLoginname(), user.getName(), "NONE", be);

        return buildSummary(instance);
    }

    /**
     * 会签办理（v0.11.0）：锁批次行+本批票（closed 拒收，本人票不动）→ 可编辑字段
     * 按任务命名空间写回（互不覆盖；不写共享 node.result）→ 本人任务 CAS（一人一票）
     * → SUBMIT 留痕 → 计数+完成条件评估（CONTINUE 不推进；PASS/REJECT 由 runtime
     * 收口，enqueue 在其内）。
     */
    private FlowInstanceSummaryDto completeCountersign(
            FlowRuntimeInstance instance, FlowGraph graph, FlowGraphNode node,
            NodeParas paras, FormTreeDto tree, Map<String, Object> formData,
            FlowRuntimeTask task, String actionValue,
            FarmUserContext user, String proxyNote) {
        //协议第一步：批次锁+票锁（已收口/批次缺失在此拦截，早于本人任务 CAS）
        var view = countersignRuntime.beginVote(instance.getId(), task.getMikey());

        //字段按任务命名空间
        List<FlowRuntimeVariable> writes = new ArrayList<>(
                variableFactory.create(tree, paras.getFormKey(), formData, paras));
        String fieldPrefix = "countersign." + node.getId() + "." + task.getId() + ".f.";
        for (FlowRuntimeVariable v : writes) {
            v.setVkey(fieldPrefix + v.getVkey());
        }
        variableDao.upsert(instance.getId(), writes);

        //附件注册（归属本实例）
        attachmentService.register(tree, formData, instance.getId());

        //本人任务 CAS + 快照
        if (taskDao.complete(task.getId(), actionValue, null,
                buildSnapshotJson(tree, formData)) != 1) {
            throw new RuntimeException("任务状态已变化，请刷新待办列表");
        }
        //v0.18.0 SLA：仅本票完成（会签他人仍在办、各自预警独立），只作废本人待发行
        taskWarnDao.cancelPendingByTaskKey(task.getId());

        //计数+完成条件；满足时 runtime 执行收口动作（聚合/作废/批次关闭/enqueue）
        var csResult = countersignRuntime.assessAndClose(
                instance, node, view, task, actionValue);

        //SUBMIT 留痕（每人一条）；CUSTOM 默认否决时备注带收口原因（为何被否决可查）
        String comment = csResult.closeReason() == null ? proxyNote
                : (proxyNote == null ? csResult.closeReason()
                        : proxyNote + "；" + csResult.closeReason());
        writeRecord(instance.getId(), FlowRecordAction.SUBMIT,
                node.getId(), null, user.getLoginname(), comment);

        refreshTitle(instance, graph);
        FlowInstanceSummaryDto summary = buildSummary(instance);
        summary.setCsExprError(csResult.exprError());
        return summary;
    }

    /** 办理返回摘要 */
    private FlowInstanceSummaryDto buildSummary(FlowRuntimeInstance instance) {
        FlowRuntimeInstance finalRow = instanceDao.findById(instance.getId());
        FlowInstanceSummaryDto summary = new FlowInstanceSummaryDto();
        summary.setId(finalRow.getId());
        summary.setTitle(finalRow.getTitle());
        summary.setState(finalRow.getState());
        return summary;
    }

    @Override
    @Transactional
    public void transfer(FlowTransferDto dto) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (dto == null || dto.getTaskid() == null) {
            throw new RuntimeException("任务 ID 不能为空");
        }
        if (dto.getTargetUserKey() == null || dto.getTargetUserKey().isBlank()) {
            throw new RuntimeException("请选择受让人");
        }
        String target = dto.getTargetUserKey().trim();
        if (target.equals(user.getLoginname())) {
            throw new RuntimeException("不能转交给自己");
        }
        LocalUser targetUser = localUserService.getLocalUserByLoginName(target);
        if (targetUser == null || !"1".equals(targetUser.getState())) {
            throw new RuntimeException("受让人不存在或账号不可用");
        }

        FlowRuntimeTask task = loadOwnedTodo(dto.getTaskid(), user.getLoginname());
        FlowRuntimeInstance instance = instanceDao.findById(task.getInstanceid());
        if (instance == null || !"1".equals(instance.getState())) {
            throw new RuntimeException("流程实例已不在运行中");
        }
        if ("1".equals(instance.getDebug())) {
            throw new RuntimeException("试运行实例请在流程设计器的试运行中处理，不支持管理端转交");
        }

        //guard（顺序不变式：先于任务行 CAS）：支路任务此前无显式护栏——token 已废时
        //只靠任务 CAS 会漏拦，这里与办理同口径二分
        String be = task.getBranchedge() == null ? EDGE_NONE : task.getBranchedge();
        boolean guardOk;
        if (EDGE_NONE.equals(be)) {
            guardOk = instanceDao.casTouchForComplete(instance.getId(), task.getNodeid());
        } else {
            guardOk = branchDao.casTouchBranch(instance.getId(), be, task.getNodeid()) == 1;
        }
        if (!guardOk) {
            throw new RuntimeException("任务状态已变化，请刷新待办列表");
        }

        //会签批次：锁批次行（closed 拒收）+本批票；受让人已持待办则拒（不允许一人两票）
        boolean isCountersign = task.getMikey() != null
                && !EDGE_NONE.equals(task.getMikey());
        if (isCountersign) {
            var csView = countersignRuntime.beginVote(instance.getId(), task.getMikey());
            for (FlowRuntimeTask t : csView.tasks()) {
                if ("1".equals(t.getState()) && target.equals(t.getAssigneekey())) {
                    throw new RuntimeException("受让人已在该会签批次待办中");
                }
            }
        }

        //原任务 STATE=2 + TRANSFER（WHERE STATE=1 行计数防并发双转交；转交无表单提交，快照为空）
        String comment = dto.getComment();
        if (taskDao.complete(task.getId(),
                org.farm2.flow.enums.FlowTaskState.DECISION_TRANSFER, comment, null) != 1) {
            throw new RuntimeException("任务状态已变化，请刷新待办列表");
        }
        //v0.18.0 SLA：旧任务已终结，其待发预警作废；受让人新任务在 insertDerivedTodo 内重排
        taskWarnDao.cancelPendingByTaskKey(task.getId());

        //受让人新任务（SOURCETASKID 链回原任务；继承支路身份与会签批次键）
        String newTaskId = insertDerivedTodo(instance, task.getNodeid(), task.getId(),
                target, user, be, isCountersign ? task.getMikey() : "NONE");

        writeRecord(instance.getId(), FlowRecordAction.TRANSFER,
                task.getNodeid(), task.getNodeid(), user.getLoginname(), comment);

        //人工待办事件（转交），通知由事件消息规则触发
        flowEventPublisher.todo(instance, nodeTitleOf(graphContext(instance), task.getNodeid()),
                target, org.farm2.flow.event.FlowEventPublisher.SOURCE_TRANSFER, newTaskId);
    }

    @Override
    public int countActiveInstancesByPortalType(String portalType) {
        //null 先行拦截：Set.of 系实现对 contains(null) 抛 NPE，不能依赖集合实现兜底
        if (portalType == null || !flowBiztypeService.allKeys().contains(portalType)) {
            throw new RuntimeException("非法的门户业务类型:" + portalType);
        }
        //禁用分组不单独计数：其只打禁用标签的在途单由"其他流程"兜底组计入（件数守恒）；
        //HR 驾驶舱 KPI 卡对禁用 key 依此口径自然归 0
        if (!flowBiztypeService.enabledKeys().contains(portalType)) {
            return 0;
        }
        return taskDao.countActiveInstancesByPortalType(portalType);
    }

    @Override
    public int countActiveInstancesOther() {
        return taskDao.countActiveInstancesOther(enabledPortalKeys());
    }

    @Override
    public DataResult pagePortalTodos(PortalFlowPageQuery q) {
        boolean otherOnly = Boolean.TRUE.equals(q.getOtherOnly());
        String portalType = q.getPortalType();
        if (otherOnly && portalType != null && !portalType.isBlank()) {
            throw new RuntimeException("其他流程分组不能同时指定业务类型:" + portalType);
        }
        //三模式互斥：otherOnly=反选三标签；portalType=单类型；皆空=真全量（两个集合都传 null）
        List<String> portalTypes = null;
        List<String> excludePortalTypes = null;
        if (otherOnly) {
            excludePortalTypes = enabledPortalKeys();
        } else if (portalType != null && !portalType.isBlank()) {
            if (!flowBiztypeService.enabledKeys().contains(portalType)) {
                throw new RuntimeException("业务分组不存在或已禁用:" + portalType);
            }
            portalTypes = List.of(portalType);
        }
        int page = q.getPage() == null || q.getPage() < 1 ? 1 : q.getPage();
        int size = normalizePageSize(q.getPageSize());
        String kw = likeKeyword(q.getKeyword());
        //当前登录人：实例级 CANHANDLE 判定（该实例任一待办 ASSIGNEEKEY 命中本人即可办，MY_TASK_ID 带本人任务 id）
        String me = FarmUserContextLoader.getCurrentUserKey();
        List<Map<String, Object>> rows =
                taskDao.pagePortalTodos(portalTypes, excludePortalTypes, kw, safeOffset(page, size), size, me);
        int total = taskDao.countPortalTodos(portalTypes, excludePortalTypes, kw);
        enrichPortalRows(rows);
        return new DataResult(rows, page, size, total);
    }

    /**
     * 启用中的业务分组 key 集（动态表驱动，新增/禁用类型自动进入口径）：
     * 用作"其他流程"反选集与在途实例合集。全禁用空集时以不可能值占位（FIND_IN_SET 恒
     * false——反选=真全量、合集=真空集，语义自洽），同时防空集合生成 AND NOT () 语法错。
     */
    private List<String> enabledPortalKeys() {
        java.util.Set<String> keys = flowBiztypeService.enabledKeys();
        return keys.isEmpty() ? List.of("#NONE#") : List.copyOf(keys);
    }

    @Override
    public DataResult pagePortalInstances(PortalFlowPageQuery q) {
        if (Boolean.TRUE.equals(q.getOtherOnly())) {
            //实例弹窗只认三类合集；静默忽略会把"其他"错显成三类合集，显式拒绝
            throw new RuntimeException("在途实例列表不支持其他流程分组");
        }
        List<String> portalTypes = resolvePortalTypes(q.getPortalType());
        int page = q.getPage() == null || q.getPage() < 1 ? 1 : q.getPage();
        int size = normalizePageSize(q.getPageSize());
        String kw = likeKeyword(q.getKeyword());
        //当前登录人：全景列表不改取数范围，只按人补 CANHANDLE/MY_TASK_ID，供前端区分"办理/详情"
        String me = FarmUserContextLoader.getCurrentUserKey();
        List<Map<String, Object>> rows =
                taskDao.pagePortalInstances(portalTypes, kw, safeOffset(page, size), size, me);
        int total = taskDao.countPortalInstances(portalTypes, kw);
        //CURRENTTASKID 已由分页 SQL 子查询带出（当前节点优先、CTIME 倒序），只补节点名/发起人
        enrichPortalRows(rows);
        return new DataResult(rows, page, size, total);
    }

    /** 在途实例链专用：单类型校验后返单元素集合；null=启用分组 OR 合集（实例弹窗不含"其他流程"） */
    private List<String> resolvePortalTypes(String portalType) {
        if (portalType == null || portalType.isBlank()) {
            return enabledPortalKeys();
        }
        if (!flowBiztypeService.enabledKeys().contains(portalType)) {
            throw new RuntimeException("业务分组不存在或已禁用:" + portalType);
        }
        return List.of(portalType);
    }

    /** 超大页码防 int 溢出产生负 OFFSET（MySQL 报错）：夹到非负 */
    private int safeOffset(int page, int size) {
        long offset = (long) (page - 1) * size;
        return offset > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(offset, 0);
    }

    private int normalizePageSize(Integer pageSize) {
        if (pageSize == null || pageSize < 1) {
            return 20;
        }
        return Math.min(pageSize, 100);
    }

    private String likeKeyword(String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return null;
        }
        return "%" + keyword.trim() + "%";
    }

    /**
     * 门户行富化（批量，避免逐行 N+1）：VERSIONID→版本图→节点名；STARTERKEY 批量解发起人姓名。
     * 行须已带 VERSIONID/NODEID/STARTERKEY（Mapper 提供）；行键 NODENAME/STARTERNAME（大写）。
     */
    private void enrichPortalRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        //发起人姓名已由分页 SQL LEFT JOIN 用户表带出（STARTERNAME）；仅账号缺失（null）时补查
        Set<String> missingStarterKeys = new HashSet<>();
        Map<String, FlowGraph> graphByVersion = new HashMap<>();
        Set<String> versionIds = new HashSet<>();
        for (Map<String, Object> row : rows) {
            String versionId = str(row.get("VERSIONID"));
            if (versionId != null && versionIds.add(versionId)) {
                FlowVersion version = versionDao.findById(versionId);
                if (version != null) {
                    graphByVersion.put(versionId, graphLoader.load(version));
                }
            }
            //注意不能用 str()：它把 null 归一为 "NONE"，这里要区分真缺失
            if (row.get("STARTERNAME") == null) {
                String starter = str(row.get("STARTERKEY"));
                if (starter != null && !"NONE".equals(starter) && !starter.isBlank()) {
                    missingStarterKeys.add(starter);
                }
            }
        }
        Map<String, String> fallbackNames = new HashMap<>();
        for (String key : missingStarterKeys) {
            LocalUser u = localUserService.getLocalUserByLoginName(key);
            fallbackNames.put(key, u == null ? key : u.getName());
        }
        for (Map<String, Object> row : rows) {
            FlowGraph graph = graphByVersion.get(str(row.get("VERSIONID")));
            String nodeId = str(row.get("NODEID"));
            FlowGraphNode node = graph == null || nodeId == null ? null : graph.node(nodeId);
            row.put("NODENAME", node == null ? nodeId : node.getTitle());
            if (row.get("STARTERNAME") == null) {
                String starterKey = str(row.get("STARTERKEY"));
                row.put("STARTERNAME", fallbackNames.getOrDefault(starterKey, starterKey));
            }
        }
    }

    @Override
    public java.util.List<java.util.Map<String, Object>> getInstanceTasks(String instanceId) {
        //版本快照图：节点名翻译（实例被并发删除时退化显示裸节点 ID，不 NPE）
        FlowRuntimeInstance instance = instanceDao.findById(instanceId);
        FlowGraph graph = instance == null ? null : graphContext(instance);
        //任务行 + 执行人姓名翻译（同一登录名只查一次）
        java.util.Map<String, String> nameCache = new java.util.HashMap<>();
        java.util.List<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
        for (FlowRuntimeTask t : taskDao.findByInstance(instanceId)) {
            java.util.Map<String, Object> row = new java.util.HashMap<>();
            row.put("id", t.getId());
            row.put("nodeid", t.getNodeid());
            row.put("nodeName", nodeTitleOf(graph, t.getNodeid()));
            row.put("assigneekey", t.getAssigneekey());
            row.put("assigneeName", resolveUserName(t.getAssigneekey(), nameCache));
            row.put("state", t.getState());
            row.put("decision", t.getDecision());
            row.put("comment", t.getComment());
            row.put("ctime", t.getCtime());
            row.put("donetime", t.getDonetime());
            row.put("sourcetaskid", t.getSourcetaskid());
            rows.add(row);
        }
        return rows;
    }

    /** 登录名→姓名（缓存；查不到退登录名） */
    private String resolveUserName(String loginname, java.util.Map<String, String> cache) {
        if (loginname == null) {
            return "";
        }
        return cache.computeIfAbsent(loginname, key -> {
            LocalUser u = localUserService.getLocalUserByLoginName(key);
            return u == null || u.getName() == null ? key : u.getName();
        });
    }

    @Override
    @Transactional
    public void appendAssignee(String taskid, java.util.List<String> userkeys) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (userkeys == null || userkeys.isEmpty()) {
            throw new RuntimeException("请选择要追加的执行人");
        }
        FlowRuntimeTask task = loadActiveTodo(taskid);
        FlowRuntimeInstance instance = instanceDao.findById(task.getInstanceid());
        if (instance == null || !"1".equals(instance.getState())) {
            throw new RuntimeException("流程实例已不在运行中");
        }
        if ("1".equals(instance.getDebug())) {
            throw new RuntimeException("试运行实例请在流程设计器的试运行中处理，不支持管理端追加指派");
        }
        //并发护栏（与办理同一 CAS 口径，先于后续任务写入）：主干=实例游标；支路=令牌游标
        String be = task.getBranchedge() == null ? EDGE_NONE : task.getBranchedge();
        boolean guardOk;
        if (EDGE_NONE.equals(be)) {
            guardOk = instanceDao.casTouchForComplete(instance.getId(), task.getNodeid());
        } else {
            guardOk = branchDao.casTouchBranch(instance.getId(), be, task.getNodeid()) == 1;
        }
        if (!guardOk) {
            throw new RuntimeException("实例状态已变化，请刷新后重试");
        }
        //去重口径：会签=锁批次行（closed 拒收），去重含全部非作废非TRANSFER票
        //（STATE=2 已投者也不允许重复追加）；非会签（MIKEY null/NONE）=现有待办人
        boolean isCountersign = task.getMikey() != null
                && !EDGE_NONE.equals(task.getMikey());
        java.util.Set<String> existing = new java.util.HashSet<>();
        if (isCountersign) {
            var csView = countersignRuntime.beginVote(instance.getId(), task.getMikey());
            for (FlowRuntimeTask t : csView.tasks()) {
                if (!"9".equals(t.getState()) && !"TRANSFER".equals(t.getDecision())) {
                    existing.add(t.getAssigneekey());
                }
            }
        } else {
            for (FlowRuntimeTask t : taskDao.findTodoByInstanceAndNode(
                    instance.getId(), task.getNodeid())) {
                existing.add(t.getAssigneekey());
            }
        }
        java.util.List<String> added = new java.util.ArrayList<>();
        java.util.List<String> insertedIds = new java.util.ArrayList<>();
        for (String key : userkeys) {
            if (key == null || key.isBlank() || !existing.add(key.trim())) {
                continue;
            }
            LocalUser target = localUserService.getLocalUserByLoginName(key.trim());
            if (target == null || !"1".equals(target.getState())) {
                throw new RuntimeException("执行人不存在或账号不可用:" + key);
            }
            insertedIds.add(insertDerivedTodo(instance, task.getNodeid(), task.getId(),
                    key.trim(), user, be, isCountersign ? task.getMikey() : "NONE"));
            added.add(key.trim());
        }
        if (added.isEmpty()) {
            throw new RuntimeException("所选人员均已在该节点待办中，无需追加");
        }
        //插入后复查（追加与办理的极窄并发窗口兜底）：身份已离开该节点则作废刚插入的待办。
        //主干比对实例游标；支路比对令牌 CURRENTNODEID（实例游标此时冻结在 fork）
        FlowRuntimeInstance fresh = instanceDao.findById(instance.getId());
        boolean nodeLeft;
        if (EDGE_NONE.equals(be)) {
            nodeLeft = fresh == null || !"1".equals(fresh.getState())
                    || !task.getNodeid().equals(fresh.getCurrentnodeid());
        } else {
            org.farm2.flow.domain.FlowBranchToken token =
                    branchDao.findActiveByEdge(instance.getId(), be);
            nodeLeft = fresh == null || !"1".equals(fresh.getState())
                    || token == null
                    || !task.getNodeid().equals(token.getCurrentnodeid());
        }
        if (nodeLeft) {
            for (String insertedId : insertedIds) {
                taskDao.voidById(insertedId);
            }
            throw new RuntimeException("实例状态已变化，请刷新后重试");
        }
        writeRecord(instance.getId(), FlowRecordAction.APPEND,
                task.getNodeid(), task.getNodeid(), user.getLoginname(),
                "管理员追加指派:" + String.join("、", added));
        String nodeTitle = nodeTitleOf(graphContext(instance), task.getNodeid());
        //人工待办事件（追加指派）；insertedIds 与 added 在同一循环按序对齐
        for (int i = 0; i < added.size(); i++) {
            flowEventPublisher.todo(instance, nodeTitle, added.get(i),
                    org.farm2.flow.event.FlowEventPublisher.SOURCE_APPEND, insertedIds.get(i));
        }
    }

    /**
     * 派生待办插入（转交受让人/管理员追加指派共用）：
     * STATE=1 待办 + SOURCETASKID 链源任务标注派生来源；initInsertBean 填审计骨架并生成 ID。
     * @return 新任务 ID（并发兜底作废时用）
     */
    private String insertDerivedTodo(FlowRuntimeInstance instance, String nodeid,
                                     String sourcetaskid, String assigneekey,
                                     FarmUserContext user, String branchedge,
                                     String mikey) {
        FlowRuntimeTask newTask = new FlowRuntimeTask();
        newTask.setState("1");
        newTask.setInstanceid(instance.getId());
        newTask.setNodeid(nodeid);
        newTask.setTasktype("INPUT");
        newTask.setAssigneekey(assigneekey);
        newTask.setSourcetaskid(sourcetaskid);
        org.farm2.base.db.FarmDbFields.initInsertBean(newTask, user);
        //派生待办继承支路身份（支路内转交/追加仍由令牌护栏把守）
        newTask.setBranchedge(branchedge);
        //会签派生票继承批次键；非会签 NONE（显式置值）
        newTask.setMikey(mikey);
        taskDao.insert(newTask);
        //v0.18.0 SLA：派生任务（转交受让人/管理员追加）按新派发时刻重排预警（新 ASSIGNEEKEY）；
        //试运行实例不排（转交入口已拦 DEBUG，追加入口此处统一护栏）
        if (!"1".equals(instance.getDebug())) {
            org.farm2.flow.domain.FlowNode nodeRow = flowNodeDao
                    .findByVersionidAndNodeid(instance.getVersionid(), nodeid);
            if (nodeRow != null && nodeRow.getParas() != null && !nodeRow.getParas().isBlank()) {
                try {
                    NodeParas paras = objectMapper.readValue(nodeRow.getParas(), NodeParas.class);
                    taskWarnService.queueForNewTask(instance, nodeid,
                            nodeTitleOf(graphContext(instance), nodeid), paras, newTask);
                } catch (Exception e) {
                    throw new RuntimeException("预警排队失败（节点参数解析）:" + nodeid, e);
                }
            }
        }
        return newTask.getId();
    }

    //-------------------------------------------------------------------

    private String nodeTitleOf(FlowGraph graph, String nodeid) {
        var node = graph == null ? null : graph.node(nodeid);
        return node == null ? nodeid : node.getTitle();
    }

    private FlowGraph graphContext(FlowRuntimeInstance instance) {
        FlowVersion version = versionDao.findById(instance.getVersionid());
        return version == null ? null : graphLoader.load(version);
    }

    /** 归属待办：STATE=1 且 ASSIGNEEKEY=当前用户 */
    private FlowRuntimeTask loadOwnedTodo(String taskid, String loginname) {
        FlowRuntimeTask task = taskDao.findById(taskid);
        if (task == null || !"1".equals(task.getState())
                || !task.getAssigneekey().equals(loginname)) {
            throw new RuntimeException("待办不存在或已不属于您");
        }
        return task;
    }

    @Override
    public String getDoneSnapshot(String taskid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        FlowRuntimeTask task = taskDao.findById(taskid);
        if (task == null || !FlowTaskState.DONE.equals(task.getState())
                || !task.getAssigneekey().equals(user.getLoginname())) {
            throw new RuntimeException("已办任务不存在或不属于您");
        }
        //试运行实例不进已办口径，快照同口径防绕过
        assertNotDebug(task.getInstanceid(), "查看快照");
        return task.getSnapshot();
    }

    @Override
    public String getAdminTaskSnapshot(String taskid) {
        FlowRuntimeTask task = taskDao.findById(taskid);
        if (task == null || !FlowTaskState.DONE.equals(task.getState())) {
            throw new RuntimeException("已完成任务不存在:" + taskid);
        }
        return task.getSnapshot();
    }

    /** 有效待办（仅 STATE=1；实例管理端代位/追加用，不校验归属） */
    private FlowRuntimeTask loadActiveTodo(String taskid) {
        FlowRuntimeTask task = taskDao.findById(taskid);
        if (task == null || !"1".equals(task.getState())) {
            throw new RuntimeException("待办不存在或已完成");
        }
        return task;
    }

    private List<NodeAction> normalizeActions(NodeParas paras) {
        if (paras.getActions() == null || paras.getActions().isEmpty()) {
            NodeAction action = new NodeAction();
            action.setLabel("提交");
            action.setValue("1");
            return List.of(action);
        }
        return paras.getActions();
    }

    private FlowRuntimeVariable contextVar(String vkey, String vvalue) {
        FlowRuntimeVariable v = new FlowRuntimeVariable();
        v.setVkey(vkey);
        v.setVtype("S");
        v.setVvalue(vvalue);
        return v;
    }

    /**
     * 办理提交后用实例最新上下文重渲染标题。
     * 从库取全量有效变量（含本次刚 upsert 的），重建 env → 渲染 TITLETPL；
     * 定义未配模板 / 渲染为空则保留原标题，不覆盖。
     */
    private void refreshTitle(FlowRuntimeInstance instance, FlowGraph graph) {
        FlowDefine define = defineDao.findById(
                versionDao.findById(instance.getVersionid()).getDefineid());
        if (define == null || define.getTitletpl() == null
                || define.getTitletpl().isBlank()) {
            return;
        }
        List<FlowRuntimeVariable> all = variableDao.findValidByInstance(instance.getId());
        //当前办理人=本次提交人（sys.currentOperator；worker 合成上下文同样可取到）
        FarmUserContext currentUser0 = FarmUserContextLoader.getCurrentUser();
        Map<String, Object> env = envBuilder.build(all, detailSpecFactory.create(graph),
                currentUser0 == null ? null : currentUser0.getLoginname());
        String title = titleRenderer.render(define.getTitletpl(), env);
        if (title != null && !title.isBlank() && !title.equals(instance.getTitle())) {
            instanceDao.updateTitle(instance.getId(), title);
            instance.setTitle(title);
        }
    }

    private Object readValue(FlowRuntimeVariable variable, String fieldtype) {
        String raw = variable.getVvalue();
        if (raw == null) {
            return "";
        }
        if ("3".equals(fieldtype)) {
            try {
                return raw.contains(".") ? Double.valueOf(raw) : Long.valueOf(raw);
            } catch (NumberFormatException e) {
                return raw;
            }
        }
        if ("6".equals(fieldtype)) {
            return readJsonList(raw);
        }
        return raw;
    }

    private List<Map<String, Object>> readRows(FlowRuntimeVariable variable) {
        if (variable == null || variable.getVvalue() == null) {
            return new ArrayList<>();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        try {
            rows = objectMapper.readValue(variable.getVvalue(),
                    new com.fasterxml.jackson.core.type.TypeReference<List<Map<String, Object>>>() {
                    });
        } catch (Exception e) {
            return new ArrayList<>();
        }
        return rows;
    }

    private List<?> readJsonList(String raw) {
        try {
            return objectMapper.readValue(raw, List.class);
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private void writeRecord(String instanceId, String action,
                             String fromNodeId, String toNodeId,
                             String operatorKey, String comment) {
        FlowRuntimeRecord record = new FlowRuntimeRecord();
        record.setInstanceid(instanceId);
        record.setAction(action);
        record.setFromnodeid(fromNodeId);
        record.setTonodeid(toNodeId);
        record.setOperatorkey(operatorKey == null ? "SYS" : operatorKey);
        record.setComment(comment);
        FarmDbFields.initInsertBean(record, FarmUserContextLoader.getCurrentUser());
        recordDao.insert(record);
    }

    private String str(Object value) {
        return value == null ? "NONE" : value.toString();
    }

    /**
     * 办理表单快照：提交的【可编辑】字段 → [{name,value}] 文本数组。
     * 字段名按【办理时刻】表单定义翻译（表单后续改版不影响历史快照）；
     * 只读/组只读/静态文本字段不进快照（前端提交整个 model 含只读预填值，须过滤；
     * 与 variableFactory 的可写口径一致），空明细组跳过；
     * 附件存文件名列表、明细组存 JSON 文本、多值顿号连接；生成失败返回 null（不阻断办理）。
     */
    private String buildSnapshotJson(FormTreeDto tree, Map<String, Object> formData) {
        try {
            List<Map<String, String>> snapshot = new ArrayList<>();
            for (FormGroupNodeDto group : tree.getGroups()) {
                boolean groupReadonly = "1".equals(group.getGreadonly());
                if ("2".equals(group.getGtype())) {
                    //明细组：行数组转展示副本（人员/岗位列解析为"名称（标识）"，其余原样）；空数组跳过
                    Object rows = formData.get(group.getGroupkey());
                    if (rows instanceof List<?> list && !list.isEmpty()) {
                        List<Map<String, Object>> displayRows = new ArrayList<>();
                        for (Object item : list) {
                            Map<String, Object> copy = new LinkedHashMap<>();
                            if (item instanceof Map<?, ?> r) {
                                for (Map.Entry<?, ?> e : r.entrySet()) {
                                    String fkey = String.valueOf(e.getKey());
                                    String ft = fieldtypeOf(group, fkey);
                                    Object v = e.getValue();
                                    copy.put(fkey, ("9".equals(ft) || "10".equals(ft)
                                            || "15".equals(ft))
                                            && v != null && !"".equals(v)
                                            ? withRefLabel(ft, v) : v);
                                }
                            }
                            displayRows.add(copy);
                        }
                        snapshot.add(snapItem(group.getName(),
                                objectMapper.writeValueAsString(displayRows)));
                    }
                    continue;
                }
                for (FormFieldNodeDto field : group.getFields() == null
                        ? List.<FormFieldNodeDto>of() : group.getFields()) {
                    if ("8".equals(field.getFieldtype())
                            || "13".equals(field.getFieldtype())) {
                        continue;//静态文本/用户详情无提交值
                    }
                    if (groupReadonly || "1".equals(field.getReadonly())) {
                        continue;//只读字段：预填展示值非本人提交，不进快照
                    }
                    if (!formData.containsKey(field.getFieldkey())) {
                        continue;
                    }
                    Object rawValue = formData.get(field.getFieldkey());
                    Map<String, String> item = snapItem(field.getName(),
                            displayValue(field, rawValue));
                    if ("7".equals(field.getFieldtype()) && rawValue instanceof List<?> ids) {
                        //附件补存文件 id（展示值仍为文件名列表），供快照窗渲染预览按钮
                        item.put("fileids", objectMapper.writeValueAsString(ids.stream()
                                .filter(f -> f != null && !"".equals(f))
                                .map(String::valueOf).toList()));
                    }
                    snapshot.add(item);
                }
            }
            return snapshot.isEmpty() ? null : objectMapper.writeValueAsString(snapshot);
        } catch (Exception e) {
            return null;//快照属增强信息，失败不阻断办理
        }
    }

    private Map<String, String> snapItem(String name, String value) {
        Map<String, String> item = new HashMap<>();
        item.put("name", name == null ? "" : name);
        item.put("value", value == null ? "" : value);
        return item;
    }

    /** 快照展示值：附件=文件名列表（顿号连接）；数组=顿号连接；其余原样 */
    private String displayValue(FormFieldNodeDto field, Object raw) {
        if (raw instanceof List<?> list) {
            if ("7".equals(field.getFieldtype())) {
                List<String> names = new ArrayList<>();
                for (FileMetaView meta : attachmentService.resolveFiles(
                        list.stream().map(String::valueOf).toList())) {
                    //展示原始文件名 title（缺失才退存储名），避免显示 uuid.farm.file
                    names.add(meta.getTitle() == null || meta.getTitle().isBlank()
                            ? meta.getFilename() : meta.getTitle());
                }
                return String.join("、", names);
            }
            return list.stream().map(String::valueOf).reduce((a, b) -> a + "、" + b).orElse("");
        }
        //人员/岗位/机构：解析为"名称（标识）"，解析不到回退标识
        if ("9".equals(field.getFieldtype()) || "10".equals(field.getFieldtype())
                || "15".equals(field.getFieldtype())) {
            return withRefLabel(field.getFieldtype(), raw);
        }
        //时间（14）：HHmmss → HH:mm:ss 快照可读
        if ("14".equals(field.getFieldtype())) {
            String s = String.valueOf(raw);
            return s.length() == 6
                    ? s.substring(0, 2) + ":" + s.substring(2, 4) + ":" + s.substring(4, 6) : s;
        }
        return raw == null ? "" : String.valueOf(raw);
    }

    /** 明细组内按字段 key 取字段类型（找不到返回 null） */
    private String fieldtypeOf(FormGroupNodeDto group, String fieldkey) {
        for (FormFieldNodeDto f : group.getFields() == null
                ? List.<FormFieldNodeDto>of() : group.getFields()) {
            if (fieldkey.equals(f.getFieldkey())) {
                return f.getFieldtype();
            }
        }
        return null;
    }

    /** 人员登录名/岗位编码 → 名称（解析不到返回 null） */
    private String refName(String fieldtype, String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        if ("9".equals(fieldtype)) {
            LocalUser user = localUserService.getLocalUserByLoginName(raw);
            return user == null ? null : user.getName();
        }
        if ("10".equals(fieldtype)) {
            return assigneeFace == null ? null : assigneeFace.getPositionNameByCode(raw);
        }
        if ("15".equals(fieldtype)) {
            org.farm2.luser.domain.LocalOrg org = localOrgDao.findById(raw);
            return org == null ? null : org.getName();
        }
        return null;
    }

    /** 拼成"名称（标识）"；名称缺失/同名时回退原始值 */
    private String withRefLabel(String fieldtype, Object raw) {
        if (raw == null) {
            return "";
        }
        String s = String.valueOf(raw);
        String name = refName(fieldtype, s);
        return name == null || name.isBlank() ? s : name + "（" + s + "）";
    }
}
