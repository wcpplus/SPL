package org.farm2.flow.engine;

import org.farm2.base.event.EventDefinition;
import org.farm2.base.event.EventLevel;
import org.farm2.base.event.EventKey;
import org.farm2.base.event.EventParamSpec;
import org.farm2.base.event.F2EventBuilder;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.enums.F2EParamT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.event.registry.EventDefinitionRegistry;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowRecordDao;
import org.farm2.flow.dao.FlowTaskDao;
import org.farm2.flow.dao.FlowVariableDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowAiSnapshot;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.enums.FlowRecordAction;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.domain.FlowRuntimeRecord;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.FlowGraphEdge;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeAction;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.flow.engine.model.ParallelBlock;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionRegistry;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.flow.enums.FlowNodeType;
import org.farm2.flow.face.AiAppRunFace;
import org.farm2.flow.face.AiNodeResult;
import org.farm2.flow.event.FlowEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowEngine 推进逻辑测试（Mockito）：派单/通知、条件选路、办结、异常兜底。
 */
@ExtendWith(MockitoExtension.class)
class FlowEngineTest {

    @Mock private FlowGraphLoader graphLoader;
    @Mock private FlowDetailSpecFactory detailSpecFactory;
    @Mock private FlowConditionEvaluator conditionEvaluator;
    @Mock private FlowEnvBuilder envBuilder;
    @Mock private FlowTitleRenderer titleRenderer;
    @Mock private FlowAssigneeResolver assigneeResolver;
    @Mock private FlowDefineDao defineDao;
    @Mock private FlowVariableDao variableDao;
    @Mock private FlowInstanceDao instanceDao;
    @Mock private FlowTaskDao taskDao;
    @Mock private FlowRecordDao recordDao;
    @Mock private FlowVersionDao versionDao;
    @Mock private FlowBizActionRegistry bizActionRegistry;
    @Mock private FlowBizActionHandler bizHandler;
    @Mock private FlowEventPublisher flowEventPublisher;
    @Mock private AiAppRunFace aiRunFace;
    @Mock private AiToleranceResolver toleranceResolver;
    @Mock private org.farm2.flow.dao.FlowAiSnapshotDao aiSnapshotDao;
    @Mock private AiNodeTimeoutResolver timeoutResolver;
    @Mock private org.farm2.flow.dao.FlowSegmentJobDao segmentJobDao;
    @Mock private FlowParallelRuntime parallelRuntime;
    @Mock private FlowCountersignRuntime countersignRuntime;
    @Mock private org.farm2.flow.dao.FlowTimerDao flowTimerDao;
    /** v0.18.0 SLA：预警排队服务（引擎派发事务内调用；用例可 verify 排队行为） */
    @Mock private org.farm2.flow.taskwarn.FlowTaskWarnServiceInter taskWarnService;
    @Mock private org.springframework.context.ApplicationEventPublisher eventPublisher;
    @Mock private FlowAttachmentService attachmentService;

    private FlowEngine engine;

    private static final String INSTANCE_ID = "ins1";
    private static final String VERSION_ID = "ver1";

    private FlowRuntimeInstance instance;
    private FlowVersion version;
    private FlowDefine define;

    @BeforeEach
    void setUp() {
        testFieldProvider.fields = new ArrayList<>();
        engine = new FlowEngine(graphLoader, detailSpecFactory, conditionEvaluator,
                envBuilder, titleRenderer, assigneeResolver, defineDao, variableDao,
                instanceDao, taskDao, recordDao, versionDao, bizActionRegistry,
                //脱离 Spring 时事务隔离器退化为直接委托（单测无需真实事务）
                new FlowBizActionTxRunner(),
                new org.farm2.flow.node.FlowDynamicFieldRegistry(List.of(testFieldProvider)),
                flowEventPublisher, aiRunFace,
                toleranceResolver, new FlowAiCallTxBoundary(), timeoutResolver,
                aiSnapshotDao, segmentJobDao, parallelRuntime, countersignRuntime,
                flowTimerDao, new FlowTimerTriggerResolver(titleRenderer),
                new FlowSegmentStepBoundary(), eventPublisher, attachmentService, taskWarnService);
        //内存段作业（runMem→runSegment）的检查点：一律放行（模拟持凭证成功；0 行会抛 StaleLease）
        lenient().when(segmentJobDao.enterStep(any(), any(), any(), any(), any(), any(),
                anyInt(), any())).thenReturn(1);
        lenient().when(segmentJobDao.finishStep(any(), any(), any(), any(), any())).thenReturn(1);
        lenient().when(segmentJobDao.done(any(), any(), any(), any())).thenReturn(1);
        //支路令牌游标推进：桩为存活（0 分支的 StaleLease 路径单独用例构造）
        lenient().when(parallelRuntime.enterBranch(
                any(), any(), any())).thenReturn(1);

        instance = new FlowRuntimeInstance();
        instance.setId(INSTANCE_ID);
        instance.setVersionid(VERSION_ID);
        instance.setStarterkey("starter");
        instance.setState("1");

        version = new FlowVersion();
        version.setId(VERSION_ID);
        version.setDefineid("def1");

        define = new FlowDefine();
        define.setId("def1");
        define.setName("请假流程");

        //公共桩 lenient：个别用例在版本检查处即返回，不会走到这些桩
        org.mockito.Mockito.lenient().when(versionDao.findById(VERSION_ID)).thenReturn(version);
        org.mockito.Mockito.lenient().when(variableDao.findValidByInstance(INSTANCE_ID)).thenReturn(List.of());
        org.mockito.Mockito.lenient().when(detailSpecFactory.create(any())).thenReturn(List.of());
        org.mockito.Mockito.lenient().when(envBuilder.build(any(), any(), any())).thenReturn(new java.util.HashMap<>());
        org.mockito.Mockito.lenient().when(defineDao.findById("def1")).thenReturn(define);
        org.mockito.Mockito.lenient().when(toleranceResolver.resolve(any()))
                .thenReturn(AiToleranceLevel.STANDARD);
        org.mockito.Mockito.lenient().when(timeoutResolver.timeoutSeconds(any()))
                .thenReturn(60L);
    }

    private NodeParas userParas(String rule, List<String> keys) {
        NodeParas paras = new NodeParas();
        paras.setAssigneeRule(rule);
        paras.setAssigneeKeys(keys);
        return paras;
    }

    private FlowGraphNode userNode(String id, String title, NodeParas paras) {
        FlowGraphNode node = new FlowGraphNode();
        node.setId(id);
        node.setType(org.farm2.flow.enums.FlowNodeType.USER_FORM);
        node.setTitle(title);
        node.setParas(paras);
        return node;
    }

    private FlowGraphNode typedNode(String id, String type) {
        FlowGraphNode node = new FlowGraphNode();
        node.setId(id);
        node.setType(type);
        node.setTitle(id);
        return node;
    }

    /** 业务动作节点（paras 含 actionKey 与 paramMap） */
    private FlowGraphNode bizNode(String id, String title, String actionKey,
                                  Map<String, String> paramMap) {
        NodeParas paras = new NodeParas();
        paras.setActionKey(actionKey);
        paras.setParamMap(paramMap);
        FlowGraphNode node = typedNode(id, org.farm2.flow.enums.FlowNodeType.BIZ_ACTION);
        node.setTitle(title);
        node.setParas(paras);
        return node;
    }

    /** 业务动作节点（含动态字段映射） */
    private FlowGraphNode bizNode(String id, String title, String actionKey,
                                  Map<String, String> paramMap,
                                  List<org.farm2.flow.node.FlowBizMapping> mappings) {
        FlowGraphNode node = bizNode(id, title, actionKey, paramMap);
        node.getParas().setDynamicMappings(mappings);
        return node;
    }

    /** 动态字段映射行 */
    private static org.farm2.flow.node.FlowBizMapping mapping(String target, String source,
                                                              String mode, Boolean abortOnEmpty) {
        org.farm2.flow.node.FlowBizMapping m = new org.farm2.flow.node.FlowBizMapping();
        m.setTarget(target);
        m.setSource(source);
        m.setMode(mode);
        m.setAbortOnEmpty(abortOnEmpty);
        return m;
    }

    /** 动态字段（schema 提供者测试视图） */
    private static org.farm2.flow.node.FlowDynamicField dynField(String fieldkey, String name,
                                                                String fieldtype,
                                                                boolean required) {
        boolean multi = "6".equals(fieldtype) || "7".equals(fieldtype) || "12".equals(fieldtype);
        return new org.farm2.flow.node.FlowDynamicField(fieldkey, name, fieldtype,
                required, multi, "合同组");
    }

    /** 可动态配置的动态字段提供者（字段清单按用例设置） */
    private final TestDynamicFieldProvider testFieldProvider = new TestDynamicFieldProvider();

    static class TestDynamicFieldProvider
            implements org.farm2.flow.node.FlowDynamicFieldProvider {
        private List<org.farm2.flow.node.FlowDynamicField> fields = new ArrayList<>();

        @Override
        public String getSchemaKey() {
            return "HR_EMP_PROFILE";
        }

        @Override
        public List<org.farm2.flow.node.FlowDynamicField> getFields() {
            return List.copyOf(fields);
        }
    }

    /** 设置本次用例的档案目标字段（同时清空旧值） */
    private void useProfileFields(org.farm2.flow.node.FlowDynamicField... fields) {
        testFieldProvider.fields = new ArrayList<>(List.of(fields));
    }

    /** 连线（带失败标记；condition 空=无条件） */
    private void addEdge(FlowGraph graph, String eid, String source,
                         String target, String condition, String result) {
        graph.addEdge(new FlowGraphEdge(eid, source, target, condition, result));
    }

    /** AI 节点（NodeParas 含 aiMode 等） */
    private FlowGraphNode aiNode(String id, NodeParas paras) {
        FlowGraphNode node = typedNode(id, org.farm2.flow.enums.FlowNodeType.AI_NODE);
        node.setParas(paras);
        return node;
    }

    /** 动作执行成功的公共桩（无参动作） */
    private void stubSimpleAction(String actionKey) {
        when(bizActionRegistry.get(actionKey)).thenReturn(bizHandler);
        when(bizHandler.getParams()).thenReturn(List.of());
        try {
            when(bizHandler.execute(any())).thenReturn(FlowBizActionResult.ok("动作完成"));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void prepareGraph(FlowGraph graph, String currentNodeId) {
        instance.setCurrentnodeid(currentNodeId);
        when(graphLoader.load(version)).thenReturn(graph);
    }

    /**
     * 以内存段驱动推进（与 worker 经 runSegment 的执行路径完全一致）：合成一条不落库的 MEM 作业，
     * instanceDao.findById 返回当前测试实例。testRunnerKey 非空=试运行语义（实例置 DEBUG，代位/无人跳过）。
     */
    private FlowEngineResult runMem(FlowEngine eng, String operatorKey, String testRunnerKey) {
        if (testRunnerKey != null) {
            instance.setDebug("1");
        }
        FlowSegmentJob job = new FlowSegmentJob();
        job.setId("MEM");
        job.setInstanceid(instance.getId());
        job.setState("1");
        job.setStepno(0);
        job.setForwardedge("NONE");
        job.setAttemptnode(null);
        job.setBranchedge("NONE");
        job.setOperatorkey(testRunnerKey != null ? testRunnerKey : operatorKey);
        job.setWorkertoken("MEM-TOKEN");
        //作业锚点=实例游标（主干 helper；支路用 runMemBranch）
        job.setBoundarynode(instance.getCurrentnodeid());
        when(instanceDao.findById(INSTANCE_ID)).thenReturn(instance);
        return eng.runSegment(job);
    }

    /** JOIN 内存作业（主干，TRIGGERTYPE=JOIN，锚点 join）：首轮先执行 join 自身 */
    private FlowEngineResult runMemJoin(String boundary) {
        FlowSegmentJob job = new FlowSegmentJob();
        job.setId("MEMJ");
        job.setInstanceid(instance.getId());
        job.setState("1");
        job.setStepno(0);
        job.setForwardedge("NONE");
        job.setAttemptnode(null);
        job.setBranchedge("NONE");
        job.setTriggertype(FlowParallelRuntime.TRIGGER_JOIN);
        job.setBoundarynode(boundary);
        job.setOperatorkey("starter");
        job.setWorkertoken("MEM-TOKEN");
        when(instanceDao.findById(INSTANCE_ID)).thenReturn(instance);
        return engine.runSegment(job);
    }

    /** 支路内存作业：锚定 boundary、携带支路身份（v0.10.0）；实例游标保持冻结状态 */
    private FlowEngineResult runMemBranch(String boundary, String branchedge) {
        FlowSegmentJob job = new FlowSegmentJob();
        job.setId("MEMBR");
        job.setInstanceid(instance.getId());
        job.setState("1");
        job.setStepno(0);
        job.setForwardedge("NONE");
        job.setAttemptnode(null);
        job.setBranchedge(branchedge);
        job.setBoundarynode(boundary);
        job.setOperatorkey("starter");
        job.setWorkertoken("MEM-TOKEN");
        when(instanceDao.findById(INSTANCE_ID)).thenReturn(instance);
        return engine.runSegment(job);
    }

    private FlowEngineResult runMem(String operatorKey) {
        return runMem(engine, operatorKey, null);
    }

    private FlowEngineResult runMem(String operatorKey, String testRunnerKey) {
        return runMem(engine, operatorKey, testRunnerKey);
    }

    /**
     * 试运行决策恢复（替代旧 advanceAfterTestAction）：先 applyTestDecision 落决策、取待消费边，
     * 再以该边驱动一个内存段 runSegment（与 service.enqueue 后 worker 的推进一致）。
     * applyTestDecision 返回 null（致命）→ ERROR。
     */
    private FlowEngineResult decideAndResume(TestActionDecision decision) {
        String edge = engine.applyTestDecision(instance, decision, "tester",
                instance.getCurrentnodeid());
        if (edge == null) {
            return FlowEngineResult.ERROR;
        }
        instance.setDebug("1");//resumed 段按试运行语义
        FlowSegmentJob job = new FlowSegmentJob();
        job.setId("MEMDEC");
        job.setInstanceid(instance.getId());
        job.setState("1");
        job.setStepno(0);
        job.setForwardedge(edge);
        job.setAttemptnode(null);
        job.setBranchedge("NONE");
        job.setOperatorkey("tester");
        job.setWorkertoken("MEM-TOKEN");
        job.setBoundarynode(instance.getCurrentnodeid());
        when(instanceDao.findById(INSTANCE_ID)).thenReturn(instance);
        return engine.runSegment(job);
    }

    @Test
    void startAdvanceCreatesTodosAndNotifies() {
        //START → N1（指定人 u1/u2）
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(userNode("n1", "指定人审批",
                userParas("USER", List.of("u1", "u2"))));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1", "u2"),
                null, "starter", null, null)).thenReturn(List.of("u1", "u2"));

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        verify(taskDao, times(2)).insert(any(FlowRuntimeTask.class));
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "n1");
        verify(flowEventPublisher).todo(eq(instance), anyString(), eq("u1"),
                eq(FlowEventPublisher.SOURCE_NEW), nullable(String.class));
        verify(flowEventPublisher).todo(eq(instance), anyString(), eq("u2"),
                eq(FlowEventPublisher.SOURCE_NEW), nullable(String.class));
    }

    //------------------------------------------------------------- 任务预警排队（v0.18.0 SLA）

    @Test
    void userFormDispatchQueuesTaskWarnPerAssignee() {
        //配置 warn/due 时长的 USER_FORM：每个执行人各排队一次（带节点标题，供事件文案免加载图）
        NodeParas paras = userParas("USER", List.of("u1", "u2"));
        paras.setWarnHours(2d);
        paras.setDueHours(24d);
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(userNode("n1", "指定人审批", paras));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1", "u2"),
                null, "starter", null, null)).thenReturn(List.of("u1", "u2"));

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));

        org.mockito.ArgumentCaptor<FlowRuntimeTask> taskCaptor =
                org.mockito.ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskWarnService, times(2)).queueForNewTask(eq(instance), eq("n1"),
                eq("指定人审批"), eq(paras), taskCaptor.capture());
        //普通派单（非会签）：每个执行人一行任务、各自排队
        assertEquals(2, taskCaptor.getAllValues().size());
    }

    @Test
    void testRunDoesNotQueueTaskWarn() {
        //试运行实例不排队（与"不发待办事件"同护栏：testRunnerKey 判空）
        NodeParas paras = userParas("USER", List.of("u1"));
        paras.setDueHours(1d);
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(userNode("n1", "审批", paras));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1"),
                null, "starter", null, null)).thenReturn(List.of("u1"));

        runMem("starter", "tester");
        verify(taskWarnService, never()).queueForNewTask(any(), anyString(), any(),
                any(), any());
    }

    //------------------------------------------------------------- 会签派单（v0.11.0 M2a）

    private NodeParas countersignParas(String mode, List<String> keys) {
        NodeParas p = userParas("USER", keys);
        p.setCountersign("1");
        p.setCsMode(mode);
        return p;
    }

    @Test
    void countersignDispatchesCandidatesSharingMikey() {
        //正式：会签节点 N 候选 → openBatch 一次，N 任务同 MIKEY，N 条事件
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(userNode("n1", "会签",
                countersignParas("VETO", List.of("u1", "u2"))));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1", "u2"),
                null, "starter", null, null)).thenReturn(List.of("u1", "u2"));
        when(countersignRuntime.openBatch(eq(instance), eq("n1"))).thenReturn("mk1");

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        ArgumentCaptor<FlowRuntimeTask> tc = ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskDao, times(2)).insert(tc.capture());
        for (FlowRuntimeTask t : tc.getAllValues()) {
            assertEquals("mk1", t.getMikey());
        }
        verify(flowEventPublisher).todo(eq(instance), anyString(), eq("u1"),
                eq(FlowEventPublisher.SOURCE_NEW), nullable(String.class));
        verify(flowEventPublisher).todo(eq(instance), anyString(), eq("u2"),
                eq(FlowEventPublisher.SOURCE_NEW), nullable(String.class));
    }

    @Test
    void countersignDebugDispatchesNTasksAllToTestRunner() {
        //试运行：真实人数 N 条全挂测试人、同 MIKEY；DEBUG 不发事件
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(userNode("n1", "会签",
                countersignParas("VETO", List.of("u1", "u2"))));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1", "u2"),
                null, "starter", null, null)).thenReturn(List.of("u1", "u2"));
        when(countersignRuntime.openBatch(eq(instance), eq("n1"))).thenReturn("mk1");

        assertEquals(FlowEngineResult.WAIT, runMem("starter", "tester"));
        ArgumentCaptor<FlowRuntimeTask> tc = ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskDao, times(2)).insert(tc.capture());
        for (FlowRuntimeTask t : tc.getAllValues()) {
            assertEquals("tester", t.getAssigneekey());
            assertEquals("mk1", t.getMikey());
        }
        verify(flowEventPublisher, never()).todo(
                any(), any(), any(), any(), nullable(String.class));
    }

    @Test
    void nonCountersignTasksHaveMikeyNoneAndNoBatch() {
        //普通 or-sign 节点：MIKEY 显式 NONE，openBatch 不调用
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(userNode("n1", "指定人审批",
                userParas("USER", List.of("u1", "u2"))));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1", "u2"),
                null, "starter", null, null)).thenReturn(List.of("u1", "u2"));

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        ArgumentCaptor<FlowRuntimeTask> tc = ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskDao, times(2)).insert(tc.capture());
        for (FlowRuntimeTask t : tc.getAllValues()) {
            assertEquals("NONE", t.getMikey());
        }
        verify(countersignRuntime, never()).openBatch(any(), any());
    }

    @Test
    void agreeRoutesToManagerNode() {
        //N1 当前节点 → 条件边 result==1 → N2（MANAGER 解析为 boss）；另一条件边拒绝
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("USER", List.of("u1"))));
        graph.putNode(userNode("n2", "上级审批", userParas("MANAGER", List.of())));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "n1", "n2", "node.n1.result=='1'", ""));
        prepareGraph(graph, "n1");
        when(conditionEvaluator.evaluate(eq("node.n1.result=='1'"), any())).thenReturn(true);
        when(assigneeResolver.resolve(FlowAssigneeRule.MANAGER, List.of(),
                null, "starter", null, null)).thenReturn(List.of("boss"));

        assertEquals(FlowEngineResult.WAIT, runMem("u1"));
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "n2");
        verify(flowEventPublisher).todo(eq(instance), anyString(), eq("boss"),
                eq(FlowEventPublisher.SOURCE_NEW), nullable(String.class));
    }

    @Test
    void twoConditionalEdgesSameTargetRecordsOnlyTakenEdge() {
        //N1 → 两条条件边 e1/e2 连同一目标 N2；e1 不成立、e2 成立 → 只记录/走 e2
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("USER", List.of("u1"))));
        graph.putNode(userNode("n2", "上级审批", userParas("MANAGER", List.of())));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "n1", "n2", "node.n1.result=='1'", ""));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e2", "n1", "n2", "node.n1.result=='2'", ""));
        prepareGraph(graph, "n1");
        when(conditionEvaluator.evaluate(eq("node.n1.result=='1'"), any())).thenReturn(false);
        when(conditionEvaluator.evaluate(eq("node.n1.result=='2'"), any())).thenReturn(true);
        when(assigneeResolver.resolve(FlowAssigneeRule.MANAGER, List.of(),
                null, "starter", null, null)).thenReturn(List.of("boss"));

        assertEquals(FlowEngineResult.WAIT, runMem("u1"));

        //到达 N2 的过边留痕只有一条，且 edgeid=e2（不是 e1）
        ArgumentCaptor<FlowRuntimeRecord> rc = ArgumentCaptor.forClass(FlowRuntimeRecord.class);
        verify(recordDao, times(1)).insert(rc.capture());
        assertEquals("e2", rc.getValue().getEdgeid());
    }

    @Test
    void rejectFallsBackToStarterRefillNode() {
        //条件不成立 → 无条件边回发起人重填节点（STARTER 规则）
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("USER", List.of("u1"))));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        graph.putNode(userNode("refill", "重填", userParas("STARTER", List.of())));
        //条件边同意→END；无条件边→重填（拒绝时条件不成立走兜底）
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "n1", "end", "node.n1.result=='1'", ""));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e2", "n1", "refill", "", ""));
        prepareGraph(graph, "n1");
        when(conditionEvaluator.evaluate(any(), any())).thenReturn(false);
        when(assigneeResolver.resolve(FlowAssigneeRule.STARTER, List.of(),
                null, "starter", null, null)).thenReturn(List.of("starter"));

        assertEquals(FlowEngineResult.WAIT, runMem("u1"));
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "refill");
    }

    @Test
    void reachingEndCompletesInstance() {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "终审", userParas("USER", List.of("u1"))));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "n1", "end", "", ""));
        prepareGraph(graph, "n1");

        assertEquals(FlowEngineResult.COMPLETE, runMem("u1"));
        //END 无 paras → 无结果模板，resultText=null（前端回退显示结束节点名）
        verify(instanceDao).complete(INSTANCE_ID, null);
        verify(recordDao).insert(any());
        verify(taskDao, never()).insert(any());
    }

    @Test
    void noEdgeAvailableMarksError() {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "孤立节点", userParas("USER", List.of("u1"))));
        prepareGraph(graph, "n1");

        assertEquals(FlowEngineResult.ERROR, runMem("u1"));
        verify(instanceDao).markError(INSTANCE_ID);
        verify(recordDao).insert(any());
    }

    @Test
    void emptyAssigneesMarksError() {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("MANAGER", List.of())));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
        verify(taskDao, never()).insert(any());
        //正式实例异常终结：必发 ABORT 事件（原因含无候选人文案）
        verify(flowEventPublisher).aborted(eq(instance), eq("starter"),
                any(), any(), org.mockito.ArgumentMatchers.contains("无有效候选人"));
    }

    @Test
    void debugAbortDoesNotPublishEvent() {
        //试运行段同样会置异常，但与 todo/finished 同口径：DEBUG 不发任何事件
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("MANAGER", List.of())));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        assertEquals(FlowEngineResult.ERROR, runMem("starter", "tester"));
        verify(instanceDao).markError(INSTANCE_ID);
        verify(flowEventPublisher, never()).aborted(
                any(), any(), any(), any(), any());
    }

    @Test
    void abortEventPublishFailureDoesNotChangeResult() {
        //发布器异常（违背契约直接抛出）时引擎兜底：ERROR 结果与置异常不受影响
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("MANAGER", List.of())));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(any(), any(), any(), any(), any(), any())).thenReturn(List.of());
        org.mockito.Mockito.doThrow(new RuntimeException("事件总线宕了"))
                .when(flowEventPublisher).aborted(any(), any(), any(), any(), any());

        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
    }

    @Test
    void failInstanceForSegmentPublishesAbort() {
        //系统性异常重试超限兜底：正式实例发 ABORT（trigger=作业操作人，节点信息为空）
        FlowSegmentJob job = new FlowSegmentJob();
        job.setId("job1");
        job.setInstanceid(INSTANCE_ID);
        job.setOperatorkey("SYSTEM");
        when(instanceDao.findById(INSTANCE_ID)).thenReturn(instance);

        engine.failInstanceForSegment(job, "自动处理重试超限：节点条件持续求值失败");

        verify(instanceDao).markError(INSTANCE_ID);
        verify(flowEventPublisher).aborted(eq(instance), eq("SYSTEM"),
                org.mockito.ArgumentMatchers.nullable(String.class),
                org.mockito.ArgumentMatchers.nullable(String.class),
                org.mockito.ArgumentMatchers.contains("重试超限"));
    }

    @Test
    void failInstanceForSegmentSkipsDebugInstance() {
        instance.setDebug("1");
        FlowSegmentJob job = new FlowSegmentJob();
        job.setInstanceid(INSTANCE_ID);
        job.setOperatorkey("starter");
        when(instanceDao.findById(INSTANCE_ID)).thenReturn(instance);

        engine.failInstanceForSegment(job, "自动处理重试超限：x");

        verify(flowEventPublisher, never()).aborted(
                any(), any(), any(), any(), any());
    }

    @Test
    void failInstanceForSegmentSkipsMissingInstance() {
        FlowSegmentJob job = new FlowSegmentJob();
        job.setInstanceid("ins-gone");
        job.setOperatorkey("SYSTEM");
        when(instanceDao.findById("ins-gone")).thenReturn(null);

        engine.failInstanceForSegment(job, "自动处理重试超限：x");

        verify(flowEventPublisher, never()).aborted(
                any(), any(), any(), any(), any());
    }

    @Test
    void testDecisionFailWithoutErrorEdgeDoesNotPublish() {
        //试运行决策=模拟失败且无失败边：markErrorWithRecord 出口按 DEBUG 抑制事件
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(bizNode("act", "动作", "HR_TRANSFER", Map.of()));
        instance.setCurrentnodeid("act");
        prepareGraph(graph, "act");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);

        TestActionDecision decision = new TestActionDecision();
        decision.setOutcome(TestActionDecision.OUTCOME_FAIL);
        decision.setErrorReason("模拟原因");
        instance.setDebug("1");
        assertEquals(null, engine.applyTestDecision(instance, decision, "tester", "act"));

        verify(instanceDao).markError(INSTANCE_ID);
        verify(flowEventPublisher, never()).aborted(
                any(), any(), any(), any(), any());
    }

    @Test
    void emptyAssigneesSkipsAlongNoAssigneeEdge() {
        //无执行人但有无人分支(result='noassignee')→跳过 n1，沿边到 end 办结；不派单、不置异常
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("MANAGER", List.of())));
        graph.putNode(typedNode("end", "END"));
        graph.addEdge(new FlowGraphEdge("e1", "start", "n1", "", ""));
        graph.addEdge(new FlowGraphEdge("e2", "n1", "end", "", "noassignee"));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
        //关键：未派任何任务、实例未置异常
        verify(taskDao, never()).insert(any());
        verify(instanceDao, never()).markError(any());
        verify(instanceDao).complete(eq(INSTANCE_ID), any());
    }

    @Test
    void debugModeNoAssigneeSkipsInsteadOfAssigningRunner() {
        //试运行（testRunnerKey=tester）：规则解析无人 → 直接走无人分支继续，不派给测试人
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("MANAGER", List.of())));
        graph.putNode(typedNode("end", "END"));
        graph.addEdge(new FlowGraphEdge("e1", "start", "n1", "", ""));
        graph.addEdge(new FlowGraphEdge("e2", "n1", "end", "", "noassignee"));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        assertEquals(FlowEngineResult.COMPLETE,
                runMem("starter", "tester"));
        //关键：没有派任务给测试人（tester），直接跳过到办结
        verify(taskDao, never()).insert(any());
        //当前节点必须持久化推进到被跳过节点（本次 bug：滞留导致状态误判等待、查不到待办）
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "n1");
        verify(instanceDao).complete(eq(INSTANCE_ID), any());
    }

    @Test
    void debugModeWithAssigneesDelegatesToRunner() {
        //试运行：规则解析出目标执行人 → 代位派给测试人（仅一单），正常停留在节点待办理
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("MANAGER", List.of())));
        graph.addEdge(new FlowGraphEdge("e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of("real_boss"));

        FlowEngineResult result = runMem("starter", "tester");

        assertEquals(FlowEngineResult.WAIT, result);
        org.mockito.ArgumentCaptor<FlowRuntimeTask> captor =
                org.mockito.ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskDao).insert(captor.capture());
        //派给测试人而非真实目标执行人
        assertEquals("tester", captor.getValue().getAssigneekey());
    }

    @Test
    void missingParasMarksError() {
        FlowGraph graph = new FlowGraph("start");
        FlowGraphNode noParas = userNode("n1", "无参节点", null);
        graph.putNode(noParas);
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");

        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
    }

    @Test
    void backToStartMarksError() {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("USER", List.of("u1"))));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "n1", "start", "", ""));
        prepareGraph(graph, "n1");

        assertEquals(FlowEngineResult.ERROR, runMem("u1"));
        verify(instanceDao).markError(INSTANCE_ID);
    }

    @Test
    void unsupportedNodeTypeMarksError() {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("ai", "UNKNOWN_TYPE"));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "ai", "", ""));
        prepareGraph(graph, "start");

        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
    }

    @Test
    void aiAppModeCallsFaceWithSlotInputs() {
        //START → AI_NODE(ai1) → END；槽位模板渲染变量后灌进 MSG_FROM_USER
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAiMode("APP");
        paras.setAppId("APPKEY");
        Map<String, String> inputs = new HashMap<>();
        inputs.put("MSG_FROM_USER", "{form_x.reason}");
        paras.setInputs(inputs);
        //JSON 输出：模板声明 riskLevel，AI 实际返回带多余 key（忽略）
        paras.setOutputMode("JSON");
        paras.setJsonTemplate("{\"riskLevel\":\"\"}");
        graph.putNode(aiNode("ai1", paras));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "ai1", "", "");
        addEdge(graph, "e2", "ai1", "end", "", "");
        prepareGraph(graph, "start");

        Map<String, Object> envMap = new HashMap<>();
        Map<String, Object> formX = new HashMap<>();
        formX.put("reason", "请做风险判断");
        envMap.put("form_x", formX);
        when(envBuilder.build(any(), any(), any())).thenReturn(envMap);
        when(titleRenderer.render(eq("{form_x.reason}"), any()))
                .thenReturn("请做风险判断");
        when(aiRunFace.runApp(eq("APPKEY"), anyMap(), eq(60L)))
                .thenReturn(new AiNodeResult(
                        "{\"riskLevel\":\"高\",\"extra\":\"忽略\"}", "in",
                        "{\"riskLevel\":\"高\"}", 1200L));

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
        ArgumentCaptor<Map<String, String>> slotCap = ArgumentCaptor.forClass(Map.class);
        verify(aiRunFace).runApp(eq("APPKEY"), slotCap.capture(), eq(60L));
        assertEquals("请做风险判断", slotCap.getValue().get("MSG_FROM_USER"));
        verify(instanceDao).complete(INSTANCE_ID, null);
    }

    @Test
    void aiAppSlotTemplateRenderedAndEmptyNotFilled() {
        //模板混排渲染灌槽；占位未命中渲染为空 → 该槽不灌
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAiMode("APP");
        paras.setAppId("APPKEY");
        Map<String, String> inputs = new HashMap<>();
        inputs.put("MSG_FROM_USER", "请评估 {form_x.reason} 的风险");
        inputs.put("BG_INFO_FROM_USER", "{form_missing.val}");//env 无此变量 → 渲染为空 → 不灌
        paras.setInputs(inputs);
        paras.setOutputMode("JSON");
        paras.setJsonTemplate("{\"riskLevel\":\"\"}");
        graph.putNode(aiNode("ai1", paras));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "ai1", "", "");
        addEdge(graph, "e2", "ai1", "end", "", "");
        prepareGraph(graph, "start");

        Map<String, Object> envMap = new HashMap<>();
        Map<String, Object> formX = new HashMap<>();
        formX.put("reason", "数据异常");
        envMap.put("form_x", formX);
        when(envBuilder.build(any(), any(), any())).thenReturn(envMap);
        when(titleRenderer.render(eq("请评估 {form_x.reason} 的风险"), any()))
                .thenReturn("请评估 数据异常 的风险");
        when(titleRenderer.render(eq("{form_missing.val}"), any()))
                .thenReturn("");//占位未命中 → 空串
        when(aiRunFace.runApp(eq("APPKEY"), anyMap(), eq(60L)))
                .thenReturn(new AiNodeResult("{\"riskLevel\":\"高\"}", "in", "o", 100L));

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
        ArgumentCaptor<Map<String, String>> slotCap = ArgumentCaptor.forClass(Map.class);
        verify(aiRunFace).runApp(eq("APPKEY"), slotCap.capture(), eq(60L));
        //模板渲染值灌入；渲染为空的槽不出现
        assertEquals("请评估 数据异常 的风险", slotCap.getValue().get("MSG_FROM_USER"));
        assertFalse(slotCap.getValue().containsKey("BG_INFO_FROM_USER"));
    }

    @Test
    void aiChatModeRendersPromptsAndCallsFace() {
        //CHAT：sys/user 提示词经 FlowTitleRenderer 渲染后调 runChat
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAiMode("CHAT");
        paras.setLlmClientId("client-1");
        paras.setSysPrompt("你是风控助手");
        paras.setUserPrompt("请判断 {form_x.reason}");
        //TEXT 输出：整段返回写入 result
        paras.setOutputMode("TEXT");
        org.farm2.flow.engine.model.AiOutputDecl outDecl =
                new org.farm2.flow.engine.model.AiOutputDecl();
        outDecl.setName("result");
        outDecl.setVtype("S");
        paras.setOutputs(List.of(outDecl));
        graph.putNode(aiNode("ai1", paras));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "ai1", "", "");
        addEdge(graph, "e2", "ai1", "end", "", "");
        prepareGraph(graph, "start");

        when(titleRenderer.render(eq("请判断 {form_x.reason}"), any()))
                .thenReturn("请判断 数据异常");
        when(titleRenderer.render(eq("你是风控助手"), any()))
                .thenReturn("你是风控助手");
        when(aiRunFace.runChat(eq("client-1"), eq("你是风控助手"),
                eq("请判断 数据异常"), eq(60L)))
                .thenReturn(new AiNodeResult("通过", "in", "通过", 800L));

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
        verify(aiRunFace).runChat(eq("client-1"), eq("你是风控助手"),
                eq("请判断 数据异常"), eq(60L));
    }

    @Test
    void aiFailureRoutesToFailureEdge() {
        //face 抛超时 → 失败边 → errend；不置异常、失败原因写入上下文
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAiMode("APP");
        paras.setAppId("APPKEY");
        graph.putNode(aiNode("ai1", paras));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        graph.putNode(typedNode("errend", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "ai1", "", "");
        addEdge(graph, "e2", "ai1", "end", "", "");
        addEdge(graph, "e3", "ai1", "errend", "", "error");
        prepareGraph(graph, "start");

        when(aiRunFace.runApp(any(), any(), anyLong()))
                .thenThrow(new RuntimeException("AI 调用超时：60 秒"));

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
        verify(instanceDao, never()).markError(any());
        //sys.lastError + node.ai1.error 双写（writeStringVar → upsert）
        verify(variableDao, atLeastOnce()).upsert(any(), anyList());
    }

    @Test
    void aiFaceAbsenceMarksError() {
        //AI 能力未接入（face=null）：到达 AI 节点即置异常
        FlowEngine engineNoFace = new FlowEngine(graphLoader, detailSpecFactory,
                conditionEvaluator, envBuilder, titleRenderer, assigneeResolver,
                defineDao, variableDao, instanceDao, taskDao, recordDao, versionDao,
                bizActionRegistry, new FlowBizActionTxRunner(),
                new org.farm2.flow.node.FlowDynamicFieldRegistry(List.of()),
                flowEventPublisher, null,
                toleranceResolver, new FlowAiCallTxBoundary(), timeoutResolver,
                aiSnapshotDao, segmentJobDao, parallelRuntime, countersignRuntime,
                flowTimerDao, new FlowTimerTriggerResolver(titleRenderer),
                new FlowSegmentStepBoundary(), eventPublisher, attachmentService, null);
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAiMode("APP");
        paras.setAppId("APPKEY");
        graph.putNode(aiNode("ai1", paras));
        addEdge(graph, "e1", "start", "ai1", "", "");
        prepareGraph(graph, "start");

        assertEquals(FlowEngineResult.ERROR, runMem(engineNoFace, "starter", null));
        verify(instanceDao).markError(INSTANCE_ID);
    }

    @Test
    void aiAppMissingAppIdMarksError() {
        //APP 形态未配置 appId：配置非法且无失败边 → 置异常；不调 face
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAiMode("APP");
        graph.putNode(aiNode("ai1", paras));
        addEdge(graph, "e1", "start", "ai1", "", "");
        prepareGraph(graph, "start");

        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(aiRunFace, never()).runApp(any(), any(), anyLong());
        verify(instanceDao).markError(INSTANCE_ID);
    }

    //---------------------------------------------------------- 变量工具节点（VAR_SET）

    /** 变量工具节点 */
    private FlowGraphNode varNode(String id, NodeParas paras) {
        FlowGraphNode node = typedNode(id, FlowNodeType.VAR_SET);
        node.setParas(paras);
        return node;
    }

    /** 构造一条变量规则（未用字段 null） */
    private static org.farm2.flow.engine.model.VarRule ruleOf(
            String target, String mode, String sourceKey, String tpl, String value) {
        org.farm2.flow.engine.model.VarRule rule = new org.farm2.flow.engine.model.VarRule();
        rule.setTargetKey(target);
        rule.setMode(mode);
        rule.setSourceKey(sourceKey);
        rule.setTpl(tpl);
        rule.setValue(value);
        return rule;
    }

    @Test
    void varSetThreeModesWriteContext() {
        //COPY 复制源值 / TPL 模板渲染 / CONST 常量；源缺失的 COPY 跳过
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setVarRules(List.of(
                ruleOf("copy_target", "COPY", "form_a.reason", null, null),
                ruleOf("tpl_target", "TPL", null, "{form_a.name}的申请", null),
                ruleOf("const_target", "CONST", null, null, "web"),
                ruleOf("skipped", "COPY", "missing.var", null, null)));
        graph.putNode(varNode("v1", paras));
        graph.putNode(typedNode("end", FlowNodeType.END));
        addEdge(graph, "e1", "start", "v1", "", "");
        addEdge(graph, "e2", "v1", "end", "", "");
        prepareGraph(graph, "start");

        Map<String, Object> envMap = new HashMap<>();
        Map<String, Object> formA = new HashMap<>();
        formA.put("reason", "感冒");
        formA.put("name", "张三");
        envMap.put("form_a", formA);
        when(envBuilder.build(any(), any(), any())).thenReturn(envMap);
        when(titleRenderer.render(eq("{form_a.name}的申请"), any())).thenReturn("张三的申请");

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));

        ArgumentCaptor<List<org.farm2.flow.domain.FlowRuntimeVariable>> cap =
                ArgumentCaptor.forClass(List.class);
        verify(variableDao).upsert(eq(INSTANCE_ID), cap.capture());
        Map<String, String> written = new HashMap<>();
        for (org.farm2.flow.domain.FlowRuntimeVariable v : cap.getValue()) {
            written.put(v.getVkey(), v.getVvalue());
        }
        assertEquals("感冒", written.get("copy_target"));
        assertEquals("张三的申请", written.get("tpl_target"));
        assertEquals("web", written.get("const_target"));
        assertFalse(written.containsKey("skipped"));
    }

    @Test
    void varSetZeroRulesPurePassThrough() {
        //零规则=纯流转（接线柱）：不写变量，只留 AUTO 留痕，流程继续
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", FlowNodeType.START));
        graph.putNode(varNode("v1", new NodeParas()));
        graph.putNode(typedNode("end", FlowNodeType.END));
        addEdge(graph, "e1", "start", "v1", "", "");
        addEdge(graph, "e2", "v1", "end", "", "");
        prepareGraph(graph, "start");

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
        verify(variableDao, never()).upsert(any(), anyList());
        verify(recordDao).insert(argThat(r -> FlowRecordAction.AUTO.equals(r.getAction())
                && "纯流转".equals(r.getComment())));
    }

    @Test
    void varSetOverwriteExistingVariable() {
        //目标指向已有变量（form_a.reason / sys.starterName，含点号路径）：同键覆盖=upsert 原 key 新值 + 改写 env
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setVarRules(List.of(
                ruleOf("form_a.reason", "CONST", null, null, "已复核"),
                ruleOf("sys.starterName", "COPY", "form_a.name", null, null)));
        graph.putNode(varNode("v1", paras));
        graph.putNode(typedNode("end", FlowNodeType.END));
        addEdge(graph, "e1", "start", "v1", "", "");
        addEdge(graph, "e2", "v1", "end", "", "");
        prepareGraph(graph, "start");

        Map<String, Object> envMap = new HashMap<>();
        Map<String, Object> formA = new HashMap<>();
        formA.put("reason", "感冒");
        formA.put("name", "张三");
        envMap.put("form_a", formA);
        Map<String, Object> sys = new HashMap<>();
        sys.put("starterName", "原发起人");
        envMap.put("sys", sys);
        when(envBuilder.build(any(), any(), any())).thenReturn(envMap);

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));

        ArgumentCaptor<List<org.farm2.flow.domain.FlowRuntimeVariable>> cap =
                ArgumentCaptor.forClass(List.class);
        verify(variableDao).upsert(eq(INSTANCE_ID), cap.capture());
        Map<String, String> written = new HashMap<>();
        for (org.farm2.flow.domain.FlowRuntimeVariable v : cap.getValue()) {
            written.put(v.getVkey(), v.getVvalue());
        }
        //同键覆盖：key 仍是原有路径，值为新值
        assertEquals("已复核", written.get("form_a.reason"));
        assertEquals("张三", written.get("sys.starterName"));
        //env 内存同步改写（下游读到新值）
        assertEquals("已复核", ((Map<?, ?>) envMap.get("form_a")).get("reason"));
        assertEquals("张三", ((Map<?, ?>) envMap.get("sys")).get("starterName"));
    }

    @Test
    void varSetConvertsByDeclaredType() {
        //按声明类型写回：COPY 数字源保持数字；CONST 文本转 Long/Double/Bool
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", FlowNodeType.START));
        NodeParas paras = new NodeParas();
        org.farm2.flow.engine.model.VarRule copyNum =
                ruleOf("n_copy", "COPY", "form_a.amt", null, null);
        copyNum.setVtype("N");
        org.farm2.flow.engine.model.VarRule constLong =
                ruleOf("n_long", "CONST", null, null, "123");
        constLong.setVtype("N");
        org.farm2.flow.engine.model.VarRule constDouble =
                ruleOf("n_double", "CONST", null, null, "1.5");
        constDouble.setVtype("N");
        org.farm2.flow.engine.model.VarRule constBool =
                ruleOf("b_val", "CONST", null, null, "true");
        constBool.setVtype("B");
        paras.setVarRules(List.of(copyNum, constLong, constDouble, constBool));
        graph.putNode(varNode("v1", paras));
        graph.putNode(typedNode("end", FlowNodeType.END));
        addEdge(graph, "e1", "start", "v1", "", "");
        addEdge(graph, "e2", "v1", "end", "", "");
        prepareGraph(graph, "start");

        Map<String, Object> envMap = new HashMap<>();
        envMap.put("form_a", Map.of("amt", 42));
        when(envBuilder.build(any(), any(), any())).thenReturn(envMap);

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));

        ArgumentCaptor<List<org.farm2.flow.domain.FlowRuntimeVariable>> cap =
                ArgumentCaptor.forClass(List.class);
        verify(variableDao).upsert(eq(INSTANCE_ID), cap.capture());
        Map<String, String> vtypeByKey = new HashMap<>();
        Map<String, String> valueByKey = new HashMap<>();
        for (org.farm2.flow.domain.FlowRuntimeVariable v : cap.getValue()) {
            vtypeByKey.put(v.getVkey(), v.getVtype());
            valueByKey.put(v.getVkey(), v.getVvalue());
        }
        //数字目标落 N（COPY 保 Integer→"42"；文本转 Long "123"/Double "1.5"），布尔落 B
        assertEquals("N", vtypeByKey.get("n_copy"));
        assertEquals("42", valueByKey.get("n_copy"));
        assertEquals("N", vtypeByKey.get("n_long"));
        assertEquals("123", valueByKey.get("n_long"));
        assertEquals("N", vtypeByKey.get("n_double"));
        assertEquals("1.5", valueByKey.get("n_double"));
        assertEquals("B", vtypeByKey.get("b_val"));
        assertEquals("true", valueByKey.get("b_val"));
    }

    @Test
    void varSetBizTypesWriteTextValueWithDeclaredVtype() {
        //U/P/O 声明：值按文本原样写回（不校验存在性），vtype 按声明落库（供变量树/下游类型匹配）
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", FlowNodeType.START));
        NodeParas paras = new NodeParas();
        org.farm2.flow.engine.model.VarRule copyUser =
                ruleOf("emp", "COPY", "form_a.userkey", null, null);
        copyUser.setVtype("U");
        org.farm2.flow.engine.model.VarRule constPos =
                ruleOf("pos", "CONST", null, null, "POS001");
        constPos.setVtype("P");
        org.farm2.flow.engine.model.VarRule constOrg =
                ruleOf("org", "CONST", null, null, "ORG001");
        constOrg.setVtype("O");
        paras.setVarRules(List.of(copyUser, constPos, constOrg));
        graph.putNode(varNode("v1", paras));
        graph.putNode(typedNode("end", FlowNodeType.END));
        addEdge(graph, "e1", "start", "v1", "", "");
        addEdge(graph, "e2", "v1", "end", "", "");
        prepareGraph(graph, "start");

        Map<String, Object> envMap = new HashMap<>();
        envMap.put("form_a", Map.of("userkey", "zhangsan"));
        when(envBuilder.build(any(), any(), any())).thenReturn(envMap);

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));

        ArgumentCaptor<List<org.farm2.flow.domain.FlowRuntimeVariable>> cap =
                ArgumentCaptor.forClass(List.class);
        verify(variableDao).upsert(eq(INSTANCE_ID), cap.capture());
        Map<String, String> vtypeByKey = new HashMap<>();
        Map<String, String> valueByKey = new HashMap<>();
        for (org.farm2.flow.domain.FlowRuntimeVariable v : cap.getValue()) {
            vtypeByKey.put(v.getVkey(), v.getVtype());
            valueByKey.put(v.getVkey(), v.getVvalue());
        }
        assertEquals("U", vtypeByKey.get("emp"));
        assertEquals("zhangsan", valueByKey.get("emp"));
        assertEquals("P", vtypeByKey.get("pos"));
        assertEquals("POS001", valueByKey.get("pos"));
        assertEquals("O", vtypeByKey.get("org"));
        assertEquals("ORG001", valueByKey.get("org"));
    }

    @Test
    void varSetBadNumberAborts() {
        //声明 N 但常量无法解析为数字：严格中止（实例置异常，提示目标key；不进入节点、不写变量）
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", FlowNodeType.START));
        NodeParas paras = new NodeParas();
        org.farm2.flow.engine.model.VarRule bad =
                ruleOf("bad_num", "CONST", null, null, "abc");
        bad.setVtype("N");
        paras.setVarRules(List.of(bad));
        graph.putNode(varNode("v1", paras));
        graph.putNode(typedNode("end", FlowNodeType.END));
        addEdge(graph, "e1", "start", "v1", "", "");
        addEdge(graph, "e2", "v1", "end", "", "");
        prepareGraph(graph, "start");

        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
        verify(variableDao, never()).upsert(any(), anyList());
        verify(recordDao).insert(argThat(r -> FlowRecordAction.ERROR.equals(r.getAction())
                && r.getComment() != null && r.getComment().contains("bad_num")));
    }

    @Test
    void aiCallUsesConfiguredTimeout() {
        //超时=节点 nodeTimeout 覆盖（空则走 farm 参数），resolver 结果原样传入 face
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAiMode("APP");
        paras.setAppId("APPKEY");
        paras.setOutputMode("TEXT");
        org.farm2.flow.engine.model.AiOutputDecl decl =
                new org.farm2.flow.engine.model.AiOutputDecl();
        decl.setName("c");
        decl.setVtype("S");
        paras.setOutputs(List.of(decl));
        graph.putNode(aiNode("ai1", paras));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "ai1", "", "");
        addEdge(graph, "e2", "ai1", "end", "", "");
        paras.setNodeTimeout("90");//节点级覆盖 farm 参数
        prepareGraph(graph, "start");

        when(timeoutResolver.timeoutSeconds("90")).thenReturn(90L);
        when(aiRunFace.runApp(eq("APPKEY"), anyMap(), eq(90L)))
                .thenReturn(new AiNodeResult("ok", "in", "ok", 100L));

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
        verify(aiRunFace).runApp(eq("APPKEY"), anyMap(), eq(90L));
    }

    @Test
    void aiSuccessWritesSnapshot() {
        //成功路径：写一条 success=1、RUNSEQ=count+1 的快照，SNAPSHOT 含原始返回
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAiMode("APP");
        paras.setAppId("APPKEY");
        paras.setOutputMode("JSON");
        paras.setJsonTemplate("{\"riskLevel\":\"\"}");
        graph.putNode(aiNode("ai1", paras));
        graph.putNode(typedNode("end", FlowNodeType.END));
        addEdge(graph, "e1", "start", "ai1", "", "");
        addEdge(graph, "e2", "ai1", "end", "", "");
        prepareGraph(graph, "start");

        when(aiSnapshotDao.countByInstanceNode(INSTANCE_ID, "ai1")).thenReturn(2);
        when(aiRunFace.runApp(eq("APPKEY"), anyMap(), eq(60L)))
                .thenReturn(new AiNodeResult(
                        "{\"riskLevel\":\"高\"}", "in", "{\"riskLevel\":\"高\"}", 500L));

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
        ArgumentCaptor<FlowAiSnapshot> cap = ArgumentCaptor.forClass(FlowAiSnapshot.class);
        verify(aiSnapshotDao).insert(cap.capture());
        FlowAiSnapshot saved = cap.getValue();
        assertEquals("1", saved.getSuccess());
        assertEquals(3, saved.getRunseq());
        assertTrue(saved.getSnapshot().contains("高"), "快照应含原始返回，实际：" + saved.getSnapshot());
        assertTrue(saved.getSnapshot().contains("\"appId\":\"APPKEY\""));
    }

    @Test
    void aiEmojiOutputStrippedFromVariableAndSnapshot() {
        //AI 返回含 4 字节 emoji（utf8 库存不下，1366）：变量值与快照文本统一剔除
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAiMode("APP");
        paras.setAppId("APPKEY");
        paras.setOutputMode("JSON");
        paras.setJsonTemplate("{\"suggest\":\"\"}");
        graph.putNode(aiNode("ai1", paras));
        graph.putNode(typedNode("end", FlowNodeType.END));
        addEdge(graph, "e1", "start", "ai1", "", "");
        addEdge(graph, "e2", "ai1", "end", "", "");
        prepareGraph(graph, "start");
        //emoji（💡 U+1F4A1）用码点构造，避免源码内嵌 4 字节字符受编译编码影响
        String emoji = new String(Character.toChars(0x1F4A1));
        when(aiRunFace.runApp(eq("APPKEY"), anyMap(), eq(60L)))
                .thenReturn(new AiNodeResult(
                        "{\"suggest\":\"建议" + emoji + "注意\"}", "in", "o", 100L));

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));

        //变量行值：引擎按原文传递（4 字节过滤在 Dao.upsert 层统一执行）
        ArgumentCaptor<List<org.farm2.flow.domain.FlowRuntimeVariable>> varCap =
                ArgumentCaptor.forClass(List.class);
        verify(variableDao).upsert(eq(INSTANCE_ID), varCap.capture());
        assertEquals("建议" + emoji + "注意", varCap.getValue().get(0).getVvalue());
        //快照 JSON（引擎侧过滤）：无 4 字节字符
        ArgumentCaptor<FlowAiSnapshot> snapCap = ArgumentCaptor.forClass(FlowAiSnapshot.class);
        verify(aiSnapshotDao).insert(snapCap.capture());
        assertFalse(snapCap.getValue().getSnapshot().codePoints().anyMatch(cp -> cp > 0xFFFF));
    }

    @Test
    void aiFailureWritesSnapshot() {
        //失败路径：写 success=0 快照，SNAPSHOT 含失败原因（失败现场保留）
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAiMode("APP");
        paras.setAppId("APPKEY");
        graph.putNode(aiNode("ai1", paras));
        graph.putNode(typedNode("end", FlowNodeType.END));
        addEdge(graph, "e1", "start", "ai1", "", "");
        addEdge(graph, "e2", "ai1", "end", "", "error");
        prepareGraph(graph, "start");

        when(aiRunFace.runApp(any(), any(), anyLong()))
                .thenThrow(new RuntimeException("AI 调用超时：60 秒"));

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
        ArgumentCaptor<FlowAiSnapshot> cap = ArgumentCaptor.forClass(FlowAiSnapshot.class);
        verify(aiSnapshotDao).insert(cap.capture());
        assertEquals("0", cap.getValue().getSuccess());
        assertTrue(cap.getValue().getSnapshot().contains("AI 调用超时：60 秒"));
    }

    @Test
    void eventPublishFailureDoesNotBlock() {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("n1", "初审", userParas("USER", List.of("u1"))));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "start", "n1", "", ""));
        prepareGraph(graph, "start");
        when(assigneeResolver.resolve(any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of("u1"));
        org.mockito.Mockito.doThrow(new RuntimeException("event publish fail"))
                .when(flowEventPublisher).todo(any(), any(), eq("u1"), any(), any());

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "n1");
    }

    @Test
    void missingVersionRowMarksError() {
        //loadContext 版本行缺失（正式实例）：markErrorWithRecord 出口置异常并补发 ABORT 事件
        when(versionDao.findById(VERSION_ID)).thenReturn(null);
        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
        verify(flowEventPublisher).aborted(eq(instance), eq("starter"),
                nullable(String.class), nullable(String.class),
                org.mockito.ArgumentMatchers.contains("版本已不存在"));
    }

    /* ===== BIZ_ACTION（M4.3） ===== */

    @Test
    void bizActionSuccessRoutesToEnd() {
        //START → 动作（成功）→ END：AUTO + COMPLETE 两条留痕
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(bizNode("act", "调岗", "HR_TRANSFER", Map.of()));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "act", "", "");
        addEdge(graph, "e2", "act", "end", "", "");
        prepareGraph(graph, "start");
        stubSimpleAction("HR_TRANSFER");

        assertEquals(FlowEngineResult.COMPLETE,
                runMem("starter"));
        verify(instanceDao).complete(INSTANCE_ID, null);
        verify(recordDao, times(2)).insert(any());
    }

    @Test
    void bizActionResolvesMappedParam() {
        //paramMap positionId→form1.pos；env 嵌套值被装配进动作参数
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(bizNode("act", "调岗", "HR_TRANSFER",
                Map.of("positionId", "form1.pos")));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "act", "", "");
        addEdge(graph, "e2", "act", "end", "", "");
        prepareGraph(graph, "start");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);
        when(bizHandler.getParams()).thenReturn(List.of(
                new FlowBizActionParam("positionId", true, org.farm2.flow.enums.FlowVariableType.POSITION, "目标岗位ID")));
        //env 携带表单值
        when(envBuilder.build(any(), any(), any())).thenReturn(new HashMap<>(
                Map.of("form1", new HashMap<>(Map.of("pos", "P99")))));
        try {
            when(bizHandler.execute(any())).thenAnswer(inv -> {
                FlowBizActionResult unused = FlowBizActionResult.ok("ok");
                org.farm2.flow.node.FlowBizActionContext ctx =
                        inv.getArgument(0);
                assertEquals("P99", ctx.getParams().get("positionId"));
                return unused;
            });
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        assertEquals(FlowEngineResult.COMPLETE,
                runMem("starter"));
    }

    /* ===== BIZ_ACTION 动态字段映射（v0.12.0） ===== */

    /** START → HR_PROFILE_SAVE（含动态映射）→ END */
    private FlowGraph dynGraph(List<org.farm2.flow.node.FlowBizMapping> mappings) {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(bizNode("act", "写档案", "HR_PROFILE_SAVE", Map.of(), mappings));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "act", "", "");
        addEdge(graph, "e2", "act", "end", "", "");
        prepareGraph(graph, "start");
        return graph;
    }

    private void stubProfileHandler() {
        when(bizActionRegistry.get("HR_PROFILE_SAVE")).thenReturn(bizHandler);
        when(bizHandler.getParams()).thenReturn(List.of());
        when(bizHandler.getDynamicSchema()).thenReturn("HR_EMP_PROFILE");
        //getTitle 仅致命路径使用；成功用例不桩（Mockito 严格模式不允许多余桩）
        lenient().when(bizHandler.getTitle()).thenReturn("写入员工档案");
    }

    /** env：form1.contract=指定 JSON 文本 */
    @SuppressWarnings("unchecked")
    private void stubContractEnv(String jsonText) {
        when(envBuilder.build(any(), any(), any())).thenReturn(new HashMap<>(
                Map.of("form1", new HashMap<>(Map.of("contract", jsonText)))));
    }

    @Test
    void bizDynamicMappingDecodesMultiValue() {
        //附件目标：上下文 JSON 数组文本解析为 List 传入动作
        dynGraph(List.of(mapping("f_contract", "form1.contract", "OVERWRITE", null)));
        useProfileFields(dynField("f_contract", "合同", "7", false));
        stubProfileHandler();
        stubContractEnv("[\"fid1\",\"fid2\"]");
        try {
            when(bizHandler.execute(any())).thenAnswer(inv -> {
                org.farm2.flow.node.FlowBizActionContext ctx = inv.getArgument(0);
                List<org.farm2.flow.node.FlowDynamicArg> dyn = ctx.getDynamicArgs();
                assertEquals(1, dyn.size());
                assertEquals("f_contract", dyn.get(0).getTarget());
                assertEquals(List.of("fid1", "fid2"), dyn.get(0).getValue());
                return FlowBizActionResult.ok("ok");
            });
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
    }

    @Test
    void bizDynamicMappingResolvesScalarValue() {
        //标量目标：上下文字符串原样传入
        dynGraph(List.of(mapping("f_note", "form1.note", "OVERWRITE", null)));
        useProfileFields(dynField("f_note", "备注", "1", false));
        stubProfileHandler();
        when(envBuilder.build(any(), any(), any())).thenReturn(new HashMap<>(
                Map.of("form1", new HashMap<>(Map.of("note", "hello")))));
        try {
            when(bizHandler.execute(any())).thenAnswer(inv -> {
                org.farm2.flow.node.FlowDynamicArg arg =
                        ((org.farm2.flow.node.FlowBizActionContext) inv.getArgument(0))
                                .getDynamicArgs().get(0);
                assertEquals("hello", arg.getValue());
                return FlowBizActionResult.ok("ok");
            });
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
    }

    @Test
    void bizDynamicMappingUnboundSourceSkipped() {
        //source 空=未绑定：不进动态参数，但节点照常执行
        dynGraph(List.of(mapping("f_contract", "", "OVERWRITE", null)));
        useProfileFields(dynField("f_contract", "合同", "7", false));
        stubProfileHandler();
        when(envBuilder.build(any(), any(), any())).thenReturn(new HashMap<>());
        try {
            when(bizHandler.execute(any())).thenAnswer(inv -> {
                org.farm2.flow.node.FlowBizActionContext ctx = inv.getArgument(0);
                assertTrue(ctx.getDynamicArgs().isEmpty());
                return FlowBizActionResult.ok("ok");
            });
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
    }

    @Test
    void bizDynamicMappingEmptySourceSkippedByDefault() {
        //绑定但值为 "[]"：默认跳过该字段，execute 仍被调
        dynGraph(List.of(mapping("f_contract", "form1.contract", "OVERWRITE", false)));
        useProfileFields(dynField("f_contract", "合同", "7", false));
        stubProfileHandler();
        stubContractEnv("[]");
        try {
            when(bizHandler.execute(any())).thenAnswer(inv -> {
                org.farm2.flow.node.FlowBizActionContext ctx = inv.getArgument(0);
                assertTrue(ctx.getDynamicArgs().isEmpty());
                return FlowBizActionResult.ok("ok");
            });
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
    }

    @Test
    void bizDynamicMappingAbortOnEmptyMarksError() {
        //"[]" + abortOnEmpty=true：实例置异常，execute 不调
        dynGraph(List.of(mapping("f_contract", "form1.contract", "OVERWRITE", true)));
        useProfileFields(dynField("f_contract", "合同", "7", false));
        stubProfileHandler();
        stubContractEnv("[]");
        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
        try {
            verify(bizHandler, never()).execute(any());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void bizDynamicMappingMissingTargetMarksError() {
        //target 不在当前表单字段中（表单改版删字段）：严格中止
        dynGraph(List.of(mapping("f_gone", "form1.contract", "OVERWRITE", null)));
        useProfileFields(dynField("f_contract", "合同", "7", false));
        stubProfileHandler();
        stubContractEnv("[\"fid1\"]");
        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        try {
            verify(bizHandler, never()).execute(any());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void bizDynamicMappingAppendOnScalarMarksError() {
        //单值字段配 APPEND：配置非法严格中止
        dynGraph(List.of(mapping("f_note", "form1.note", "APPEND", null)));
        useProfileFields(dynField("f_note", "备注", "1", false));
        stubProfileHandler();
        when(envBuilder.build(any(), any(), any())).thenReturn(new HashMap<>(
                Map.of("form1", new HashMap<>(Map.of("note", "x")))));
        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        try {
            verify(bizHandler, never()).execute(any());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void bizDynamicMappingMissingProviderMarksError() {
        //动作声明了 schema 但容器内无提供者：严格中止
        FlowEngine engineNoProvider = new FlowEngine(graphLoader, detailSpecFactory,
                conditionEvaluator, envBuilder, titleRenderer, assigneeResolver,
                defineDao, variableDao, instanceDao, taskDao, recordDao, versionDao,
                bizActionRegistry, new FlowBizActionTxRunner(),
                new org.farm2.flow.node.FlowDynamicFieldRegistry(List.of()),
                flowEventPublisher, aiRunFace, toleranceResolver,
                new FlowAiCallTxBoundary(), timeoutResolver, aiSnapshotDao,
                segmentJobDao, parallelRuntime, countersignRuntime, flowTimerDao,
                new FlowTimerTriggerResolver(titleRenderer),
                new FlowSegmentStepBoundary(), eventPublisher, attachmentService, null);
        dynGraph(List.of(mapping("f_note", "form1.note", "OVERWRITE", null)));
        useProfileFields(dynField("f_note", "备注", "1", false));
        stubProfileHandler();
        when(envBuilder.build(any(), any(), any())).thenReturn(new HashMap<>(
                Map.of("form1", new HashMap<>(Map.of("note", "x")))));
        FlowSegmentJob job = new FlowSegmentJob();
        job.setId("MEM");
        job.setInstanceid(instance.getId());
        job.setState("1");
        job.setStepno(0);
        job.setForwardedge("NONE");
        job.setAttemptnode(null);
        job.setBranchedge("NONE");
        job.setOperatorkey("starter");
        job.setWorkertoken("MEM-TOKEN");
        job.setBoundarynode(instance.getCurrentnodeid());
        when(instanceDao.findById(INSTANCE_ID)).thenReturn(instance);
        assertEquals(FlowEngineResult.ERROR, engineNoProvider.runSegment(job));
    }

    @Test
    void bizActionMissingRequiredParamMarksError() {
        //必填参数无映射：STATE=5，execute 不被调
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(bizNode("act", "调岗", "HR_TRANSFER", Map.of()));
        addEdge(graph, "e1", "start", "act", "", "");
        prepareGraph(graph, "start");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);
        when(bizHandler.getParams()).thenReturn(List.of(
                new FlowBizActionParam("positionId", true, org.farm2.flow.enums.FlowVariableType.POSITION, "目标岗位ID")));

        assertEquals(FlowEngineResult.ERROR,
                runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
        try {
            verify(bizHandler, never()).execute(any());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void bizActionFailureWithErrorEdgeRoutesToFixNode() {
        //execute 抛错 → sys.lastError 已写 → 失败边 → 人工补救节点（派单 u2，WAIT）
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(bizNode("act", "调岗", "HR_TRANSFER", Map.of()));
        graph.putNode(userNode("fix", "人工补救", userParas("USER", List.of("u2"))));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "act", "", "");
        addEdge(graph, "e2", "act", "fix", "", "error");
        addEdge(graph, "e3", "act", "end", "", "");
        addEdge(graph, "e4", "fix", "end", "", "");
        prepareGraph(graph, "start");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);
        when(bizHandler.getParams()).thenReturn(List.of());
        try {
            org.mockito.Mockito.doThrow(new RuntimeException("目标岗位不存在"))
                    .when(bizHandler).execute(any());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u2"),
                null, "starter", null, null)).thenReturn(List.of("u2"));

        assertEquals(FlowEngineResult.WAIT,
                runMem("starter"));
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "fix");
        //失败原因双写：全局 sys.lastError + 节点级 node.act.error
        org.mockito.ArgumentCaptor<List<org.farm2.flow.domain.FlowRuntimeVariable>> uc =
                org.mockito.ArgumentCaptor.forClass(List.class);
        verify(variableDao, times(2)).upsert(eq(INSTANCE_ID), uc.capture());
        java.util.Set<String> wkeys = new java.util.HashSet<>();
        uc.getAllValues().forEach(l -> l.forEach(v -> wkeys.add(v.getVkey())));
        assertTrue(wkeys.contains("sys.lastError"));
        assertTrue(wkeys.contains("node.act.error"));
        //失败时两条留痕：进入动作节点 AUTO（入边 e1）+ 失败边 act→fix（ERROR）
        verify(recordDao, times(2)).insert(any());
    }

    @Test
    void bizActionFailureWithoutErrorEdgeMarksError() {
        //动作失败但无失败边：STATE=5
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(bizNode("act", "调岗", "HR_TRANSFER", Map.of()));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "act", "", "");
        addEdge(graph, "e2", "act", "end", "", "");
        prepareGraph(graph, "start");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);
        when(bizHandler.getParams()).thenReturn(List.of());
        try {
            org.mockito.Mockito.doThrow(new RuntimeException("目标岗位不存在"))
                    .when(bizHandler).execute(any());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        assertEquals(FlowEngineResult.ERROR,
                runMem("starter"));
        //fatal 前先把当前节点落到动作节点：监控画布据此给"真正失败的 act"着红（M1 回归）
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "act");
        verify(instanceDao).markError(INSTANCE_ID);
    }

    @Test
    void anchorUserVarResolvedFromEnvAndPassedToResolver() {
        //MANAGER 节点基准人变量 form1.empkey：env 当前值 emp1 须作为第 5 参数传入 resolver
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        NodeParas paras = new NodeParas();
        paras.setAssigneeRule("MANAGER");
        paras.setAnchorUserVar("form1.empkey");
        FlowGraphNode n1 = new FlowGraphNode();
        n1.setId("n1");
        n1.setType(org.farm2.flow.enums.FlowNodeType.USER_FORM);
        n1.setTitle("上级审批");
        n1.setParas(paras);
        graph.putNode(n1);
        addEdge(graph, "e1", "start", "n1", "", "");
        prepareGraph(graph, "start");
        //env 携带人员变量值
        when(envBuilder.build(any(), any(), any())).thenReturn(new HashMap<>(
                Map.of("form1", new HashMap<>(Map.of("empkey", "emp1")))));
        org.mockito.ArgumentCaptor<String> anchorCaptor =
                org.mockito.ArgumentCaptor.forClass(String.class);
        when(assigneeResolver.resolve(any(), any(), any(), any(), anchorCaptor.capture(), any()))
                .thenReturn(List.of("boss"));

        assertEquals(FlowEngineResult.WAIT,
                runMem("starter"));
        assertEquals("emp1", anchorCaptor.getValue());
    }

    @Test
    void bizActionSuccessIgnoresErrorEdgeEvenListedFirst() {
        //动作出线：失败边（→fix）排第一 + 无条件边 → END；成功时必须忽略失败边，办结
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(bizNode("act", "调岗", "HR_TRANSFER", Map.of()));
        graph.putNode(userNode("fix", "人工补救", userParas("USER", List.of("u2"))));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "act", "", "");
        //失败边故意排在无条件边之前
        addEdge(graph, "e2", "act", "fix", "", "error");
        addEdge(graph, "e3", "act", "end", "", "");
        addEdge(graph, "e4", "fix", "end", "", "");
        prepareGraph(graph, "start");
        stubSimpleAction("HR_TRANSFER");

        assertEquals(FlowEngineResult.COMPLETE,
                runMem("starter"));
        verify(instanceDao).complete(INSTANCE_ID, null);
        verify(instanceDao, never()).updateCurrentNode(INSTANCE_ID, "fix");
    }

    /** 试运行图：start → act(HR_TRANSFER) → end */
    private FlowGraph pauseGraph() {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(bizNode("act", "调岗", "HR_TRANSFER",
                Map.of("userkey", "form1.userkey")));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "act", "", "");
        addEdge(graph, "e2", "act", "end", "", "");
        return graph;
    }

    @Test
    void bizActionPausesAwaitingDecision() {
        //试运行到达业务动作节点：暂停 WAIT、持久化停在该节点；execute 永不被调
        FlowGraph graph = pauseGraph();
        prepareGraph(graph, "start");
        //试运行到达即暂停，不查 registry（pause 在 handler 解析之前）；execute 不被调
        assertEquals(FlowEngineResult.WAIT,
                runMem("starter", "tester"));
        //入口边留痕（到达 act）；execute 不被调
        verify(recordDao, times(1)).insert(any());
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "act");
        try {
            verify(bizHandler, never()).execute(any());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void decisionPassContinuesToComplete() {
        //决策=直接通过：不回写，正常选路到 END（execute 不被调）
        FlowGraph graph = pauseGraph();
        instance.setCurrentnodeid("act");
        prepareGraph(graph, "act");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);

        TestActionDecision decision = new TestActionDecision();
        decision.setOutcome(TestActionDecision.OUTCOME_PASS);
        assertEquals(FlowEngineResult.COMPLETE,
                decideAndResume(decision));
        verify(instanceDao).complete(INSTANCE_ID, null);
        try {
            verify(bizHandler, never()).execute(any());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void decisionSuccessWritesUpdatesThenContinues() {
        //决策=模拟成功：原始输出按声明转换后回写上下文，再选路到 END
        FlowGraph graph = pauseGraph();
        instance.setCurrentnodeid("act");
        prepareGraph(graph, "act");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);
        when(bizHandler.getOutputs()).thenReturn(List.of(
                new org.farm2.flow.node.FlowBizActionOutput(
                        "HR_TRANSFER.newPositionId", "P", "新岗位")));

        TestActionDecision decision = new TestActionDecision();
        decision.setOutcome(TestActionDecision.OUTCOME_SUCCESS);
        decision.setRawOutputs(Map.of("HR_TRANSFER.newPositionId", "np1"));
        assertEquals(FlowEngineResult.COMPLETE,
                decideAndResume(decision));
        //回写变量已 upsert
        org.mockito.ArgumentCaptor<List<org.farm2.flow.domain.FlowRuntimeVariable>> vc =
                org.mockito.ArgumentCaptor.forClass(List.class);
        verify(variableDao).upsert(eq(INSTANCE_ID), vc.capture());
        assertEquals("HR_TRANSFER.newPositionId",
                vc.getValue().get(0).getVkey());
        verify(instanceDao).complete(INSTANCE_ID, null);
    }

    @Test
    void decisionSuccessSkipsBlankAndCoercesTypedOutputs() {
        //空串输出不赋值（不写上下文）；N→Long、B→Boolean 按声明转换
        FlowGraph graph = pauseGraph();
        instance.setCurrentnodeid("act");
        prepareGraph(graph, "act");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);
        when(bizHandler.getOutputs()).thenReturn(List.of(
                new org.farm2.flow.node.FlowBizActionOutput("HR_TRANSFER.score", "N", ""),
                new org.farm2.flow.node.FlowBizActionOutput("HR_TRANSFER.pass", "B", ""),
                new org.farm2.flow.node.FlowBizActionOutput("HR_TRANSFER.note", "S", "")));

        TestActionDecision decision = new TestActionDecision();
        decision.setOutcome(TestActionDecision.OUTCOME_SUCCESS);
        //score 未填（空串）→ 跳过；pass/num 有值 → 转换
        decision.setRawOutputs(Map.of(
                "HR_TRANSFER.score", "",
                "HR_TRANSFER.pass", "true",
                "HR_TRANSFER.note", "  备注  "));
        assertEquals(FlowEngineResult.COMPLETE,
                decideAndResume(decision));
        org.mockito.ArgumentCaptor<List<org.farm2.flow.domain.FlowRuntimeVariable>> vc =
                org.mockito.ArgumentCaptor.forClass(List.class);
        verify(variableDao).upsert(eq(INSTANCE_ID), vc.capture());
        Map<String, String> written = new java.util.HashMap<>();
        for (org.farm2.flow.domain.FlowRuntimeVariable v : vc.getValue()) {
            written.put(v.getVkey(), v.getVvalue());
        }
        //空串 score 未写；pass=true；note 去空白
        org.junit.jupiter.api.Assertions.assertFalse(written.containsKey("HR_TRANSFER.score"));
        assertEquals("true", written.get("HR_TRANSFER.pass"));
        assertEquals("备注", written.get("HR_TRANSFER.note"));
    }

    @Test
    void decisionSuccessInvalidNumberThrowsBeforeAnyWrite() {
        //N 型输出填了非数字：抛中文错，且在任何状态写入之前（不留痕、不 upsert、不推进）
        FlowGraph graph = pauseGraph();
        instance.setCurrentnodeid("act");
        prepareGraph(graph, "act");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);
        when(bizHandler.getOutputs()).thenReturn(List.of(
                new org.farm2.flow.node.FlowBizActionOutput("HR_TRANSFER.score", "N", "")));

        TestActionDecision decision = new TestActionDecision();
        decision.setOutcome(TestActionDecision.OUTCOME_SUCCESS);
        decision.setRawOutputs(Map.of("HR_TRANSFER.score", "abc"));
        RuntimeException ex = org.junit.jupiter.api.Assertions.assertThrows(
                RuntimeException.class,
                () -> decideAndResume(decision));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("不是有效数字"));
        verify(variableDao, never()).upsert(eq(INSTANCE_ID),
                org.mockito.ArgumentMatchers.anyList());
        verify(recordDao, never()).insert(any());
    }

    @Test
    void decisionSuccessInvalidBooleanThrows() {
        //B 型输出只接受 true/false：垃圾值抛错（不再被 Boolean.valueOf 静默成 false）
        FlowGraph graph = pauseGraph();
        instance.setCurrentnodeid("act");
        prepareGraph(graph, "act");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);
        when(bizHandler.getOutputs()).thenReturn(List.of(
                new org.farm2.flow.node.FlowBizActionOutput("HR_TRANSFER.pass", "B", "")));

        TestActionDecision decision = new TestActionDecision();
        decision.setOutcome(TestActionDecision.OUTCOME_SUCCESS);
        decision.setRawOutputs(Map.of("HR_TRANSFER.pass", "yes"));
        RuntimeException ex = org.junit.jupiter.api.Assertions.assertThrows(
                RuntimeException.class,
                () -> decideAndResume(decision));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("不是有效布尔"));
    }

    @Test
    void decisionFailRoutesAlongErrorEdge() {
        //决策=模拟失败：写 lastError，走失败边到 errorTarget（无失败边才置异常）
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(bizNode("act", "动作", "HR_TRANSFER", Map.of()));
        graph.putNode(typedNode("errorTarget", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "eErr", "act", "errorTarget", "", "error");
        instance.setCurrentnodeid("act");
        prepareGraph(graph, "act");
        when(bizActionRegistry.get("HR_TRANSFER")).thenReturn(bizHandler);

        TestActionDecision decision = new TestActionDecision();
        decision.setOutcome(TestActionDecision.OUTCOME_FAIL);
        decision.setErrorReason("模拟原因");
        assertEquals(FlowEngineResult.COMPLETE,
                decideAndResume(decision));
        //沿失败边到达 END；失败原因双写（sys.lastError + 节点级 node.act.error）
        verify(instanceDao).complete(INSTANCE_ID, null);
        org.mockito.ArgumentCaptor<List<org.farm2.flow.domain.FlowRuntimeVariable>> uc2 =
                org.mockito.ArgumentCaptor.forClass(List.class);
        verify(variableDao, times(2)).upsert(eq(INSTANCE_ID), uc2.capture());
        java.util.Set<String> wkeys2 = new java.util.HashSet<>();
        uc2.getAllValues().forEach(l -> l.forEach(v -> wkeys2.add(v.getVkey())));
        assertTrue(wkeys2.contains("sys.lastError"));
        assertTrue(wkeys2.contains("node.act.error"));
    }

    @Test
    void bizActionInvalidKeyMarksError() {
        //actionKey 无对应 handler：STATE=5
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(bizNode("act", "动作", "GHOST", Map.of()));
        addEdge(graph, "e1", "start", "act", "", "");
        prepareGraph(graph, "start");
        when(bizActionRegistry.get("GHOST")).thenReturn(null);

        assertEquals(FlowEngineResult.ERROR,
                runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
    }

    // ================= EVENT_TRIGGER 节点 =================

    /** 事件触发节点 */
    private FlowGraphNode eventNode(String id, NodeParas paras) {
        FlowGraphNode node = typedNode(id, FlowNodeType.EVENT_TRIGGER);
        node.setParas(paras);
        return node;
    }

    /** 图：start → ev → end */
    private FlowGraph eventGraph(NodeParas paras) {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", FlowNodeType.START));
        graph.putNode(eventNode("ev", paras));
        graph.putNode(typedNode("end", FlowNodeType.END));
        addEdge(graph, "e1", "start", "ev", "", "");
        addEdge(graph, "e2", "ev", "end", "", "");
        return graph;
    }

    /** 显式选中 SYSTEM.NOTIFY 的节点参数（事件不再默认；操作人默认 sys.currentOperator） */
    private NodeParas notifyParas() {
        NodeParas paras = new NodeParas();
        paras.setEventObject("SYSTEM");
        paras.setEventAction("NOTIFY");
        paras.setOperatorVar("{sys.currentOperator}");
        return paras;
    }

    /**
     * 注册类型转换测试用全参数事件（SKC_OBJ.ERROR；该身份全系统无他用，可重复注册替换）。
     */
    private static void registerTypedTestEvent() {
        Map<String, EventParamSpec> specs = new LinkedHashMap<>();
        specs.put("ai", new EventParamSpec("ai", "整数", F2EParamT.INT));
        specs.put("along", new EventParamSpec("along", "长整数", F2EParamT.LONG));
        specs.put("adec", new EventParamSpec("adec", "小数", F2EParamT.DECIMAL));
        specs.put("abool", new EventParamSpec("abool", "布尔", F2EParamT.BOOL));
        specs.put("atext", new EventParamSpec("atext", "文本", F2EParamT.TEXT));
        specs.put("adate", new EventParamSpec("adate", "日期时间", F2EParamT.DATETIME));
        EventDefinitionRegistry.register(new EventDefinition(
                new EventKey(F2EObjectT.SKC_OBJ, F2EActionT.ERROR),
                EventLevel.NORMAL, null, null, specs));
    }

    /** 绑定六个参数到 env 的 t.* 路径 */
    private static Map<String, String> typedParamMap() {
        Map<String, String> map = new HashMap<>();
        map.put("ai", "t.ai");
        map.put("along", "t.along");
        map.put("adec", "t.adec");
        map.put("abool", "t.abool");
        map.put("atext", "t.atext");
        map.put("adate", "t.adate");
        return map;
    }

    /** 对象ID模板渲染 + 自定义 env 装配（SKC_OBJ.ERROR 节点公共桩） */
    private void stubTypedEventEnv(Map<String, Object> t) {
        Map<String, Object> env = new HashMap<>();
        env.put("t", t);
        when(envBuilder.build(any(), any(), any())).thenReturn(env);
        when(titleRenderer.render(anyString(), any())).thenAnswer(inv ->
                "{t.id}".equals(inv.getArgument(0)) ? "obj1" : inv.getArgument(0));
    }

    /** 组装 SKC_OBJ.ERROR 节点参数 */
    private NodeParas typedEventParas() {
        NodeParas paras = new NodeParas();
        paras.setEventObject("SKC_OBJ");
        paras.setEventAction("ERROR");
        paras.setObjectIdTpl("{t.id}");
        paras.setEventParamMap(typedParamMap());
        return paras;
    }

    @Test
    void eventTriggerBlankEventAborts() {
        //事件不再默认：未选择事件即中止（不进入事件构造）
        prepareGraph(eventGraph(new NodeParas()), "start");

        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
        verify(recordDao).insert(argThat(r -> FlowRecordAction.ERROR.equals(r.getAction())
                && r.getComment() != null && r.getComment().contains("请选择事件")));
    }

    @Test
    void eventTriggerEmitsInFinishAndRecords() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.SYSTEM, INSTANCE_ID, F2EActionT.NOTIFY))
                    .thenReturn(b);
            //默认操作人经 {sys.currentOperator} 渲染为段驱动者（其余 null 模板渲染为 null）
            when(titleRenderer.render(any(), any())).thenAnswer(inv -> {
                Object t0 = inv.getArgument(0);
                return "{sys.currentOperator}".equals(t0 == null ? null : t0.toString())
                        ? "starter" : null;
            });
            prepareGraph(eventGraph(notifyParas()), "start");

            assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
            verify(b).emit();
            //默认操作人=当前办理人（经 sys.currentOperator 渲染）；未配置归属人不传
            verify(b).operatorLoginName("starter");
            verify(b, never()).objectOwner(anyString());
            //EVENT 留痕，comment=OBJECT.ACTION
            verify(recordDao).insert(argThat(r -> FlowRecordAction.EVENT.equals(r.getAction())
                    && "SYSTEM.NOTIFY".equals(r.getComment())));
        }
    }

    @Test
    void eventTriggerDebugDoesNotEmit() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            //DEBUG 同样构造 Builder，但不调用 emit
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.SYSTEM, INSTANCE_ID, F2EActionT.NOTIFY))
                    .thenReturn(b);
            prepareGraph(eventGraph(notifyParas()), "start");

            assertEquals(FlowEngineResult.COMPLETE, runMem("starter", "tester"));
            verify(b, never()).emit();
            //试运行 AUTO 留痕（非 EVENT）
            verify(recordDao).insert(argThat(r -> FlowRecordAction.AUTO.equals(r.getAction())
                    && r.getComment() != null && r.getComment().contains("试运行")));
        }
    }

    @Test
    void eventTriggerConvertsTypedValues() {
        registerTypedTestEvent();
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.SKC_OBJ, "obj1", F2EActionT.ERROR))
                    .thenReturn(b);
            Map<String, Object> t = new HashMap<>();
            t.put("id", "obj1");
            t.put("ai", 8);
            t.put("along", 9000000000L);
            t.put("adec", 1.5);
            t.put("abool", true);
            t.put("atext", "hello");
            t.put("adate", "20261007123045");
            stubTypedEventEnv(t);
            prepareGraph(eventGraph(typedEventParas()), "start");

            assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
            verify(b).number("ai", 8);
            verify(b).number("along", 9000000000L);
            verify(b).decimal("adec", 1.5);
            verify(b).bool("abool", true);
            verify(b).text("atext", "hello");
            verify(b).date("adate", "20261007123045");
        }
    }

    @Test
    void eventTriggerConvertsStringValues() {
        registerTypedTestEvent();
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.SKC_OBJ, "obj1", F2EActionT.ERROR))
                    .thenReturn(b);
            Map<String, Object> t = new HashMap<>();
            t.put("id", "obj1");
            t.put("ai", "8");
            t.put("along", "9000000000");
            t.put("adec", "1.5");
            t.put("abool", "true");
            t.put("atext", "hello");
            t.put("adate", "20261007123045");
            stubTypedEventEnv(t);
            prepareGraph(eventGraph(typedEventParas()), "start");

            assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
            verify(b).number("ai", 8);
            verify(b).number("along", 9000000000L);
            verify(b).decimal("adec", 1.5);
            verify(b).bool("abool", true);
            verify(b).text("atext", "hello");
            verify(b).date("adate", "20261007123045");
        }
    }

    @Test
    void eventTriggerConversionFailureAborts() {
        registerTypedTestEvent();
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.SKC_OBJ, "obj1", F2EActionT.ERROR))
                    .thenReturn(b);
            Map<String, Object> t = new HashMap<>();
            t.put("id", "obj1");
            t.put("ai", "abc");
            stubTypedEventEnv(t);
            prepareGraph(eventGraph(typedEventParas()), "start");

            assertEquals(FlowEngineResult.ERROR, runMem("starter"));
            verify(b, never()).emit();
            verify(instanceDao).markError(INSTANCE_ID);
            verify(recordDao).insert(argThat(r -> FlowRecordAction.ERROR.equals(r.getAction())
                    && r.getComment() != null && r.getComment().contains("ai")));
        }
    }

    @Test
    void eventTriggerResolvesConfiguredPeople() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.SYSTEM, INSTANCE_ID, F2EActionT.NOTIFY))
                    .thenReturn(b);
            NodeParas paras = notifyParas();
            paras.setOperatorVar("{u.manager}");
            paras.setObjectOwnerVar("{u.owner}");
            //render 统一 stub（覆盖 null 模板调用，避免 STRICT_STUBS 对同方法异参调用报 PotentialStubbingProblem）：
            //人员占位 → 登录名；其余（含 null）→ null 走缺省
            when(titleRenderer.render(any(), any())).thenAnswer(inv -> {
                Object tpl0 = inv.getArgument(0);
                String tpl = tpl0 == null ? null : tpl0.toString();
                return switch (tpl == null ? "" : tpl) {
                    case "{u.manager}" -> "u1";
                    case "{u.owner}" -> "u2";
                    default -> null;
                };
            });
            prepareGraph(eventGraph(paras), "start");

            assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
            verify(b).operatorLoginName("u1");
            verify(b).objectOwner("u2");
        }
    }

    @Test
    void eventTriggerFallsBackWhenPeopleVarsEmpty() {
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.SYSTEM, INSTANCE_ID, F2EActionT.NOTIFY))
                    .thenReturn(b);
            NodeParas paras = notifyParas();
            //模板占位未命中：titleRenderer 对未 stub 的模板返回 null → 空白按缺省
            paras.setOperatorVar("{u.missing}");
            paras.setObjectOwnerVar("{u.missingtoo}");
            prepareGraph(eventGraph(paras), "start");

            assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
            //人员模板渲染为空：操作人回退当前办理人；归属人不传
            verify(b).operatorLoginName("starter");
            verify(b, never()).objectOwner(anyString());
        }
    }

    // ===== TIMER 定时等待节点 =====

    /** start→timer(t1)→end 图，挂在 start 起步 */
    private void prepareTimerGraph(NodeParas timerParas) {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(timerNode("t1", timerParas));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "t1", null, null);
        addEdge(graph, "e2", "t1", "end", null, null);
        prepareGraph(graph, "start");
    }

    /** start→timer(t1)→end，另配 t1 的 error 失败边（e3 指向 end） */
    private void prepareTimerGraphWithErrorEdge(NodeParas timerParas) {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("start", org.farm2.flow.enums.FlowNodeType.START));
        graph.putNode(timerNode("t1", timerParas));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        addEdge(graph, "e1", "start", "t1", null, null);
        addEdge(graph, "e2", "t1", "end", null, null);
        addEdge(graph, "e3", "t1", "end", null, "error");
        prepareGraph(graph, "start");
    }

    private FlowGraphNode timerNode(String id, NodeParas paras) {
        FlowGraphNode node = typedNode(id, org.farm2.flow.enums.FlowNodeType.TIMER);
        node.setParas(paras);
        return node;
    }

    // ---- 四模式 paras 构造 ----
    private NodeParas timerDelayParas(String delayTpl, String unit) {
        NodeParas paras = new NodeParas();
        paras.setTimerMode("DELAY");
        paras.setDelayTpl(delayTpl);
        paras.setDelayUnit(unit);
        return paras;
    }
    private NodeParas timerDateTimeParas(String value) {
        NodeParas paras = new NodeParas();
        paras.setTimerMode("DATETIME");
        paras.setAtTimeTpl(value);
        return paras;
    }
    private NodeParas timerDailyParas(String hhmm) {
        NodeParas paras = new NodeParas();
        paras.setTimerMode("DAILY");
        paras.setDailyTime(hhmm);
        return paras;
    }
    private NodeParas timerTemplateParas(String tpl) {
        NodeParas paras = new NodeParas();
        paras.setTimerMode("TEMPLATE");
        paras.setTimeTemplate(tpl);
        return paras;
    }

    /** 捕获引擎插入的唯一 flow_timer 行 */
    private org.farm2.flow.domain.FlowTimer captureTimerRow() {
        ArgumentCaptor<org.farm2.flow.domain.FlowTimer> captor =
                ArgumentCaptor.forClass(org.farm2.flow.domain.FlowTimer.class);
        verify(flowTimerDao).insert(captor.capture());
        return captor.getValue();
    }

    @Test
    void timerDelaySuspendsAndRegisters() {
        when(titleRenderer.render(eq("10"), any())).thenReturn("10");
        prepareTimerGraph(timerDelayParas("10", "M"));

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));

        org.farm2.flow.domain.FlowTimer row = captureTimerRow();
        assertEquals("0", row.getState());
        assertEquals("t1", row.getNodeid());
        String expected = java.time.LocalDateTime.now().plusMinutes(10)
                .format(FlowTimerTriggerResolver.TIME14_FMT);
        long delta = Math.abs(java.time.Duration.between(
                java.time.LocalDateTime.parse(expected, FlowTimerTriggerResolver.TIME14_FMT),
                java.time.LocalDateTime.parse(row.getTrigertime(), FlowTimerTriggerResolver.TIME14_FMT))
                .getSeconds());
        assertTrue(delta <= 60);

        ArgumentCaptor<FlowRuntimeRecord> rc = ArgumentCaptor.forClass(FlowRuntimeRecord.class);
        verify(recordDao, atLeastOnce()).insert(rc.capture());
        FlowRuntimeRecord auto = rc.getAllValues().stream()
                .filter(r -> FlowRecordAction.AUTO.equals(r.getAction())).findFirst().orElseThrow();
        assertTrue(auto.getComment().contains("定时等待"));
        //挂起只排队不发事件，待办通知等"到期后到人工节点"才可能发生
        verify(flowEventPublisher, never()).todo(any(), any(), any(), any(), any());
    }

    @Test
    void timerDateTimeRegistersLiteralTime() {
        //DATETIME 不经过模板渲染：选择器值直接作为触发时间
        String t = "20261231235959";
        prepareTimerGraph(timerDateTimeParas(t));

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        org.farm2.flow.domain.FlowTimer row = captureTimerRow();
        assertEquals(t, row.getTrigertime());
        assertEquals("0", row.getState());
    }

    @Test
    void timerDateTimePastTimeStillSuspends() {
        //过去时间合法：行正常入 STATE=0——另发到期事件（见下两例），提交后立即认领，
        //事件路径失败时扫描器下一轮兜底
        String t = "20200101000000";
        prepareTimerGraph(timerDateTimeParas(t));

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        assertEquals(t, captureTimerRow().getTrigertime());
    }

    @Test
    void pastDateTimeTimerPublishesDueEventForImmediateClaim() {
        //触发时间已过：事务内发 FlowTimerDueEvent，提交后监听器立即认领，不干等60s扫描
        prepareTimerGraph(timerDateTimeParas("20200101000000"));
        org.mockito.Mockito.doAnswer(inv -> {
            inv.getArgument(0, org.farm2.flow.domain.FlowTimer.class).setId("tr1");
            return 1;
        }).when(flowTimerDao).insert(any());

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));

        ArgumentCaptor<Object> ec = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(ec.capture());
        assertTrue(ec.getValue() instanceof org.farm2.flow.timer.FlowTimerDueEvent);
        assertEquals("tr1",
                ((org.farm2.flow.timer.FlowTimerDueEvent) ec.getValue()).getTimerId());
    }

    @Test
    void futureDateTimeTimerDoesNotPublishDueEvent() {
        //未来时间不发事件：只等扫描器/到点行被捞
        prepareTimerGraph(timerDateTimeParas("20991231235959"));

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void timerDailySuspendsWithComputedNextTime() {
        //DAILY：每日时刻 09:00，触发时间按"下一次"计算（今天/明天）
        prepareTimerGraph(timerDailyParas("0900"));

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        java.time.LocalDateTime expected = java.time.LocalDateTime.now()
                .withHour(9).withMinute(0).withSecond(0).withNano(0);
        java.time.LocalDateTime exp = expected.isBefore(java.time.LocalDateTime.now())
                ? expected.plusDays(1) : expected;
        assertEquals(exp.format(FlowTimerTriggerResolver.TIME14_FMT),
                captureTimerRow().getTrigertime());
    }

    @Test
    void timerInvalidDelayAborts() {
        when(titleRenderer.render(eq("0"), any())).thenReturn("0");
        prepareTimerGraph(timerDelayParas("0", "M"));

        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(instanceDao).markError(INSTANCE_ID);
        verify(flowTimerDao, never()).insert(any());
    }

    @Test
    void timerBlankRenderedValueAborts() {
        when(titleRenderer.render(eq("{form.days}"), any())).thenReturn("");
        prepareTimerGraph(timerDelayParas("{form.days}", "D"));

        assertEquals(FlowEngineResult.ERROR, runMem("starter"));
        verify(flowTimerDao, never()).insert(any());
    }

    @Test
    void timerFailureRoutesThroughErrorEdge() {
        //有失败边：渲染失败沿 error 边继续到 END，实例正常办结、不中止、不入 timer 队列
        when(titleRenderer.render(eq("0"), any())).thenReturn("0");
        prepareTimerGraphWithErrorEdge(timerDelayParas("0", "M"));

        assertEquals(FlowEngineResult.COMPLETE, runMem("starter"));
        verify(instanceDao, never()).markError(any());
        verify(flowTimerDao, never()).insert(any());
        ArgumentCaptor<FlowRuntimeRecord> rc = ArgumentCaptor.forClass(FlowRuntimeRecord.class);
        verify(recordDao, atLeastOnce()).insert(rc.capture());
        FlowRuntimeRecord failRecord = rc.getAllValues().stream()
                .filter(r -> FlowRecordAction.AUTO.equals(r.getAction())
                        && r.getComment() != null && r.getComment().contains("定时等待失败"))
                .findFirst().orElseThrow();
        //留痕记进入 TIMER 的入边 e1（与 BIZ_ACTION 失败留痕同口径）
        assertEquals("e1", failRecord.getEdgeid());
    }

    //------------------------------------------------------------- 支路游标二分（M2-3）

    @Test
    void branchEnterMovesTokenCursorNotInstanceCursor() {
        //支路作业锚定 b1、携带支路身份 s1：选边到 b2 派单——
        //ENTER 只推进令牌游标，实例游标不动（实例冻结在 fork）
        FlowGraph graph = new FlowGraph("f");
        graph.putNode(userNode("b1", "支路一", null));
        graph.putNode(userNode("b2", "支路一审单", userParas("USER", List.of("u1"))));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "b1", "b2", "", ""));
        //实例游标冻结在 fork（不构造 fork 节点——支路推进不读它）
        prepareGraph(graph, "f");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1"),
                null, "starter", null, null)).thenReturn(List.of("u1"));

        assertEquals(FlowEngineResult.WAIT, runMemBranch("b1", "s1"));
        verify(parallelRuntime).enterBranch(INSTANCE_ID, "s1", "b2");
        verify(instanceDao, never()).updateCurrentNode(any(), any());
        verify(taskDao).insert(any(FlowRuntimeTask.class));
    }

    @Test
    void branchEnterInvalidTokenThrowsStaleLease() {
        //令牌已作废/到达（enterBranch 0 行）：guard 先于作业 CAS 抛 StaleLease，不派单
        FlowGraph graph = new FlowGraph("f");
        graph.putNode(userNode("b1", "支路一", null));
        graph.putNode(userNode("b2", "支路一审单", userParas("USER", List.of("u1"))));
        graph.addEdge(new org.farm2.flow.engine.model.FlowGraphEdge(
                "e1", "b1", "b2", "", ""));
        prepareGraph(graph, "f");
        //有人路径（ENTER 先于派单）：enterBranch 0 行即在 ENTER 抛 StaleLease
        when(assigneeResolver.resolve(any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of("u1"));
        when(parallelRuntime.enterBranch(
                any(), any(), any())).thenReturn(0);

        org.junit.jupiter.api.Assertions.assertThrows(StaleLeaseException.class,
                () -> runMemBranch("b1", "s1"));
        verify(taskDao, never()).insert(any(FlowRuntimeTask.class));
        verify(segmentJobDao, never()).enterStep(
                any(), any(), any(), any(), any(), any(), anyInt(), any());
    }

    //------------------------------------------------------------- fork 激活（M2-4）

    /** f 上挂两条实线 + 登记并行块（块目标 join）；不构造支路节点——激活不解析目标 */
    private ParallelBlock forkGraph(FlowGraph graph,
                                    FlowGraphEdge s1, FlowGraphEdge s2,
                                    String joinId) {
        graph.addEdge(s1);
        graph.addEdge(s2);
        ParallelBlock block = new ParallelBlock("f", joinId, List.of(s1, s2),
                Set.of(s1.getTarget(), s2.getTarget()),
                java.util.Map.of(s1.getId(), Set.of(s1.getTarget()),
                        s2.getId(), Set.of(s2.getTarget())));
        graph.putParallelBlock(block);
        return block;
    }

    @SuppressWarnings("unchecked")
    private List<FlowGraphEdge> activateHitsCaptor() {
        org.mockito.ArgumentCaptor<List<FlowGraphEdge>> captor =
                org.mockito.ArgumentCaptor.forClass(List.class);
        verify(parallelRuntime).activateFork(eq(instance),
                org.mockito.ArgumentMatchers.any(ParallelBlock.class),
                captor.capture(), org.mockito.ArgumentMatchers.any(FlowSegmentJob.class));
        return captor.getValue();
    }

    @Test
    void forkUnconditionalSolidHitsActivates() {
        //两条无条件实线：全部命中 → 激活；主作业 done、无派单、实例游标不动
        FlowGraph graph = new FlowGraph("start");
        forkGraph(graph,
                new FlowGraphEdge("s1", "f", "b1", "", "", true),
                new FlowGraphEdge("s2", "f", "b2", "", "", true),
                "j");
        prepareGraph(graph, "f");

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        assertEquals(List.of("s1", "s2"),
                activateHitsCaptor().stream().map(FlowGraphEdge::getId).toList());
        verify(segmentJobDao).done(eq("MEM"), any(), any(), eq("MEM-TOKEN"));
        verify(taskDao, never()).insert(any(FlowRuntimeTask.class));
        verify(instanceDao, never()).updateCurrentNode(any(), any());
    }

    @Test
    void forkOneConditionalHitActivatesSingleBranch() {
        //s1 条件成立、s2 不成立：≥1 实线命中即并行（单支路），无虚线；hits=[s1]
        FlowGraph graph = new FlowGraph("start");
        forkGraph(graph,
                new FlowGraphEdge("s1", "f", "b1", "form.x=='1'", "", true),
                new FlowGraphEdge("s2", "f", "b2", "form.x=='2'", "", true),
                "j");
        prepareGraph(graph, "f");
        when(conditionEvaluator.evaluate(eq("form.x=='1'"), any())).thenReturn(true);

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        assertEquals(List.of("s1"),
                activateHitsCaptor().stream().map(FlowGraphEdge::getId).toList());
        verify(taskDao, never()).insert(any(FlowRuntimeTask.class));
    }

    @Test
    void forkZeroSolidHitsFallsToDashedEdge() {
        //两条实线条件均不成立 + 无条件虚线 f→b3：退虚线选路，正常派单 b3，不激活
        FlowGraph graph = new FlowGraph("start");
        forkGraph(graph,
                new FlowGraphEdge("s1", "f", "b1", "form.x=='1'", "", true),
                new FlowGraphEdge("s2", "f", "b2", "form.x=='2'", "", true),
                "j");
        graph.addEdge(new FlowGraphEdge("d", "f", "b3", "", ""));
        graph.putNode(userNode("b3", "兜底审批", userParas("USER", List.of("u1"))));
        prepareGraph(graph, "f");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1"),
                null, "starter", null, null)).thenReturn(List.of("u1"));

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        verify(parallelRuntime, never()).activateFork(
                any(), any(), org.mockito.ArgumentMatchers.anyList(), any());
        verify(taskDao).insert(any(FlowRuntimeTask.class));
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "b3");
    }

    @Test
    void singleSolidEdgeNodeIsNotForkAndRoutesNormally() {
        //f 仅一条无条件实线（Analyzer 不登记块——fork 需实线≥2）：
        //命中也必须按普通单选边走（派单 b1），不得走激活 → 触发"未登记并行块"致命。
        FlowGraph graph = new FlowGraph("start");
        graph.addEdge(new FlowGraphEdge("s1", "f", "b1", "", "", true));
        graph.putNode(userNode("b1", "审批", userParas("USER", List.of("u1"))));
        prepareGraph(graph, "f");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1"),
                null, "starter", null, null)).thenReturn(List.of("u1"));

        assertEquals(FlowEngineResult.WAIT, runMem("starter"));
        verify(parallelRuntime, never()).activateFork(
                any(), any(), org.mockito.ArgumentMatchers.anyList(), any());
        verify(taskDao).insert(any(FlowRuntimeTask.class));
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "b1");
    }

    @Test
    void forkBranchJobExecutesAnchorNodeNotRoutesFromIt() {
        //FORK 支路作业锚点=支路首节点（激活时尚未执行）：首轮必须【执行】该节点——
        //修复前沿用"从锚点选路"惯例会静默跳过它：支路首节点 TIMER 不挂 timer 行、
        //不等待直奔 join，表现为"该支路没走流程就结束了"
        FlowGraph graph = new FlowGraph("start");
        FlowGraphNode t1 = typedNode("t1", org.farm2.flow.enums.FlowNodeType.TIMER);
        t1.setParas(timerDelayParas("10", "M"));
        graph.putNode(t1);
        graph.addEdge(new FlowGraphEdge("s1", "f", "t1", "", "", true));//fork 实线
        graph.addEdge(new FlowGraphEdge("m1", "t1", "j", "", "", true));//支路末段实线
        prepareGraph(graph, "f");
        when(titleRenderer.render(eq("10"), any())).thenReturn("10");
        stubBranchBlock("s1", "j");

        FlowSegmentJob job = new FlowSegmentJob();
        job.setId("MEMFORK");
        job.setInstanceid(instance.getId());
        job.setState("1");
        job.setStepno(0);
        job.setForwardedge("NONE");
        job.setAttemptnode(null);
        job.setBranchedge("s1");
        job.setTriggertype(FlowParallelRuntime.TRIGGER_FORK);
        job.setBoundarynode("t1");
        job.setOperatorkey("starter");
        job.setWorkertoken("MEM-TOKEN");
        when(instanceDao.findById(INSTANCE_ID)).thenReturn(instance);

        assertEquals(FlowEngineResult.WAIT, engine.runSegment(job));
        //支路首节点（TIMER）真的执行了：挂起定时行带支路身份；未直奔 join
        ArgumentCaptor<org.farm2.flow.domain.FlowTimer> tc =
                ArgumentCaptor.forClass(org.farm2.flow.domain.FlowTimer.class);
        verify(flowTimerDao).insert(tc.capture());
        assertEquals("s1", tc.getValue().getBranchedge());
        assertEquals("t1", tc.getValue().getNodeid());
        verify(parallelRuntime, never()).arriveAtJoin(any(), any(), any());
        //支路游标推进到 t1
        verify(parallelRuntime).enterBranch(INSTANCE_ID, "s1", "t1");
    }

    //------------------------------------------------------------- arriveAtJoin + JOIN 作业（M2-5）

    /** 支路块（joinId）；blockOfEdge 桩让 runLoop/runSegment 能定位块 */
    private ParallelBlock stubBranchBlock(String branchedge, String joinId) {
        ParallelBlock block = new ParallelBlock("f", joinId, List.of(),
                Set.of(), java.util.Map.of());
        when(parallelRuntime.blockOfEdge(any(), eq(branchedge))).thenReturn(block);
        return block;
    }

    @Test
    void branchMidArriveNotLastDoneAndWait() {
        //b1 → j：到达 join 非最后（runtime 返回 false）；支路作业 done、WAIT、无派单
        FlowGraph graph = new FlowGraph("start");
        graph.addEdge(new FlowGraphEdge("e1", "b1", "j", "", ""));
        prepareGraph(graph, "b1");
        stubBranchBlock("s1", "j");
        //parallelRuntime.arriveAtJoin 默认 false=非最后

        assertEquals(FlowEngineResult.WAIT, runMemBranch("b1", "s1"));
        verify(segmentJobDao).done(eq("MEMBR"), any(), any(), eq("MEM-TOKEN"));
        verify(parallelRuntime).arriveAtJoin(eq(instance),
                org.mockito.ArgumentMatchers.any(ParallelBlock.class),
                org.mockito.ArgumentMatchers.any(FlowSegmentJob.class));
        verify(taskDao, never()).insert(any(FlowRuntimeTask.class));
        verify(instanceDao, never()).updateCurrentNode(any(), any());
    }

    @Test
    void branchMidArriveLastDoneAndWait() {
        //最后到达（runtime 返回 true，JOIN 作业由 runtime 在同事务入队）：引擎侧同样 done+WAIT
        FlowGraph graph = new FlowGraph("start");
        graph.addEdge(new FlowGraphEdge("e1", "b1", "j", "", ""));
        prepareGraph(graph, "b1");
        stubBranchBlock("s1", "j");
        when(parallelRuntime.arriveAtJoin(any(), any(), any())).thenReturn(true);

        assertEquals(FlowEngineResult.WAIT, runMemBranch("b1", "s1"));
        verify(segmentJobDao).done(any(), any(), any(), any());
    }

    @Test
    void zeroLengthBranchArrivesAtJoinWithoutSelectingEdge() {
        //锚点即 join：runSegment 首轮直达 arriveAtJoin（不进 runLoop、不选边、不派单）
        FlowGraph graph = new FlowGraph("start");
        prepareGraph(graph, "f");
        stubBranchBlock("s1", "j");

        assertEquals(FlowEngineResult.WAIT, runMemBranch("j", "s1"));
        verify(parallelRuntime).arriveAtJoin(any(),
                org.mockito.ArgumentMatchers.any(ParallelBlock.class), any());
        verify(taskDao, never()).insert(any(FlowRuntimeTask.class));
    }

    @Test
    void joinJobEndNodeCompletesInstance() {
        //JOIN 作业首轮执行 join=END：同事务办结 COMPLETE
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("j", org.farm2.flow.enums.FlowNodeType.END));
        prepareGraph(graph, "f");

        assertEquals(FlowEngineResult.COMPLETE, runMemJoin("j"));
        verify(instanceDao).complete(eq(INSTANCE_ID), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void joinJobUserFormAssignsMainTodo() {
        //join=USER_FORM：主干派单（游标先落 join），WAIT
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("j", "汇合审批", userParas("USER", List.of("u1"))));
        prepareGraph(graph, "f");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1"),
                null, "starter", null, null)).thenReturn(List.of("u1"));

        assertEquals(FlowEngineResult.WAIT, runMemJoin("j"));
        verify(taskDao).insert(any(FlowRuntimeTask.class));
        verify(instanceDao).updateCurrentNode(INSTANCE_ID, "j");
    }

    @Test
    void joinJobAutoNodeThenRoutesToEnd() {
        //join=VAR_SET 零规则：执行后从 join 选虚线到 END，同段办结
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(typedNode("j", org.farm2.flow.enums.FlowNodeType.VAR_SET));
        graph.putNode(typedNode("end", org.farm2.flow.enums.FlowNodeType.END));
        graph.addEdge(new FlowGraphEdge("e1", "j", "end", "", ""));
        prepareGraph(graph, "f");

        assertEquals(FlowEngineResult.COMPLETE, runMemJoin("j"));
        verify(instanceDao).complete(eq(INSTANCE_ID), org.mockito.ArgumentMatchers.any());
    }

    //------------------------------------------------------------- 支路身份贯通（M3-1）

    @Test
    void branchJobTaskCarriesBranchedge() {
        //支路作业 b1→b2（USER_FORM u1）：派单任务继承支路身份 s1
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(userNode("b2", "支路审批", userParas("USER", List.of("u1"))));
        graph.addEdge(new FlowGraphEdge("e1", "b1", "b2", "", ""));
        prepareGraph(graph, "f");
        when(assigneeResolver.resolve(FlowAssigneeRule.USER, List.of("u1"),
                null, "starter", null, null)).thenReturn(List.of("u1"));

        assertEquals(FlowEngineResult.WAIT, runMemBranch("b1", "s1"));
        ArgumentCaptor<FlowRuntimeTask> captor = ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskDao).insert(captor.capture());
        assertEquals("s1", captor.getValue().getBranchedge());
    }

    @Test
    void branchJobTimerCarriesBranchedge() {
        //支路作业 b1→t1（TIMER）：挂起定时行继承支路身份 s1
        FlowGraph graph = new FlowGraph("start");
        FlowGraphNode t1 = typedNode("t1", org.farm2.flow.enums.FlowNodeType.TIMER);
        t1.setParas(timerDelayParas("10", "M"));
        graph.putNode(t1);
        graph.addEdge(new FlowGraphEdge("e1", "b1", "t1", "", ""));
        prepareGraph(graph, "f");
        when(titleRenderer.render(eq("10"), any())).thenReturn("10");

        assertEquals(FlowEngineResult.WAIT, runMemBranch("b1", "s1"));
        ArgumentCaptor<org.farm2.flow.domain.FlowTimer> captor =
                ArgumentCaptor.forClass(org.farm2.flow.domain.FlowTimer.class);
        verify(flowTimerDao).insert(captor.capture());
        assertEquals("s1", captor.getValue().getBranchedge());
    }
}
