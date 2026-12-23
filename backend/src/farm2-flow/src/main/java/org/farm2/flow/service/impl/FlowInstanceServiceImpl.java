package org.farm2.flow.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.auth.dao.UserRoleDao;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowRecordDao;
import org.farm2.flow.dao.FlowTaskDao;
import org.farm2.flow.dao.FlowVariableDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowAiSnapshot;
import org.farm2.flow.domain.FlowCategory;
import org.farm2.flow.domain.FlowBranchToken;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.domain.FlowRuntimeRecord;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.dto.FlowDraftDto;
import org.farm2.flow.dto.FlowInstanceSummaryDto;
import org.farm2.flow.dto.FlowStartDto;
import org.farm2.flow.dto.TestActionDecisionDto;
import org.farm2.flow.engine.FlowAttachmentService;
import org.farm2.flow.engine.FlowContextVariableFactory;
import org.farm2.flow.engine.FlowDetailSpecFactory;
import org.farm2.flow.engine.FlowEngine;
import org.farm2.flow.engine.FlowEnvBuilder;
import org.farm2.flow.engine.FlowFormValidator;
import org.farm2.flow.engine.FlowGraphLoader;
import org.farm2.flow.engine.FlowTitleRenderer;
import org.farm2.flow.engine.TestActionDecision;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.FlowGraphEdge;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.flow.enums.FlowNodeType;
import org.farm2.flow.service.FlowBiztypeServiceInter;
import org.farm2.flow.enums.FlowRecordAction;
import org.farm2.flow.enums.FlowVersionState;
import org.farm2.flow.face.FlowAssigneeFace;
import org.farm2.flow.service.FlowInstanceServiceInter;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.domain.LocalUser;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 流程实例服务实现（M4.2）。
 *
 * @author SPL
 */
@Service
public class FlowInstanceServiceImpl implements FlowInstanceServiceInter {

    @Autowired private FlowDefineDao defineDao;
    @Autowired private FlowBiztypeServiceInter flowBiztypeService;
    @Autowired private org.farm2.flow.dao.FlowCategoryDao categoryDao;
    @Autowired private FlowVersionDao versionDao;
    @Autowired private FlowGraphLoader graphLoader;
    @Autowired private FlowFormValidator formValidator;
    @Autowired private FlowContextVariableFactory variableFactory;
    @Autowired private FlowDetailSpecFactory detailSpecFactory;
    @Autowired private FlowEnvBuilder envBuilder;
    @Autowired private FlowTitleRenderer titleRenderer;
    @Autowired private FlowEngine engine;
    @Autowired private org.farm2.flow.service.FlowSegmentServiceInter segmentService;
    @Autowired private org.farm2.flow.dao.FlowSegmentJobDao segmentJobDao;
    @Autowired private org.farm2.flow.dao.FlowTimerDao flowTimerDao;
    /** v0.18.0 SLA：实例终止作废全部待发预警 */
    @Autowired private org.farm2.flow.dao.FlowTaskWarnDao flowTaskWarnDao;
    @Autowired private org.farm2.flow.engine.FlowConditionEvaluator conditionEvaluator;
    @Autowired private FlowAttachmentService attachmentService;
    @Autowired private FlowInstanceDao instanceDao;
    @Autowired private FlowVariableDao variableDao;
    @Autowired private FlowRecordDao recordDao;
    @Autowired private FlowTaskDao taskDao;
    /** 支路令牌作废/反查（v0.10.0，停止锁序成员） */
    @Autowired private org.farm2.flow.dao.FlowBranchDao branchDao;
    /** 会签批次行（停止关闭/删除级联，v0.11.0） */
    @Autowired private org.farm2.flow.dao.FlowMiBatchDao flowMiBatchDao;
    @Autowired private FlowNodeDao flowNodeDao;
    @Autowired private org.farm2.flow.dao.FlowAiSnapshotDao aiSnapshotDao;
    @Autowired private org.farm2.flow.service.FlowNodeServiceInter flowNodeService;
    @Autowired private LocalUserDao localUserDao;
    @Autowired private org.farm2.luser.dao.LocalOrgDao localOrgDao;
    @Autowired private UserRoleDao userRoleDao;
    @Autowired private org.farm2.flow.engine.FlowAssigneeResolver assigneeResolver;
    @Autowired private org.farm2.flow.node.FlowBizActionRegistry bizActionRegistry;
    @Autowired private org.farm2.flow.node.FlowDynamicFieldRegistry dynamicFieldRegistry;
    @Autowired private FormVersionServiceInter formVersionService;
    @Autowired private org.farm2.flow.service.FlowInlineFormServiceInter inlineFormService;
    /** 仅用于发起范围 JSON 解析，简单场景直接持有实例（Spring 容器另有主 Bean，但此处无需定制配置） */
    private final ObjectMapper objectMapper = new ObjectMapper();
    /** HR 模块缺席时 SCOPETYPE=2 必拦 */
    @Autowired(required = false)
    private FlowAssigneeFace assigneeFace;
    /** 用户只读详情聚合 SPI（人工表单「用户详情」字段）；HR 缺席时返回 null */
    @Autowired(required = false)
    private org.farm2.flow.face.FlowUserDetailFace userDetailFace;
    /** 工作流事件发布器（停止实例时发事件，通知由事件消息规则触发） */
    @Autowired
    private org.farm2.flow.event.FlowEventPublisher flowEventPublisher;
    /** AI 能力 SPI：试运行校验 AI 节点引用应用存在性；缺席跳过存在性检查 */
    @Autowired(required = false)
    private org.farm2.flow.face.AiAppRunFace aiRunFace;

    @Override
    @Transactional
    public FlowInstanceSummaryDto start(FlowStartDto dto) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (dto == null || dto.getFlowkey() == null || dto.getFlowkey().isBlank()) {
            throw new RuntimeException("流程标识不能为空");
        }
        Map<String, Object> formData = dto.getFormData() == null ? Map.of() : dto.getFormData();

        //1. 定义存在且启用
        FlowDefine define = defineDao.findByKey(dto.getFlowkey());
        if (define == null) {
            throw new RuntimeException("流程不存在或已停用:" + dto.getFlowkey());
        }
        //2. 发起范围校验
        checkScope(define, user);

        //3. 当前发布版本
        List<FlowVersion> published = versionDao.findByDefineidAndState(define.getId(), "1");
        if (published.isEmpty()) {
            throw new RuntimeException("流程尚未发布，无法发起");
        }
        FlowVersion version = published.get(0);
        FlowGraph graph = graphLoader.load(version);

        //4. START 节点发布表单树
        FlowGraphNode startNode = graph.node(graph.getStartId());
        if (startNode == null || startNode.getParas() == null
                || startNode.getParas().getFormDefineId() == null) {
            throw new RuntimeException("启动节点未绑定表单");
        }
        FormTreeDto tree = formVersionService.getPublished(
                startNode.getParas().getFormDefineId());
        if (tree == null) {
            throw new RuntimeException("启动表单尚未发布");
        }

        //5. 服务端重校验（用户输入错误：字段级业务校验，非服务端故障——抛 FarmAppException，
        //   全局处理器只 warn 透传，不打堆栈、不产生 ERROR.ERROR 事件噪音）
        List<String> errors = formValidator.validate(tree, formData, false);
        if (!errors.isEmpty()) {
            throw new FarmAppException(String.join("；", errors));
        }

        //6. 表单值上下文 + sys 系统变量
        String formKey = startNode.getParas().getFormKey();
        List<FlowRuntimeVariable> variables = new ArrayList<>(
                variableFactory.create(tree, formKey, formData, null));
        addSysVariables(variables, define, user);

        //7. 标题渲染（无模板/渲染为空 → 流程名）
        Map<String, Object> env = envBuilder.build(variables, detailSpecFactory.create(graph),
                user.getLoginname());
        String title = titleRenderer.render(define.getTitletpl(), env);
        if (title == null || title.isBlank()) {
            title = define.getName();
        }

        //8. 建实例（currentnodeid=START）。骨架填充会清空 id，故在其后显式生成 id，
        //   不依赖 SuperDao.insert 的内部副作用（真实/mock 环境行为一致）
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setState("1");
        instance.setVersionid(version.getId());
        instance.setFlowkey(define.getFlowkey());
        instance.setTitle(title);
        instance.setStarterkey(user.getLoginname());
        instance.setCurrentnodeid(startNode.getId());
        instance.setDebug("0");
        FarmDbFields.initInsertBean(instance, user);
        instance.setId(FarmUUID.getUUID32());
        instanceDao.insert(instance);

        //9. 上下文落库（绑定实例 id）+ 启动表单附件注册 + START 留痕
        variableDao.upsert(instance.getId(), variables);
        attachmentService.register(tree, formData, instance.getId());
        writeRecord(instance.getId(), FlowRecordAction.START,
                null, startNode.getId(), user.getLoginname(), null);

        //10. 入队异步推进（提交事务后由 worker 推进直到首个 WAIT/COMPLETE；本请求不等待）
        segmentService.enqueue(instance.getId(), "START", startNode.getId(),
                user.getLoginname(), user.getName(), "NONE");

        FlowRuntimeInstance finalRow = instanceDao.findById(instance.getId());
        return summary(finalRow);
    }

    @Override
    @Transactional
    public Map<String, Object> prepareTest(String defineid, FlowDraftDto draft) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        FlowDefine define = defineDao.findById(defineid);
        if (define == null || !"1".equals(define.getState())) {
            throw new RuntimeException("流程定义不存在或已停用");
        }
        //1. 画布图结构 + 条件语法/AI/事件触发/业务动作节点参数校验（不合法直接拒，不落任何数据）
        Map<String, org.farm2.flow.dto.FlowVarLeaf> knownLeaves =
                flowNodeService.collectVarLeaves(defineid, draft.getNodes()).stream()
                        .collect(java.util.stream.Collectors.toMap(
                                org.farm2.flow.dto.FlowVarLeaf::getKey, leaf -> leaf,
                                (a, b) -> a));
        FlowPublishValidator.validate(draft.getFlowjson(), conditionEvaluator,
                draft.getNodes(), aiRunFace, bizActionRegistry, dynamicFieldRegistry,
                knownLeaves, true);

        //2. 清场：删该流程遗留的全部试运行实例（含已办结；防反复测试越积越多）
        //   + 旧测试快照（连同节点参数行），保证一次只有一个测试快照
        deleteDebugInstances(define.getFlowkey());
        discardSnapshots(defineid);

        //3. 建测试快照版本（STATE=T、版本号 0，独立于正式版本序列）
        FlowVersion snapshot = new FlowVersion();
        snapshot.setDefineid(defineid);
        FarmDbFields.initInsertBean(snapshot, user);
        snapshot.setState(FlowVersionState.TEST);
        snapshot.setVersion(0);
        snapshot.setFlowjson(draft.getFlowjson());
        snapshot.setPublishtime(null);
        versionDao.insert(snapshot);
        //节点参数行（前端画布传入的 nodes）。先 ensure：即便用户从未打开启动节点，
        //也在此自动 1:1 绑定专属表单，保证后续取草稿树不丢
        inlineFormService.ensureNodeForms(defineid, draft.getNodes());
        flowNodeService.saveNodes(snapshot.getId(), draft.getNodes());

        //4. 解析快照图，取启动节点绑定表单的<b>草稿树</b>（试运行测未发布的最新设计；正式发起才取发布树）
        FlowGraph graph = graphLoader.load(snapshot);
        FlowGraphNode startNode = graph.node(graph.getStartId());
        if (startNode == null || startNode.getParas() == null
                || startNode.getParas().getFormDefineId() == null) {
            throw new RuntimeException("启动节点未绑定表单");
        }
        //空启动表单（无字段）合法：试运行可零字段直接发起，仅点按钮
        FormTreeDto startForm = formVersionService.getDraft(
                startNode.getParas().getFormDefineId());
        if (startForm == null) {
            throw new RuntimeException("启动表单定义不存在");
        }

        Map<String, Object> result = new HashMap<>();
        result.put("snapshotId", snapshot.getId());
        result.put("form", startForm);
        return result;
    }

    @Override
    @Transactional
    public FlowInstanceSummaryDto startTest(String snapshotId, Map<String, Object> startFormData) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        FlowVersion snapshot = versionDao.findById(snapshotId);
        if (snapshot == null || !FlowVersionState.TEST.equals(snapshot.getState())) {
            throw new RuntimeException("试运行快照不存在或已失效，请重新开始");
        }
        FlowDefine define = defineDao.findById(snapshot.getDefineid());
        FlowGraph graph = graphLoader.load(snapshot);
        FlowGraphNode startNode = graph.node(graph.getStartId());

        //1. 建 DEBUG 实例（发起人=当前测试人；标题加[试运行]前缀）
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setState("1");
        instance.setVersionid(snapshot.getId());
        instance.setFlowkey(define.getFlowkey());
        instance.setTitle("[试运行]" + define.getName());
        instance.setStarterkey(user.getLoginname());
        //推进起点=START（引擎从 CURRENTNODEID 选路；置 null 会因无出线直接判异常）
        instance.setCurrentnodeid(startNode.getId());
        instance.setDebug("1");
        FarmDbFields.initInsertBean(instance, user);
        instance.setId(FarmUUID.getUUID32());
        instanceDao.insert(instance);

        //2. 启动表单数据写上下文（试运行取<b>草稿</b>树，与 prepareTest 同源；
        //   包 ArrayList 保证可追加 sys.* 系统变量。正式发起才用发布版）
        FormTreeDto startFormTree = formVersionService.getDraft(
                startNode.getParas().getFormDefineId());
        List<FlowRuntimeVariable> startVariables = new ArrayList<>(variableFactory.create(
                startFormTree,
                startNode.getParas().getFormKey(),
                startFormData == null ? Map.of() : startFormData, null));
        addSysVariables(startVariables, define, user);
        variableDao.upsert(instance.getId(), startVariables);
        //附件注册（与正式发起同口径）：启动表单附件归属本 DEBUG 实例，试运行中可预览
        attachmentService.register(startFormTree,
                startFormData == null ? Map.of() : startFormData, instance.getId());

        //3. START 留痕 → 入队异步推进（worker 据实例 DEBUG 把人工节点派给当前用户、不发通知）
        writeRecord(instance.getId(), FlowRecordAction.START,
                null, startNode.getId(), user.getLoginname(), null);
        segmentService.enqueue(instance.getId(), "START", startNode.getId(),
                user.getLoginname(), user.getName(), "NONE");

        return summary(instanceDao.findById(instance.getId()));
    }

    @Override
    @Transactional
    public void discardTestSnapshot(String snapshotId) {
        FlowVersion snapshot = versionDao.findById(snapshotId);
        if (snapshot != null && FlowVersionState.TEST.equals(snapshot.getState())) {
            flowNodeDao.deleteByVersionid(snapshotId);
            versionDao.deleteById(snapshotId);
        }
    }

    /** 删除某定义下全部试运行快照（节点参数行 + 版本行） */
    private void discardSnapshots(String defineid) {
        for (FlowVersion old : versionDao.findByDefineidAndState(
                defineid, FlowVersionState.TEST)) {
            flowNodeDao.deleteByVersionid(old.getId());
            versionDao.deleteById(old.getId());
        }
    }

    @Override
    @Transactional
    public void cleanupTest(String instanceId) {
        FlowRuntimeInstance instance = instanceDao.findById(instanceId);
        if (instance == null) {
            return;//已清理则幂等返回
        }
        FlowVersion snapVersion = versionDao.findById(instance.getVersionid());
        String defineid = snapVersion == null ? null : snapVersion.getDefineid();
        //删该流程全部试运行实例（当前 + 遗留的，含已办结）
        deleteDebugInstances(instance.getFlowkey());
        //删测试快照版本及其节点参数行
        if (defineid != null) {
            for (FlowVersion snap : versionDao.findByDefineidAndState(
                    defineid, FlowVersionState.TEST)) {
                flowNodeDao.deleteByVersionid(snap.getId());
                versionDao.deleteById(snap.getId());
            }
        }
    }

    @Override
    public void clearDebugInstances(String flowkey) {
        deleteDebugInstances(flowkey);
    }

    /** 物理删除某流程全部试运行实例（任务/上下文/留痕/实例行；开始/结束试运行时清场、流程定义删除时级联） */
    private void deleteDebugInstances(String flowkey) {
        for (FlowRuntimeInstance stale : instanceDao.findDebugByFlowkey(flowkey)) {
            //先注销附件归属（幂等；END/abort 已注销的无影响），
            //中途清理/重新试运行时不遗留 FLOW_INSTANCE 绑定与持久附件
            attachmentService.releaseByInstance(stale.getId());
            //先拦异步触发再删（与到点认领同锁序 timer→instance）：
            //cancel 置停后认领侧 casTouchForTimer 护栏即拦，避免删除期间到点认领幽灵推进
            flowTimerDao.cancelByInstance(stale.getId());
            instanceDao.cancel(stale.getId());
            taskDao.deleteByInstance(stale.getId());
            branchDao.deleteByInstance(stale.getId());//支路令牌级联
            flowMiBatchDao.deleteByInstance(stale.getId());//会签批次行
            variableDao.deleteByInstance(stale.getId());
            recordDao.deleteByInstance(stale.getId());
            aiSnapshotDao.deleteByInstance(stale.getId());
            segmentJobDao.deleteByInstance(stale.getId());
            flowTimerDao.deleteByInstance(stale.getId());
            instanceDao.deleteById(stale.getId());
        }
    }

    @Override
    public Map<String, Object> getTestStatus(String instanceId) {
        FlowRuntimeInstance instance = instanceDao.findById(instanceId);
        if (instance == null) {
            throw new RuntimeException("试运行实例不存在或已清理");
        }
        FlowVersion snapshot = versionDao.findById(instance.getVersionid());
        FlowGraph graph = graphLoader.load(snapshot);

        //最近推进作业：jobState/退避原因展示用；processing 改按活跃作业计数
        //（v0.10.0 多支路：最新一条可能已 done 而支路作业仍活跃）
        FlowSegmentJob currentJob = segmentJobDao.findLatestByInstance(instance.getId());
        String jobState = currentJob == null ? "" : currentJob.getState();
        boolean processing = segmentJobDao.countActiveByInstance(instance.getId()) > 0;

        Map<String, Object> progress = buildProgress(instance, graph, true, processing);
        @SuppressWarnings("unchecked")
        List<FlowRuntimeTask> currentTasks =
                (List<FlowRuntimeTask>) progress.get("currentTasks");
        String errorReason = (String) progress.get("errorReason");

        //待决项装配（数组化，v0.10.0）：DEBUG、运行中、无活动作业时，
        //按支路游标（活跃 token）逐节点判定；无 token（非并行主干）退实例游标。
        //决策/认领后另入恢复作业期间 processing=true，不透出——防面板误判终态、提前停轮询。
        List<Map<String, Object>> awaitingActions = new ArrayList<>();
        List<Map<String, Object>> awaitingTimers = new ArrayList<>();
        if ("1".equals(instance.getDebug()) && "1".equals(instance.getState())
                && !processing) {
            Set<String> todoNodeIds = new HashSet<>();
            for (FlowRuntimeTask t : currentTasks) {
                todoNodeIds.add(t.getNodeid());
            }
            //候选节点=支路活跃游标（保序去重）；为空（主干）用实例游标
            LinkedHashSet<String> candidateNodes = new LinkedHashSet<>();
            for (org.farm2.flow.domain.FlowBranchToken token :
                    branchDao.findActiveByInstance(instance.getId())) {
                if (token.getCurrentnodeid() != null
                        && !"NONE".equals(token.getCurrentnodeid())) {
                    candidateNodes.add(token.getCurrentnodeid());
                }
            }
            if (candidateNodes.isEmpty() && instance.getCurrentnodeid() != null) {
                candidateNodes.add(instance.getCurrentnodeid());
            }
            //实例全部待触发 timer（nodeid → 行）
            Map<String, org.farm2.flow.domain.FlowTimer> activeTimers = new HashMap<>();
            for (org.farm2.flow.domain.FlowTimer t :
                    flowTimerDao.findActiveListByInstance(instance.getId())) {
                activeTimers.put(t.getNodeid(), t);
            }
            for (String nodeId : candidateNodes) {
                FlowGraphNode curNode = graph.node(nodeId);
                //该节点已有待办=有人处理中，不再透出决策/等待入口
                if (curNode == null || todoNodeIds.contains(nodeId)) {
                    continue;
                }
                if (FlowNodeType.BIZ_ACTION.equals(curNode.getType())) {
                    awaitingActions.add(buildAwaitingAction(graph, curNode));
                } else if (FlowNodeType.TIMER.equals(curNode.getType())) {
                    org.farm2.flow.domain.FlowTimer activeTimer = activeTimers.get(nodeId);
                    if (activeTimer != null) {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("nodeId", curNode.getId());
                        item.put("nodeTitle", curNode.getTitle());
                        item.put("triggerTime", activeTimer.getTrigertime());
                        awaitingTimers.add(item);
                    }
                }
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("instanceState", instance.getState());
        result.put("currentNodeId", instance.getCurrentnodeid());
        result.put("currentTasks", currentTasks);
        result.put("errorMessage", "5".equals(instance.getState()) ? errorReason : null);
        result.put("awaitingActions", awaitingActions);
        result.put("awaitingTimers", awaitingTimers);
        result.put("nodes", progress.get("nodes"));
        result.put("trail", progress.get("trail"));
        result.put("pathEdges", progress.get("pathEdges"));
        result.put("jobState", jobState);
        result.put("processing", processing);
        //等待重试（STATE=0 退避）时给原因；执行中/已停止则不填
        result.put("jobFailReason", processing && "0".equals(jobState)
                ? currentJob.getLastfailreason() : null);
        return result;
    }

    /**
     * 节点进度装配（getTestStatus 与实例管理详情共用）：
     * 扫留痕得出 已办理/已到达/首次到达顺序 + 当前待办 + 变量索引，
     * 产出 nodes（全量状态，画布回显用）/ trail（经过路径，按到达序）/ pathEdges / errorReason / currentTask。
     * withNodeStates=false 时跳过全量 nodes（详情只需 trail，省去非轨迹节点的执行人解析）。
     */
    private Map<String, Object> buildProgress(FlowRuntimeInstance instance, FlowGraph graph,
                                              boolean withNodeStates, boolean processing) {
        String instanceId = instance.getId();
        //留痕：记录每个节点被“到达”（SUBMIT 的 from=离开的节点；COMPLETE 的 to=END）
        Set<String> submittedNodes = new HashSet<>();//已办理（已离开）的人工节点
        Set<String> reachedNodes = new HashSet<>();//曾到达过的节点
        List<String> visitOrder = new ArrayList<>();//首次到达顺序（经过路径展示用；重回保序去重）
        //实际走过的连线 id（过边留痕；按 CTIME 保序、去重）；试运行据此精确高亮
        List<String> pathEdges = new ArrayList<>();
        String errorReason = null;//最近一条 ERROR 留痕的原因（异常态时前端直显，便于排查）
        for (FlowRuntimeRecord r : recordDao.findByInstanceOrderCTime(instanceId)) {
            if (FlowRecordAction.SUBMIT.equals(r.getAction()) && r.getFromnodeid() != null) {
                submittedNodes.add(r.getFromnodeid());
                reachedNodes.add(r.getFromnodeid());
                addVisit(visitOrder, r.getFromnodeid());
            }
            if (FlowRecordAction.ERROR.equals(r.getAction())) {
                errorReason = r.getComment();
                //出错节点必然到达过。动作失败走失败分支时，旧版本数据没有"进入动作节点"
                //留痕，据此兜底把动作节点算作已到达并保序，监控画布才会给它着色
                if (r.getFromnodeid() != null) {
                    reachedNodes.add(r.getFromnodeid());
                    addVisit(visitOrder, r.getFromnodeid());
                }
            }
            if (r.getEdgeid() != null && !"NONE".equals(r.getEdgeid()) && !pathEdges.contains(r.getEdgeid())) {
                pathEdges.add(r.getEdgeid());
            }
            if (r.getTonodeid() != null) {
                reachedNodes.add(r.getTonodeid());
                addVisit(visitOrder, r.getTonodeid());
            }
        }

        //当前待办（v0.10.0：实例全部活跃任务，多支路可同时存在多个）
        List<FlowRuntimeTask> currentTasks = taskDao.findTodoByInstance(instanceId);
        //等待中的节点尚无留痕（SUBMIT 办理完成才写）：待办节点补进经过路径
        for (FlowRuntimeTask t : currentTasks) {
            addVisit(visitOrder, t.getNodeid());
        }

        //实例变量值索引（vkey→vvalue）：用于解析人工节点基准人员/基准岗位变量
        Map<String, String> varValueMap = new HashMap<>();
        for (FlowRuntimeVariable v : variableDao.findValidByInstance(instanceId)) {
            varValueMap.put(v.getVkey(), v.getVvalue());
        }

        //支路活跃游标集合 / 待触发 timer 节点集合（v0.10.0：节点 running/waiting 判定
        //不再只认实例游标——支路节点的状态在 token 上）
        Set<String> branchCursorIds = new HashSet<>();
        //join 节点 → 未到达（STATE='0'）支路数：v0.10.0「等待汇合·余 k」展示用。
        //只给 k（精确）不做 N 分母——旧轮 token STATE='1' 无法区分轮次，重入时分母会误算
        Map<String, Integer> joinPendingCounts = new HashMap<>();
        for (FlowBranchToken token : branchDao.findActiveByInstance(instanceId)) {
            if (token.getCurrentnodeid() != null
                    && !"NONE".equals(token.getCurrentnodeid())) {
                branchCursorIds.add(token.getCurrentnodeid());
            }
            if (token.getJoinnodeid() != null) {
                joinPendingCounts.merge(token.getJoinnodeid(), 1, Integer::sum);
            }
        }
        Set<String> activeTimerNodeIds = new HashSet<>();
        for (org.farm2.flow.domain.FlowTimer t :
                flowTimerDao.findActiveListByInstance(instanceId)) {
            activeTimerNodeIds.add(t.getNodeid());
        }

        //会签批次进度（v0.11.0）：nodeid→当前 MIKEY；MIKEY→[total, done]。
        //作废票/转交原票不计分母；同节点多批次行取 CTIME 最新（findByInstance 升序，覆盖）
        Map<String, String> csMikeyByNode = new HashMap<>();
        Map<String, long[]> csByMikey = new HashMap<>();
        for (FlowRuntimeTask t : taskDao.findByInstance(instanceId)) {
            String mk = t.getMikey();
            if (mk == null || "NONE".equals(mk)) {
                continue;
            }
            csMikeyByNode.put(t.getNodeid(), mk);
            boolean voided = "9".equals(t.getState());
            boolean transfer = "2".equals(t.getState())
                    && "TRANSFER".equals(t.getDecision());
            if (!voided && !transfer) {
                long[] g = csByMikey.computeIfAbsent(mk, k -> new long[2]);
                g[0]++;
                if ("2".equals(t.getState())) {
                    g[1]++;
                }
            }
        }

        List<Map<String, Object>> nodeStates = new ArrayList<>();
        if (withNodeStates) {
            for (FlowGraphNode node : graph.getNodes().values()) {
                nodeStates.add(buildNodeState(node, instance, submittedNodes, reachedNodes,
                        currentTasks, varValueMap, processing,
                        branchCursorIds, activeTimerNodeIds, joinPendingCounts,
                        csMikeyByNode, csByMikey));
            }
        }
        //经过路径：按首次到达顺序（供轨迹列表展示；nodes 为全量状态、供画布回显）
        List<Map<String, Object>> trail = new ArrayList<>();
        for (String nodeId : visitOrder) {
            FlowGraphNode node = graph.node(nodeId);
            if (node != null) {
                trail.add(buildNodeState(node, instance, submittedNodes, reachedNodes,
                        currentTasks, varValueMap, processing,
                        branchCursorIds, activeTimerNodeIds, joinPendingCounts,
                        csMikeyByNode, csByMikey));
            }
        }

        //执行人登录名 → 姓名（查不到回退登录名；详情轨迹/试运行面板展示口径统一）
        translateAssignees(nodeStates);
        translateAssignees(trail);

        Map<String, Object> progress = new HashMap<>();
        progress.put("nodes", nodeStates);
        progress.put("trail", trail);
        progress.put("pathEdges", pathEdges);
        progress.put("errorReason", errorReason);
        progress.put("currentTasks", currentTasks);
        return progress;
    }

    /** 节点列表内 assignees（登录名）批量翻译为姓名，原地替换 */
    private void translateAssignees(List<Map<String, Object>> nodes) {
        Set<String> keys = new HashSet<>();
        for (Map<String, Object> node : nodes) {
            if (node.get("assignees") instanceof List<?> list) {
                for (Object a : list) {
                    keys.add(String.valueOf(a));
                }
            }
        }
        if (keys.isEmpty()) {
            return;
        }
        Map<String, String> names = loadUserNames(keys);
        for (Map<String, Object> node : nodes) {
            if (node.get("assignees") instanceof List<?> list) {
                List<String> translated = new ArrayList<>();
                for (Object a : list) {
                    String key = String.valueOf(a);
                    translated.add(names.getOrDefault(key, key));
                }
                node.put("assignees", translated);
            }
        }
    }

    /**首次到达记序（已记过的节点不重复追加；拒绝/退回重走保原位） */
    private void addVisit(List<String> visitOrder, String nodeId) {
        if (!visitOrder.contains(nodeId)) {
            visitOrder.add(nodeId);
        }
    }

    /**构造待决业务动作信息（供面板渲染决策入口与输出预填） */
    private Map<String, Object> buildAwaitingAction(FlowGraph graph, FlowGraphNode node) {
        NodeParas paras = node.getParas();
        String actionKey = paras == null ? null : paras.getActionKey();
        var handler = actionKey == null ? null : bizActionRegistry.get(actionKey);
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("nodeId", node.getId());
        info.put("nodeTitle", node.getTitle());
        info.put("actionKey", actionKey);
        info.put("actionTitle", handler == null ? null : handler.getTitle());
        //输出声明（决策窗按此预填 key/vtype）
        List<Map<String, Object>> outputs = new ArrayList<>();
        if (handler != null) {
            for (org.farm2.flow.node.FlowBizActionOutput o : handler.getOutputs()) {
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("name", o.getName());
                out.put("vtype", o.getVtype());
                out.put("note", o.getNote());
                outputs.add(out);
            }
        }
        info.put("outputs", outputs);
        //是否存在失败分支（决策窗模拟失败前提示是否有边可走）
        boolean hasErrorEdge = false;
        for (FlowGraphEdge e : graph.outOf(node.getId())) {
            if ("error".equals(e.getResult())) {
                hasErrorEdge = true;
                break;
            }
        }
        info.put("hasErrorEdge", hasErrorEdge);
        return info;
    }

    @Override
    @Transactional
    public FlowInstanceSummaryDto decideTestAction(TestActionDecisionDto dto) {
        FlowRuntimeInstance instance = instanceDao.findById(dto.getInstanceId());
        if (instance == null) {
            throw new RuntimeException("试运行实例不存在或已清理");
        }
        //仅 DEBUG、运行中实例可决策
        if (!"1".equals(instance.getDebug())) {
            throw new RuntimeException("仅试运行实例可做业务动作决策");
        }
        if (!"1".equals(instance.getState())) {
            throw new RuntimeException("实例不在运行中，无法决策");
        }
        //outcome 白名单校验：null/错别字直接拒（否则 null NPE、未知值被静默当 PASS）
        String outcome = dto.getOutcome();
        if (!TestActionDecision.OUTCOME_SUCCESS.equals(outcome)
                && !TestActionDecision.OUTCOME_FAIL.equals(outcome)
                && !TestActionDecision.OUTCOME_PASS.equals(outcome)) {
            throw new RuntimeException("未知的决策结果:" + outcome + "（仅支持 SUCCESS/FAIL/PASS）");
        }
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String runnerKey = user.getLoginname();

        TestActionDecision decision = new TestActionDecision();
        decision.setOutcome(outcome);
        decision.setMessage(dto.getMessage());
        if (TestActionDecision.OUTCOME_FAIL.equals(outcome)) {
            String reason = org.apache.commons.lang3.StringUtils.defaultIfBlank(
                    dto.getErrorReason(), "模拟执行失败");
            decision.setErrorReason(reason);
        } else if (TestActionDecision.OUTCOME_SUCCESS.equals(outcome)) {
            //原始输出透传：引擎在校验完节点/动作后按输出声明转换（空串=不赋值）
            decision.setRawOutputs(dto.getOutputs());
        }

        //决策节点定位（v0.10.0 F2）：nodeid 空（非并行主干）退实例游标；
        //并行时按节点反查活跃 token 取支路身份
        String nodeId = org.apache.commons.lang3.StringUtils.defaultIfBlank(
                dto.getNodeid(), instance.getCurrentnodeid());
        org.farm2.flow.domain.FlowBranchToken branchToken =
                branchDao.findActiveByNode(instance.getId(), nodeId);
        String edgeId = branchToken == null ? "NONE" : branchToken.getEdgeid();

        //落决策（成功输出/失败原因/通过，均在本事务）→ 返回下一步要消费的边；null=确定性致命
        String forwardedge = engine.applyTestDecision(
                instance, decision, runnerKey, nodeId);
        if (forwardedge == null) {
            throw new RuntimeException("业务动作决策后推进异常，请查看实例状态");
        }
        //入队异步恢复（锚定决策节点；支路身份透传，失败边经 forwardedge 消费）
        segmentService.enqueue(instance.getId(), "TESTACTION", nodeId,
                runnerKey, user.getName(), forwardedge, edgeId);
        FlowRuntimeInstance finalRow = instanceDao.findById(instance.getId());
        FlowInstanceSummaryDto summary = new FlowInstanceSummaryDto();
        summary.setId(finalRow.getId());
        summary.setTitle(finalRow.getTitle());
        summary.setState(finalRow.getState());
        return summary;
    }

    @Override
    public List<Map<String, Object>> getTestVariables(String instanceId) {
        FlowRuntimeInstance instance = instanceDao.findById(instanceId);
        if (instance == null) {
            throw new RuntimeException("试运行实例不存在或已清理");
        }
        //防越权：正式实例的变量查看走实例管理中心（getAdminVariables），此处仅 DEBUG 实例
        if (!"1".equals(instance.getDebug())) {
            throw new RuntimeException("仅试运行实例可查看上下文");
        }
        return assembleVariables(instanceId);
    }

    @Override
    public List<Map<String, Object>> getAdminVariables(String instanceId) {
        //实例管理：正式/DEBUG 实例均可查（权限由 Controller flowInstance.query 把守）
        FlowRuntimeInstance instance = instanceDao.findById(instanceId);
        if (instance == null) {
            throw new RuntimeException("实例不存在:" + instanceId);
        }
        return assembleVariables(instanceId);
    }

    /**
     * 上下文变量装配（vkey/vname/vtype/vvalue，按 key 排序；试运行/实例管理共用）。
     * vname=变量中文名：复用变量树聚合（按实例所属定义），拍平 key→label（表单字段名/输出说明/系统变量名）。
     */
    private List<Map<String, Object>> assembleVariables(String instanceId) {
        FlowRuntimeInstance instance = instanceDao.findById(instanceId);
        Map<String, String> nameMap = new HashMap<>();
        if (instance != null) {
            FlowVersion ver = versionDao.findById(instance.getVersionid());
            String defineid = ver == null ? null : ver.getDefineid();
            if (defineid != null) {
                for (Map<String, Object> group : safeTree(
                        flowNodeService.loadAllVars(defineid))) {
                    Object children = group.get("children");
                    if (children instanceof List<?> list) {
                        for (Object child : list) {
                            if (child instanceof Map<?, ?> m && m.get("key") != null) {
                                nameMap.put(String.valueOf(m.get("key")),
                                        m.get("label") == null ? null
                                                : String.valueOf(m.get("label")));
                            }
                        }
                    }
                }
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (FlowRuntimeVariable v : variableDao.findValidByInstance(instanceId)) {
            Map<String, Object> item = new HashMap<>();
            String key = v.getVkey();
            item.put("vkey", key);
            item.put("vname", nameMap.get(key));
            item.put("vtype", v.getVtype());
            item.put("vvalue", v.getVvalue());
            result.add(item);
        }
        result.sort(java.util.Comparator.comparing(m -> String.valueOf(m.get("vkey"))));
        return result;
    }

    private List<Map<String, Object>> safeTree(List<Map<String, Object>> tree) {
        return tree == null ? List.of() : tree;
    }

    /**推导单个节点状态：done 已完成 / active 当前待办 / error / pending 未到达。
     * varValueMap：实例变量值索引，人工节点据此解析并附带执行人/基准岗位 */
    private Map<String, Object> buildNodeState(FlowGraphNode node, FlowRuntimeInstance instance,
                                               Set<String> submittedNodes,
                                               Set<String> reachedNodes,
                                               List<FlowRuntimeTask> currentTasks,
                                               Map<String, String> varValueMap,
                                               boolean processing,
                                               Set<String> branchCursorIds,
                                               Set<String> activeTimerNodeIds,
                                               Map<String, Integer> joinPendingCounts,
                                               Map<String, String> csMikeyByNode,
                                               Map<String, long[]> csByMikey) {
        Map<String, Object> item = new HashMap<>();
        item.put("id", node.getId());
        item.put("title", node.getTitle());
        item.put("type", node.getType());

        //人工节点：按配置的执行人规则解析目标执行人（试运行虽代位执行，仍展示配置目标，便于验证规则）
        if (FlowNodeType.USER_FORM.equals(node.getType())) {
            attachAssignees(node, instance, varValueMap, item);
        }

        String state;
        if (FlowNodeType.START.equals(node.getType())) {
            state = "done";
        } else if (FlowNodeType.END.equals(node.getType())) {
            //多结束节点：仅真正到达的那个算 done（COMPLETE 留痕 to=该节点），其余 pending
            state = reachedNodes.contains(node.getId()) ? "done" : "pending";
        } else if ("5".equals(instance.getState())
                && node.getId().equals(instance.getCurrentnodeid())) {
            state = "error";
        } else if (currentTasks.stream().anyMatch(t -> node.getId().equals(t.getNodeid()))) {
            //人工待办最优先：①重入轮次（join 拒绝→退回 fork）节点已有【新待办】，
            //旧轮 SUBMIT 留痕不能让它显 done（联调缺陷：第二轮支路节点全绿）；
            //②兄弟支路推进窗口（processing=true）本支路待办游标停在自身，不能被 running
            //抢判成蓝。待办只挂人工节点，自动节点永无待办行
            state = "active";
        } else if (submittedNodes.contains(node.getId())) {
            //已办理离开优先于 processing：节点办完后它的 COMPLETE 推进作业尚在执行
            //（processing=true、token 游标还停在该节点——arriveAtJoin 不推进游标）的
            //窄窗口内，若 running 判定在前，刚办完的支路节点会误显 running（蓝）而非
            //done（绿），表现为"两个支路节点一蓝一绿时有时两个都蓝"
            state = "done";
        } else if (processing
                && (branchCursorIds.contains(node.getId())
                    || node.getId().equals(instance.getCurrentnodeid()))) {
            //自动节点后台执行中：支路节点=token 游标命中；主干节点=实例游标命中
            state = "running";
        } else if (FlowNodeType.TIMER.equals(node.getType())
                && "1".equals(instance.getState())
                && activeTimerNodeIds.contains(node.getId())) {
            //定时等待中（支路或主干）：该节点存在 STATE=0 timer 行、无待办无活动作业
            state = "waiting";
        } else if (reachedNodes.contains(node.getId())) {
            //停驻判 active 只认人工节点（白名单）：自动节点（BIZ_ACTION/AI_NODE/
            //EVENT_TRIGGER/VAR_SET）无"等待"语义——游标停驻只发生在执行前（有活跃作业，
            //已被前面 running 规则命中）或 fork 起点（已执行完），到达过且未在跑即为已通过。
            //（实测缺陷：VAR_SET 接线柱 fork 后主干游标停在起点，画布把已完成节点误染蓝；
            //不做类型黑名单——新增自动节点类型又会漏判）
            boolean parked = FlowNodeType.USER_FORM.equals(node.getType())
                    && (branchCursorIds.contains(node.getId())
                        || node.getId().equals(instance.getCurrentnodeid()));
            //到达过的节点里，仅当前停驻节点（支路 token 游标或主干实例游标）待执行；
            //其余（办理离开/无人跳过/动作自动执行）均已通过——不能因 AUTO 留痕 to 引用误判
            state = parked ? "active" : "done";
        } else {
            state = "pending";
        }
        item.put("state", state);
        //v0.10.0：join 节点未到达支路数（>0 时前端展示「等待汇合·余 k」）
        item.put("pendingBranches", joinPendingCounts.getOrDefault(node.getId(), 0));
        //v0.11.0：会签节点批次进度（mikey/total/done，前端徽标「会签 done/total」）
        if (FlowNodeType.USER_FORM.equals(node.getType()) && node.getParas() != null
                && "1".equals(node.getParas().getCountersign())) {
            String mk = csMikeyByNode.get(node.getId());
            Map<String, Object> cs = new HashMap<>();
            cs.put("mikey", mk);
            long[] g = mk == null ? null : csByMikey.get(mk);
            if (g != null) {
                cs.put("total", g[0]);
                cs.put("done", g[1]);
            }
            item.put("countersign", cs);
        }
        return item;
    }

    /** 解析人工节点按配置应派给的执行人；写入 item：
     *  assignees=执行人登录名列表（空=无执行人，通常配无人分支）；
     *  anchorPositionVar=基准岗位变量 key（岗位基准时回显） */
    private void attachAssignees(FlowGraphNode node, FlowRuntimeInstance instance,
                                 Map<String, String> varValueMap, Map<String, Object> item) {
        org.farm2.flow.engine.model.NodeParas paras = node.getParas();
        if (paras == null) {
            item.put("assignees", List.of());
            return;
        }
        org.farm2.flow.engine.FlowAssigneeRule rule =
                org.farm2.flow.engine.FlowAssigneeRule.parse(paras.getAssigneeRule());
        //基准人员/基准岗位变量值（变量按完整 vkey 存，直接取）
        String anchorUserKey = paras.getAnchorUserVar() == null ? null
                : varValueMap.get(paras.getAnchorUserVar());
        String anchorPositionCode = paras.getAnchorPositionVar() == null ? null
                : varValueMap.get(paras.getAnchorPositionVar());
        List<String> assignees = assigneeResolver.resolve(rule, paras.getAssigneeKeys(),
                paras.getDutyid(), instance.getStarterkey(), anchorUserKey, anchorPositionCode);
        item.put("assignees", assignees);
        if (paras.getAnchorPositionVar() != null && !paras.getAnchorPositionVar().isBlank()) {
            item.put("anchorPositionVar", paras.getAnchorPositionVar());
        }
    }

    @Override
    public List<Map<String, Object>> getStartableFlows() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        List<FlowDefine> all = defineDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false).setPageSizeAll())
                .getData(FlowDefine.class);

        //任职状态一次请求只查一次（SPI 单用户查询，循环内复用）
        String myEmpStatus = loadMyEmpStatus(user);
        List<Map<String, Object>> result = new ArrayList<>();
        for (FlowDefine d : all) {
            Map<String, Object> card = buildStartableCard(d, user, myEmpStatus);
            if (card != null) {
                result.add(card);
            }
        }
        //发起中心/快捷发起展示顺序：排序号升序（越小越靠前；0/null=未排位一律沉底），同号按创建时间递补
        result.sort(java.util.Comparator.comparing(
                        (Map<String, Object> c) -> startableSortKey((Integer) c.get("sortcode")))
                .thenComparing(c -> (String) c.get("ctime"),
                        java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));
        return result;
    }

    /** 展示排序键：位次 ≥1 原样；0/null（未排位的历史/异常数据）映射为沉底 */
    private static int startableSortKey(Integer sortcode) {
        return sortcode == null || sortcode <= 0 ? Integer.MAX_VALUE : sortcode;
    }

    @Override
    public Map<String, Object> getStartableFlowByPortalType(String portalType) {
        //直启=新发起入口：禁用分组不放行（HR 驾驶舱"发起入职"按此口径回退发起中心）
        if (!flowBiztypeService.enabledKeys().contains(portalType)) {
            throw new RuntimeException("业务分组不存在或已禁用:" + portalType);
        }
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        List<FlowDefine> all = defineDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false).setPageSizeAll())
                .getData(FlowDefine.class);
        //同类型多个候选时与发起中心同口径：排序号升序（0/null 沉底，同号创建时间递补），取最前者
        all.sort(java.util.Comparator.comparing((FlowDefine d) -> startableSortKey(d.getSortcode()))
                .thenComparing(FlowDefine::getCtime,
                        java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));
        String myEmpStatus = loadMyEmpStatus(user);
        for (FlowDefine d : all) {
            if (portalTypesContains(d.getPortalTypes(), portalType)) {
                Map<String, Object> card = buildStartableCard(d, user, myEmpStatus);
                //buildStartableCard 已按资格过滤：无权/未发布返回 null，跳过继续找下一个候选
                if (card != null) {
                    return card;
                }
            }
        }
        return null;
    }

    /** PORTALTYPES 逗号串是否含指定类型（存储经 normalize 规范化） */
    private boolean portalTypesContains(String portalTypes, String portalType) {
        if (portalTypes == null || portalTypes.isBlank()) {
            return false;
        }
        for (String k : portalTypes.split(",")) {
            if (portalType.equals(k.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 构造发起中心卡片；未发布或当前用户无发起资格（角色/岗位范围、任职状态任一不过）返回 null。
     * 无权流程不进清单：快捷发起与发起中心同口径，均不展示无权项；原因文案仍由 checkScope 在
     * 真正发起/拉表单时抛出（防绕过），列表静默过滤。
     */
    private Map<String, Object> buildStartableCard(FlowDefine d, FarmUserContext user,
                                                   String myEmpStatus) {
        //发起中心只展示已发布的流程（未发布的无办理路径，无意义）
        if (versionDao.findByDefineidAndState(d.getId(), "1").isEmpty()) {
            return null;
        }
        //两道资格任一不过即静默过滤；单条配置异常（如 SCOPEKEYS 非法 JSON）同样跳过，
        //避免一条坏定义搞挂整个清单（与历史 canStart 的 try/catch 口径一致；start() 不吞、照常抛错）
        try {
            if (scopeDenyReason(d, user) != null || empStatusDenyReason(d, myEmpStatus) != null) {
                return null;
            }
        } catch (RuntimeException e) {
            return null;
        }
        Map<String, Object> card = new HashMap<>();
        card.put("flowkey", d.getFlowkey());
        card.put("name", d.getName());
        //配置图标（EP 组件名 PascalCase）；空值前端回退名称关键词/hash 启发式
        card.put("icon", d.getIcon());
        card.put("scopetype", d.getScopetype() == null ? "0" : d.getScopetype());
        card.put("note", d.getNote());
        //分类归属：发起中心左侧分类树筛选依据（无分类归 NONE=未分类）
        card.put("categoryid", d.getCategoryid() == null ? "NONE" : d.getCategoryid());
        //排序号/创建时间：getStartableFlows 结果排序依据（同分类组内升序）
        card.put("sortcode", d.getSortcode());
        card.put("ctime", d.getCtime());
        return card;
    }

    @Override
    public FormTreeDto getStartForm(String flowkey) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        FlowDefine define = defineDao.findByKey(flowkey);
        if (define == null) {
            throw new RuntimeException("流程不存在或已停用:" + flowkey);
        }
        //越范围拉表单同样拒（防绕过发起中心直接 POST start 的前置探测）
        checkScope(define, user);

        FlowVersion version = publishedVersion(define);
        FlowGraph graph = graphLoader.load(version);
        FlowGraphNode startNode = graph.node(graph.getStartId());
        if (startNode == null || startNode.getParas() == null
                || startNode.getParas().getFormDefineId() == null) {
            throw new RuntimeException("启动节点未绑定表单");
        }
        FormTreeDto tree = formVersionService.getPublished(
                startNode.getParas().getFormDefineId());
        if (tree == null) {
            throw new RuntimeException("启动表单尚未发布");
        }
        return tree;
    }

    @Override
    public Map<String, Object> getStartIntro(String flowkey) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        FlowDefine define = defineDao.findByKey(flowkey);
        if (define == null) {
            throw new RuntimeException("流程不存在或已停用:" + flowkey);
        }
        //与 startform 同口径：越范围连介绍数据都不给（防前置探测）
        checkScope(define, user);
        FlowVersion version = publishedVersion(define);

        Map<String, Object> result = new HashMap<>();
        result.put("intro", define.getStartintro() == null ? "0" : define.getStartintro());
        result.put("name", define.getName());
        result.put("note", define.getNote());
        result.put("flowkey", define.getFlowkey());
        //分类名（直属分类；NONE/分类已删=空串，前端不渲染该行）
        String categoryName = "";
        if (define.getCategoryid() != null && !"NONE".equals(define.getCategoryid())) {
            FlowCategory category = categoryDao.findById(define.getCategoryid());
            categoryName = category == null ? "" : category.getName();
        }
        result.put("categoryName", categoryName);
        result.put("publishTime", version.getPublishtime());
        result.put("flowjson", version.getFlowjson());
        return result;
    }

    /** 任职状态码→中文名（与 HR HrEmpStatusClassifier、前端 STATUS_OPTIONS 同口径，仅供禁用原因文案） */
    private static final Map<String, String> EMP_STATUS_NAMES = Map.of(
            "0", "未入职", "1", "试用期", "2", "正式", "3", "离职", "4", "退休");

    /** 当前登录用户任职状态码；HR 模块缺席返回 null（绑定状态的流程按 fail-closed 处理） */
    private String loadMyEmpStatus(FarmUserContext user) {
        return assigneeFace == null ? null : assigneeFace.getEmpStatus(user.getLoginname());
    }

    private FlowVersion publishedVersion(FlowDefine define) {
        List<FlowVersion> published = versionDao.findByDefineidAndState(define.getId(), "1");
        if (published.isEmpty()) {
            throw new RuntimeException("流程尚未发布");
        }
        return published.get(0);
    }

    @Override
    public DataResult getMine(DataQuery query) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        query.addRule(new DBRule("STARTERKEY", user.getLoginname(), "="));
        query.addRule(new DBRule("DEBUG", "1", "!="));//试运行实例不出现在正式列表
        DataResult result = instanceDao.queryData(query);
        enrichParallelInfo(result);
        enrichTimerInfo(result);
        return result;
    }

    @Autowired
    private org.farm2.flow.dao.FlowCategoryDao flowCategoryDao;

    @Override
    public DataResult queryAdmin(DataQuery query, String categoryid, String state) {
        return queryAdmin(query, categoryid, state, null);
    }

    @Override
    public DataResult queryAdmin(DataQuery query, String categoryid, String state, String portalType) {
        //试运行实例由试运行为独立清理，不入管理列表
        query.addRule(new DBRule("DEBUG", "1", "!="));
        //状态开关：state 非空按状态精确过滤（默认 "1"=仅运行中；空=全部状态）
        if (state != null && !state.isBlank()) {
            query.addRule(new DBRule("STATE", state, "="));
        }
        applyCategoryFilter(query, categoryid);
        applyPortalTypeFilter(query, portalType);
        DataResult result = instanceDao.queryData(query);
        //发起人姓名翻译（批量一次查询，避免逐行 N+1）
        List<Map<String, Object>> rows = result.getData();
        Set<String> starters = new HashSet<>();
        for (Map<String, Object> row : rows) {
            Object sk = row.get("STARTERKEY");
            if (sk != null && !sk.toString().isBlank()) {
                starters.add(sk.toString());
            }
        }
        Map<String, String> names = loadUserNames(starters);
        for (Map<String, Object> row : rows) {
            Object sk = row.get("STARTERKEY");
            row.put("STARTERNAME",
                    names.getOrDefault(sk == null ? "" : sk.toString(), ""));
        }
        enrichParallelInfo(result);
        enrichTimerInfo(result);
        return result;
    }

    /**
     * 门户业务类型预选：portalType 非空时收齐 PORTALTYPES 含该类型的启用定义 FLOWKEY，
     * 翻译为 WhereIn；无匹配以不可能值制造空结果。
     */
    private void applyPortalTypeFilter(DataQuery query, String portalType) {
        if (portalType == null || portalType.isBlank()) {
            return;
        }
        //portalType 预选=发起入口：禁用分组不放行
        if (!flowBiztypeService.enabledKeys().contains(portalType)) {
            throw new RuntimeException("业务分组不存在或已禁用:" + portalType);
        }
        Set<String> flowkeys = new HashSet<>();
        for (FlowDefine d : defineDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false).setPageSizeAll()).getData(FlowDefine.class)) {
            if (d.getPortalTypes() != null && java.util.Arrays.stream(d.getPortalTypes().split(","))
                    .map(String::trim).anyMatch(portalType::equals)) {
                flowkeys.add(d.getFlowkey());
            }
        }
        if (flowkeys.isEmpty()) {
            query.addRule(new DBRule("FLOWKEY", "__EMPTY_PORTALTYPE__", "="));
        } else {
            query.addRule(new WhereInRule("FLOWKEY", flowkeys));
        }
    }

    /**
     * 列表装饰（v0.10.0）：按活跃支路令牌计数写 PARALLELCOUNT（"并行中×N"徽标）；
     * 批量一次查询，无活跃令牌的行置 0。
     */
    private void enrichParallelInfo(DataResult result) {
        List<Map<String, Object>> rows = result.getData();
        if (rows.isEmpty()) {
            return;
        }
        List<String> ids = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            ids.add(String.valueOf(row.get("ID")));
            row.put("PARALLELCOUNT", 0);
        }
        Map<String, Integer> counts = new HashMap<>();
        for (FlowBranchToken token : branchDao.findActiveByInstances(ids)) {
            counts.merge(token.getInstanceid(), 1, Integer::sum);
        }
        for (Map<String, Object> row : rows) {
            row.put("PARALLELCOUNT",
                    counts.getOrDefault(String.valueOf(row.get("ID")), 0));
        }
    }

    /**
     * 列表装饰：运行中行挂"定时等待"触发时间（批量取当前待触发 timer 行；无 timer 的行置 null）。
     */
    private void enrichTimerInfo(DataResult result) {
        List<Map<String, Object>> rows = result.getData();
        List<String> runningIds = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if ("1".equals(row.get("STATE"))) {
                runningIds.add(row.get("ID").toString());
            }
            row.put("WAITTRIGERTIME", null);
        }
        if (runningIds.isEmpty()) {
            return;
        }
        Map<String, org.farm2.flow.domain.FlowTimer> activeByInstance = new HashMap<>();
        for (org.farm2.flow.domain.FlowTimer t : flowTimerDao.findActiveByInstances(runningIds)) {
            activeByInstance.putIfAbsent(t.getInstanceid(), t);
        }
        for (Map<String, Object> row : rows) {
            org.farm2.flow.domain.FlowTimer t = activeByInstance.get(row.get("ID"));
            if (t != null) {
                row.put("WAITTRIGERTIME", t.getTrigertime());
            }
        }
    }

    /**
     * 分类过滤（含子孙）：categoryid 空/NONE=全部不过滤；
     * 否则按所选分类 TREECODE 前缀收齐子孙分类 → 分类下流程 FLOWKEY 集合 → WhereIn 过滤实例。
     */
    private void applyCategoryFilter(DataQuery query, String categoryid) {
        if (categoryid == null || categoryid.isBlank() || "NONE".equals(categoryid)) {
            return;
        }
        Set<String> categoryIds = new HashSet<>();
        FlowCategory selected = flowCategoryDao.findById(categoryid);
        if (selected != null) {
            DataQuery catQuery = DataQuery.getInstance()
                    .addRule(new org.farm2.tools.db.commons.SqlRule(
                            " and (TREECODE like ?)", selected.getTreecode() + "%"))
                    .setCount(false).setPageSizeAll();
            for (FlowCategory c : flowCategoryDao.queryData(catQuery).getData(FlowCategory.class)) {
                categoryIds.add(c.getId());
            }
        }
        Set<String> flowkeys = new HashSet<>();
        if (!categoryIds.isEmpty()) {
            for (FlowDefine d : defineDao.queryData(DataQuery.getInstance()
                            .addRule(new WhereInRule("CATEGORYID", categoryIds))
                            .setCount(false).setPageSizeAll()).getData(FlowDefine.class)) {
                flowkeys.add(d.getFlowkey());
            }
        }
        if (flowkeys.isEmpty()) {
            //该分类下无流程：以不可能值制造空结果（语义直白，避免返全部）
            query.addRule(new DBRule("FLOWKEY", "__EMPTY_CATEGORY__", "="));
        } else {
            query.addRule(new WhereInRule("FLOWKEY", flowkeys));
        }
    }

    /** 2 参便捷重载（orgids 缺省） */
    public Map<String, Object> loadRefNames(List<String> userkeys, List<String> positioncodes) {
        return loadRefNames(userkeys, positioncodes, null);
    }

    @Override
    public Map<String, Object> loadRefNames(List<String> userkeys, List<String> positioncodes,
                                           List<String> orgids) {
        //人员：批量一次查（去重、过滤空白）
        Set<String> keys = new HashSet<>();
        for (String k : userkeys == null ? List.<String>of() : userkeys) {
            if (k != null && !k.isBlank()) keys.add(k.trim());
        }
        Map<String, String> users = new HashMap<>();
        if (!keys.isEmpty()) {
            List<LocalUser> rows = localUserDao.queryData(DataQuery.getInstance()
                            .addRule(new WhereInRule("LOGINNAME", keys))
                            .setCount(false).setPageSizeAll())
                    .getData(LocalUser.class);
            for (LocalUser u : rows) {
                users.put(u.getLoginname(), u.getName());
            }
        }
        //岗位：经 face 按编码解析（face 缺失/编码不存在则跳过）
        Map<String, String> positions = new HashMap<>();
        if (assigneeFace != null) {
            Set<String> codes = new HashSet<>();
            for (String c : positioncodes == null ? List.<String>of() : positioncodes) {
                if (c != null && !c.isBlank()) codes.add(c.trim());
            }
            for (String code : codes) {
                String name = assigneeFace.getPositionNameByCode(code);
                if (name != null) {
                    positions.put(code, name);
                }
            }
        }
        //机构：批量一次查（去重、过滤空白），id→机构名
        Map<String, String> orgs = new HashMap<>();
        Set<String> orgIds = new HashSet<>();
        for (String o : orgids == null ? List.<String>of() : orgids) {
            if (o != null && !o.isBlank()) orgIds.add(o.trim());
        }
        if (!orgIds.isEmpty()) {
            List<org.farm2.luser.domain.LocalOrg> orgRows =
                    localOrgDao.find(List.of(new WhereInRule("ID", orgIds)));
            for (org.farm2.luser.domain.LocalOrg org : orgRows) {
                orgs.put(org.getId(), org.getName());
            }
        }
        Map<String, Object> result = new HashMap<>();
        result.put("users", users);
        result.put("positions", positions);
        result.put("orgs", orgs);
        return result;
    }

    @Override
    public org.farm2.flow.dto.FlowUserDetailDto getUserDetail(String loginname) {
        if (loginname == null || loginname.isBlank() || userDetailFace == null) {
            return null;
        }
        return userDetailFace.load(loginname.trim());
    }

    @Override
    @Transactional
    public Map<String, Object> batchStop(List<String> ids) {
        return runBatch(ids, "停止", true);
    }

    @Override
    @Transactional
    public Map<String, Object> batchDelete(List<String> ids) {
        return runBatch(ids, "删除", false);
    }

    /** 批量单次上限（一批一事务：防大事务长持行锁阻塞并发的办理抢占） */
    private static final int BATCH_MAX = 100;

    /**
     * 批量执行（跳过并汇报口径，两段式）：
     * 预检阶段只读——收集可执行项与跳过原因（不存在/DEBUG/状态不符/重复）；
     * 执行阶段不捕获异常——任何写入失败整体回滚，杜绝"部分写入却报跳过"的脏提交。
     */
    private Map<String, Object> runBatch(List<String> ids, String opName, boolean forStop) {
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("请先选择要" + opName + "的实例");
        }
        if (ids.size() > BATCH_MAX) {
            throw new RuntimeException("单次最多" + opName + " " + BATCH_MAX + " 个实例，请分批操作");
        }
        List<String> executable = new ArrayList<>();
        List<Map<String, String>> skipped = new ArrayList<>();
        Set<String> seen = new HashSet<>();//重复 id 只处理一次
        for (String id : ids) {
            if (!seen.add(id)) {
                continue;
            }
            FlowRuntimeInstance instance = instanceDao.findById(id);
            if (instance == null) {
                skipped.add(Map.of("id", id, "reason", "实例不存在"));
                continue;
            }
            if ("1".equals(instance.getDebug())) {
                skipped.add(Map.of("id", id, "reason", "试运行实例请在流程设计器的试运行中清理"));
                continue;
            }
            boolean stateOk = forStop
                    ? "1".equals(instance.getState())
                    : !"1".equals(instance.getState());
            if (!stateOk) {
                skipped.add(Map.of("id", id, "reason", forStop
                        ? "实例不在运行中，无需停止" : "运行中实例请先停止再删除"));
                continue;
            }
            executable.add(id);
        }
        int success = 0;
        for (String id : executable) {
            if (forStop) {
                stopInstance(id);
            } else {
                deleteInstance(id);
            }
            success++;
        }
        Map<String, Object> result = new HashMap<>();
        result.put("success", success);
        result.put("skipped", skipped);
        return result;
    }

    /** 管理端守卫：试运行实例（DEBUG=1）由设计器试运行为独立收口，不走实例管理 */
    private void assertNotDebug(FlowRuntimeInstance instance, String op) {
        if ("1".equals(instance.getDebug())) {
            throw new RuntimeException("试运行实例请在流程设计器的试运行中处理，不支持管理端" + op);
        }
    }

    @Override
    @Transactional
    public void stopInstance(String instanceId) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        FlowRuntimeInstance instance = instanceDao.findById(instanceId);
        if (instance == null) {
            throw new RuntimeException("实例不存在:" + instanceId);
        }
        assertNotDebug(instance, "停止");
        if (!"1".equals(instance.getState())) {
            throw new RuntimeException("实例不在运行中，无需停止");
        }
        //全局锁序（v0.10.0）：timer → instance → branch(token) → task → job，
        //与支路办理（casTouchBranch 先锁 token、后改 task）同序，消除 AB-BA。
        //①待触发定时行全部置 9（认领竞态中已被 0→1 的行由认领侧护栏置 9）
        flowTimerDao.cancelByInstance(instanceId);
        //①.5 v0.18.0 SLA：该实例全部待发预警一并作废（已发档位保留终态留痕）
        flowTaskWarnDao.cancelPendingByInstance(instanceId);
        //②实例置停（条件更新防并发，已被停止/办结时返回 false）
        if (!instanceDao.cancel(instanceId)) {
            throw new RuntimeException("实例状态已变化，请刷新后重试");
        }
        //③支路令牌 0→9（停止作废；前于 task——办理路径锁序 token→task）
        branchDao.voidByInstance(instanceId);
        //③.5 会签批次行关闭（锁序 token→mibatch→task；open 批次 0→1）
        flowMiBatchDao.closeByInstance(instanceId);
        //④任务全部作废
        taskDao.voidAllByInstance(instanceId);
        //⑤活跃作业批量失败（只命中 STATE 0/1，done 不动）
        segmentJobDao.markFailedByInstance(instanceId, "管理员停止实例，活跃作业终止");
        FlowRuntimeRecord record = new FlowRuntimeRecord();
        record.setInstanceid(instanceId);
        record.setAction(FlowRecordAction.CANCEL);
        record.setFromnodeid(null);
        record.setTonodeid(null);
        record.setOperatorkey(user.getLoginname());
        record.setComment("管理员停止实例");
        FarmDbFields.initInsertBean(record, user);
        recordDao.insert(record);
        //停止意味着业务未成立：注销流程附件归属（只注销，不物理删除）
        attachmentService.releaseByInstance(instanceId);
        //流程终止事件（通知发起人由事件消息规则触发；发布失败不阻断停止）
        flowEventPublisher.stopped(instance);
    }

    @Override
    @Transactional
    public void deleteInstance(String instanceId) {
        FlowRuntimeInstance instance = instanceDao.findById(instanceId);
        if (instance == null) {
            return;//已删除则幂等返回
        }
        assertNotDebug(instance, "删除");
        if ("1".equals(instance.getState())) {
            throw new RuntimeException("运行中实例请先停止再删除");
        }
        //任务→令牌→变量→留痕→快照→作业→定时→实例（与试运行清理同一删除序列）
        taskDao.deleteByInstance(instanceId);
        branchDao.deleteByInstance(instanceId);//支路令牌级联
        flowMiBatchDao.deleteByInstance(instanceId);//会签批次行
        variableDao.deleteByInstance(instanceId);
        recordDao.deleteByInstance(instanceId);
        aiSnapshotDao.deleteByInstance(instanceId);
        segmentJobDao.deleteByInstance(instanceId);
        flowTimerDao.deleteByInstance(instanceId);
        //兜底注销附件归属（正常路径停止/办结时已注销，此处幂等）
        attachmentService.releaseByInstance(instanceId);
        instanceDao.deleteById(instanceId);
    }

    @Override
    public Map<String, Object> getMineDetail(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        FlowRuntimeInstance instance = instanceDao.findById(id);
        if (instance == null) {
            throw new RuntimeException("实例不存在:" + id);
        }
        if (!instance.getStarterkey().equals(user.getLoginname())) {
            throw new RuntimeException("无权查看该实例");
        }
        return buildInstanceDetail(instance);
    }

    @Override
    public Map<String, Object> getDoneDetail(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        FlowRuntimeInstance instance = instanceDao.findById(id);
        if (instance == null) {
            throw new RuntimeException("实例不存在:" + id);
        }
        //归属校验=我在该实例办过任务（STATE='2' 且 ASSIGNEEKEY=我）；
        //发起人视角走 getMineDetail，管理员视角走实例管理详情；代位办理归属原执行人
        if (!taskDao.existsDoneByInstanceAndAssignee(id, user.getLoginname())) {
            throw new RuntimeException("无权查看该实例");
        }
        return buildInstanceDetail(instance);
    }

    @Override
    public Map<String, Object> getAdminDetail(String id) {
        //实例管理：无归属校验（权限由 Controller flowInstance.query 把守）
        FlowRuntimeInstance instance = instanceDao.findById(id);
        if (instance == null) {
            throw new RuntimeException("实例不存在:" + id);
        }
        return buildInstanceDetail(instance);
    }

    @Override
    public Map<String, Object> getMineAiSnapshot(String snapshotId) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        FlowAiSnapshot snapshot = aiSnapshotDao.findById(snapshotId);
        if (snapshot == null) {
            throw new RuntimeException("AI 快照不存在或已失效:" + snapshotId);
        }
        String iid = snapshot.getInstanceid();
        FlowRuntimeInstance instance = instanceDao.findById(iid);
        //归属：我发起 或 我在该实例办过任务（与 getMineDetail/getDoneDetail 口径一致）
        boolean allowed = instance != null
                && (instance.getStarterkey().equals(user.getLoginname())
                    || taskDao.existsDoneByInstanceAndAssignee(iid, user.getLoginname()));
        if (!allowed) {
            throw new RuntimeException("无权查看该 AI 快照");
        }
        return buildSnapshotView(snapshot);
    }

    @Override
    public Map<String, Object> getAdminAiSnapshot(String snapshotId) {
        //实例管理：无归属校验（权限由 Controller flowInstance.query 把守）
        FlowAiSnapshot snapshot = aiSnapshotDao.findById(snapshotId);
        if (snapshot == null) {
            throw new RuntimeException("AI 快照不存在或已失效:" + snapshotId);
        }
        return buildSnapshotView(snapshot);
    }

    /** 快照懒拉视图：元信息 + SNAPSHOT 文本解析为对象（解析失败回原文，容错） */
    private Map<String, Object> buildSnapshotView(FlowAiSnapshot snapshot) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", snapshot.getId());
        view.put("nodeid", snapshot.getNodeid());
        view.put("runseq", snapshot.getRunseq());
        view.put("success", snapshot.getSuccess());
        view.put("ctime", snapshot.getCtime());
        try {
            view.put("snapshot", objectMapper.readTree(
                    snapshot.getSnapshot() == null ? "" : snapshot.getSnapshot()));
        } catch (Exception e) {
            view.put("snapshotRaw", snapshot.getSnapshot());
        }
        return view;
    }

    /** 实例详情装配（基础信息 + 留痕时间线；我发起的/实例管理共用） */
    private Map<String, Object> buildInstanceDetail(FlowRuntimeInstance instance) {
        String id = instance.getId();
        FlowVersion version = versionDao.findById(instance.getVersionid());
        FlowGraph graph = version == null ? null : graphLoader.load(version);

        List<FlowRuntimeRecord> records = recordDao.findByInstanceOrderCTime(id);
        //操作人名批量翻译
        Set<String> operatorKeys = new HashSet<>();
        for (FlowRuntimeRecord r : records) {
            if (!"SYS".equals(r.getOperatorkey())) {
                operatorKeys.add(r.getOperatorkey());
            }
        }
        Map<String, String> userNames = loadUserNames(operatorKeys);

        //AI 快照按节点分组（CTIME 顺序）：timeline 中 AI 节点执行行按序关联 snapshotId（懒拉入口）。
        //一次节点执行产生一条 AI record 与一条快照，按出现顺序一一对应。
        Map<String, List<String>> snapshotIdsByNode = new LinkedHashMap<>();
        for (FlowAiSnapshot s : aiSnapshotDao.findMetaByInstanceOrderCTime(id)) {
            snapshotIdsByNode.computeIfAbsent(s.getNodeid(), k -> new ArrayList<>())
                    .add(s.getId());
        }
        Map<String, Integer> snapshotCursors = new HashMap<>();

        List<Map<String, Object>> timeline = new ArrayList<>();
        for (FlowRuntimeRecord r : records) {
            Map<String, Object> item = new HashMap<>();
            item.put("action", r.getAction());
            item.put("ctime", r.getCtime());
            item.put("comment", r.getComment());
            item.put("operatorName", "SYS".equals(r.getOperatorkey())
                    ? "系统" : userNames.getOrDefault(r.getOperatorkey(), r.getOperatorkey()));
            item.put("fromNodeName", nodeName(graph, r.getFromnodeid()));
            item.put("toNodeName", nodeName(graph, r.getTonodeid()));
            List<String> snapshotIds = snapshotIdsByNode.get(r.getTonodeid());
            if (snapshotIds != null) {
                int idx = snapshotCursors.merge(r.getTonodeid(), 1, Integer::sum) - 1;
                if (idx < snapshotIds.size()) {
                    item.put("aiSnapshotId", snapshotIds.get(idx));
                }
            }
            timeline.add(item);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("instance", instance);
        result.put("timeline", timeline);
        //实例附件清单（从变量行解析；被业务接手/已注销归属的文件仍可查到则照常展示）
        result.put("attachments", attachmentService.resolveInstanceAttachments(
                variableDao.findValidByInstance(id)));
        //发起人姓名（详情头展示；取不到退登录名）
        result.put("starterName", loadUserNames(Set.of(instance.getStarterkey()))
                .getOrDefault(instance.getStarterkey(), instance.getStarterkey()));
        //流程名称（基础信息展示；经版本行取定义 id 再查名——findByKey 限启用定义，
        //停用定义的在途实例也要能看名；版本快照/定义缺失退 flowkey）
        FlowDefine flowDefine = version == null ? null : defineDao.findById(version.getDefineid());
        result.put("flowName", flowDefine == null ? instance.getFlowkey() : flowDefine.getName());
        //流程进度（详情抽屉画布着色 + 文字轨迹共用）：
        //flowjson=版本快照图原文（含节点坐标/样式，前端只读画布据此还原）；
        //nodes=全量节点状态、pathEdges=实际过边（画布着色/描线）、trail=经过路径（文字轨迹）。
        //版本快照缺失时为空，不影响基础详情；详情打开频度低，全量 USER_FORM 节点执行人解析成本可接受。
        if (graph == null) {
            result.put("flowjson", null);
            result.put("nodes", List.of());
            result.put("pathEdges", List.of());
            result.put("trail", List.of());
        } else {
            //processing 新口径：活跃作业计数>0（多支路：最新一条 done 时支路作业仍可能活跃）
            boolean processingNow =
                    segmentJobDao.countActiveByInstance(instance.getId()) > 0;
            Map<String, Object> progress = buildProgress(instance, graph, true, processingNow);
            result.put("flowjson", version.getFlowjson());
            result.put("nodes", progress.get("nodes"));
            result.put("pathEdges", progress.get("pathEdges"));
            result.put("trail", progress.get("trail"));
        }
        //当前待办任务（"当前任务"卡片数据源；我发起的/我已办的/实例管理三形态共用，
        //仅运行中任务，节点名/执行人姓名已翻译，取不到退登录名/裸节点ID）
        List<FlowRuntimeTask> todoTasks = taskDao.findTodoByInstance(id);
        Set<String> assigneeKeys = new HashSet<>();
        for (FlowRuntimeTask t : todoTasks) {
            if (t.getAssigneekey() != null) {
                assigneeKeys.add(t.getAssigneekey());
            }
        }
        Map<String, String> assigneeNames = loadUserNames(assigneeKeys);
        List<Map<String, Object>> currentTasks = new ArrayList<>();
        for (FlowRuntimeTask t : todoTasks) {
            Map<String, Object> row = new HashMap<>();
            row.put("id", t.getId());
            row.put("nodeid", t.getNodeid());
            row.put("nodeName", nodeName(graph, t.getNodeid()));
            row.put("assigneekey", t.getAssigneekey());
            row.put("assigneeName", assigneeNames.getOrDefault(t.getAssigneekey(), t.getAssigneekey()));
            row.put("ctime", t.getCtime());
            currentTasks.add(row);
        }
        result.put("currentTasks", currentTasks);
        return result;
    }

    //-------------------------------------------------------------------

    /**
     * 发起资格总校验（角色/岗位范围 + 任职状态，两道为"与"关系）：
     * 不通过抛 RuntimeException，消息即发起中心灰卡展示的禁用原因。
     */
    private void checkScope(FlowDefine define, FarmUserContext user) {
        String reason = scopeDenyReason(define, user);
        if (reason == null) {
            reason = empStatusDenyReason(define, loadMyEmpStatus(user));
        }
        if (reason != null) {
            throw new RuntimeException(reason);
        }
    }

    /** 角色/岗位发起范围的拦截原因；null=通过。SCOPEKEYS 为非法 JSON 时直接抛错（历史行为不变） */
    private String scopeDenyReason(FlowDefine define, FarmUserContext user) {
        String scopeType = define.getScopetype() == null ? "0" : define.getScopetype();
        if ("0".equals(scopeType)) {
            return null;
        }
        List<String> scopeKeys = parseScopeKeys(define.getScopekeys());
        if (scopeKeys.isEmpty()) {
            return "流程发起范围未配置，请联系管理员";
        }
        if ("1".equals(scopeType)) {
            //角色命中：当前用户角色 KEYID 与范围配置交集。SCOPEKEYS 存角色 KEYID；
            //user_role.ROLEID 是角色 UUID，必须关联角色表取 KEYID 才能匹配（否则按角色授权永不命中）
            List<String> myRoles = userRoleDao.findRoleKeyidsByUserKey(user.getLoginname());
            for (String roleId : myRoles) {
                if (scopeKeys.contains(roleId)) {
                    return null;
                }
            }
            return "您不在该流程的发起范围内";
        }
        if ("2".equals(scopeType)) {
            if (assigneeFace == null) {
                return "发起范围校验服务不可用";
            }
            for (String positionId : scopeKeys) {
                if (assigneeFace.userHoldsPosition(user.getLoginname(), positionId)) {
                    return null;
                }
            }
            return "您不在该流程的发起范围内";
        }
        return "流程发起范围配置不合法";
    }

    /**
     * 任职状态维度的拦截原因；null=通过。
     * 空配置=不限制（存量流程默认口径）；HR 缺席而流程又绑定了状态=fail-closed。
     */
    private String empStatusDenyReason(FlowDefine define, String myEmpStatus) {
        String bound = define.getEmpstatus();
        if (bound == null || bound.isBlank()) {
            return null;
        }
        List<String> codes = new ArrayList<>();
        for (String c : bound.split(",")) {
            if (!c.isBlank()) {
                codes.add(c.trim());
            }
        }
        if (codes.isEmpty()) {
            return null;
        }
        if (myEmpStatus == null) {
            return "发起范围校验服务不可用";
        }
        for (String c : codes) {
            if (c.equals(myEmpStatus)) {
                return null;
            }
        }
        StringBuilder names = new StringBuilder();
        for (String c : codes) {
            String name = EMP_STATUS_NAMES.get(c);
            if (name != null) {
                if (names.length() > 0) {
                    names.append("、");
                }
                names.append(name);
            }
        }
        //正常写入路径有 DTO 正则白名单，names 为空只可能是手工改库等异常数据
        return names.length() == 0 ? "您的任职状态不满足该流程的发起条件"
                : "该流程仅限【" + names + "】人员发起";
    }

    private List<String> parseScopeKeys(String json) {
        try {
            List<?> list = objectMapper.readValue(json == null || json.isBlank() ? "[]" : json,
                    List.class);
            List<String> result = new ArrayList<>();
            for (Object o : list) {
                if (o != null && !o.toString().isBlank()) {
                    result.add(o.toString());
                }
            }
            return result;
        } catch (Exception e) {
            throw new RuntimeException("流程发起范围配置不是合法 JSON");
        }
    }

    private void addSysVariables(List<FlowRuntimeVariable> variables,
                                 FlowDefine define, FarmUserContext user) {
        String now14 = org.farm2.tools.time.FarmTimeTool.getTimeDate14();
        variables.add(sysVar("sys.starterKey", user.getLoginname()));
        //U 型发起人：业务动作"目标员工"等 U 型参数直绑（与 starterKey 同值，类型语义不同）
        variables.add(sysVar("sys.starter", user.getLoginname(), "U"));
        variables.add(sysVar("sys.starterName", user.getName()));
        //8 位发起日期：业务动作"办理日期"等 yyyyMMdd 场景直绑（startTime 为 14 位不可直接用）
        variables.add(sysVar("sys.startDate", now14.substring(0, 8)));
        variables.add(sysVar("sys.startTime", now14));
        variables.add(sysVar("sys.flowName", define.getName()));
    }

    private FlowRuntimeVariable sysVar(String vkey, String vvalue) {
        return sysVar(vkey, vvalue, "S");
    }

    private FlowRuntimeVariable sysVar(String vkey, String vvalue, String vtype) {
        FlowRuntimeVariable v = new FlowRuntimeVariable();
        v.setVkey(vkey);
        v.setVtype(vtype);
        v.setVvalue(vvalue == null ? "" : vvalue);
        return v;
    }

    private Map<String, String> loadUserNames(Set<String> loginnames) {
        Map<String, String> result = new HashMap<>();
        if (loginnames.isEmpty()) {
            return result;
        }
        List<LocalUser> users = localUserDao.queryData(DataQuery.getInstance()
                        .addRule(new WhereInRule("LOGINNAME", loginnames))
                        .setCount(false).setPageSizeAll())
                .getData(LocalUser.class);
        for (LocalUser u : users) {
            result.put(u.getLoginname(), u.getName());
        }
        return result;
    }

    private String nodeName(FlowGraph graph, String nodeId) {
        if (nodeId == null) {
            return null;
        }
        FlowGraphNode node = graph == null ? null : graph.node(nodeId);
        return node == null ? nodeId : node.getTitle();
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

    private FlowInstanceSummaryDto summary(FlowRuntimeInstance row) {
        FlowInstanceSummaryDto dto = new FlowInstanceSummaryDto();
        dto.setId(row.getId());
        dto.setTitle(row.getTitle());
        dto.setState(row.getState());
        return dto;
    }
}
