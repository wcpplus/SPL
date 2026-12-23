package org.farm2.flow.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowRecordDao;
import org.farm2.flow.dao.FlowTaskDao;
import org.farm2.flow.dao.FlowVariableDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowBranchToken;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowRuntimeRecord;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.dto.CsFormSummary;
import org.farm2.flow.dto.FlowInstanceSummaryDto;
import org.farm2.flow.dto.FlowTaskCompleteDto;
import org.farm2.flow.dto.PortalFlowPageQuery;
import org.farm2.flow.dto.TaskFormDto;
import org.farm2.flow.engine.FlowCountersignRuntime;
import org.farm2.flow.enums.FlowRecordAction;
import org.farm2.flow.engine.FlowAttachmentService;
import org.farm2.flow.engine.FlowContextVariableFactory;
import org.farm2.flow.engine.FlowFormValidator;
import org.farm2.flow.engine.FlowGraphLoader;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeAction;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.QueryRule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowTaskServiceImpl：办理/转交/表单装配的分支测试。
 */
@ExtendWith(MockitoExtension.class)
class FlowTaskServiceImplTest {

    @Mock private FlowTaskDao taskDao;
    @Mock private org.farm2.flow.dao.FlowBranchDao branchDao;
    @Mock private FlowInstanceDao instanceDao;
    @Mock private FlowVersionDao versionDao;
    @Mock private FlowDefineDao defineDao;
    @Mock private org.farm2.flow.service.FlowBiztypeServiceInter flowBiztypeService;
    @Mock private FlowGraphLoader graphLoader;
    @Mock private FormVersionServiceInter formVersionService;
    @Mock private FlowFormValidator formValidator;
    @Mock private FlowContextVariableFactory variableFactory;
    @Mock private FlowVariableDao variableDao;
    @Mock private FlowRecordDao recordDao;
    @Mock private LocalUserServiceInter localUserService;
    /** 快照 JSON 序列化需真实行为（mock 会令 writeValueAsString 返 null），用 Spy */
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @Mock private org.farm2.flow.event.FlowEventPublisher flowEventPublisher;
    @Mock private FlowAttachmentService attachmentService;
    @Mock private org.farm2.flow.service.FlowSegmentServiceInter segmentService;
    @Mock private org.farm2.flow.face.FlowAssigneeFace assigneeFace;
    @Mock private org.farm2.flow.engine.FlowCountersignRuntime countersignRuntime;
    //v0.18.0 SLA：预警排队/作废与节点参数解析
    @Mock private org.farm2.flow.taskwarn.FlowTaskWarnServiceInter taskWarnService;
    @Mock private org.farm2.flow.dao.FlowTaskWarnDao taskWarnDao;
    @Mock private org.farm2.flow.dao.FlowNodeDao flowNodeDao;
    @InjectMocks private FlowTaskServiceImpl service;

    private FarmUserContext user;
    private FlowRuntimeTask task;
    private FlowRuntimeInstance instance;
    private FlowVersion version;
    private FlowGraph graph;
    private FlowGraphNode node;
    private NodeParas paras;
    private FormTreeDto tree;

    @BeforeEach
    void setUp() {
        user = new FarmUserContext();
        user.setLoginname("u1");
        user.setName("张三");
        FarmUserContextLoader.put(user);

        task = new FlowRuntimeTask();
        task.setId("t1");
        task.setState("1");
        task.setAssigneekey("u1");
        task.setInstanceid("ins1");
        task.setNodeid("n1");

        instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        instance.setState("1");
        instance.setVersionid("ver1");
        instance.setFlowkey("FLOW_LEAVE");
        instance.setTitle("张三的请假");

        version = new FlowVersion();
        version.setId("ver1");
        version.setDefineid("def1");

        paras = new NodeParas();
        paras.setFormKey("FLOW_LEAVE_N1");
        paras.setFormDefineId("fd1");

        node = new FlowGraphNode();
        node.setId("n1");
        node.setType("USER_FORM");
        node.setTitle("初审");
        node.setParas(paras);

        graph = new FlowGraph("start");
        graph.putNode(node);

        tree = new FormTreeDto();
        tree.setGroups(List.of());
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private FlowRuntimeInstance reloaded(String state) {
        FlowRuntimeInstance row = new FlowRuntimeInstance();
        row.setId("ins1");
        row.setState(state);
        row.setTitle("张三的请假");
        return row;
    }

    @Test
    void completeHappyPath() {
        when(taskDao.findById("t1")).thenReturn(task);
        //第一次=办理前实例（运行中），第二次=引擎返回后重载（完成）
        when(instanceDao.findById("ins1")).thenReturn(instance, reloaded("2"));
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(tree);
        when(formValidator.validate(any(), any(), anyBoolean())).thenReturn(List.of());
        when(variableFactory.create(any(), any(), any(), any())).thenReturn(List.of());
        when(taskDao.complete(any(), any(), any(), any())).thenReturn(1);

        var dto = new org.farm2.flow.dto.FlowTaskCompleteDto();
        dto.setTaskid("t1");
        dto.setActionValue("1");
        dto.setFormData(new java.util.HashMap<>());

        assertEquals("2", service.complete(dto).getState());
        verify(taskDao).voidOthers("ins1", "n1", "t1");
        //异步入队（worker 后台推进，不阻塞提交；主干任务 branchedge=NONE）
        verify(segmentService).enqueue(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq("COMPLETE"),
                org.mockito.ArgumentMatchers.eq("n1"),
                org.mockito.ArgumentMatchers.eq("u1"),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq("NONE"),
                org.mockito.ArgumentMatchers.eq("NONE"));
    }

    @Test
    void completeSnapshotResolvesUserAndPositionNames() throws Exception {
        //快照中人员/岗位字段提交时解析为"名称（标识）"（历史快照固化当时名称）
        FormFieldNodeDto userField = new FormFieldNodeDto();
        userField.setName("调岗员工");
        userField.setFieldkey("emp");
        userField.setFieldtype("9");
        FormFieldNodeDto posField = new FormFieldNodeDto();
        posField.setName("目标岗位");
        posField.setFieldkey("pos");
        posField.setFieldtype("10");
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("调岗信息");
        group.setFields(List.of(userField, posField));
        FormTreeDto formTree = new FormTreeDto();
        formTree.setGroups(List.of(group));

        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance, reloaded("2"));
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(formTree);
        when(formValidator.validate(any(), any(), anyBoolean())).thenReturn(List.of());
        when(variableFactory.create(any(), any(), any(), any())).thenReturn(List.of());
        when(taskDao.complete(any(), any(), isNull(), any())).thenReturn(1);
        LocalUser emp = new LocalUser();
        emp.setName("黄药师");
        emp.setLoginname("huangys");
        when(localUserService.getLocalUserByLoginName("huangys")).thenReturn(emp);
        when(assigneeFace.getPositionNameByCode("POS_LEAD")).thenReturn("后端组长");

        FlowTaskCompleteDto dto = new FlowTaskCompleteDto();
        dto.setTaskid("t1");
        dto.setActionValue("1");
        java.util.Map<String, Object> formData = new java.util.HashMap<>();
        formData.put("emp", "huangys");
        formData.put("pos", "POS_LEAD");
        dto.setFormData(formData);
        service.complete(dto);

        ArgumentCaptor<String> snapshot = ArgumentCaptor.forClass(String.class);
        verify(taskDao).complete(any(), any(), isNull(), snapshot.capture());
        com.fasterxml.jackson.databind.JsonNode items =
                new ObjectMapper().readTree(snapshot.getValue());
        assertEquals("黄药师（huangys）", items.get(0).get("value").asText());
        assertEquals("后端组长（POS_LEAD）", items.get(1).get("value").asText());
    }

    @Test
    void completeOnDebugInstanceUsesDraftAndRunner() {
        //试运行（DEBUG=1）提交：取表单草稿 getDraft（不查发布），引擎以测试人 u1 代位推进
        instance.setDebug("1");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance, reloaded("1"));
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        //草稿树非空（含一个带字段的分组）
        FormFieldNodeDto draftField = new FormFieldNodeDto();
        draftField.setFieldkey("f001");
        draftField.setFieldtype("1");
        FormGroupNodeDto draftGroup = new FormGroupNodeDto();
        draftGroup.setFields(List.of(draftField));
        FormTreeDto draftTree = new FormTreeDto();
        draftTree.setGroups(List.of(draftGroup));
        when(formVersionService.getDraft("fd1")).thenReturn(draftTree);
        when(formValidator.validate(any(), any(), anyBoolean())).thenReturn(List.of());
        when(variableFactory.create(any(), any(), any(), any())).thenReturn(List.of());
        when(taskDao.complete(any(), any(), any(), any())).thenReturn(1);

        var dto = new org.farm2.flow.dto.FlowTaskCompleteDto();
        dto.setTaskid("t1");
        dto.setActionValue("1");
        dto.setFormData(new java.util.HashMap<>());

        service.complete(dto);
        //关键：试运行提交取草稿、不查发布；引擎以测试人推进
        verify(formVersionService, never()).getPublished(any());
        //异步入队（worker 据 DEBUG 把后续人工节点派给测试人 u1；试运行任务主干 NONE）
        verify(segmentService).enqueue(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq("COMPLETE"),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq("u1"),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq("NONE"),
                org.mockito.ArgumentMatchers.eq("NONE"));
    }

    //------------------------------------------------------------- doComplete 护栏二分（M3-2）

    private FlowTaskCompleteDto completeDto() {
        var dto = new org.farm2.flow.dto.FlowTaskCompleteDto();
        dto.setTaskid("t1");
        dto.setActionValue("1");
        dto.setFormData(new java.util.HashMap<>());
        return dto;
    }

    /** 构造任务行（会签测试用） */
    private FlowRuntimeTask task(String id, String state,
                                String assigneekey, String decision) {
        FlowRuntimeTask t = new FlowRuntimeTask();
        t.setId(id);
        t.setState(state);
        t.setAssigneekey(assigneekey);
        t.setDecision(decision);
        t.setInstanceid("ins1");
        t.setNodeid("n1");
        return t;
    }

    @Test
    void branchCompleteUsesBranchGuardAndCarriesBranch() {
        //支路任务：guard 走令牌版；入队 7 参透传支路；不走实例版 guard
        task.setBranchedge("s1");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance, reloaded("2"));
        when(branchDao.casTouchBranch("ins1", "s1", "n1")).thenReturn(1);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(tree);
        when(formValidator.validate(any(), any(), anyBoolean())).thenReturn(List.of());
        when(variableFactory.create(any(), any(), any(), any())).thenReturn(List.of());
        when(taskDao.complete(any(), any(), any(), any())).thenReturn(1);

        assertEquals("2", service.complete(completeDto()).getState());
        verify(instanceDao, never()).casTouchForComplete(any(), any());
        verify(segmentService).enqueue(eq("ins1"), eq("COMPLETE"), eq("n1"),
                eq("u1"), any(), eq("NONE"), eq("s1"));
        //顺序固化：guard 先于任务行 CAS
        var io = org.mockito.Mockito.inOrder(branchDao, taskDao);
        io.verify(branchDao).casTouchBranch("ins1", "s1", "n1");
        io.verify(taskDao).complete(any(), any(), any(), any());
    }

    @Test
    void branchGuardZeroRowsRejected() {
        //令牌 guard 0 行（token 已作废/支路已走远）：拒绝办理，任务不动、不入队
        task.setBranchedge("s1");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(branchDao.casTouchBranch("ins1", "s1", "n1")).thenReturn(0);

        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> service.complete(completeDto()));
        verify(taskDao, never()).complete(any(), any(), any(), any());
        verify(segmentService, never()).enqueue(
                any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void completeCasFailureThrows() {
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(false);

        var dto = new org.farm2.flow.dto.FlowTaskCompleteDto();
        dto.setTaskid("t1");
        assertThrows(RuntimeException.class, () -> service.complete(dto));
        verify(segmentService, never()).enqueue(any(), any(), any(), any(), any(), any());
    }

    //------------------------------------------------------------- 会签收口协议（M2b）

    /** 会签公共桩：task/instance/guard/version/graph/tree/校验 */
    private void stubCountersignCommon() {
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance, reloaded("1"));
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(tree);
        when(formValidator.validate(any(), any(), anyBoolean())).thenReturn(List.of());
        when(taskDao.complete(any(), any(), any(), any())).thenReturn(1);
    }

    @Test
    void countersignContinueRewritesVkeyAndDoesNotVoidOrEnqueue() {
        //未满足完成条件：字段按任务命名空间，仅本人任务完成；不 voidOthers、不 enqueue
        paras.setCountersign("1");
        task.setMikey("mk1");
        var view = new org.farm2.flow.engine.FlowCountersignRuntime.CsVoteView(
                null, List.of());
        when(countersignRuntime.beginVote("ins1", "mk1")).thenReturn(view);
        when(countersignRuntime.assessAndClose(eq(instance), eq(node), eq(view),
                eq(task), eq("1")))
                .thenReturn(new org.farm2.flow.engine.CsVoteAssessment.Result(
                        org.farm2.flow.engine.CsVoteAssessment.Outcome.CONTINUE, null));
        stubCountersignCommon();
        //一个可编辑字段（List.of 元素仍可变）
        org.farm2.flow.domain.FlowRuntimeVariable fieldVar =
                new org.farm2.flow.domain.FlowRuntimeVariable();
        fieldVar.setVkey("f001");
        when(variableFactory.create(any(), any(), any(), any()))
                .thenReturn(List.of(fieldVar));

        service.complete(completeDto());

        assertEquals("countersign.n1.t1.f.f001", fieldVar.getVkey());
        verify(taskDao, never()).voidOthers(any(), any(), any());
        verify(segmentService, never()).enqueue(
                any(), any(), any(), any(), any(), any(), any());
        //顺序固化：beginVote（批次锁）先于本人任务 CAS
        var io = org.mockito.Mockito.inOrder(countersignRuntime, taskDao);
        io.verify(countersignRuntime).beginVote("ins1", "mk1");
        io.verify(taskDao).complete(any(), any(), any(), any());
    }

    @Test
    void countersignPassDelegatesCloseToRuntime() {
        //满足条件：ServiceImpl 不自行 void/enqueue（收口动作由 runtime 内完成）
        paras.setCountersign("1");
        task.setMikey("mk1");
        var view = new org.farm2.flow.engine.FlowCountersignRuntime.CsVoteView(
                null, List.of());
        when(countersignRuntime.beginVote("ins1", "mk1")).thenReturn(view);
        when(countersignRuntime.assessAndClose(any(), any(), any(), any(), any()))
                .thenReturn(new org.farm2.flow.engine.CsVoteAssessment.Result(
                        org.farm2.flow.engine.CsVoteAssessment.Outcome.PASS, null));
        stubCountersignCommon();
        when(variableFactory.create(any(), any(), any(), any())).thenReturn(List.of());

        service.complete(completeDto());

        verify(taskDao, never()).voidOthers(any(), any(), any());
        verify(segmentService, never()).enqueue(
                any(), any(), any(), any(), any(), any(), any());
        verify(countersignRuntime).assessAndClose(eq(instance), eq(node),
                eq(view), eq(task), eq("1"));
    }

    @Test
    void countersignAlreadyClosedRejectsBeforeTaskCas() {
        //批次已收口：beginVote 抛错，本人任务不动、不完成
        paras.setCountersign("1");
        task.setMikey("mk1");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(tree);
        org.mockito.Mockito.doThrow(new RuntimeException("会签已收口，请刷新待办列表"))
                .when(countersignRuntime).beginVote("ins1", "mk1");

        assertThrows(RuntimeException.class, () -> service.complete(completeDto()));
        verify(taskDao, never()).complete(any(), any(), any(), any());
        verify(segmentService, never()).enqueue(
                any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void getInstanceTasksTranslatesNodeName() {
        //任务行带节点名（版本快照翻译；快照缺失退化裸 ID）；快照大字段不随行走（走懒拉端点）
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(taskDao.findByInstance("ins1")).thenReturn(List.of(task));

        java.util.List<java.util.Map<String, Object>> rows = service.getInstanceTasks("ins1");

        assertEquals("初审", rows.get(0).get("nodeName"));
        assertTrue(!rows.get(0).containsKey("snapshot"));
    }

    @Test
    void completeWritesFormSnapshotWithFieldNames() {
        //办理提交落表单快照：仅可编辑字段（真实场景前端提交整个 model，含只读预填值——须被过滤）
        //与空明细组跳过；字段名按办理时刻表单定义翻译
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance, reloaded("2"));
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(buildAssemblyTree());
        when(formValidator.validate(any(), any(), anyBoolean())).thenReturn(List.of());
        when(variableFactory.create(any(), any(), any(), any())).thenReturn(List.of());
        when(taskDao.complete(any(), any(), any(), any())).thenReturn(1);

        var dto = new org.farm2.flow.dto.FlowTaskCompleteDto();
        dto.setTaskid("t1");
        dto.setActionValue("1");
        java.util.Map<String, Object> formData = new java.util.HashMap<>();
        formData.put("f001", "同意，材料齐全");
        formData.put("f002", "被篡改的只读值");//只读字段提交值应被过滤
        formData.put("items", List.of());//空明细组应被跳过
        dto.setFormData(formData);

        service.complete(dto);

        ArgumentCaptor<String> sc = ArgumentCaptor.forClass(String.class);
        verify(taskDao).complete(eq("t1"), eq("1"), isNull(), sc.capture());
        assertTrue(sc.getValue().contains("审核意见"));
        assertTrue(sc.getValue().contains("同意，材料齐全"));
        assertTrue(!sc.getValue().contains("只读字段"));
        assertTrue(!sc.getValue().contains("被篡改的只读值"));
        assertTrue(!sc.getValue().contains("明细材料"));
    }

    @Test
    void completeValidationFailureThrows() {
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(tree);
        when(formValidator.validate(any(), any(), anyBoolean()))
                .thenReturn(List.of("「审核意见」不能为空"));

        var dto = new org.farm2.flow.dto.FlowTaskCompleteDto();
        dto.setTaskid("t1");
        //字段级校验失败=业务异常（FarmAppException），不打堆栈、不产生 ERROR.ERROR 事件
        FarmAppException ex = assertThrows(FarmAppException.class, () -> service.complete(dto));
        assertTrue(ex.getMessage().contains("「审核意见」不能为空"));
        verify(segmentService, never()).enqueue(any(), any(), any(), any(), any(), any());
    }

    @Test
    void transferHappyPath() {
        LocalUser targetUser = new LocalUser();
        targetUser.setLoginname("u2");
        targetUser.setState("1");
        when(localUserService.getLocalUserByLoginName("u2")).thenReturn(targetUser);
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(taskDao.complete("t1", "TRANSFER", "备注", null)).thenReturn(1);

        var dto = new org.farm2.flow.dto.FlowTransferDto();
        dto.setTaskid("t1");
        dto.setTargetUserKey("u2");
        dto.setComment("备注");
        service.transfer(dto);

        verify(taskDao).insert(any(FlowRuntimeTask.class));
        verify(recordDao).insert(any());
        verify(flowEventPublisher).todo(org.mockito.ArgumentMatchers.eq(instance), any(),
                org.mockito.ArgumentMatchers.eq("u2"),
                org.mockito.ArgumentMatchers.eq(org.farm2.flow.event.FlowEventPublisher.SOURCE_TRANSFER),
                any());
        //currentnodeid 不变，不调引擎
        verify(segmentService, never()).enqueue(any(), any(), any(), any(), any(), any());
    }

    @Test
    void countersignTransferRejectsTargetAlreadyTodo() {
        //受让人 u2 已持本批待办 → 拒；本人任务不完成、不插派生票
        task.setMikey("mk1");
        FlowRuntimeTask u2todo = task("t2", "1", "u2", null);
        var view = new FlowCountersignRuntime.CsVoteView(
                null, List.of(task, u2todo));
        LocalUser u2user = new LocalUser();
        u2user.setState("1");
        when(localUserService.getLocalUserByLoginName("u2")).thenReturn(u2user);
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(countersignRuntime.beginVote("ins1", "mk1")).thenReturn(view);

        var dto = new org.farm2.flow.dto.FlowTransferDto();
        dto.setTaskid("t1");
        dto.setTargetUserKey("u2");
        assertThrows(RuntimeException.class, () -> service.transfer(dto));
        verify(taskDao, never()).complete(any(), any(), any(), any());
        verify(taskDao, never()).insert(any());
    }

    @Test
    void countersignTransferInheritsMikey() {
        //正常转交：原票 TRANSFER、派生票继承 MIKEY
        task.setMikey("mk1");
        var view = new FlowCountersignRuntime.CsVoteView(null, List.of(task));
        LocalUser u2user = new LocalUser();
        u2user.setState("1");
        when(localUserService.getLocalUserByLoginName("u2")).thenReturn(u2user);
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(countersignRuntime.beginVote("ins1", "mk1")).thenReturn(view);
        when(taskDao.complete("t1", "TRANSFER", null, null)).thenReturn(1);

        var dto = new org.farm2.flow.dto.FlowTransferDto();
        dto.setTaskid("t1");
        dto.setTargetUserKey("u2");
        service.transfer(dto);

        ArgumentCaptor<FlowRuntimeTask> tc = ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskDao).insert(tc.capture());
        assertEquals("u2", tc.getValue().getAssigneekey());
        assertEquals("mk1", tc.getValue().getMikey());
    }

    @Test
    void transferToSelfThrows() {
        var dto = new org.farm2.flow.dto.FlowTransferDto();
        dto.setTaskid("t1");
        dto.setTargetUserKey("u1");
        assertThrows(RuntimeException.class, () -> service.transfer(dto));
    }

    @Test
    void transferTargetUnavailableThrows() {
        LocalUser targetUser = new LocalUser();
        targetUser.setState("0");
        when(localUserService.getLocalUserByLoginName("u2")).thenReturn(targetUser);

        var dto = new org.farm2.flow.dto.FlowTransferDto();
        dto.setTaskid("t1");
        dto.setTargetUserKey("u2");
        assertThrows(RuntimeException.class, () -> service.transfer(dto));
        verify(taskDao, never()).insert(any());
    }

    @Test
    void getDoneAppliesDoneStateOwnershipAndDebugRules() {
        //已办查询预置：STATE='2'（区别于待办 '1'）+ 任务归属当前用户 + 排除试运行实例
        when(taskDao.todoQueryData(any())).thenReturn(new DataResult(List.of(), 0));

        service.getDone(DataQuery.getInstance());

        ArgumentCaptor<DataQuery> qc = ArgumentCaptor.forClass(DataQuery.class);
        verify(taskDao).todoQueryData(qc.capture());
        java.util.Map<String, DBRule> ruleMap = new java.util.HashMap<>();
        for (QueryRule r : qc.getValue().getRules()) {
            DBRule rule = (DBRule) r;
            ruleMap.put(rule.getKey(), rule);
        }
        assertEquals("2", ruleMap.get("A.STATE").getValue());
        assertEquals("u1", ruleMap.get("A.ASSIGNEEKEY").getValue());
        assertEquals("1", ruleMap.get("B.DEBUG").getValue());
        assertEquals("!=", ruleMap.get("B.DEBUG").getCompara());
    }

    @Test
    void getDoneTranslatesDecisionToActionLabel() {
        //决策翻译：按钮 value=1 → 节点按钮 label「同意」；TRANSFER=转交由 decisionLabel 固定处理
        java.util.Map<String, Object> row = new java.util.HashMap<>();
        row.put("INSTANCEID", "ins1");
        row.put("NODEID", "n1");
        row.put("DECISION", "1");
        when(taskDao.todoQueryData(any())).thenReturn(new DataResult(List.of(row), 1));
        java.util.Map<String, Object> instRow = new java.util.HashMap<>();
        instRow.put("ID", "ins1");
        instRow.put("VERSIONID", "ver1");
        when(instanceDao.queryData(any())).thenReturn(new DataResult(List.of(instRow), 1));
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(defineDao.queryData(any())).thenReturn(new DataResult(List.of(), 0));
        NodeAction action = new NodeAction();
        action.setLabel("同意");
        action.setValue("1");
        paras.setActions(List.of(action));

        DataResult result = service.getDone(DataQuery.getInstance());

        assertEquals("同意", result.getData().get(0).get("DECISIONNAME"));
    }

    @Test
    void getDoneEnrichesCountersignTotals() {
        //会签任务行：轻量分组计数装饰 CS_TOTAL/CS_DONE
        java.util.Map<String, Object> row = new java.util.HashMap<>();
        row.put("INSTANCEID", "ins1");
        row.put("NODEID", "n1");
        row.put("MIKEY", "mk1");
        when(taskDao.todoQueryData(any())).thenReturn(new DataResult(List.of(row), 1));
        java.util.Map<String, Object> instRow = new java.util.HashMap<>();
        instRow.put("ID", "ins1");
        instRow.put("VERSIONID", "ver1");
        when(instanceDao.queryData(any())).thenReturn(new DataResult(List.of(instRow), 1));
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(defineDao.queryData(any())).thenReturn(new DataResult(List.of(), 0));
        when(taskDao.countBatchTotals("ins1"))
                .thenReturn(java.util.Map.of("mk1", new long[]{2L, 1L}));

        DataResult result = service.getDone(DataQuery.getInstance());

        java.util.Map<String, Object> enriched = result.getData().get(0);
        assertEquals(2L, enriched.get("CS_TOTAL"));
        assertEquals(1L, enriched.get("CS_DONE"));
    }

    @Test
    void getTaskFormCountersignIncludesVotesAndCounts() {
        //会签节点 taskform：返回 mode/total/approve/pending + 投票清单
        paras.setCountersign("1");
        paras.setCsMode("VETO");
        paras.setActions(List.of(
                new org.farm2.flow.engine.model.NodeAction() {{ setValue("1"); setVote("approve"); }},
                new org.farm2.flow.engine.model.NodeAction() {{ setValue("2"); setVote("reject"); }}));
        task.setMikey("mk1");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(tree);
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of());
        version.setDefineid("def1");
        when(defineDao.findById("def1")).thenReturn(new FlowDefine());
        FlowRuntimeTask doneVote = task("done1", "2", "u2", "1");
        doneVote.setMikey("mk1");
        when(taskDao.findByInstance("ins1")).thenReturn(List.of(task, doneVote));
        LocalUser u1user = new LocalUser();
        u1user.setName("张三");
        u1user.setState("1");
        when(localUserService.getLocalUserByLoginName("u1")).thenReturn(u1user);
        when(localUserService.getLocalUserByLoginName("u2"))
                .thenReturn(new LocalUser() {{ setName("黄药师"); setState("1"); }});

        CsFormSummary cs = service.getTaskForm("t1").getCountersign();

        assertEquals("VETO", cs.getMode());
        assertEquals(2, cs.getTotal());
        assertEquals(1, cs.getApproveCount());
        assertEquals(1, cs.getPending());
        assertEquals(2, cs.getVotes().size());
        assertEquals("黄药师", cs.getVotes().get(1).getAssigneename());
    }

    @Test
    void getTaskFormAssemblesModelAndDefaultActions() {
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(buildAssemblyTree());
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of(
                contextVar("FLOW_LEAVE_N1.f001", "v1"),
                contextVar("FLOW_LEAVE_N1.f002", "v2")));
        FlowDefine define = new FlowDefine();
        define.setName("请假流程");
        when(defineDao.findById("def1")).thenReturn(define);

        TaskFormDto dto = service.getTaskForm("t1");

        assertEquals("v1", dto.getModel().get("f001"));
        assertEquals("v2", dto.getModel().get("f002"));
        assertEquals("提交", dto.getActions().get(0).getLabel());
        assertEquals("0", dto.getAllowTransfer());
        assertEquals("请假流程", dto.getFlowname());
    }

    @Test
    void getTaskFormEditableFieldBindAsInitialValue() {
        //可编辑字段配 bind（无 default）：初始值应取 bind 指向的上下文变量
        org.farm2.flow.engine.model.FieldBind bind = new org.farm2.flow.engine.model.FieldBind();
        bind.setBind("FLOW_LEAVE_START.f001");
        paras.setFieldBinds(java.util.Map.of("f001", bind));
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(buildAssemblyTree());
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of(
                contextVar("FLOW_LEAVE_START.f001", "年假")));
        FlowDefine define = new FlowDefine();
        define.setName("请假流程");
        when(defineDao.findById("def1")).thenReturn(define);

        TaskFormDto dto = service.getTaskForm("t1");

        //f001 可编辑，bind=FLOW_LEAVE_START.f001 → 初始值应为"年假"
        assertEquals("年假", dto.getModel().get("f001"));
        //f002 只读无 bind → 初始值取默认键 FLOW_LEAVE_N1.f002（无该变量，应为 null）
        assertEquals(null, dto.getModel().get("f002"));
    }

    @Test
    void getTaskFormEditableFieldDefaultOverridesBind() {
        //可编辑字段同时配 bind 和 default：default 优先
        org.farm2.flow.engine.model.FieldBind bind = new org.farm2.flow.engine.model.FieldBind();
        bind.setBind("FLOW_LEAVE_START.f001");
        bind.setDefaultkey("FLOW_LEAVE_N1.f002");
        paras.setFieldBinds(java.util.Map.of("f001", bind));
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(buildAssemblyTree());
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of(
                contextVar("FLOW_LEAVE_START.f001", "年假"),
                contextVar("FLOW_LEAVE_N1.f002", "默认值")));
        FlowDefine define = new FlowDefine();
        define.setName("请假流程");
        when(defineDao.findById("def1")).thenReturn(define);

        TaskFormDto dto = service.getTaskForm("t1");

        //default 优先于 bind → 应取 FLOW_LEAVE_N1.f002 的值
        assertEquals("默认值", dto.getModel().get("f001"));
    }

    @Test
    void getTaskFormUserDetailFieldResolvesBoundUserKey() {
        //用户详情（13）：模型值=关联变量所指上下文变量的当前值（用户登录名）
        org.farm2.flow.engine.model.FieldBind bind = new org.farm2.flow.engine.model.FieldBind();
        bind.setBind("HR_TRANSFER.targetUserKey");
        paras.setFieldBinds(java.util.Map.of("f013", bind));

        FormFieldNodeDto f = new FormFieldNodeDto();
        f.setFieldkey("f013");
        f.setName("调岗员工");
        f.setFieldtype("13");
        FormGroupNodeDto g = new FormGroupNodeDto();
        g.setGtype("1");
        g.setFields(List.of(f));
        FormTreeDto tree = new FormTreeDto();
        tree.setGroups(List.of(g));

        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(tree);
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of(
                contextVar("HR_TRANSFER.targetUserKey", "huangys")));
        when(defineDao.findById("def1")).thenReturn(new FlowDefine());

        TaskFormDto dto = service.getTaskForm("t1");

        assertEquals("huangys", dto.getModel().get("f013"));
    }

    @Test
    void getTaskFormForDebugInstanceUsesDraftNotPublished() {
        //试运行（DEBUG）实例：节点表单取草稿 getDraft，不查发布
        instance.setDebug("1");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getDraft("fd1")).thenReturn(buildAssemblyTree());
        when(variableDao.findValidByInstance("ins1")).thenReturn(List.of());
        FlowDefine define = new FlowDefine();
        define.setName("请假流程");
        when(defineDao.findById("def1")).thenReturn(define);

        TaskFormDto dto = service.getTaskForm("t1");

        //草稿表单正常装配；且关键回归：试运行不查发布表单
        assertEquals("ins1", dto.getInstanceid());
        verify(formVersionService, never()).getPublished(any());
    }

    private FormTreeDto buildAssemblyTree() {
        FormFieldNodeDto f1 = new FormFieldNodeDto();
        f1.setFieldkey("f001");
        f1.setName("审核意见");
        f1.setFieldtype("1");
        f1.setReadonly("0");
        FormFieldNodeDto f2 = new FormFieldNodeDto();
        f2.setFieldkey("f002");
        f2.setName("只读字段");
        f2.setFieldtype("1");
        f2.setReadonly("1");
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setGtype("1");
        group.setGreadonly("0");
        group.setFields(List.of(f1, f2));
        //明细组（快照空数组跳过场景）
        FormGroupNodeDto detailGroup = new FormGroupNodeDto();
        detailGroup.setGtype("2");
        detailGroup.setGroupkey("items");
        detailGroup.setName("明细材料");
        FormTreeDto t = new FormTreeDto();
        t.setGroups(List.of(group, detailGroup));
        return t;
    }

    private FlowRuntimeVariable contextVar(String vkey, String vvalue) {
        FlowRuntimeVariable v = new FlowRuntimeVariable();
        v.setVkey(vkey);
        v.setVtype("S");
        v.setVvalue(vvalue);
        return v;
    }

    //-------------------------------------------------------------------
    //实例管理能力（v0.8.4）：追加指派 / 代位办理

    @Test
    void appendAssigneeCreatesTaskAndRecord() {
        //追加指派：CAS 护栏 + 新待办（SOURCETASKID 链源任务、原执行人保留）+ APPEND 留痕记管理员
        instance.setCurrentnodeid("n1");//插入后复查：实例仍停留在该节点
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(taskDao.findTodoByInstanceAndNode("ins1", "n1")).thenReturn(List.of(task));
        LocalUser u2 = new LocalUser();
        u2.setState("1");
        when(localUserService.getLocalUserByLoginName("u2")).thenReturn(u2);
        when(versionDao.findById("ver1")).thenReturn(null);//通知取节点名：版本缺失退化为 null 图

        service.appendAssignee("t1", List.of("u2"));

        ArgumentCaptor<FlowRuntimeTask> tc = ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskDao).insert(tc.capture());
        assertEquals("u2", tc.getValue().getAssigneekey());
        assertEquals("t1", tc.getValue().getSourcetaskid());
        assertEquals("n1", tc.getValue().getNodeid());
        ArgumentCaptor<FlowRuntimeRecord> rc = ArgumentCaptor.forClass(FlowRuntimeRecord.class);
        verify(recordDao).insert(rc.capture());
        assertEquals(FlowRecordAction.APPEND, rc.getValue().getAction());
        assertEquals("u1", rc.getValue().getOperatorkey());
    }

    @Test
    void countersignAppendRejectsWhenBatchClosed() {
        //会签已收口：beginVote 抛错，不插任务，本人/派生票都不动
        task.setMikey("mk1");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        org.mockito.Mockito.doThrow(new RuntimeException("会签已收口，请刷新待办列表"))
                .when(countersignRuntime).beginVote("ins1", "mk1");

        assertThrows(RuntimeException.class,
                () -> service.appendAssignee("t1", List.of("u2")));
        verify(taskDao, never()).insert(any());
    }

    @Test
    void countersignAppendDedupIncludesDoneVoter() {
        //已投完票的 u2（STATE=2）仍被去重；u3 新增且派生票继承 MIKEY
        task.setMikey("mk1");
        instance.setCurrentnodeid("n1");
        FlowRuntimeTask doneU2 = task("done1", "2", "u2", "1");
        var view = new FlowCountersignRuntime.CsVoteView(
                null, List.of(task, doneU2));
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(countersignRuntime.beginVote("ins1", "mk1")).thenReturn(view);
        LocalUser u3 = new LocalUser();
        u3.setState("1");
        when(localUserService.getLocalUserByLoginName("u3")).thenReturn(u3);
        when(versionDao.findById("ver1")).thenReturn(null);

        service.appendAssignee("t1", List.of("u2", "u3"));

        ArgumentCaptor<FlowRuntimeTask> tc = ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskDao, times(1)).insert(tc.capture());
        assertEquals("u3", tc.getValue().getAssigneekey());
        assertEquals("mk1", tc.getValue().getMikey());
    }

    @Test
    void appendAssigneeRejectsWhenAllDuplicated() {
        //所选人均已在该节点待办：不插任务、不留痕，友好报错
        instance.setCurrentnodeid("n1");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(taskDao.findTodoByInstanceAndNode("ins1", "n1")).thenReturn(List.of(task));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.appendAssignee("t1", List.of("u1")));
        assertTrue(ex.getMessage().contains("无需追加"));
        verify(taskDao, never()).insert(any());
        verify(recordDao, never()).insert(any());
    }

    @Test
    void appendAssigneeVoidsInsertedWhenNodeMovedOn() {
        //并发兜底：插入后实例已离开该节点（他人抢先办结）→ 刚插入的待办作废并报错
        FlowRuntimeInstance movedOn = reloaded("1");
        movedOn.setCurrentnodeid("n9");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance, movedOn);
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(taskDao.findTodoByInstanceAndNode("ins1", "n1")).thenReturn(List.of(task));
        LocalUser u2 = new LocalUser();
        u2.setState("1");
        when(localUserService.getLocalUserByLoginName("u2")).thenReturn(u2);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.appendAssignee("t1", List.of("u2")));
        assertTrue(ex.getMessage().contains("实例状态已变化"));
        //新插入的待办被作废（不留悬空待办）；也不写 APPEND 留痕
        verify(taskDao).voidById(any());
        verify(recordDao,never()).insert(any());
    }

    //------------------------------------------------------------- 支路转交/追加护栏二分（M3-3）

    @Test
    void branchTransferUsesBranchGuardAndDerivedInherits() {
        //支路任务转交：guard 走令牌版、先于任务 CAS；派生待办继承支路身份
        task.setBranchedge("s1");
        LocalUser targetUser = new LocalUser();
        targetUser.setLoginname("u2");
        targetUser.setState("1");
        when(localUserService.getLocalUserByLoginName("u2")).thenReturn(targetUser);
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(branchDao.casTouchBranch("ins1", "s1", "n1")).thenReturn(1);
        when(taskDao.complete("t1", "TRANSFER", null, null)).thenReturn(1);

        var dto = new org.farm2.flow.dto.FlowTransferDto();
        dto.setTaskid("t1");
        dto.setTargetUserKey("u2");
        service.transfer(dto);

        verify(instanceDao, never()).casTouchForComplete(any(), any());
        ArgumentCaptor<FlowRuntimeTask> tc = ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskDao).insert(tc.capture());
        assertEquals("s1", tc.getValue().getBranchedge());
        //guard 先于任务行 CAS
        var io = org.mockito.Mockito.inOrder(branchDao, taskDao);
        io.verify(branchDao).casTouchBranch("ins1", "s1", "n1");
        io.verify(taskDao).complete("t1", "TRANSFER", null, null);
    }

    @Test
    void branchAppendGuardAndRecheckTokenCursor() {
        //支路追加：guard/复查都走令牌（token 游标仍 n1→通过）；新待办支路身份
        task.setBranchedge("s1");
        FlowBranchToken token = new FlowBranchToken();
        token.setCurrentnodeid("n1");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(branchDao.casTouchBranch("ins1", "s1", "n1")).thenReturn(1);
        when(taskDao.findTodoByInstanceAndNode("ins1", "n1")).thenReturn(List.of(task));
        when(branchDao.findActiveByEdge("ins1", "s1")).thenReturn(token);
        LocalUser u2 = new LocalUser();
        u2.setState("1");
        when(localUserService.getLocalUserByLoginName("u2")).thenReturn(u2);
        when(versionDao.findById("ver1")).thenReturn(null);

        service.appendAssignee("t1", List.of("u2"));

        ArgumentCaptor<FlowRuntimeTask> tc = ArgumentCaptor.forClass(FlowRuntimeTask.class);
        verify(taskDao).insert(tc.capture());
        assertEquals("s1", tc.getValue().getBranchedge());
        verify(taskDao, never()).voidById(any());
    }

    @Test
    void branchAppendVoidsInsertedWhenTokenMovedOn() {
        //复查时 token 游标已离开（CURRENTNODEID=n9）：刚插入待办作废
        task.setBranchedge("s1");
        FlowBranchToken token = new FlowBranchToken();
        token.setCurrentnodeid("n9");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);
        when(branchDao.casTouchBranch("ins1", "s1", "n1")).thenReturn(1);
        when(taskDao.findTodoByInstanceAndNode("ins1", "n1")).thenReturn(List.of(task));
        when(branchDao.findActiveByEdge("ins1", "s1")).thenReturn(token);
        LocalUser u2 = new LocalUser();
        u2.setState("1");
        when(localUserService.getLocalUserByLoginName("u2")).thenReturn(u2);

        assertThrows(RuntimeException.class,
                () -> service.appendAssignee("t1", List.of("u2")));
        verify(taskDao).voidById(any());
        verify(recordDao, never()).insert(any());
    }

    @Test
    void completeOnBehalfBypassesOwnershipAndMarksAdmin() {
        //代位办理：任务归属 emp9，当前用户 u1 可直接办理；留痕记 u1 +【管理员代位】
        task.setAssigneekey("emp9");
        when(taskDao.findById("t1")).thenReturn(task);
        //三次 findById：①assertNotDebug 守卫 ②doComplete 起步校验 ③引擎返回后重载（办结）
        when(instanceDao.findById("ins1")).thenReturn(instance, instance, reloaded("2"));
        when(instanceDao.casTouchForComplete("ins1", "n1")).thenReturn(true);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(formVersionService.getPublished("fd1")).thenReturn(tree);
        when(formValidator.validate(any(), any(), anyBoolean())).thenReturn(List.of());
        when(variableFactory.create(any(), any(), any(), any())).thenReturn(List.of());
        when(taskDao.complete("t1", "1", null, null)).thenReturn(1);
        when(defineDao.findById("def1")).thenReturn(null);//refreshTitle 无定义早退

        FlowTaskCompleteDto dto = new FlowTaskCompleteDto();
        dto.setTaskid("t1");
        dto.setActionValue("1");
        FlowInstanceSummaryDto summary = service.completeOnBehalf(dto);

        //异步入队：当前用户为操作人、testRunner 语义不介入（worker 据实例非 DEBUG 正常派单）
        verify(segmentService).enqueue(anyString(),
                eq("COMPLETE"), anyString(), eq("u1"),
                any(), eq("NONE"), eq("NONE"));
        ArgumentCaptor<FlowRuntimeRecord> rc = ArgumentCaptor.forClass(FlowRuntimeRecord.class);
        verify(recordDao).insert(rc.capture());
        assertEquals(FlowRecordAction.SUBMIT, rc.getValue().getAction());
        assertEquals("u1", rc.getValue().getOperatorkey());
        assertEquals("【管理员代位】", rc.getValue().getComment());
        assertEquals("ins1", summary.getId());
    }

    @Test
    void completeOnBehalfRejectsDebugInstance() {
        //试运行实例不走管理端代位（其派单/清理语义由设计器试运行收口）
        instance.setDebug("1");
        task.setAssigneekey("emp9");
        when(taskDao.findById("t1")).thenReturn(task);
        when(instanceDao.findById("ins1")).thenReturn(instance);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> {
            FlowTaskCompleteDto dto = new FlowTaskCompleteDto();
            dto.setTaskid("t1");
            service.completeOnBehalf(dto);
        });
        assertTrue(ex.getMessage().contains("试运行实例"));
        verify(segmentService, never()).enqueue(any(), any(), any(), any(), any(), any());
    }

    //--------------------------------------------------------------------
    //全员在途申请单计数（HR 门户驾驶舱"今日 HR 待办"分组，不按办理人过滤）

    @Test
    void countActiveInstancesDelegatesForEnabledKey() {
        //启用分组：透传 DAO 并回传计数
        when(flowBiztypeService.allKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        when(flowBiztypeService.enabledKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        when(taskDao.countActiveInstancesByPortalType("onboard")).thenReturn(3);
        assertEquals(3, service.countActiveInstancesByPortalType("onboard"));
        verify(taskDao).countActiveInstancesByPortalType("onboard");
    }

    @Test
    void countActiveInstancesDisabledKeyReturnsZeroWithoutDbCall() {
        //禁用分组不单独计数（其只打禁用标签的在途单由"其他流程"兜底组计入，件数守恒）：
        //KPI 卡对禁用 key 依此归 0，且不带禁用 key 查库
        when(flowBiztypeService.allKeys()).thenReturn(java.util.Set.of("onboard", "regular"));
        when(flowBiztypeService.enabledKeys()).thenReturn(java.util.Set.of("onboard"));
        assertEquals(0, service.countActiveInstancesByPortalType("regular"));
        verify(taskDao, never()).countActiveInstancesByPortalType(any());
    }

    @Test
    void pagePortalTodosEnrichesAndPaginates() {
        //行富化：版本图节点名 + 发起人姓名（查不到退登录名）；分页参数夹取
        when(flowBiztypeService.enabledKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        Map<String, Object> row = new HashMap<>();
        row.put("MY_TASK_ID", "t1");
        row.put("INSTANCEID", "ins1");
        row.put("NODEID", "n1");
        row.put("VERSIONID", "ver1");
        row.put("STARTERKEY", "s1");
        row.put("TITLE", "张三的入职审批");
        row.put("ARRIVETIME", "20261014090000");
        when(taskDao.pagePortalTodos(org.mockito.ArgumentMatchers.eq(List.of("onboard")),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.eq(0),
                org.mockito.ArgumentMatchers.eq(20), org.mockito.ArgumentMatchers.nullable(String.class)))
                .thenReturn(List.of(row));
        when(taskDao.countPortalTodos(List.of("onboard"), null, null)).thenReturn(1);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        //SQL 已 JOIN 带出 STARTERNAME，不应再补查
        row.put("STARTERNAME", "李四");

        PortalFlowPageQuery q = new PortalFlowPageQuery();
        q.setPortalType("onboard");
        DataResult result = service.pagePortalTodos(q);

        assertEquals(1, result.getTotalSize());
        Map<String, Object> out = result.getData().get(0);
        assertEquals("初审", out.get("NODENAME"));
        assertEquals("李四", out.get("STARTERNAME"));
        //SQL 已带出姓名，不再逐人补查
        verify(localUserService, never()).getLocalUserByLoginName(anyString());
    }

    @Test
    void pagePortalNullTypeMeansAllFlowsWithoutTypeFilter() {
        //缺省=真全量：include/exclude 两个集合都传 null；keyword trim 后包 %；超大页码 offset 夹到非负
        when(taskDao.pagePortalTodos(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.nullable(String.class)))
                .thenReturn(List.of());
        when(taskDao.countPortalTodos(any(), any(), any())).thenReturn(0);

        PortalFlowPageQuery q = new PortalFlowPageQuery();
        q.setKeyword("  调岗  ");
        q.setPage(30_000_000);
        q.setPageSize(100);
        service.pagePortalTodos(q);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<String>> includeCap =
                ArgumentCaptor.forClass(java.util.Collection.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<String>> excludeCap =
                ArgumentCaptor.forClass(java.util.Collection.class);
        ArgumentCaptor<String> kwCap = ArgumentCaptor.forClass(String.class);
        verify(taskDao).pagePortalTodos(includeCap.capture(), excludeCap.capture(), kwCap.capture(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.eq(100),
                org.mockito.ArgumentMatchers.nullable(String.class));
        assertNull(includeCap.getValue());
        assertNull(excludeCap.getValue());
        assertEquals("%调岗%", kwCap.getValue());
    }

    @Test
    void pagePortalOtherOnlyExcludesAllEnabledTypes() {
        //otherOnly：include=null、exclude=启用分组全集（未打标/只打禁用标签的流程由此反选进入"其他流程"组）
        when(flowBiztypeService.enabledKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        when(taskDao.pagePortalTodos(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.nullable(String.class)))
                .thenReturn(List.of());
        when(taskDao.countPortalTodos(any(), any(), any())).thenReturn(0);

        PortalFlowPageQuery q = new PortalFlowPageQuery();
        q.setOtherOnly(Boolean.TRUE);
        service.pagePortalTodos(q);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<String>> excludeCap =
                ArgumentCaptor.forClass(java.util.Collection.class);
        verify(taskDao).pagePortalTodos(org.mockito.ArgumentMatchers.isNull(), excludeCap.capture(),
                org.mockito.ArgumentMatchers.nullable(String.class),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.nullable(String.class));
        assertEquals(java.util.Set.of("onboard", "regular", "leave"),
                new java.util.HashSet<>(excludeCap.getValue()));
    }

    @Test
    void pagePortalRejectsOtherOnlyWithPortalType() {
        //互斥：otherOnly 与 portalType 同传必须业务报错，且不触库
        PortalFlowPageQuery q = new PortalFlowPageQuery();
        q.setOtherOnly(Boolean.TRUE);
        q.setPortalType("onboard");
        assertThrows(RuntimeException.class, () -> service.pagePortalTodos(q));
        verify(taskDao, never()).pagePortalTodos(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.nullable(String.class));
    }

    @Test
    void countActiveInstancesOtherPassesAllEnabledKeys() {
        //兜底组计数：服务层取启用分组全集作反选集透传 DAO，分组新增/禁用自动进入口径
        when(flowBiztypeService.enabledKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        when(taskDao.countActiveInstancesOther(any())).thenReturn(2);
        assertEquals(2, service.countActiveInstancesOther());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<String>> cap =
                ArgumentCaptor.forClass(java.util.Collection.class);
        verify(taskDao).countActiveInstancesOther(cap.capture());
        assertEquals(java.util.Set.of("onboard", "regular", "leave"),
                new java.util.HashSet<>(cap.getValue()));
    }

    @Test
    void pagePortalInstancesRejectsOtherOnly() {
        //在途实例链不支持"其他流程"：显式报错，不静默退化成三类合集
        PortalFlowPageQuery q = new PortalFlowPageQuery();
        q.setOtherOnly(Boolean.TRUE);
        assertThrows(RuntimeException.class, () -> service.pagePortalInstances(q));
        verify(taskDao, never()).pagePortalInstances(any(), any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void pagePortalMissingStarterNameFallsBackToLookup() {
        //JOIN 不到发起人（账号已删）时补查，仍缺失退登录名
        when(flowBiztypeService.enabledKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        Map<String, Object> row = new HashMap<>();
        row.put("MY_TASK_ID", "t1");
        row.put("INSTANCEID", "ins1");
        row.put("NODEID", "n1");
        row.put("VERSIONID", "ver1");
        row.put("STARTERKEY", "gone");
        when(taskDao.pagePortalTodos(org.mockito.ArgumentMatchers.eq(List.of("onboard")),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.eq(0),
                org.mockito.ArgumentMatchers.eq(20), org.mockito.ArgumentMatchers.nullable(String.class)))
                .thenReturn(List.of(row));
        when(taskDao.countPortalTodos(List.of("onboard"), null, null)).thenReturn(1);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        when(localUserService.getLocalUserByLoginName("gone")).thenReturn(null);

        PortalFlowPageQuery q = new PortalFlowPageQuery();
        q.setPortalType("onboard");
        DataResult result = service.pagePortalTodos(q);
        assertEquals("gone", result.getData().get(0).get("STARTERNAME"));
    }

    @Test
    void pagePortalInstancesCarriesCurrentTaskId() {
        when(flowBiztypeService.enabledKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        Map<String, Object> row = new HashMap<>();
        row.put("INSTANCEID", "ins1");
        row.put("NODEID", "n1");
        row.put("VERSIONID", "ver1");
        row.put("STARTERKEY", "s1");
        when(taskDao.pagePortalInstances(org.mockito.ArgumentMatchers.eq(List.of("leave")),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.eq(20),
                org.mockito.ArgumentMatchers.eq(10),
                org.mockito.ArgumentMatchers.nullable(String.class))).thenReturn(List.of(row));
        when(taskDao.countPortalInstances(List.of("leave"), null)).thenReturn(1);
        when(versionDao.findById("ver1")).thenReturn(version);
        when(graphLoader.load(version)).thenReturn(graph);
        //CURRENTTASKID 由 SQL 子查询带出，不再逐行 findTodoByInstance
        row.put("CURRENTTASKID", "t1");
        row.put("STARTERNAME", "s1");

        PortalFlowPageQuery q = new PortalFlowPageQuery();
        q.setPortalType("leave");
        q.setPage(3);
        q.setPageSize(10);
        DataResult result = service.pagePortalInstances(q);

        assertEquals("t1", result.getData().get(0).get("CURRENTTASKID"));
        assertEquals("s1", result.getData().get(0).get("STARTERNAME"));
        assertEquals("初审", result.getData().get(0).get("NODENAME"));
        //page=3/size=10 → offset 20 透传；第 5 参=当前登录人（CANHANDLE/MY_TASK_ID 判定依据）
        verify(taskDao).pagePortalInstances(org.mockito.ArgumentMatchers.eq(List.of("leave")),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.eq(20),
                org.mockito.ArgumentMatchers.eq(10),
                org.mockito.ArgumentMatchers.nullable(String.class));
        verify(taskDao, never()).findTodoByInstance(anyString());
    }

    @Test
    void pagePortalRejectsIllegalTypeAndClampsSize() {
        //不存在的 key（且未启用集为空时也兜底）：两类入口都拒绝且不触库
        when(flowBiztypeService.enabledKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        PortalFlowPageQuery bad = new PortalFlowPageQuery();
        bad.setPortalType("nope");
        assertThrows(RuntimeException.class, () -> service.pagePortalTodos(bad));
        assertThrows(RuntimeException.class, () -> service.pagePortalInstances(bad));
        verify(taskDao, never()).pagePortalTodos(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.nullable(String.class));
    }

    @Test
    void countActiveInstancesRejectsIllegalKeyWithoutDbCall() {
        //null/空白/未知值/大写均非法（表中不存在）：业务话术拦截，绝不带脏参数查库
        when(flowBiztypeService.allKeys()).thenReturn(java.util.Set.of("onboard", "regular", "leave"));
        for (String bad : new String[]{null, "", "  ", "probation", "ONBOARD"}) {
            RuntimeException ex = assertThrows(RuntimeException.class,
                    () -> service.countActiveInstancesByPortalType(bad));
            assertTrue(ex.getMessage().contains("非法的门户业务类型"),
                    "key=[" + bad + "] 应被拒绝");
        }
        verify(taskDao, never()).countActiveInstancesByPortalType(any());
    }
}
