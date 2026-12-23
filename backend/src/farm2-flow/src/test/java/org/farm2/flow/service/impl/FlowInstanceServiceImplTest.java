package org.farm2.flow.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.auth.dao.UserRoleDao;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowRecordDao;
import org.farm2.flow.dao.FlowVariableDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowAiSnapshot;
import org.farm2.flow.domain.FlowBranchToken;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.flow.engine.FlowAttachmentService;
import org.farm2.flow.engine.FlowContextVariableFactory;
import org.farm2.flow.engine.FlowDetailSpecFactory;
import org.farm2.flow.engine.FlowEngine;
import org.farm2.flow.engine.FlowEnvBuilder;
import org.farm2.flow.engine.FlowFormValidator;
import org.farm2.flow.engine.FlowGraphLoader;
import org.farm2.flow.engine.FlowTitleRenderer;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.flow.enums.FlowRecordAction;
import org.farm2.flow.enums.FlowVersionState;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.face.FlowAssigneeFace;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.form.service.FormVersionServiceInter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowInstanceServiceImpl.start：发起范围三分支、未发布/校验失败拦截、happy path。
 */
@ExtendWith(MockitoExtension.class)
class FlowInstanceServiceImplTest {

    @Mock private FlowDefineDao defineDao;
    @Mock private org.farm2.flow.service.FlowBiztypeServiceInter flowBiztypeService;
    @Mock private FlowVersionDao versionDao;
    @Mock private FlowGraphLoader graphLoader;
    @Mock private FlowFormValidator formValidator;
    @Mock private org.farm2.flow.engine.FlowConditionEvaluator conditionEvaluator;
    @Mock private FlowContextVariableFactory variableFactory;
    @Mock private FlowDetailSpecFactory detailSpecFactory;
    @Mock private FlowEnvBuilder envBuilder;
    @Mock private FlowTitleRenderer titleRenderer;
    @Mock private FlowEngine engine;
    @Mock private FlowInstanceDao instanceDao;
    @Mock private FlowVariableDao variableDao;
    @Mock private FlowRecordDao recordDao;
    @Mock private org.farm2.flow.dao.FlowAiSnapshotDao aiSnapshotDao;
    @Mock private org.farm2.flow.dao.FlowTaskDao taskDao;
    @Mock private org.farm2.luser.dao.LocalUserDao localUserDao;
    @Mock private UserRoleDao userRoleDao;
    @Mock private FormVersionServiceInter formVersionService;
    @Mock private org.farm2.flow.engine.FlowAssigneeResolver assigneeResolver;
    @Mock private org.farm2.flow.dao.FlowNodeDao flowNodeDao;
    @Mock private org.farm2.flow.dao.FlowTaskWarnDao flowTaskWarnDao;
    @Mock private org.farm2.flow.dao.FlowCategoryDao flowCategoryDao;
    @Mock private org.farm2.flow.service.FlowNodeServiceInter flowNodeService;
    @Mock private org.farm2.flow.service.FlowInlineFormServiceInter inlineFormService;
    /** parseScopeKeys 需真实 JSON 解析，不用 mock */
    private final ObjectMapper objectMapper = new ObjectMapper();
    @Mock private FlowAttachmentService attachmentService;
    @Mock private FlowAssigneeFace assigneeFace;
    @Mock private org.farm2.flow.face.FlowUserDetailFace userDetailFace;
    @Mock private org.farm2.flow.service.FlowSegmentServiceInter segmentService;
    @Mock private org.farm2.flow.dao.FlowSegmentJobDao segmentJobDao;
    @Mock private org.farm2.flow.dao.FlowBranchDao branchDao;
    @Mock private org.farm2.flow.dao.FlowMiBatchDao flowMiBatchDao;
    @Mock private org.farm2.flow.dao.FlowTimerDao flowTimerDao;
    @Mock private org.farm2.flow.event.FlowEventPublisher flowEventPublisher;
    @InjectMocks private FlowInstanceServiceImpl service;

    private FarmUserContext user;
    private FlowDefine define;
    private FlowVersion version;
    private FlowGraph graph;
    private FormTreeDto tree;

    @BeforeEach
    void setUp() {
        user = new FarmUserContext();
        user.setLoginname("u1");
        user.setName("张三");
        FarmUserContextLoader.put(user);

        define = new FlowDefine();
        define.setId("def1");
        define.setName("请假流程");
        define.setFlowkey("FLOW_LEAVE");
        define.setScopetype("0");

        version = new FlowVersion();
        version.setId("ver1");
        version.setDefineid("def1");

        graph = new FlowGraph("start");
        FlowGraphNode startNode = new FlowGraphNode();
        startNode.setId("start");
        startNode.setType("START");
        NodeParas startParas = new NodeParas();
        startParas.setFormDefineId("fd1");
        startParas.setFormKey("FLOW_LEAVE_START");
        startNode.setParas(startParas);
        graph.putNode(startNode);

        tree = new FormTreeDto();
        tree.setGroups(List.of());

        //AI 快照轻量查询默认空（timeline 关联）
        lenient().when(aiSnapshotDao.findMetaByInstanceOrderCTime(any()))
                .thenReturn(List.of());
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void stubHappyPath() {
        when(versionDao.findByDefineidAndState("def1", "1")).thenReturn(List.of(version));
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(tree);
        when(formValidator.validate(any(), any(), anyBoolean())).thenReturn(List.of());
        when(variableFactory.create(any(), anyString(), any(), any())).thenReturn(List.of());
        when(detailSpecFactory.create(any())).thenReturn(List.of());
        when(envBuilder.build(any(), any(), any())).thenReturn(new java.util.HashMap<>());
        when(titleRenderer.render(any(), any())).thenReturn(null);

        FlowRuntimeInstance finalRow = new FlowRuntimeInstance();
        finalRow.setId("ins1");
        finalRow.setState("1");
        finalRow.setTitle("请假流程");
        when(instanceDao.findById(any())).thenReturn(finalRow);
    }

    @Test
    void startHappyPathAdvancesEngine() {
        when(defineDao.findByKey("FLOW_LEAVE")).thenReturn(define);
        stubHappyPath();

        var dto = new org.farm2.flow.dto.FlowStartDto();
        dto.setFlowkey("FLOW_LEAVE");
        dto.setFormData(new java.util.HashMap<>());

        var summary = service.start(dto);
        assertEquals("1", summary.getState());
        verify(variableDao).upsert(anyString(), any());
        //异步入队（worker 后台推进）；触发=START、操作人 u1、无预置边
        verify(segmentService).enqueue(anyString(),
                org.mockito.ArgumentMatchers.eq("START"), anyString(),
                org.mockito.ArgumentMatchers.eq("u1"), any(),
                org.mockito.ArgumentMatchers.eq("NONE"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void startInjectsStarterUserAndStartDateSysVars() {
        //sys 变量注入口径：U 型发起人（业务动作 U 型参数直绑）+ 8 位发起日期（yyyyMMdd 场景直绑）
        when(defineDao.findByKey("FLOW_LEAVE")).thenReturn(define);
        stubHappyPath();
        var dto = new org.farm2.flow.dto.FlowStartDto();
        dto.setFlowkey("FLOW_LEAVE");
        dto.setFormData(new HashMap<>());

        service.start(dto);

        org.mockito.ArgumentCaptor<List<FlowRuntimeVariable>> captor =
                org.mockito.ArgumentCaptor.forClass(List.class);
        verify(variableDao).upsert(anyString(), captor.capture());
        Map<String, FlowRuntimeVariable> byKey = new HashMap<>();
        for (FlowRuntimeVariable v : captor.getValue()) {
            byKey.put(v.getVkey(), v);
        }
        //U 型发起人与 starterKey 同值不同型
        assertEquals("u1", byKey.get("sys.starter").getVvalue());
        assertEquals("U", byKey.get("sys.starter").getVtype());
        //发起日期 8 位；发起时间保持 14 位不变
        assertTrue(byKey.get("sys.startDate").getVvalue().matches("^\\d{8}$"));
        assertEquals("S", byKey.get("sys.startDate").getVtype());
        assertEquals(14, byKey.get("sys.startTime").getVvalue().length());
    }

    @Test
    void defineMissingThrows() {
        when(defineDao.findByKey("NOPE")).thenReturn(null);
        var dto = new org.farm2.flow.dto.FlowStartDto();
        dto.setFlowkey("NOPE");
        assertThrows(RuntimeException.class, () -> service.start(dto));
        verify(segmentService, never()).enqueue(any(), any(), any(), any(), any(), any());
    }

    @Test
    void scopeRoleDeniedAndAllowed() {
        define.setScopetype("1");
        define.setScopekeys("[\"r1\"]");
        when(defineDao.findByKey("FLOW_LEAVE")).thenReturn(define);
        when(userRoleDao.findRoleKeyidsByUserKey("u1")).thenReturn(List.of());

        var dto = new org.farm2.flow.dto.FlowStartDto();
        dto.setFlowkey("FLOW_LEAVE");
        assertThrows(RuntimeException.class, () -> service.start(dto));

        //角色命中 → 继续 happy path
        when(userRoleDao.findRoleKeyidsByUserKey("u1")).thenReturn(List.of("r1"));
        stubHappyPath();
        assertEquals("1", service.start(dto).getState());
    }

    @Test
    void scopePositionDeniedAndFaceMissing() {
        define.setScopetype("2");
        define.setScopekeys("[\"p1\"]");
        when(defineDao.findByKey("FLOW_LEAVE")).thenReturn(define);
        when(assigneeFace.userHoldsPosition("u1", "p1")).thenReturn(false);

        var dto = new org.farm2.flow.dto.FlowStartDto();
        dto.setFlowkey("FLOW_LEAVE");
        assertThrows(RuntimeException.class, () -> service.start(dto));
        verify(assigneeFace).userHoldsPosition("u1", "p1");
    }

    @Test
    void startTestAdvancesFromStartNodeWithTestRunner() {
        FlowVersion snapshot = new FlowVersion();
        snapshot.setId("snap1");
        snapshot.setDefineid("def1");
        snapshot.setState(org.farm2.flow.enums.FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(defineDao.findById("def1")).thenReturn(define);
        when(graphLoader.load(snapshot)).thenReturn(graph);
        //试运行写变量取启动表单草稿（不查发布）
        when(formVersionService.getDraft("fd1")).thenReturn(tree);
        when(variableFactory.create(any(), anyString(), any(), any())).thenReturn(List.of());
        FlowRuntimeInstance finalRow = new FlowRuntimeInstance();
        finalRow.setId("ins1");
        finalRow.setState("1");
        when(instanceDao.findById(any())).thenReturn(finalRow);

        assertEquals("1", service.startTest("snap1", new java.util.HashMap<>()).getState());
        //关键回归：试运行启动表单不走发布
        verify(formVersionService, never()).getPublished(any());
        //回归：启动表单附件同样注册归属 DEBUG 实例（试运行中可预览）
        verify(attachmentService).register(any(), any(), anyString());

        //回归：段起点必须是 START 节点（boundary="start"；null 会让段因无出线直接判异常）
        verify(segmentService).enqueue(anyString(),
                org.mockito.ArgumentMatchers.eq("START"),
                org.mockito.ArgumentMatchers.eq("start"),
                org.mockito.ArgumentMatchers.eq("u1"), any(),
                org.mockito.ArgumentMatchers.eq("NONE"));
    }

    @Test
    void startTestInvalidSnapshotThrows() {
        when(versionDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class,
                () -> service.startTest("gone", new java.util.HashMap<>()));
        verify(segmentService, never()).enqueue(any(), any(), any(), any(), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void testStatusTrailFollowsVisitOrder() {
        //图：start → user1（当前待办在此）
        FlowGraphNode userNode = new FlowGraphNode();
        userNode.setId("user1");
        userNode.setType("USER_FORM");
        userNode.setTitle("审核");
        graph.putNode(userNode);

        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setCurrentnodeid("user1");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);

        FlowVersion snapshot = new FlowVersion();
        snapshot.setId("snap1");
        snapshot.setDefineid("def1");
        snapshot.setState(org.farm2.flow.enums.FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);

        //留痕：START(to=start) → SUBMIT(from=start, to=user1)
        org.farm2.flow.domain.FlowRuntimeRecord recStart =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        recStart.setAction(org.farm2.flow.enums.FlowRecordAction.START);
        recStart.setTonodeid("start");
        org.farm2.flow.domain.FlowRuntimeRecord recSubmit =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        recSubmit.setAction(org.farm2.flow.enums.FlowRecordAction.SUBMIT);
        recSubmit.setFromnodeid("start");
        recSubmit.setTonodeid("user1");
        recSubmit.setEdgeid("eIn");//过边留痕：实际进入 user1 的连线
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of(recStart, recSubmit));

        org.farm2.flow.domain.FlowRuntimeTask task =
                new org.farm2.flow.domain.FlowRuntimeTask();
        task.setId("t1");
        task.setNodeid("user1");
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of(task));
        //变量索引（user1 无 PARAS，attachAssignees 提前返回空，不触发 resolver）
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of());

        Map<String, Object> status = service.getTestStatus("ins1");

        @SuppressWarnings("unchecked")
        List<org.farm2.flow.domain.FlowRuntimeTask> tasks =
                (List<org.farm2.flow.domain.FlowRuntimeTask>) status.get("currentTasks");
        assertEquals("t1", tasks.get(0).getId());
        //实际过边 id 透出（前端据此精确高亮）
        assertEquals(List.of("eIn"), status.get("pathEdges"));
        //trail 严格按到达顺序：start → user1；user1 为当前待办（active）
        List<Map<String, Object>> trail = (List<Map<String, Object>>) status.get("trail");
        assertEquals(2, trail.size());
        assertEquals("start", trail.get(0).get("id"));
        assertEquals("done", trail.get(0).get("state"));
        assertEquals("user1", trail.get(1).get("id"));
        assertEquals("active", trail.get(1).get("state"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testStatusSkippedNodeShowsDoneNotActive() {
        //图：start → skipped(无人执行被跳过) → user2(当前待办)；跳过/待办节点无 PARAS，不触发 resolver
        FlowGraphNode skippedNode = new FlowGraphNode();
        skippedNode.setId("skipped");
        skippedNode.setType("USER_FORM");
        skippedNode.setTitle("原负责人审批");
        graph.putNode(skippedNode);
        FlowGraphNode user2Node = new FlowGraphNode();
        user2Node.setId("user2");
        user2Node.setType("USER_FORM");
        user2Node.setTitle("下一审批");
        graph.putNode(user2Node);

        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setCurrentnodeid("user2");//跳过后最终停在 user2
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snapshot = new FlowVersion();
        snapshot.setId("snap1");
        snapshot.setState(FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);

        //routeNoAssignee 的两条 AUTO 留痕：start→skipped、skipped→user2（无 SUBMIT）
        org.farm2.flow.domain.FlowRuntimeRecord recStart =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        recStart.setAction(FlowRecordAction.START);
        recStart.setTonodeid("start");
        org.farm2.flow.domain.FlowRuntimeRecord auto1 =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        auto1.setAction(FlowRecordAction.AUTO);
        auto1.setFromnodeid("start");
        auto1.setTonodeid("skipped");
        org.farm2.flow.domain.FlowRuntimeRecord auto2 =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        auto2.setAction(FlowRecordAction.AUTO);
        auto2.setFromnodeid("skipped");
        auto2.setTonodeid("user2");
        when(recordDao.findByInstanceOrderCTime("ins1"))
                .thenReturn(List.of(recStart, auto1, auto2));

        org.farm2.flow.domain.FlowRuntimeTask task =
                new org.farm2.flow.domain.FlowRuntimeTask();
        task.setId("t2");
        task.setNodeid("user2");
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of(task));
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of());

        Map<String, Object> status = service.getTestStatus("ins1");

        //被跳过节点=done（不再是 active）；当前 user2=active
        Map<String, String> stateById = new java.util.HashMap<>();
        for (Map<String, Object> n : (List<Map<String, Object>>) status.get("nodes")) {
            stateById.put((String) n.get("id"), (String) n.get("state"));
        }
        assertEquals("done", stateById.get("skipped"));
        assertEquals("active", stateById.get("user2"));
        //轨迹顺序：start → skipped → user2，状态 done/done/active
        List<Map<String, Object>> trail = (List<Map<String, Object>>) status.get("trail");
        assertEquals(List.of("start", "skipped", "user2"),
                trail.stream().map(t -> t.get("id")).toList());
        assertEquals(List.of("done", "done", "active"),
                trail.stream().map(t -> t.get("state")).toList());
    }

    @Test
    @SuppressWarnings("unchecked")
    void testStatusUserNodeIncludesAssignees() {
        //人工节点配 MANAGER 规则 + 基准人员变量：节点状态须带出解析出的执行人
        NodeParas paras = new NodeParas();
        paras.setAssigneeRule("MANAGER");
        paras.setAnchorUserVar("FLOW_START.emp");
        FlowGraphNode userNode = new FlowGraphNode();
        userNode.setId("n1");
        userNode.setType("USER_FORM");
        userNode.setTitle("上级审批");
        userNode.setParas(paras);
        FlowGraph g = new FlowGraph("start");
        g.putNode(userNode);

        FlowRuntimeInstance ins = new FlowRuntimeInstance();
        ins.setId("ins1");
        ins.setState("1");
        ins.setCurrentnodeid("n1");
        ins.setVersionid("snap1");
        ins.setStarterkey("starter");
        when(instanceDao.findById("ins1")).thenReturn(ins);
        FlowVersion snap = new FlowVersion();
        snap.setId("snap1");
        snap.setState(FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snap);
        when(graphLoader.load(snap)).thenReturn(g);
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of());
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of());
        //基准人员变量当前值=emp1；resolver 解析出其上级 boss1
        org.farm2.flow.domain.FlowRuntimeVariable empVar = new FlowRuntimeVariable();
        empVar.setVkey("FLOW_START.emp");
        empVar.setVtype("U");
        empVar.setVvalue("emp1");
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of(empVar));
        org.mockito.ArgumentCaptor<String> anchorCaptor =
                org.mockito.ArgumentCaptor.forClass(String.class);
        when(assigneeResolver.resolve(any(), any(), any(), any(),
                anchorCaptor.capture(), any())).thenReturn(List.of("boss1"));
        //执行人姓名翻译：boss1 → 王老板
        when(localUserDao.queryData(any(org.farm2.tools.db.DataQuery.class))).thenReturn(
                new org.farm2.tools.db.DataResult(
                        List.of(Map.of("LOGINNAME", "boss1", "NAME", "王老板")), 1));

        Map<String, Object> status = service.getTestStatus("ins1");
        Map<String, Object> n1State = ((List<Map<String, Object>>) status.get("nodes")).stream()
                .filter(n -> "n1".equals(n.get("id"))).findFirst().orElseThrow();
        //基准人员变量值正确传入；节点带出执行人并翻译为姓名
        assertEquals("emp1", anchorCaptor.getValue());
        assertEquals(List.of("王老板"), n1State.get("assignees"));
    }

    @Test
    void testVariablesOnlyForDebugInstance() {
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setDebug("0");//正式实例 → 拒查
        when(instanceDao.findById("ins1")).thenReturn(row);
        assertThrows(RuntimeException.class, () -> service.getTestVariables("ins1"));

        row.setDebug("1");
        org.farm2.flow.domain.FlowRuntimeVariable v1 =
                new org.farm2.flow.domain.FlowRuntimeVariable();
        v1.setVkey("sys.starterName");
        v1.setVtype("S");
        v1.setVvalue("张三");
        org.farm2.flow.domain.FlowRuntimeVariable v2 =
                new org.farm2.flow.domain.FlowRuntimeVariable();
        v2.setVkey("days");
        v2.setVtype("N");
        v2.setVvalue("3");
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of(v1, v2));

        List<Map<String, Object>> vars = service.getTestVariables("ins1");
        //按 key 排序（days < sys.starterName），字段齐全
        assertEquals(2, vars.size());
        assertEquals("days", vars.get(0).get("vkey"));
        assertEquals("N", vars.get(0).get("vtype"));
        assertEquals("3", vars.get(0).get("vvalue"));
        assertEquals("sys.starterName", vars.get(1).get("vkey"));
    }

    @Test
    void decideTestActionRejectsUnknownOutcome() {
        //outcome 白名单：null/错别字直接拒（否则 null NPE、未知值被静默当 PASS）
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setDebug("1");
        row.setState("1");
        when(instanceDao.findById("ins1")).thenReturn(row);

        for (String bad : new String[] { null, "SUCESS", "ok" }) {
            org.farm2.flow.dto.TestActionDecisionDto dto =
                    new org.farm2.flow.dto.TestActionDecisionDto();
            dto.setInstanceId("ins1");
            dto.setOutcome(bad);
            RuntimeException ex = assertThrows(RuntimeException.class,
                    () -> service.decideTestAction(dto));
            assertTrue(ex.getMessage().contains("未知的决策结果"));
        }
        //非法输入一律不到引擎、不入队
        verify(engine, never()).applyTestDecision(any(), any(), anyString(), any());
        verify(segmentService, never()).enqueue(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void testStatusAwaitingActionHiddenForNonDebugInstance() {
        //正式实例（DEBUG=0）即使卡在 BIZ_ACTION 节点也不透出待决动作（决策接口本就拒非 DEBUG）
        FlowGraphNode bizNode = new FlowGraphNode();
        bizNode.setId("act");
        bizNode.setType("BIZ_ACTION");
        bizNode.setTitle("调岗");
        graph.putNode(bizNode);

        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setDebug("0");//正式实例
        row.setState("1");
        row.setCurrentnodeid("act");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snapshot = new FlowVersion();
        snapshot.setId("snap1");
        snapshot.setState(FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of());
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of());
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of());

        Map<String, Object> status = service.getTestStatus("ins1");
        assertEquals(null, status.get("awaitingAction"));
    }

    @Test
    void testStatusAwaitingHiddenWhileSegmentJobActive() {
        //决策后新入的 TESTACTION 作业活动(STATE=0)、游标仍短暂停在动作节点：
        //processing=true，必须隐藏 awaitingAction（否则面板误判终态、提前停轮询）
        FlowGraphNode bizNode = new FlowGraphNode();
        bizNode.setId("act");
        bizNode.setType("BIZ_ACTION");
        bizNode.setTitle("调岗");
        graph.putNode(bizNode);

        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setDebug("1");
        row.setState("1");
        row.setCurrentnodeid("act");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snapshot = new FlowVersion();
        snapshot.setId("snap1");
        snapshot.setState(FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of());
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of());
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of());
        FlowSegmentJob activeJob = new FlowSegmentJob();
        activeJob.setState("0");
        when(segmentJobDao.findLatestByInstance("ins1")).thenReturn(activeJob);
        //processing 新口径：活跃作业计数
        when(segmentJobDao.countActiveByInstance("ins1")).thenReturn(1);

        Map<String, Object> status = service.getTestStatus("ins1");
        assertEquals(new java.util.ArrayList<>(), status.get("awaitingActions"));
        assertEquals(true, status.get("processing"));
    }

    @Test
    void stopInstanceCancelsRunningAndVoidsTasks() {
        //运行中实例停止：cancel + 待办整实例作废 + CANCEL 留痕（操作人=当前管理员）
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setFlowkey("FLOW_X");
        row.setTitle("测试实例");
        row.setStarterkey("u9");
        when(instanceDao.findById("ins1")).thenReturn(row);
        when(instanceDao.cancel("ins1")).thenReturn(true);

        service.stopInstance("ins1");

        verify(instanceDao).cancel("ins1");
        verify(branchDao).voidByInstance("ins1");
        verify(taskDao).voidAllByInstance("ins1");
        verify(segmentJobDao).markFailedByInstance(eq("ins1"), any());
        verify(flowTimerDao).cancelByInstance("ins1");
        verify(flowEventPublisher).stopped(row);
        org.mockito.ArgumentCaptor<org.farm2.flow.domain.FlowRuntimeRecord> rc =
                org.mockito.ArgumentCaptor.forClass(org.farm2.flow.domain.FlowRuntimeRecord.class);
        verify(recordDao).insert(rc.capture());
        assertEquals(FlowRecordAction.CANCEL, rc.getValue().getAction());
        assertEquals("u1", rc.getValue().getOperatorkey());
    }

    @Test
    void stopInstanceRejectsNonRunning() {
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("2");//已办结
        when(instanceDao.findById("ins1")).thenReturn(row);

        assertThrows(RuntimeException.class, () -> service.stopInstance("ins1"));
        verify(instanceDao, never()).cancel(any());
        verify(taskDao, never()).voidAllByInstance(any());
    }

    @Test
    void stopInstanceLockOrderTimerInstanceBranchTaskJob() {
        //锁序固化（v0.10.0 死锁回归）：timer→instance→branch(token)→task→job 全序——
        //支路办理同样 token 先于 task，两边同序消除 AB-BA
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setStarterkey("u9");
        when(instanceDao.findById("ins1")).thenReturn(row);
        when(instanceDao.cancel("ins1")).thenReturn(true);

        service.stopInstance("ins1");

        var io = org.mockito.Mockito.inOrder(
                flowTimerDao, instanceDao, branchDao, taskDao, segmentJobDao);
        io.verify(flowTimerDao).cancelByInstance("ins1");
        io.verify(instanceDao).cancel("ins1");
        io.verify(branchDao).voidByInstance("ins1");
        io.verify(taskDao).voidAllByInstance("ins1");
        io.verify(segmentJobDao).markFailedByInstance(eq("ins1"), any());
    }

    @Test
    void concurrentStopCallsProduceConsistentOutcome() throws Exception {
        //两个线程同时停止（mock 调用内用闭锁制造真实交错）：验证调用链并发安全——
        //无异常抛出、两线程都看到完整处置（各交互总共发生 2 次）。
        //说明：mock 无 DB 行锁，真实数据库死锁的防御靠上面的锁序固化 + 集成期手工验证。
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setStarterkey("u9");
        var ready = new java.util.concurrent.CountDownLatch(2);
        var go = new java.util.concurrent.CountDownLatch(1);
        when(instanceDao.findById("ins1")).thenReturn(row);
        when(instanceDao.cancel("ins1")).thenReturn(true);

        List<Thread> threads = new ArrayList<>();
        List<Throwable> errors = java.util.Collections.synchronizedList(new ArrayList<>());
        for (int i = 0; i < 2; i++) {
            Thread t = new Thread(() -> {
                FarmUserContext c = new FarmUserContext();
                c.setLoginname("u1");
                FarmUserContextLoader.put(c);
                try {
                    ready.countDown();
                    ready.await();
                    go.await();//两线程同时放行，制造真实交错
                    service.stopInstance("ins1");
                } catch (Throwable e) {
                    errors.add(e);
                }
            });
            threads.add(t);
            t.start();
        }
        ready.await();
        go.countDown();
        for (Thread t : threads) {
            t.join(5000);
            assertFalse(t.isAlive(), "停止线程未结束（可能死锁）");
        }
        assertEquals(List.of(), errors);
        verify(branchDao, org.mockito.Mockito.times(2)).voidByInstance("ins1");
        verify(taskDao, org.mockito.Mockito.times(2)).voidAllByInstance("ins1");
    }

    //------------------------------------------------------------- F2 支路身份反查（M4-3）

    @Test
    void decideTestActionReversesBranchTokenAndEnqueuesBranchJob() {
        //dto.nodeid=支路节点：findActiveByNode 反查 token，恢复作业锚定节点、携带支路身份
        FlowGraphNode bizNode = new FlowGraphNode();
        bizNode.setId("act");
        bizNode.setType("BIZ_ACTION");
        graph.putNode(bizNode);
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setDebug("1");
        row.setState("1");
        //实例游标冻结在 fork（不是 act）——验证不再依赖游标定位
        row.setCurrentnodeid("fork");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowBranchToken token = new FlowBranchToken();
        token.setEdgeid("s7");
        when(branchDao.findActiveByNode("ins1", "act")).thenReturn(token);
        when(engine.applyTestDecision(eq(row), any(), eq("u1"), eq("act")))
                .thenReturn("NONE");

        var dto = new org.farm2.flow.dto.TestActionDecisionDto();
        dto.setInstanceId("ins1");
        dto.setNodeid("act");
        dto.setOutcome("PASS");
        service.decideTestAction(dto);

        //入队：boundary=act、branchedge=s7（不是 NONE）
        verify(segmentService).enqueue("ins1", "TESTACTION", "act",
                "u1", "张三", "NONE", "s7");
    }

    @Test
    void testStatusMultipleBranchesYieldsTwoAwaitingActions() {
        //两条支路各停在 BIZ_ACTION 节点：awaitingActions 各一项（节点无待办、无活动作业）
        FlowGraphNode act1 = new FlowGraphNode();
        act1.setId("act1");
        act1.setType("BIZ_ACTION");
        FlowGraphNode act2 = new FlowGraphNode();
        act2.setId("act2");
        act2.setType("BIZ_ACTION");
        graph.putNode(act1);
        graph.putNode(act2);
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setDebug("1");
        row.setState("1");
        row.setCurrentnodeid("fork");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snapshot = new FlowVersion();
        snapshot.setState(FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of());
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of());
        when(segmentJobDao.countActiveByInstance("ins1")).thenReturn(0);
        FlowBranchToken t1 = new FlowBranchToken();
        t1.setCurrentnodeid("act1");
        FlowBranchToken t2 = new FlowBranchToken();
        t2.setCurrentnodeid("act2");
        when(branchDao.findActiveByInstance("ins1")).thenReturn(List.of(t1, t2));

        Map<String, Object> status = service.getTestStatus("ins1");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> actions =
                (List<Map<String, Object>>) status.get("awaitingActions");
        assertEquals(2, actions.size());
        assertEquals(Set.of("act1", "act2"),
                actions.stream().map(a -> a.get("nodeId")).collect(java.util.stream.Collectors.toSet()));
    }

    @Test
    void deleteInstanceRejectsRunning() {
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        when(instanceDao.findById("ins1")).thenReturn(row);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.deleteInstance("ins1"));
        assertTrue(ex.getMessage().contains("请先停止"));
        verify(taskDao, never()).deleteByInstance(any());
    }

    //------------------------------------------------------------- 多支路着色/PARALLELCOUNT（M4-4）

    @SuppressWarnings("unchecked")
    private Map<String, Object> nodeState(Map<String, Object> status, String nodeId) {
        return ((List<Map<String, Object>>) status.get("nodes")).stream()
                .filter(n -> nodeId.equals(n.get("id"))).findFirst().orElseThrow();
    }

    @Test
    void branchAutoNodeShowsRunningFromTokenCursor() {
        //支路停在 BIZ_ACTION 自动节点、作业活跃：节点 running——
        //实例游标冻结 fork（不匹配），靠 branchCursorIds 命中
        FlowGraphNode act = new FlowGraphNode();
        act.setId("act");
        act.setType("BIZ_ACTION");
        graph.putNode(act);
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setCurrentnodeid("fork");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snapshot = new FlowVersion();
        snapshot.setState(FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of());
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of());
        when(segmentJobDao.countActiveByInstance("ins1")).thenReturn(1);
        FlowBranchToken token = new FlowBranchToken();
        token.setCurrentnodeid("act");
        when(branchDao.findActiveByInstance("ins1")).thenReturn(List.of(token));

        Map<String, Object> status = service.getTestStatus("ins1");

        assertEquals("running", nodeState(status, "act").get("state"));
        assertTrue((Boolean) status.get("processing"));
    }

    @Test
    void submittedBranchNodeStaysGreenWhileCompletionJobProcessing() {
        //回归竞态（联调：办完支路任务后画布"有时两个都蓝"）：b1 已办理，它的 COMPLETE
        //推进作业此刻正在执行（processing=true）、token 游标还停在 b1（arriveAtJoin
        //不推进游标）——修复前 running 判定先于 submittedNodes，b1 误显 running(蓝)；
        //修复后 submittedNodes 优先 → done(绿)；b2 仍待办 → active(蓝)
        FlowGraphNode b1 = new FlowGraphNode();
        b1.setId("b1");
        b1.setType("USER_FORM");
        FlowGraphNode b2 = new FlowGraphNode();
        b2.setId("b2");
        b2.setType("USER_FORM");
        graph.putNode(b1);
        graph.putNode(b2);
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setCurrentnodeid("fork");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snapshot = new FlowVersion();
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);
        org.farm2.flow.domain.FlowRuntimeRecord submit =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        submit.setAction(FlowRecordAction.SUBMIT);
        submit.setFromnodeid("b1");
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of(submit));
        org.farm2.flow.domain.FlowRuntimeTask todo =
                new org.farm2.flow.domain.FlowRuntimeTask();
        todo.setNodeid("b2");
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of(todo));
        when(segmentJobDao.countActiveByInstance("ins1")).thenReturn(1);
        FlowBranchToken token = new FlowBranchToken();
        token.setCurrentnodeid("b1");
        when(branchDao.findActiveByInstance("ins1")).thenReturn(List.of(token));

        Map<String, Object> status = service.getTestStatus("ins1");

        assertEquals("done", nodeState(status, "b1").get("state"));
        assertEquals("active", nodeState(status, "b2").get("state"));
    }

    @Test
    void resubmittedBranchNodeWithNewTodoShowsActiveNotDone() {
        //回归（联调：退回重走第二轮两个支路节点都显绿）：b1 第一轮已办理（SUBMIT 留痕），
        //fork 再激活后 b1 有【新待办】——修复前 submittedNodes 先命中 → done(绿)；
        //修复后待办最优先 → active(橙)
        FlowGraphNode b1 = new FlowGraphNode();
        b1.setId("b1");
        b1.setType("USER_FORM");
        graph.putNode(b1);
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setCurrentnodeid("fork");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snapshot = new FlowVersion();
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);
        org.farm2.flow.domain.FlowRuntimeRecord submit =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        submit.setAction(FlowRecordAction.SUBMIT);
        submit.setFromnodeid("b1");
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of(submit));
        org.farm2.flow.domain.FlowRuntimeTask todo =
                new org.farm2.flow.domain.FlowRuntimeTask();
        todo.setNodeid("b1");
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of(todo));
        when(segmentJobDao.countActiveByInstance("ins1")).thenReturn(0);
        when(branchDao.findActiveByInstance("ins1")).thenReturn(List.of());

        Map<String, Object> status = service.getTestStatus("ins1");

        assertEquals("active", nodeState(status, "b1").get("state"));
    }

    @Test
    void todoBranchNodeStaysOrangeWhileSiblingJobProcessing() {
        //回归（联调：办完一个支路任务后另一个待办变蓝、应保持橙）：b2 有待办，
        //它自己的 token 游标停在 b2；此刻兄弟支路 b1 的 COMPLETE 推进作业正在执行
        //（processing=true）——修复前 processing 的 running 先命中 → b2 蓝；
        //修复后待办优先 → active(橙)
        FlowGraphNode b1 = new FlowGraphNode();
        b1.setId("b1");
        b1.setType("USER_FORM");
        FlowGraphNode b2 = new FlowGraphNode();
        b2.setId("b2");
        b2.setType("USER_FORM");
        graph.putNode(b1);
        graph.putNode(b2);
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setCurrentnodeid("fork");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snapshot = new FlowVersion();
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);
        org.farm2.flow.domain.FlowRuntimeRecord submit =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        submit.setAction(FlowRecordAction.SUBMIT);
        submit.setFromnodeid("b1");
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of(submit));
        org.farm2.flow.domain.FlowRuntimeTask todo =
                new org.farm2.flow.domain.FlowRuntimeTask();
        todo.setNodeid("b2");
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of(todo));
        when(segmentJobDao.countActiveByInstance("ins1")).thenReturn(1);
        FlowBranchToken tokenB1 = new FlowBranchToken();
        tokenB1.setCurrentnodeid("b1");
        FlowBranchToken tokenB2 = new FlowBranchToken();
        tokenB2.setCurrentnodeid("b2");
        when(branchDao.findActiveByInstance("ins1"))
                .thenReturn(List.of(tokenB1, tokenB2));

        Map<String, Object> status = service.getTestStatus("ins1");

        assertEquals("done", nodeState(status, "b1").get("state"));
        assertEquals("active", nodeState(status, "b2").get("state"));
    }

    @Test
    void branchTimerNodeShowsWaitingFromActiveTimerRow() {
        //支路停在 TIMER、无活跃作业、STATE=0 timer 行存在：waiting（不靠实例游标）
        FlowGraphNode t = new FlowGraphNode();
        t.setId("t");
        t.setType("TIMER");
        graph.putNode(t);
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setCurrentnodeid("fork");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snapshot = new FlowVersion();
        snapshot.setState(FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of());
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of());
        when(segmentJobDao.countActiveByInstance("ins1")).thenReturn(0);
        when(branchDao.findActiveByInstance("ins1")).thenReturn(List.of());
        org.farm2.flow.domain.FlowTimer timer =
                new org.farm2.flow.domain.FlowTimer();
        timer.setNodeid("t");
        when(flowTimerDao.findActiveListByInstance("ins1")).thenReturn(List.of(timer));

        Map<String, Object> status = service.getTestStatus("ins1");

        assertEquals("waiting", nodeState(status, "t").get("state"));
    }

    @Test
    void queryAdminEnrichesParallelCount() {
        //列表行按活跃 token 计数：2 个 token → PARALLELCOUNT=2；无 token → 0
        Map<String, Object> r1 = new HashMap<>();
        r1.put("ID", "ins1");
        Map<String, Object> r2 = new HashMap<>();
        r2.put("ID", "ins2");
        DataResult queryResult = new DataResult(List.of(r1, r2), 2);
        when(instanceDao.queryData(any())).thenReturn(queryResult);
        FlowBranchToken t1 = new FlowBranchToken();
        t1.setInstanceid("ins1");
        FlowBranchToken t2 = new FlowBranchToken();
        t2.setInstanceid("ins1");
        when(branchDao.findActiveByInstances(any())).thenReturn(List.of(t1, t2));
        //行无 STARTERKEY：STARTERNAME 装饰不触发（姓名加载跳过）

        service.queryAdmin(DataQuery.getInstance(), null, null);

        assertEquals(2, r1.get("PARALLELCOUNT"));
        assertEquals(0, r2.get("PARALLELCOUNT"));
    }

    @Test
    void deleteInstanceRemovesFourTablesForTerminal() {
        //终态（STATE=4 取消）可删：任务/变量/留痕/实例 4 表按序物理删
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("4");
        when(instanceDao.findById("ins1")).thenReturn(row);

        service.deleteInstance("ins1");

        verify(taskDao).deleteByInstance("ins1");
        verify(branchDao).deleteByInstance("ins1");//令牌级联
        verify(variableDao).deleteByInstance("ins1");
        verify(recordDao).deleteByInstance("ins1");
        verify(flowTimerDao).deleteByInstance("ins1");
        verify(instanceDao).deleteById("ins1");
    }

    @Test
    void cleanupTestDeletesDebugInstancesAndBranchTokens() {
        //试运行清理：调试实例整组物理删，支路令牌随之级联
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setFlowkey("FLOW_X");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snapVersion = new FlowVersion();
        snapVersion.setId("snap1");
        snapVersion.setDefineid("def1");
        when(versionDao.findById("snap1")).thenReturn(snapVersion);
        FlowRuntimeInstance debug = new FlowRuntimeInstance();
        debug.setId("ins1");
        when(instanceDao.findDebugByFlowkey("FLOW_X")).thenReturn(List.of(debug));
        FlowVersion snap = new FlowVersion();
        snap.setId("snap1");
        when(versionDao.findByDefineidAndState("def1", FlowVersionState.TEST))
                .thenReturn(List.of(snap));

        service.cleanupTest("ins1");

        //回归：物理删除 DEBUG 实例前先注销附件归属，不遗留绑定与持久附件
        verify(attachmentService).releaseByInstance("ins1");
        verify(branchDao).deleteByInstance("ins1");
        verify(flowNodeDao).deleteByVersionid("snap1");
        verify(versionDao).deleteById("snap1");
    }

    @Test
    void clearDebugInstancesCascadesForFlowDelete() {
        //流程定义删除级联入口：该流程全部 DEBUG 实例整组物理删（附件/任务/令牌/作业等）
        FlowRuntimeInstance debug = new FlowRuntimeInstance();
        debug.setId("ins9");
        when(instanceDao.findDebugByFlowkey("FLOW_X")).thenReturn(List.of(debug));

        service.clearDebugInstances("FLOW_X");

        verify(attachmentService).releaseByInstance("ins9");
        verify(flowTimerDao).cancelByInstance("ins9");
        verify(instanceDao).cancel("ins9");
        verify(taskDao).deleteByInstance("ins9");
        verify(branchDao).deleteByInstance("ins9");
        verify(segmentJobDao).deleteByInstance("ins9");
        verify(instanceDao).deleteById("ins9");
    }

    @Test
    void queryAdminExcludesDebugInstances() {
        //管理列表强制排除 DEBUG 试运行实例（与 getMine 同口径，但不绑发起人）
        when(instanceDao.queryData(any())).thenReturn(
                new org.farm2.tools.db.DataResult(List.of(), 0));
        org.farm2.tools.db.DataQuery query = org.farm2.tools.db.DataQuery.getInstance();
        service.queryAdmin(query, null, null);
        assertTrue(query.getRules().stream().anyMatch(
                r -> r.toString().contains("DEBUG") && r.toString().contains("!=")));
        verify(instanceDao).queryData(query);
    }

    @Test
    void queryAdminStateFilterAddsStateRule() {
        //状态开关：传 "1" 追加 STATE=1 规则（仅运行中）；空白=全部状态，不追加
        when(instanceDao.queryData(any())).thenReturn(
                new org.farm2.tools.db.DataResult(List.of(), 0));

        org.farm2.tools.db.DataQuery running = org.farm2.tools.db.DataQuery.getInstance();
        service.queryAdmin(running, null, "1");
        assertTrue(running.getRules().stream().anyMatch(
                r -> r.toString().contains("key='STATE'")));

        org.farm2.tools.db.DataQuery all = org.farm2.tools.db.DataQuery.getInstance();
        service.queryAdmin(all, null, "  ");
        assertTrue(all.getRules().stream().noneMatch(
                r -> r.toString().contains("key='STATE'")));
    }

    @Test
    void getUserDetailDelegatesToFace() {
        //登录态详情：委托聚合 face；空白入参直接返回 null
        org.farm2.flow.dto.FlowUserDetailDto dto = new org.farm2.flow.dto.FlowUserDetailDto();
        when(userDetailFace.load("huangys")).thenReturn(dto);

        assertSame(dto, service.getUserDetail(" huangys "));
        assertEquals(null, service.getUserDetail("  "));
    }

    @Test
    void loadRefNamesResolvesUsersAndPositions() {
        //人员批量 + 岗位 face 解析：返回 {users,positions}；解析不到的键不放入
        when(localUserDao.queryData(any())).thenReturn(
                new org.farm2.tools.db.DataResult(List.of(
                        Map.of("LOGINNAME", "huangys", "NAME", "黄药师")), 1));
        when(assigneeFace.getPositionNameByCode("POS_LEAD")).thenReturn("后端组长");
        when(assigneeFace.getPositionNameByCode("GHOST")).thenReturn(null);

        Map<String, Object> result = service.loadRefNames(
                List.of("huangys"), List.of("POS_LEAD", "GHOST"));

        @SuppressWarnings("unchecked")
        Map<String, String> users = (Map<String, String>) result.get("users");
        @SuppressWarnings("unchecked")
        Map<String, String> positions = (Map<String, String>) result.get("positions");
        assertEquals("黄药师", users.get("huangys"));
        assertEquals("后端组长", positions.get("POS_LEAD"));
        assertTrue(!positions.containsKey("GHOST"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchStopSkipsNonRunningAndReports() {
        //批量停止：运行中的停掉、非运行中的跳过并记录原因（不整体失败）
        FlowRuntimeInstance running = new FlowRuntimeInstance();
        running.setId("ins1");
        running.setState("1");
        running.setFlowkey("FLOW_X");
        running.setTitle("在途实例");
        running.setStarterkey("u9");
        FlowRuntimeInstance done = new FlowRuntimeInstance();
        done.setId("ins2");
        done.setState("2");
        when(instanceDao.findById("ins1")).thenReturn(running);
        when(instanceDao.findById("ins2")).thenReturn(done);
        when(instanceDao.cancel("ins1")).thenReturn(true);

        Map<String, Object> result = service.batchStop(List.of("ins1", "ins2"));

        assertEquals(1, result.get("success"));
        List<Map<String, String>> skipped = (List<Map<String, String>>) result.get("skipped");
        assertEquals(1, skipped.size());
        assertEquals("ins2", skipped.get(0).get("id"));
        assertTrue(skipped.get(0).get("reason").contains("不在运行中"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchDeleteSkipsRunningAndReports() {
        //批量删除：终态删除、运行中跳过（维持"先停止再删"约束）
        FlowRuntimeInstance running = new FlowRuntimeInstance();
        running.setId("ins1");
        running.setState("1");
        FlowRuntimeInstance canceled = new FlowRuntimeInstance();
        canceled.setId("ins2");
        canceled.setState("4");
        when(instanceDao.findById("ins1")).thenReturn(running);
        when(instanceDao.findById("ins2")).thenReturn(canceled);

        Map<String, Object> result = service.batchDelete(List.of("ins1", "ins2"));

        assertEquals(1, result.get("success"));
        List<Map<String, String>> skipped = (List<Map<String, String>>) result.get("skipped");
        assertEquals(1, skipped.size());
        assertEquals("ins1", skipped.get(0).get("id"));
        assertTrue(skipped.get(0).get("reason").contains("请先停止"));
        verify(taskDao).deleteByInstance("ins2");
        verify(instanceDao).deleteById("ins2");
    }

    @Test
    void queryAdminCategoryFilterExpandsDescendants() {
        //分类过滤：按所选分类 TREECODE 前缀收齐子孙分类 → 流程 FLOWKEY 集合 → WhereIn 过滤
        org.farm2.flow.domain.FlowCategory cat = new org.farm2.flow.domain.FlowCategory();
        cat.setId("cat1");
        cat.setTreecode("T001");
        when(flowCategoryDao.findById("cat1")).thenReturn(cat);
        when(flowCategoryDao.queryData(any())).thenReturn(
                new org.farm2.tools.db.DataResult(List.of(
                        Map.of("ID", "cat1"), Map.of("ID", "cat2")), 2));
        FlowDefine define = new FlowDefine();
        define.setFlowkey("FLOW_A");
        when(defineDao.queryData(any())).thenReturn(
                new org.farm2.tools.db.DataResult(List.of(
                        Map.of("FLOWKEY", "FLOW_A")), 1));
        when(instanceDao.queryData(any())).thenReturn(
                new org.farm2.tools.db.DataResult(List.of(), 0));

        org.farm2.tools.db.DataQuery query = org.farm2.tools.db.DataQuery.getInstance();
        service.queryAdmin(query, "cat1", null);

        //DEBUG 排除 + FLOWKEY 过滤两条规则
        assertEquals(2, query.getRules().size());
        verify(defineDao).queryData(any());
        verify(instanceDao).queryData(query);
    }

    @Test
    void queryAdminPortalTypeTranslatesToFlowkeySet() {
        //门户预选：PORTALTYPES 含 onboard 的定义进 WhereIn，未打标/打其他类型的排除
        when(flowBiztypeService.enabledKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        when(defineDao.queryData(any())).thenReturn(
                new org.farm2.tools.db.DataResult(List.of(
                        Map.of("FLOWKEY", "FLOW_ON", "STATE", "1", "PORTALTYPES", "onboard"),
                        Map.of("FLOWKEY", "FLOW_MULTI", "STATE", "1", "PORTALTYPES", "onboard,regular"),
                        Map.of("FLOWKEY", "FLOW_LEAVE", "STATE", "1", "PORTALTYPES", "leave")), 3));
        when(instanceDao.queryData(any())).thenReturn(
                new org.farm2.tools.db.DataResult(List.of(), 0));

        org.farm2.tools.db.DataQuery query = org.farm2.tools.db.DataQuery.getInstance();
        service.queryAdmin(query, null, "1", "onboard");

        org.farm2.tools.db.commons.QueryRule inRule = query.getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.WhereInRule)
                .findFirst().orElseThrow();
        //实际传入 WhereIn 的 FLOWKEY 集合=onboard/多标签两个
        assertEquals(java.util.Set.of("FLOW_ON", "FLOW_MULTI"),
                new java.util.HashSet<>(inRule.getSafeValues().values()));
    }

    @Test
    void queryAdminPortalTypeRejectsIllegalValue() {
        //不存在或已禁用的分组：预选=发起入口，不放行
        when(flowBiztypeService.enabledKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> service.queryAdmin(org.farm2.tools.db.DataQuery.getInstance(), null, null, "nope"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchStopSkipsDebugInstances() {
        //批量两段式预检：DEBUG 试运行实例跳过（设计器试运行独立收口），不进入执行阶段
        FlowRuntimeInstance debugRow = new FlowRuntimeInstance();
        debugRow.setId("ins1");
        debugRow.setState("1");
        debugRow.setDebug("1");
        when(instanceDao.findById("ins1")).thenReturn(debugRow);

        Map<String, Object> result = service.batchStop(List.of("ins1"));

        assertEquals(0, result.get("success"));
        List<Map<String, String>> skipped = (List<Map<String, String>>) result.get("skipped");
        assertEquals(1, skipped.size());
        assertTrue(skipped.get(0).get("reason").contains("试运行实例"));
        verify(instanceDao, never()).cancel(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void testStatusOnlyMarksReachedEndDone() {
        //图：start → user1；两个 END（end1/end2），实际办结在 end1
        FlowGraphNode userNode = new FlowGraphNode();
        userNode.setId("user1");
        userNode.setType("USER_FORM");
        userNode.setTitle("审核");
        graph.putNode(userNode);
        for (String endId : new String[] { "end1", "end2" }) {
            FlowGraphNode endNode = new FlowGraphNode();
            endNode.setId(endId);
            endNode.setType("END");
            endNode.setTitle(endId);
            graph.putNode(endNode);
        }

        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("2");//已完成
        row.setCurrentnodeid(null);
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);

        FlowVersion snapshot = new FlowVersion();
        snapshot.setId("snap1");
        snapshot.setDefineid("def1");
        snapshot.setState(org.farm2.flow.enums.FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snapshot);
        when(graphLoader.load(snapshot)).thenReturn(graph);

        org.farm2.flow.domain.FlowRuntimeRecord recStart =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        recStart.setAction(org.farm2.flow.enums.FlowRecordAction.START);
        recStart.setTonodeid("start");
        org.farm2.flow.domain.FlowRuntimeRecord recSubmit =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        recSubmit.setAction(org.farm2.flow.enums.FlowRecordAction.SUBMIT);
        recSubmit.setFromnodeid("user1");//真实语义：SUBMIT 在办理完成时写，from=被办理节点
        org.farm2.flow.domain.FlowRuntimeRecord recComplete =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        recComplete.setAction(org.farm2.flow.enums.FlowRecordAction.COMPLETE);
        recComplete.setFromnodeid("user1");
        recComplete.setTonodeid("end1");
        when(recordDao.findByInstanceOrderCTime("ins1"))
                .thenReturn(List.of(recStart, recSubmit, recComplete));
        when(taskDao.findTodoByInstance(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(List.of());
        //变量索引（user1 无 PARAS，attachAssignees 提前返回空）
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of());

        Map<String, Object> status = service.getTestStatus("ins1");

        //canvas 全量：仅到达的 end1 为 done，未走的 end2 保持 pending
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) status.get("nodes");
        Map<String, String> nodeStates = new java.util.HashMap<>();
        for (Map<String, Object> n : nodes) {
            nodeStates.put(String.valueOf(n.get("id")), String.valueOf(n.get("state")));
        }
        assertEquals("done", nodeStates.get("end1"));
        assertEquals("pending", nodeStates.get("end2"));
        assertEquals("done", nodeStates.get("user1"));
        //trail 只含真实经过的 start→user1→end1（不含 end2）
        List<Map<String, Object>> trail = (List<Map<String, Object>>) status.get("trail");
        assertEquals(3, trail.size());
        assertEquals("end1", trail.get(2).get("id"));
    }

    @Test
    void unpublishedFlowThrows() {
        when(defineDao.findByKey("FLOW_LEAVE")).thenReturn(define);
        when(versionDao.findByDefineidAndState("def1", "1")).thenReturn(List.of());

        var dto = new org.farm2.flow.dto.FlowStartDto();
        dto.setFlowkey("FLOW_LEAVE");
        assertThrows(RuntimeException.class, () -> service.start(dto));
        verify(segmentService, never()).enqueue(any(), any(), any(), any(), any(), any());
    }

    /** 最小合法画布：START → END（结构校验真实执行） */
    private static org.farm2.flow.dto.FlowDraftDto draftWith(String flowjson) {
        var draft = new org.farm2.flow.dto.FlowDraftDto();
        draft.setFlowjson(flowjson);
        draft.setNodes(List.of());
        return draft;
    }

    private static final String START_END_JSON = """
            {"nodes":[
              {"id":"start","type":"START"},
              {"id":"end","type":"END"}],
             "edges":[
              {"id":"e1","source":"start","target":"end"}]}
            """;

    @Test
    void prepareTestUsesDraftFormWithoutPublish() {
        define.setState("1");
        when(defineDao.findById("def1")).thenReturn(define);
        //清场两个查询返回空
        when(instanceDao.findDebugByFlowkey("FLOW_LEAVE")).thenReturn(List.of());
        when(versionDao.findByDefineidAndState("def1",
                org.farm2.flow.enums.FlowVersionState.TEST)).thenReturn(List.of());
        when(graphLoader.load(any())).thenReturn(graph);
        //草稿树含 1 个字段：试运行取草稿即可，不要求发布
        var draftTree = new FormTreeDto();
        var group = new FormGroupNodeDto();
        group.setFields(List.of(new FormFieldNodeDto()));
        draftTree.setGroups(List.of(group));
        when(formVersionService.getDraft("fd1")).thenReturn(draftTree);

        Map<String, Object> result = service.prepareTest("def1", draftWith(START_END_JSON));

        assertSame(draftTree, result.get("form"));
        assertTrue(result.containsKey("snapshotId"));
        //关键回归：试运行不查发布表单
        verify(formVersionService, never()).getPublished(any());
    }

    @Test
    void prepareTestEmptyDraftFormAllowed() {
        define.setState("1");
        when(defineDao.findById("def1")).thenReturn(define);
        when(instanceDao.findDebugByFlowkey("FLOW_LEAVE")).thenReturn(List.of());
        when(versionDao.findByDefineidAndState("def1",
                org.farm2.flow.enums.FlowVersionState.TEST)).thenReturn(List.of());
        when(graphLoader.load(any())).thenReturn(graph);
        //空启动表单（无字段）合法：零字段试运行也能直接发起，仅点按钮
        when(formVersionService.getDraft("fd1")).thenReturn(tree);

        Map<String, Object> result = service.prepareTest("def1", draftWith(START_END_JSON));

        assertSame(tree, result.get("form"));
        assertTrue(result.containsKey("snapshotId"));
    }

    @Test
    void validationFailureThrows() {
        when(defineDao.findByKey("FLOW_LEAVE")).thenReturn(define);
        when(versionDao.findByDefineidAndState("def1", "1")).thenReturn(List.of(version));
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(tree);
        when(formValidator.validate(any(), any(), anyBoolean()))
                .thenReturn(List.of("「事由」不能为空"));

        var dto = new org.farm2.flow.dto.FlowStartDto();
        dto.setFlowkey("FLOW_LEAVE");
        //用户输入校验失败=业务异常（FarmAppException），不应被全局处理器当服务端错误发 ERROR 事件
        FarmAppException ex = assertThrows(FarmAppException.class, () -> service.start(dto));
        assertTrue(ex.getMessage().contains("「事由」不能为空"));
        verify(segmentService, never()).enqueue(any(), any(), any(), any(), any(), any());
    }

    //-------------------------------------------------------------------
    //我已办的实例详情（v0.8.5）：归属=我在该实例存在 STATE='2' 任务

    @Test
    void doneDetailAllowedWhenUserHasDoneTaskInInstance() {
        //发起人是别人（emp0）也能看：我办过该实例的任务即可（区别于 getMineDetail 的发起人校验）
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        instance.setState("1");
        instance.setStarterkey("emp0");
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(taskDao.existsDoneByInstanceAndAssignee("ins1", "u1")).thenReturn(true);
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of());
        when(localUserDao.queryData(any(org.farm2.tools.db.DataQuery.class)))
                .thenReturn(new org.farm2.tools.db.DataResult(List.of(), 0));

        Map<String, Object> detail = service.getDoneDetail("ins1");

        assertSame(instance, detail.get("instance"));
        assertTrue(((List<?>) detail.get("timeline")).isEmpty());
    }

    @Test
    void doneDetailRejectedWhenNoDoneTaskOfMine() {
        //没办过该实例的任何任务 → 拒（即便我是发起人也走 getMineDetail 的口径，此处不放行）
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        instance.setState("1");
        instance.setStarterkey("emp0");
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(taskDao.existsDoneByInstanceAndAssignee("ins1", "u1")).thenReturn(false);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.getDoneDetail("ins1"));
        assertTrue(ex.getMessage().contains("无权查看"));
    }

    //-------------------------------------------------------------------
    //实例详情画布着色：buildInstanceDetail 装配 flowjson/nodes/pathEdges/trail

    @Test
    @SuppressWarnings("unchecked")
    void adminDetailIncludesFlowjsonNodesAndPathEdges() {
        //图：start → user1（当前待办；无 PARAS，不触发执行人解析）
        FlowGraphNode userNode = new FlowGraphNode();
        userNode.setId("user1");
        userNode.setType("USER_FORM");
        userNode.setTitle("审核");
        graph.putNode(userNode);

        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        instance.setState("1");
        instance.setCurrentnodeid("user1");
        instance.setVersionid("ver1");
        instance.setStarterkey("u1");
        when(instanceDao.findById("ins1")).thenReturn(instance);

        FlowVersion ver = new FlowVersion();
        ver.setId("ver1");
        ver.setFlowjson("{\"nodes\":[],\"edges\":[]}");
        when(versionDao.findById("ver1")).thenReturn(ver);
        when(graphLoader.load(ver)).thenReturn(graph);
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of());
        org.farm2.flow.domain.FlowRuntimeTask task =
                new org.farm2.flow.domain.FlowRuntimeTask();
        task.setId("t1");
        task.setNodeid("user1");
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of(task));
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of());
        //发起人姓名翻译（starterkey=u1）查一次，返回空（取不到回退登录名）
        when(localUserDao.queryData(any(org.farm2.tools.db.DataQuery.class)))
                .thenReturn(new org.farm2.tools.db.DataResult(List.of(), 0));

        Map<String, Object> detail = service.getAdminDetail("ins1");

        //画布图原文透出（前端只读画布据此还原坐标/样式）
        assertEquals("{\"nodes\":[],\"edges\":[]}", detail.get("flowjson"));
        //全量节点状态：start=done（START 恒 done）、user1=active（当前待办）
        Map<String, String> stateById = new java.util.HashMap<>();
        for (Map<String, Object> n : (List<Map<String, Object>>) detail.get("nodes")) {
            stateById.put((String) n.get("id"), (String) n.get("state"));
        }
        assertEquals("done", stateById.get("start"));
        assertEquals("active", stateById.get("user1"));
        //无留痕 → 实际过边为空；文字轨迹仅含当前待办 user1
        assertEquals(List.of(), detail.get("pathEdges"));
        List<Map<String, Object>> trail = (List<Map<String, Object>>) detail.get("trail");
        assertEquals(List.of("user1"), trail.stream().map(t -> t.get("id")).toList());
    }

    @Test
    @SuppressWarnings("unchecked")
    void progressCountsErrorFromAsReached() {
        //旧数据口径：动作失败只写 ERROR from=act to=user1（缺"进入动作节点"留痕）。
        //兜底把 ERROR 的 from 算作已到达 → 动作节点着色 done，而非 pending
        FlowGraphNode actNode = new FlowGraphNode();
        actNode.setId("act");
        actNode.setType("BIZ_ACTION");
        actNode.setTitle("调岗");
        graph.putNode(actNode);
        FlowGraphNode userNode = new FlowGraphNode();
        userNode.setId("user1");
        userNode.setType("USER_FORM");
        userNode.setTitle("人工补救");
        graph.putNode(userNode);

        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setCurrentnodeid("user1");
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snap = new FlowVersion();
        snap.setId("snap1");
        snap.setState(FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snap);
        when(graphLoader.load(snap)).thenReturn(graph);

        org.farm2.flow.domain.FlowRuntimeRecord recStart =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        recStart.setAction(FlowRecordAction.START);
        recStart.setTonodeid("start");
        org.farm2.flow.domain.FlowRuntimeRecord recError =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        recError.setAction(FlowRecordAction.ERROR);
        recError.setFromnodeid("act");
        recError.setTonodeid("user1");
        recError.setEdgeid("eFail");
        when(recordDao.findByInstanceOrderCTime("ins1"))
                .thenReturn(List.of(recStart, recError));

        org.farm2.flow.domain.FlowRuntimeTask task =
                new org.farm2.flow.domain.FlowRuntimeTask();
        task.setId("t1");
        task.setNodeid("user1");
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of(task));
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of());

        Map<String, Object> status = service.getTestStatus("ins1");

        Map<String, String> stateById = new java.util.HashMap<>();
        for (Map<String, Object> n : (List<Map<String, Object>>) status.get("nodes")) {
            stateById.put((String) n.get("id"), (String) n.get("state"));
        }
        //动作节点经 ERROR-from 兜底=done（不再 pending）；当前 user1=active
        assertEquals("done", stateById.get("act"));
        assertEquals("active", stateById.get("user1"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void progressAutoNodeForkOriginShowsDoneNotActive() {
        //回归（实测缺陷）：VAR_SET 接线柱 fork 后主干游标停在该节点（多支路既有设计），
        //无活跃作业时节点已执行完——画布应显 done（绿），
        //不能因游标停驻误判 active（蓝）（真实待办在支路人工节点；
        //案发现场节点类型即 VAR_SET，勿改回黑名单式类型排除）
        FlowGraphNode actNode = new FlowGraphNode();
        actNode.setId("act");
        actNode.setType("VAR_SET");
        actNode.setTitle("业务流转");
        graph.putNode(actNode);
        FlowGraphNode userNode = new FlowGraphNode();
        userNode.setId("user1");
        userNode.setType("USER_FORM");
        userNode.setTitle("人工表单2");
        graph.putNode(userNode);

        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState("1");
        row.setCurrentnodeid("act");//主干游标停在 fork 起点
        row.setVersionid("snap1");
        when(instanceDao.findById("ins1")).thenReturn(row);
        FlowVersion snap = new FlowVersion();
        snap.setId("snap1");
        snap.setState(FlowVersionState.TEST);
        when(versionDao.findById("snap1")).thenReturn(snap);
        when(graphLoader.load(snap)).thenReturn(graph);

        //到达留痕：start → act（AUTO）；fork 不写 act 的离开留痕
        org.farm2.flow.domain.FlowRuntimeRecord recArrive =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        recArrive.setAction(FlowRecordAction.AUTO);
        recArrive.setFromnodeid("start");
        recArrive.setTonodeid("act");
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of(recArrive));

        //支路人工节点待办；无活跃作业（segmentJobDao 未打桩=0 → processing=false）
        org.farm2.flow.domain.FlowRuntimeTask task =
                new org.farm2.flow.domain.FlowRuntimeTask();
        task.setId("t1");
        task.setNodeid("user1");
        when(taskDao.findTodoByInstance("ins1")).thenReturn(List.of(task));
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of());

        Map<String, Object> status = service.getTestStatus("ins1");

        Map<String, String> stateById = new java.util.HashMap<>();
        for (Map<String, Object> n : (List<Map<String, Object>>) status.get("nodes")) {
            stateById.put((String) n.get("id"), (String) n.get("state"));
        }
        assertEquals("done", stateById.get("act"));
        assertEquals("active", stateById.get("user1"));
    }

    @Test
    void adminDetailEmptyGraphFieldsWhenVersionMissing() {
        //版本快照缺失（versionid 悬空 → versionDao 返回 null）：基础详情照常返回，画布字段全空，不抛错
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        instance.setState("1");
        instance.setStarterkey("u1");
        when(instanceDao.findById("ins1")).thenReturn(instance);
        //发起人姓名翻译（取不到回退登录名）
        when(localUserDao.queryData(any(org.farm2.tools.db.DataQuery.class)))
                .thenReturn(new org.farm2.tools.db.DataResult(List.of(), 0));

        Map<String, Object> detail = service.getAdminDetail("ins1");

        assertEquals(null, detail.get("flowjson"));
        assertEquals(List.of(), detail.get("nodes"));
        assertEquals(List.of(), detail.get("pathEdges"));
        assertEquals(List.of(), detail.get("trail"));
    }

    //---------------------------------------------------------- AI 快照（B.7）

    /** 构造一条快照实体 */
    private FlowAiSnapshot snapshotRow(String id, String instanceid, String snapshotJson) {
        FlowAiSnapshot s = new FlowAiSnapshot();
        s.setId(id);
        s.setInstanceid(instanceid);
        s.setNodeid("ai1");
        s.setRunseq(1);
        s.setSuccess("1");
        s.setCtime("20260101000000");
        s.setSnapshot(snapshotJson);
        return s;
    }

    @Test
    @SuppressWarnings("unchecked")
    void timelineLinksAiSnapshotId() {
        //一条 AI record（tonodeid=ai1）与一条快照对应 → timeline 行带 aiSnapshotId
        FlowRuntimeInstance ins = new FlowRuntimeInstance();
        ins.setId("ins1");
        ins.setState("1");
        ins.setStarterkey("u1");
        when(instanceDao.findById("ins1")).thenReturn(ins);
        org.farm2.flow.domain.FlowRuntimeRecord rec =
                new org.farm2.flow.domain.FlowRuntimeRecord();
        rec.setAction(FlowRecordAction.AUTO);
        rec.setFromnodeid("start");
        rec.setTonodeid("ai1");
        rec.setOperatorkey("SYS");
        when(recordDao.findByInstanceOrderCTime("ins1")).thenReturn(List.of(rec));
        when(aiSnapshotDao.findMetaByInstanceOrderCTime("ins1"))
                .thenReturn(List.of(snapshotRow("snap1", "ins1", "{}")));
        when(localUserDao.queryData(any(org.farm2.tools.db.DataQuery.class)))
                .thenReturn(new org.farm2.tools.db.DataResult(List.of(), 0));

        List<Map<String, Object>> timeline =
                (List<Map<String, Object>>) service.getAdminDetail("ins1").get("timeline");

        assertEquals("snap1", timeline.get(0).get("aiSnapshotId"));
    }

    @Test
    void adminAiSnapshotReturnsParsedView() {
        when(aiSnapshotDao.findById("snap1"))
                .thenReturn(snapshotRow("snap1", "ins1",
                        "{\"success\":true,\"rawText\":\"hi\"}"));

        Map<String, Object> view = service.getAdminAiSnapshot("snap1");

        assertEquals("snap1", view.get("id"));
        assertEquals("1", view.get("success"));
        com.fasterxml.jackson.databind.JsonNode parsed =
                (com.fasterxml.jackson.databind.JsonNode) view.get("snapshot");
        assertEquals("hi", parsed.get("rawText").asText());
    }

    @Test
    void adminAiSnapshotMissingThrows() {
        when(aiSnapshotDao.findById("x")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.getAdminAiSnapshot("x"));
    }

    @Test
    void mineAiSnapshotAllowedForStarter() {
        FlowRuntimeInstance ins = new FlowRuntimeInstance();
        ins.setId("ins1");
        ins.setStarterkey("u1");
        when(instanceDao.findById("ins1")).thenReturn(ins);
        when(aiSnapshotDao.findById("snap1"))
                .thenReturn(snapshotRow("snap1", "ins1", "{}"));

        Map<String, Object> view = service.getMineAiSnapshot("snap1");
        assertEquals("snap1", view.get("id"));
    }

    @Test
    void mineAiSnapshotAllowedForDoneAssignee() {
        //非发起人，但在该实例办过任务 → 允许
        FlowRuntimeInstance ins = new FlowRuntimeInstance();
        ins.setId("ins1");
        ins.setStarterkey("someone-else");
        when(instanceDao.findById("ins1")).thenReturn(ins);
        when(taskDao.existsDoneByInstanceAndAssignee("ins1", "u1")).thenReturn(true);
        when(aiSnapshotDao.findById("snap1"))
                .thenReturn(snapshotRow("snap1", "ins1", "{}"));

        assertDoesNotThrow(() -> service.getMineAiSnapshot("snap1"));
    }

    @Test
    void mineAiSnapshotRejectsOutsider() {
        //既非发起人也未办过任务 → 拒绝
        FlowRuntimeInstance ins = new FlowRuntimeInstance();
        ins.setId("ins1");
        ins.setStarterkey("someone-else");
        when(instanceDao.findById("ins1")).thenReturn(ins);
        when(taskDao.existsDoneByInstanceAndAssignee("ins1", "u1")).thenReturn(false);
        when(aiSnapshotDao.findById("snap1"))
                .thenReturn(snapshotRow("snap1", "ins1", "{}"));

        assertThrows(RuntimeException.class, () -> service.getMineAiSnapshot("snap1"));
    }

    //---------------- v0.1.5 发起资格-任职状态 ----------------

    /** 构造 flow_define 行（DataResult 走 Map→实体拷贝，键为大写字段名） */
    private Map<String, Object> defineRow(String id, String flowkey, String scopetype,
                                          String scopekeys, String empstatus) {
        Map<String, Object> row = new HashMap<>();
        row.put("ID", id);
        row.put("FLOWKEY", flowkey);
        row.put("NAME", flowkey);
        row.put("STATE", "1");
        row.put("SCOPETYPE", scopetype == null ? "0" : scopetype);
        row.put("SCOPEKEYS", scopekeys);
        row.put("EMPSTATUS", empstatus);
        row.put("CATEGORYID", "NONE");
        row.put("SORTCODE", 0);
        return row;
    }

    @Test
    void startableFlowsFilterOutEmpStatusMismatch() {
        //清单只返回可发起流程：不限状态的流程保留；绑"正式(2)"而本人试用(1)的流程被静默过滤
        when(defineDao.queryData(any())).thenReturn(new DataResult(List.of(
                defineRow("d1", "FLOW_FREE", "0", null, null),
                defineRow("d2", "FLOW_REGULAR", "0", null, "2")), 2));
        when(versionDao.findByDefineidAndState(any(), org.mockito.ArgumentMatchers.eq("1")))
                .thenReturn(List.of(version));
        when(assigneeFace.getEmpStatus("u1")).thenReturn("1");

        List<Map<String, Object>> cards = service.getStartableFlows();
        assertEquals(1, cards.size());
        assertEquals("FLOW_FREE", cards.get(0).get("flowkey"));
        //卡片不再携带资格标志位（无权项根本不进清单）
        assertNull(cards.get(0).get("canStart"));
        assertNull(cards.get(0).get("denyReason"));
    }

    @Test
    void startBlockedWhenEmpStatusMismatch() {
        //发起接口自身收口：状态不符直接拒，防绕过页面调 POST /start
        define.setEmpstatus("1");
        when(defineDao.findByKey("FLOW_LEAVE")).thenReturn(define);
        when(assigneeFace.getEmpStatus("u1")).thenReturn("2");

        var dto = new org.farm2.flow.dto.FlowStartDto();
        dto.setFlowkey("FLOW_LEAVE");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.start(dto));
        assertTrue(ex.getMessage().contains("试用期"));
    }

    @Test
    void startPassesWhenEmpStatusMatches() {
        //多状态绑定，命中其一即放行（与角色/岗位范围是与关系，本用例范围=全体）
        define.setEmpstatus("1,2");
        when(defineDao.findByKey("FLOW_LEAVE")).thenReturn(define);
        when(assigneeFace.getEmpStatus("u1")).thenReturn("1");
        stubHappyPath();

        var dto = new org.farm2.flow.dto.FlowStartDto();
        dto.setFlowkey("FLOW_LEAVE");
        dto.setFormData(new HashMap<>());
        assertDoesNotThrow(() -> service.start(dto));
    }

    @Test
    void startableFlowsFailClosedWhenHrFaceAbsent() {
        //HR 模块缺席：绑状态的流程 fail-closed 被过滤，未绑的流程不受影响
        org.springframework.test.util.ReflectionTestUtils.setField(service, "assigneeFace", null);
        try {
            when(defineDao.queryData(any())).thenReturn(new DataResult(List.of(
                    defineRow("d1", "FLOW_FREE", "0", null, null),
                    defineRow("d2", "FLOW_BOUND", "0", null, "1")), 2));
            when(versionDao.findByDefineidAndState(any(), org.mockito.ArgumentMatchers.eq("1")))
                    .thenReturn(List.of(version));

            List<Map<String, Object>> cards = service.getStartableFlows();
            assertEquals(1, cards.size());
            assertEquals("FLOW_FREE", cards.get(0).get("flowkey"));
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(service, "assigneeFace", assigneeFace);
        }
    }

    @Test
    void startableFlowsSkipUnpublished() {
        //未发布定义仍不进清单（无办理路径），与历史口径一致
        when(defineDao.queryData(any())).thenReturn(new DataResult(List.of(
                defineRow("d1", "FLOW_DRAFT", "0", null, null)), 1));
        when(versionDao.findByDefineidAndState(any(), org.mockito.ArgumentMatchers.eq("1")))
                .thenReturn(List.of());
        assertTrue(service.getStartableFlows().isEmpty());
    }

    @Test
    void startRequiresBothRoleScopeAndEmpStatus() {
        //双闸"与"关系：角色范围=R1、任职状态=试用(1)
        define.setScopetype("1");
        define.setScopekeys("[\"R1\"]");
        define.setEmpstatus("1");
        when(defineDao.findByKey("FLOW_LEAVE")).thenReturn(define);

        var dto = new org.farm2.flow.dto.FlowStartDto();
        dto.setFlowkey("FLOW_LEAVE");

        //A. 状态命中(试用)但角色不命中 → 角色范围先拦
        when(userRoleDao.findRoleKeyidsByUserKey("u1")).thenReturn(List.of());
        when(assigneeFace.getEmpStatus("u1")).thenReturn("1");
        RuntimeException ex1 = assertThrows(RuntimeException.class, () -> service.start(dto));
        assertEquals("您不在该流程的发起范围内", ex1.getMessage());

        //B. 角色命中但状态不符(正式) → 任职状态闸拦
        when(userRoleDao.findRoleKeyidsByUserKey("u1")).thenReturn(List.of("R1"));
        when(assigneeFace.getEmpStatus("u1")).thenReturn("2");
        RuntimeException ex2 = assertThrows(RuntimeException.class, () -> service.start(dto));
        assertTrue(ex2.getMessage().contains("试用期"));

        //C. 两道都过 → 正常发起
        when(assigneeFace.getEmpStatus("u1")).thenReturn("1");
        stubHappyPath();
        dto.setFormData(new HashMap<>());
        assertDoesNotThrow(() -> service.start(dto));
    }
}
