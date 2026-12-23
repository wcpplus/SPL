package org.farm2.service.portal;

import org.farm2.flow.dto.PortalFlowPageQuery;
import org.farm2.flow.service.FlowTaskServiceInter;
import org.farm2.perf.dto.cycle.ActiveCyclePageView;
import org.farm2.perf.dto.cycle.ActiveCycleQuery;
import org.farm2.perf.dto.cycle.ActiveCycleRowView;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dto.interview.InterviewPendingCycleCount;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfInterviewServiceInter;
import org.farm2.perf.service.PerfTargetServiceInter;
import org.farm2.hr.dto.HrContractExpire30dDto;
import org.farm2.hr.dto.HrLifeEventMonthCountDto;
import org.farm2.hr.dto.HrLifeTrendPointDto;
import org.farm2.hr.dto.HrSeriesStructureItemDto;
import org.farm2.hr.service.HrContractServiceInter;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.service.portal.dto.PageResultDto;
import org.farm2.service.portal.dto.PortalContractQueryDto;
import org.farm2.service.portal.dto.PortalContractRowDto;
import org.farm2.service.portal.dto.PortalHrSummaryDto;
import org.farm2.service.portal.dto.PortalInstanceRowDto;
import org.farm2.service.portal.dto.PortalLifecycleStageDto;
import org.farm2.service.portal.dto.PortalPerfCycleQueryDto;
import org.farm2.service.portal.dto.PortalPerfCycleRowDto;
import org.farm2.service.portal.dto.PortalPerfStageDto;
import org.farm2.service.portal.dto.PortalRosterQueryDto;
import org.farm2.service.portal.dto.PortalRosterRowDto;
import org.farm2.service.portal.dto.PortalTargetTreeDto;
import org.farm2.service.portal.dto.PortalTodoGroupDto;
import org.farm2.service.portal.dto.PortalTodoRowDto;
import org.farm2.service.portal.service.impl.PortalHrServiceImpl;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HR 驾驶舱聚合装配：快照分桶（未入职排管理员由分类器单点收口）、本月交集、各组计数同源、深链。
 */
@ExtendWith(MockitoExtension.class)
class PortalHrServiceImplTest {

    @Mock private HrEmpStatusClassifier classifier;
    @Mock private HrEmpLifecycleServiceInter lifecycleService;
    @Mock private HrEmpPositionServiceInter empPositionService;
    @Mock private HrContractServiceInter contractService;
    @Mock private FlowTaskServiceInter flowTaskService;
    @Mock private org.farm2.flow.service.FlowBiztypeServiceInter flowBiztypeService;
    @Mock private HrEmpRosterServiceInter rosterService;
    @Mock private PerfCycleServiceInter perfCycleService;
    @Mock private PerfTargetServiceInter perfTargetService;
    @Mock private PerfInterviewServiceInter perfInterviewService;
    @InjectMocks private PortalHrServiceImpl service;

    /** P6-4 六档夹具：确认中 2、执行中 1，其余 0；总数 3（PERF 待办组 count 断言用） */
    private Map<String, Integer> perfStageCounts() {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("2", 2);
        m.put("3", 1);
        m.put("4", 0);
        m.put("5", 0);
        m.put("6", 0);
        m.put("7", 0);
        return m;
    }

    /** 三行系统保留分组（与 FlowBiztypeSeedEnum 种子同构：启用、级别 紧急/重要/普通、排序 1/2/3） */
    private List<org.farm2.flow.domain.FlowBiztype> seedBiztypes() {
        List<org.farm2.flow.domain.FlowBiztype> list = new ArrayList<>();
        list.add(biztype("onboard", "入职审批", "URGENT", 1));
        list.add(biztype("regular", "转正审批", "IMPORTANT", 2));
        list.add(biztype("leave", "离职办理", "NORMAL", 3));
        return list;
    }

    private org.farm2.flow.domain.FlowBiztype biztype(String key, String name, String plevel, int sortcode) {
        org.farm2.flow.domain.FlowBiztype t = new org.farm2.flow.domain.FlowBiztype();
        t.setTypekey(key);
        t.setName(name);
        t.setPlevel(plevel);
        t.setState("1");
        t.setSortcode(sortcode);
        return t;
    }

    /** 反射造快照（构造器包私有）：universe 7 人，u0 未入职、u1 试用、u2/u2b 正式、u3 离职、u4 退休；
     *  admin 为 TYPE='3' 管理员，放入 adminKeys——未入职差集由分类器快照内部单点排除 */
    private HrEmpStatusClassifier.Snapshot snapshot() {
        Set<String> universe = new HashSet<>(List.of("u0", "u1", "u2", "u2b", "u3", "u4", "admin"));
        Map<String, String> codes = new HashMap<>();
        codes.put("u1", "1");
        codes.put("u2", "2");
        codes.put("u2b", "2");
        codes.put("u3", "3");
        codes.put("u4", "4");
        try {
            java.lang.reflect.Constructor<HrEmpStatusClassifier.Snapshot> ctor =
                    HrEmpStatusClassifier.Snapshot.class.getDeclaredConstructor(
                            Set.class, Map.class, Set.class, Map.class, Set.class);
            ctor.setAccessible(true);
            return ctor.newInstance(universe, codes, Set.of("u2b"), new HashMap<>(), Set.of("admin"));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void assemblesAllSectionsWithClassifierSnapshot() {
        when(classifier.load()).thenReturn(snapshot());
        //admin 是 TYPE=3 管理员：已在快照 adminKeys 内，未入职差集由分类器单点排除；u0 才是唯一未入职
        //本月离职事件命中 u3/u4/外人x，与快照 3/4 交集=2
        when(lifecycleService.findActiveUserKeysByEventRange(anyString(), anyString(), any()))
                .thenReturn(new HashSet<>(List.of("u3", "u4", "x")));
        HrLifeEventMonthCountDto month = new HrLifeEventMonthCountDto();
        month.setEntry(8);
        month.setRegular(3);
        month.setLeave(2);
        when(lifecycleService.countLifeEventsByRange(anyString(), anyString())).thenReturn(month);
        when(empPositionService.countTransferUsers(anyString(), anyString())).thenReturn(1);
        when(lifecycleService.listMonthlyEntryLeaveTrend(anyString(), anyString())).thenReturn(List.of(
                new HrLifeTrendPointDto("202605", 4, 1), new HrLifeTrendPointDto("202610", 8, 2)));
        when(empPositionService.listSeriesStructure()).thenReturn(List.of(
                new HrSeriesStructureItemDto("s1", "技术序列", 132),
                new HrSeriesStructureItemDto("s2", "销售序列", 8)));
        when(flowBiztypeService.findAllCached()).thenReturn(seedBiztypes());
        when(flowTaskService.countActiveInstancesByPortalType("onboard")).thenReturn(3);
        when(flowTaskService.countActiveInstancesByPortalType("regular")).thenReturn(3);
        when(flowTaskService.countActiveInstancesByPortalType("leave")).thenReturn(1);
        when(flowTaskService.countActiveInstancesOther()).thenReturn(2);
        when(contractService.countExpiringUsers30d(any())).thenReturn(
                new HrContractExpire30dDto(5, "20261111"));
        when(contractService.countExpiringContracts60d(any())).thenReturn(7);
        when(perfCycleService.countActiveGroupByCstate()).thenReturn(perfStageCounts());
        //P6-9：两周期共 8 条未完成点评面谈（含缺口），PERF 组副标题动态报数
        when(perfInterviewService.pendingCountByCycle()).thenReturn(List.of(
                new InterviewPendingCycleCount("c7", 5),
                new InterviewPendingCycleCount("c6", 3)));

        PortalHrSummaryDto dto = service.buildSummary();

        //KPI：在职=试用 u1 + 正式 u2/u2b（含推定 u2b）=3；入职/离职取事件；转正=流程计数；合同=按人数
        assertEquals(3, dto.getKpi().getActiveTotal());
        assertEquals(8, dto.getKpi().getEntryThisMonth());
        assertEquals(2, dto.getKpi().getLeaveThisMonth());
        assertEquals(3, dto.getKpi().getRegularPending());
        assertEquals(5, dto.getKpi().getContractExpire30d());
        //5 节点：未入职=1（差集排除管理员由分类器快照内部完成）、试用1、正式2、离职当月2、离职库2
        Map<String, Integer> stageCounts = new HashMap<>();
        Map<String, Boolean> monthOnly = new HashMap<>();
        for (PortalLifecycleStageDto s : dto.getLifecycle()) {
            stageCounts.put(s.getStage(), s.getCount());
            monthOnly.put(s.getStage(), s.getMonthOnly());
        }
        assertEquals(1, stageCounts.get("NOT_ONBOARD"));
        assertEquals(1, stageCounts.get("PROBATION"));
        assertEquals(2, stageCounts.get("REGULAR"));
        assertEquals(2, stageCounts.get("LEAVE_THIS_MONTH"));
        assertEquals(2, stageCounts.get("ARCHIVED"));
        assertEquals(Boolean.TRUE, monthOnly.get("LEAVE_THIS_MONTH"));
        assertNull(monthOnly.get("ARCHIVED"));
        //趋势透传 yyyyMM
        assertEquals(List.of("202605", "202610"), dto.getMonthlyTrend().getMonths());
        assertEquals(List.of(4, 8), dto.getMonthlyTrend().getEntry());
        //环图中心数=扇区合计
        assertEquals(140, dto.getSeriesStructure().getTotal());
        assertEquals(2, dto.getSeriesStructure().getItems().size());
        //本月四格
        assertEquals(8, dto.getMonthlyChanges().getEntry());
        assertEquals(3, dto.getMonthlyChanges().getRegular());
        assertEquals(1, dto.getMonthlyChanges().getTransfer());
        assertEquals(2, dto.getMonthlyChanges().getLeave());
        //六待办组：顺序/计数/级别/深链（OTHER 兜底组位于离职与合同组之间，PERF 绩效组垫底）；
        //动态分组 DTO 直发 portalType/icon/note（门户原地弹窗用，免前端组名反查）
        List<PortalTodoGroupDto> groups = dto.getTodoGroups();
        assertEquals(6, groups.size());
        assertEquals("ONBOARD", groups.get(0).getGroup());
        assertEquals("FLOW", groups.get(0).getKind());
        assertEquals(3, groups.get(0).getCount());
        assertEquals("URGENT", groups.get(0).getPriority());
        assertEquals("/system/flowcenter/flowinstance?portalType=onboard", groups.get(0).getDeepLink());
        assertEquals("onboard", groups.get(0).getPortalType());
        assertEquals("REGULAR", groups.get(1).getGroup());
        assertEquals("regular", groups.get(1).getPortalType());
        assertEquals(1, groups.get(2).getCount());
        PortalTodoGroupDto otherGroup = groups.get(3);
        assertEquals("OTHER", otherGroup.getGroup());
        assertEquals("其他流程", otherGroup.getTitle());
        assertEquals("FLOW", otherGroup.getKind());
        assertEquals(2, otherGroup.getCount());
        assertEquals("NORMAL", otherGroup.getPriority());
        assertEquals("/system/flowcenter/flowinstance", otherGroup.getDeepLink());
        PortalTodoGroupDto contractGroup = groups.get(4);
        assertEquals("CONTRACT_EXPIRE", contractGroup.getGroup());
        assertEquals(7, contractGroup.getCount());
        assertEquals("/system/hrcontract?EXPIRE_STATUS=2,3&HR_STATUS=1,2", contractGroup.getDeepLink());
        //P6-4 绩效硬编码组：kind=PERF、count=六档求和(2+1=3)、深链回后台周期页、无 portalType
        PortalTodoGroupDto perfGroup = groups.get(5);
        assertEquals("PERF", perfGroup.getGroup());
        assertEquals("绩效考核", perfGroup.getTitle());
        assertEquals("PERF", perfGroup.getKind());
        assertEquals(3, perfGroup.getCount());
        assertEquals("NORMAL", perfGroup.getPriority());
        assertEquals("/system/perfcycle", perfGroup.getDeepLink());
        assertNull(perfGroup.getPortalType());
        //P6-9：大数字仍是周期数 3，副标题另报点评面谈待办合计 8
        assertEquals("进行中3个周期 · 点评面谈待办 8 条", perfGroup.getNote());
        assertEquals("20261111", dto.getContractRemind().getNearestEnd());

        //关键入参守护：本月离职事件码正是 3,4（退休不漏、入职不混）
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<String>> eventCap =
                ArgumentCaptor.forClass(java.util.Collection.class);
        verify(lifecycleService).findActiveUserKeysByEventRange(anyString(), anyString(), eventCap.capture());
        assertEquals(Set.of("3", "4"), new HashSet<>(eventCap.getValue()));

        //合同 IN 集合=快照状态{1,2}：试用 u1 + 正式 u2/u2b（推定照算），不含离职
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<String>> contractCap =
                ArgumentCaptor.forClass(java.util.Collection.class);
        verify(contractService).countExpiringUsers30d(contractCap.capture());
        assertEquals(Set.of("u1", "u2", "u2b"), new HashSet<>(contractCap.getValue()));
    }

    @Test
    void todoGroupsRenderCustomAndSkipDisabled() {
        //动态渲染：自建分组（transfer 调岗）进待办组；禁用分组（leave）不出组、不计数；
        //只打禁用标签的在途单由 OTHER 兜底计入（件数守恒由 flow 层反选集保证）
        when(classifier.load()).thenReturn(snapshot());
        when(lifecycleService.findActiveUserKeysByEventRange(anyString(), anyString(), any()))
                .thenReturn(new HashSet<>(List.of("u3", "u4")));
        when(lifecycleService.countLifeEventsByRange(anyString(), anyString()))
                .thenReturn(new HrLifeEventMonthCountDto());
        when(lifecycleService.listMonthlyEntryLeaveTrend(anyString(), anyString())).thenReturn(List.of());
        when(empPositionService.listSeriesStructure()).thenReturn(List.of());
        when(contractService.countExpiringUsers30d(any())).thenReturn(new HrContractExpire30dDto(0, null));
        List<org.farm2.flow.domain.FlowBiztype> types = seedBiztypes();
        types.get(2).setState("0");//leave 禁用
        types.add(biztype("transfer", "调岗审批", "NORMAL", 4));
        when(flowBiztypeService.findAllCached()).thenReturn(types);
        when(flowTaskService.countActiveInstancesByPortalType("onboard")).thenReturn(1);
        when(flowTaskService.countActiveInstancesByPortalType("regular")).thenReturn(2);
        when(flowTaskService.countActiveInstancesByPortalType("transfer")).thenReturn(5);
        when(flowTaskService.countActiveInstancesOther()).thenReturn(9);
        when(perfCycleService.countActiveGroupByCstate()).thenReturn(perfStageCounts());

        List<PortalTodoGroupDto> groups = service.buildSummary().getTodoGroups();

        //组序=分组表排序号：onboard/regular/(leave 禁用跳过)/transfer/OTHER/CONTRACT_EXPIRE/PERF
        assertEquals(List.of("ONBOARD", "REGULAR", "TRANSFER", "OTHER", "CONTRACT_EXPIRE", "PERF"),
                groups.stream().map(PortalTodoGroupDto::getGroup).toList());
        assertEquals("调岗审批", groups.get(2).getTitle());
        assertEquals(5, groups.get(2).getCount());
        assertEquals("transfer", groups.get(2).getPortalType());
        //禁用分组不发起计数查询（其单由 OTHER 兜底计入）
        verify(flowTaskService, never()).countActiveInstancesByPortalType("leave");
        //绩效组计数与六档夹具同源（2+1=3）
        assertEquals(3, groups.get(5).getCount());
        //无点评面谈待办时副标题留空，前端走兜底文案
        assertNull(groups.get(5).getNote());
    }

    @Test
    void pageTodosRowWithOnlyDisabledTagFallsToOther() {
        //行只打禁用标签：归"其他流程"/NORMAL（firstMatch 只认启用分组）
        List<org.farm2.flow.domain.FlowBiztype> types = seedBiztypes();
        types.get(0).setState("0");//onboard 禁用
        when(flowBiztypeService.findAllCached()).thenReturn(types);
        Map<String, Object> r = new HashMap<>();
        r.put("INSTANCEID", "i1");
        r.put("MY_TASK_ID", "t1");
        r.put("ASSIGNEE_NAMES", "王五");
        r.put("PORTALTYPES", "onboard");
        when(flowTaskService.pagePortalTodos(any()))
                .thenReturn(new DataResult(List.of(r), 1, 1, 20));

        PortalTodoRowDto row = service.pageTodos(new PortalFlowPageQuery()).getData().get(0);
        assertEquals("其他流程", row.getGroupName());
        assertEquals("NORMAL", row.getPriority());
    }

    @Test
    void pageTodosMapsFlowRowsWithGroupMeta() {
        when(flowBiztypeService.findAllCached()).thenReturn(seedBiztypes());
        Map<String, Object> r = new HashMap<>();
        r.put("MY_TASK_ID", "t1");
        r.put("INSTANCEID", "i1");
        r.put("TITLE", "张三的转正审批");
        r.put("FLOWNAME", "转正流程");
        r.put("STARTERNAME", "张三");
        r.put("ARRIVETIME", "20261014090000");
        r.put("ASSIGNEE_NAMES", "李四,王五");
        r.put("CANHANDLE", "1");
        when(flowTaskService.pagePortalTodos(any())).thenReturn(new DataResult(List.of(r), 1, 1, 1));

        PortalFlowPageQuery q = new PortalFlowPageQuery();
        q.setPortalType("regular");
        PageResultDto<PortalTodoRowDto> page = service.pageTodos(q);

        assertEquals(1, page.getTotalSize());
        PortalTodoRowDto row = page.getData().get(0);
        //实例聚合行：本人可办任务 id 与办理人聚合串正确映射
        assertEquals("t1", row.getMyTaskId());
        assertEquals(List.of("李四", "王五"), row.getAssigneeNames());
        assertEquals("转正流程", row.getFlowName());
        assertEquals("转正审批", row.getGroupName());
        assertEquals("IMPORTANT", row.getPriority());
        assertEquals(Boolean.TRUE, row.getCanHandle());
    }

    @Test
    void pageInstancesMapsRows() {
        Map<String, Object> r = new HashMap<>();
        r.put("INSTANCEID", "i1");
        r.put("TITLE", "入职单");
        r.put("FLOWNAME", "入职流程");
        r.put("STARTERNAME", "李四");
        r.put("NODENAME", "部门审批");
        r.put("STARTTIME", "20261001090000");
        r.put("CURRENTTASKID", "t9");
        when(flowTaskService.pagePortalInstances(any()))
                .thenReturn(new DataResult(List.of(r), 1, 1, 1));

        PageResultDto<PortalInstanceRowDto> page = service.pageInstances(new PortalFlowPageQuery());
        PortalInstanceRowDto row = page.getData().get(0);
        assertEquals("i1", row.getInstanceId());
        assertEquals("运行中", row.getStateName());
        assertEquals("部门审批", row.getCurrentNode());
        assertEquals("t9", row.getCurrentTaskId());
        //行未带 CANHANDLE/MY_TASK_ID（他人实例）→ 不可办理，前端只显示详情
        assertEquals(Boolean.FALSE, row.getCanHandle());
        assertNull(row.getMyTaskId());
    }

    @Test
    void pageInstancesMapsOwnHandleableTask() {
        //本人是该实例在途待办办理人：CANHANDLE=1 + MY_TASK_ID 透出，前端据此显示"办理"并用本人任务 id
        Map<String, Object> r = new HashMap<>();
        r.put("INSTANCEID", "i2");
        r.put("TITLE", "转正单");
        r.put("CURRENTTASKID", "t-other");
        r.put("CANHANDLE", "1");
        r.put("MY_TASK_ID", "t-mine");
        when(flowTaskService.pagePortalInstances(any()))
                .thenReturn(new DataResult(List.of(r), 1, 1, 1));

        PortalInstanceRowDto row = service.pageInstances(new PortalFlowPageQuery()).getData().get(0);
        assertEquals(Boolean.TRUE, row.getCanHandle());
        assertEquals("t-mine", row.getMyTaskId());
        //他人任务 id 仍保留在 currentTaskId，但前端办理只用 myTaskId，不会误拿他人任务去办理
        assertEquals("t-other", row.getCurrentTaskId());
    }

    @Test
    void pageRosterNotOnboardStatusCodeDefaultsToZero() {
        //roster 富化对未入职不放 STATUSCODE → 门户行归一 "0"/未入职（前端按 0 染灰）
        Map<String, Object> r = new HashMap<>();
        r.put("LOGINNAME", "u9");
        r.put("NAME", "新人");
        r.put("STATUSCODE", null);
        when(rosterService.searchRoster(any(), isNull(), isNull()))
                .thenReturn(new DataResult(List.of(r), 1, 1, 1));

        PortalRosterQueryDto q = new PortalRosterQueryDto();
        q.setHrStatus(List.of("0"));
        PortalRosterRowDto row = service.pageRoster(q).getData().get(0);
        assertEquals("0", row.getStatusCode());
        assertEquals("未入职", row.getStatusName());
    }

    @Test
    void pageRosterEntryMonthUsesAllStatusesAndEntryEventKeyset() {
        when(rosterService.searchRoster(any(), isNull(), anyCollection()))
                .thenReturn(new DataResult(List.of(), 0, 1, 20));
        when(lifecycleService.findActiveUserKeysByEventRange(anyString(), anyString(), any()))
                .thenReturn(Set.of("u1"));

        PortalRosterQueryDto q = new PortalRosterQueryDto();
        q.setPreset("entryMonth");
        service.pageRoster(q);

        ArgumentCaptor<DataQuery> qCap = ArgumentCaptor.forClass(DataQuery.class);
        ArgumentCaptor<Collection<String>> keysCap = ArgumentCaptor.forClass(Collection.class);
        verify(rosterService).searchRoster(qCap.capture(), isNull(), keysCap.capture());
        //全状态（含当月又离职者）+ 入职事件人收敛，徽章事件数=弹窗人数
        assertEquals("0,1,2,3,4", qCap.getValue().getRuleValue("HR_STATUS"));
        assertNotNull(qCap.getValue().getRuleValue("ENTRYDATE_FROM"));
        assertNotNull(qCap.getValue().getRuleValue("ENTRYDATE_TO"));
        //收敛集合=EVENT=1 事件人
        verify(lifecycleService).findActiveUserKeysByEventRange(anyString(), anyString(),
                argThat(ev -> new HashSet<>(ev).equals(Set.of("1"))));
        assertEquals(Set.of("u1"), new HashSet<>(keysCap.getValue()));
        //预置列表默认排序：创建时间倒序 + 登录名倒序兜底
        assertPresetCtimeSort(qCap.getValue());
    }

    /**本月入/离职预置查询都应带 A.CTIME DESC, A.LOGINNAME DESC（别名防机构表同名列歧义） */
    private static void assertPresetCtimeSort(DataQuery q) {
        assertEquals(2, q.getSorts().size());
        assertEquals("A.CTIME", q.getSorts().get(0).getField());
        assertEquals(DBSort.SORT_TYPE.DESC, q.getSorts().get(0).getSort_type());
        assertEquals("A.LOGINNAME", q.getSorts().get(1).getField());
        assertEquals(DBSort.SORT_TYPE.DESC, q.getSorts().get(1).getSort_type());
    }

    @Test
    void pageTodosWithoutTypeMapsGroupByRowPortalTypes() {
        //全部待办合集：行自带 PORTALTYPES 多标签，归组=级别档序→同档按排序号（onboard 紧急档优于 regular 重要档）
        when(flowBiztypeService.findAllCached()).thenReturn(seedBiztypes());
        Map<String, Object> r = new HashMap<>();
        r.put("INSTANCEID", "i1");
        r.put("TITLE", "x");
        r.put("PORTALTYPES", "regular,onboard");
        r.put("STARTERNAME", "张三");
        when(flowTaskService.pagePortalTodos(any()))
                .thenReturn(new DataResult(List.of(r), 1, 1, 20));

        PortalTodoRowDto row = service.pageTodos(new PortalFlowPageQuery()).getData().get(0);
        assertEquals("入职审批", row.getGroupName());
        assertEquals("URGENT", row.getPriority());
        //行未带 CANHANDLE（如旧 SQL/他人票）→ 默认不可办理
        assertEquals(Boolean.FALSE, row.getCanHandle());
    }

    @Test
    void pageTodosOtherOnlyMapsRowsToOtherGroup() {
        //其他流程模式：行无内置标签（PORTALTYPES 缺失）→ 固定"其他流程"/NORMAL，不错套入职兜底
        Map<String, Object> r = new HashMap<>();
        r.put("INSTANCEID", "i1");
        r.put("TITLE", "公章使用申请");
        r.put("FLOWNAME", "用章审批流程");
        r.put("STARTERNAME", "王五");
        when(flowTaskService.pagePortalTodos(any()))
                .thenReturn(new DataResult(List.of(r), 1, 1, 1));

        PortalFlowPageQuery q = new PortalFlowPageQuery();
        q.setOtherOnly(Boolean.TRUE);
        PortalTodoRowDto row = service.pageTodos(q).getData().get(0);
        assertEquals("其他流程", row.getGroupName());
        assertEquals("NORMAL", row.getPriority());
        assertEquals(Boolean.FALSE, row.getCanHandle());
    }

    @Test
    void pageRosterLeaveMonthRestrictsStatusAndEventKeyset() {
        Map<String, Object> r = new HashMap<>();
        r.put("LOGINNAME", "u3");
        r.put("NAME", "王五");
        r.put("ORGNAME", "技术部");
        r.put("POSITIONNAME", "—");
        r.put("SERIESNAME", "");
        r.put("STATUSCODE", "3");
        r.put("ENTRYDATE", "20200101");
        when(rosterService.searchRoster(any(), isNull(), anyCollection()))
                .thenReturn(new DataResult(List.of(r), 1, 1, 1));
        when(lifecycleService.findActiveUserKeysByEventRange(anyString(), anyString(), any()))
                .thenReturn(Set.of("u3"));

        PortalRosterQueryDto q = new PortalRosterQueryDto();
        q.setPreset("leaveMonth");
        PageResultDto<PortalRosterRowDto> page = service.pageRoster(q);

        //传给 roster 的查询必须带 HR_STATUS=3,4；收敛集合=本月离职事件人
        ArgumentCaptor<DataQuery> qCap = ArgumentCaptor.forClass(DataQuery.class);
        ArgumentCaptor<Collection<String>> keysCap = ArgumentCaptor.forClass(Collection.class);
        verify(rosterService).searchRoster(qCap.capture(), isNull(), keysCap.capture());
        assertEquals("3,4", qCap.getValue().getRuleValue("HR_STATUS"));
        assertEquals(Set.of("u3"), new HashSet<>(keysCap.getValue()));
        //预置列表默认排序：创建时间倒序 + 登录名倒序兜底
        assertPresetCtimeSort(qCap.getValue());
        //行映射：占位"—"/空串归一 null，状态名翻译
        PortalRosterRowDto row = page.getData().get(0);
        assertNull(row.getPositionName());
        assertNull(row.getSeriesName());
        assertEquals("离职", row.getStatusName());
    }

    @Test
    void pageContractsDefaultsToSixtyDayWindowAndActiveStatus() {
        Map<String, Object> r1 = new HashMap<>();
        r1.put("USERKEY", "u1");
        r1.put("EMPNAME", "张三");
        r1.put("ORGNAME", "技术部");
        r1.put("POSITIONNAME", "—");
        r1.put("CTTYPENAME", "固定期限劳动合同");
        r1.put("CTNO", "HT-2026-001");
        r1.put("CTSTART", "20240101");
        r1.put("CTEND", "20261101");
        r1.put("DAYSLEFT", 18L);
        r1.put("EXPIRESTATUS", "2");
        r1.put("FILES", List.of(Map.of(
                "id", "f1", "title", "合同扫描件.pdf", "filename", "a.pdf", "exname", "pdf")));
        //无固定期限边界：CTEND='NONE'/DAYSLEFT=null 归一 null（到期查询实际不返，防御）
        Map<String, Object> r2 = new HashMap<>();
        r2.put("USERKEY", "u2");
        r2.put("EMPNAME", "李四");
        r2.put("POSITIONNAME", "Java 工程师");
        r2.put("CTEND", "NONE");
        r2.put("DAYSLEFT", null);
        r2.put("EXPIRESTATUS", "6");
        when(contractService.searchContract(any()))
                .thenReturn(new DataResult(List.of(r1, r2), 1, 20, 2));

        PageResultDto<PortalContractRowDto> page = service.pageContracts(new PortalContractQueryDto());

        //默认到期档 [2,3]、在职口径 [1,2]（与合同徽章 activeSet 同源）
        ArgumentCaptor<DataQuery> qCap = ArgumentCaptor.forClass(DataQuery.class);
        verify(contractService).searchContract(qCap.capture());
        assertEquals("2,3", qCap.getValue().getRuleValue("EXPIRE_STATUS"));
        assertEquals("1,2", qCap.getValue().getRuleValue("HR_STATUS"));
        assertEquals(2, page.getTotalSize());
        PortalContractRowDto row = page.getData().get(0);
        assertEquals("u1", row.getUserkey());
        assertEquals("张三", row.getEmpName());
        assertNull(row.getPositionName());
        assertEquals("HT-2026-001", row.getCtNo());
        assertEquals("20261101", row.getCtEnd());
        assertEquals(18, row.getDaysLeft());
        assertEquals("2", row.getExpireStatus());
        //附件随行裁剪映射；r2 无 FILES → 空列表
        assertEquals(1, row.getFiles().size());
        assertEquals("f1", row.getFiles().get(0).getId());
        assertEquals("合同扫描件.pdf", row.getFiles().get(0).getTitle());
        PortalContractRowDto row2 = page.getData().get(1);
        assertEquals("Java 工程师", row2.getPositionName());
        assertNull(row2.getCtEnd());
        assertNull(row2.getDaysLeft());
        assertEquals(List.of(), row2.getFiles());
    }

    @Test
    void pageContractsHonorsGivenExpireWindow() {
        when(contractService.searchContract(any()))
                .thenReturn(new DataResult(List.of(), 1, 20, 0));

        PortalContractQueryDto q = new PortalContractQueryDto();
        q.setExpireStatuses(List.of("2"));
        service.pageContracts(q);

        ArgumentCaptor<DataQuery> qCap = ArgumentCaptor.forClass(DataQuery.class);
        verify(contractService).searchContract(qCap.capture());
        assertEquals("2", qCap.getValue().getRuleValue("EXPIRE_STATUS"));
    }

    /*--------------------------------- P6-4 E3/E4 绩效阶段与周期分页 ---------------------------------*/

    @Test
    void buildPerfStage_sixStagesWithZeroFillAndChineseNames() {
        //perf 层只回有周期的档（2/6），门户层补齐固定六档＋中文名，顺序稳定
        Map<String, Integer> partial = new LinkedHashMap<>();
        partial.put("2", 4);
        partial.put("6", 1);
        when(perfCycleService.countActiveGroupByCstate()).thenReturn(partial);

        List<PortalPerfStageDto> stages = service.buildPerfStage();

        assertEquals(6, stages.size());
        assertEquals(List.of("2", "3", "4", "5", "6", "7"),
                stages.stream().map(PortalPerfStageDto::getStage).toList());
        assertEquals("确认中", stages.get(0).getStageName());
        assertEquals(4, stages.get(0).getCount());
        assertEquals("执行中", stages.get(1).getStageName());
        assertEquals(0, stages.get(1).getCount());//缺档补 0
        assertEquals("公示中", stages.get(4).getStageName());
        assertEquals(1, stages.get(4).getCount());
        assertEquals("已发布", stages.get(5).getStageName());
    }

    @Test
    void pagePerfCycles_mapsRowsToCamelCaseDto() {
        ActiveCycleRowView r1 = new ActiveCycleRowView();
        r1.setId("c1");
        r1.setName("2026 年度考核");
        r1.setProjectname("年度考核项目");
        r1.setCstate("6");
        r1.setBegindate("20260101");
        r1.setEnddate("20261231");
        r1.setMembercount(128);
        ActiveCycleRowView r2 = new ActiveCycleRowView();
        r2.setId("c2");
        r2.setName("专项考核");
        r2.setProjectname(" ");//空白项目名归 null
        r2.setCstate("3");
        r2.setMembercount(0);
        when(perfCycleService.pageActivePortalCycles(any()))
                .thenReturn(new ActiveCyclePageView(List.of(r1, r2), 1, 20, 2));
        //P6-9：c1 有 2 条未完成点评面谈，c2 无记录（缺省 0）
        when(perfInterviewService.pendingCountByCycle())
                .thenReturn(List.of(new InterviewPendingCycleCount("c1", 2)));

        PortalPerfCycleQueryDto q = new PortalPerfCycleQueryDto();
        q.setCstate("6");
        q.setKeyword("年度");
        PageResultDto<PortalPerfCycleRowDto> page = service.pagePerfCycles(q);

        //可变条件原样透传，六档/非归档固定谓词由 perf 层 SQL 把关
        ArgumentCaptor<ActiveCycleQuery> cap = ArgumentCaptor.forClass(ActiveCycleQuery.class);
        verify(perfCycleService).pageActivePortalCycles(cap.capture());
        assertEquals("6", cap.getValue().getCstate());
        assertEquals("年度", cap.getValue().getKeyword());
        assertEquals(2, page.getTotalSize());
        PortalPerfCycleRowDto row1 = page.getData().get(0);
        assertEquals("c1", row1.getCycleId());
        assertEquals("2026 年度考核", row1.getCycleName());
        assertEquals("年度考核项目", row1.getProjectName());
        assertEquals("6", row1.getCstate());
        assertEquals("20260101", row1.getBeginDate());
        assertEquals("20261231", row1.getEndDate());
        assertEquals(128, row1.getMemberCount());
        assertEquals(2, row1.getPendingInterviewCount());
        //无未完成记录的周期缺省 0，不返回 null
        assertEquals(0, page.getData().get(1).getPendingInterviewCount());
        assertNull(page.getData().get(1).getProjectName());
    }

    @Test
    void pagePerfCycles_nullBodyIsSafe() {
        when(perfCycleService.pageActivePortalCycles(any()))
                .thenReturn(new ActiveCyclePageView(List.of(), 1, 20, 0));

        //null body：内部兜底空查询，不 NPE
        PageResultDto<PortalPerfCycleRowDto> page = service.pagePerfCycles(null);

        verify(perfCycleService).pageActivePortalCycles(any(ActiveCycleQuery.class));
        assertEquals(0, page.getTotalSize());
        assertTrue(page.getData().isEmpty());
    }

    //================ 组织目标分解嵌套树 ================

    /** 目标夹具：id/父id/名称/层级(1企业2部门3岗位4个人)/状态(1启用0禁用) */
    private PerfTarget target(String id, String parentid, String name, String level, String state) {
        PerfTarget t = new PerfTarget();
        t.setId(id);
        t.setParentid(parentid);
        t.setName(name);
        t.setSortcode(1);
        t.setTgtlevel(level);
        t.setState(state);
        return t;
    }

    @Test
    void targetTree_emptyWhenNoTarget() {
        when(perfTargetService.getMapTargets()).thenReturn(List.of());

        List<PortalTargetTreeDto> roots = service.buildTargetTree();

        assertNotNull(roots);
        assertTrue(roots.isEmpty());
    }

    @Test
    void targetTree_buildsFourLevelTreeWithLeafWeightAndState() {
        //企业→部门→岗位(禁用)→个人×2：叶子两个，故各父节点 value=2，totalCount 逐层含自身
        when(perfTargetService.getMapTargets()).thenReturn(List.of(
                target("t1", "NONE", "公司战略", "1", "1"),
                target("t2", "t1", "研发部目标", "2", "1"),
                target("t3", "t2", "工程师岗位目标", "3", "0"),
                target("t4", "t3", "张三个人目标", "4", "1"),
                target("t5", "t3", "李四个人目标", "4", "1")));

        List<PortalTargetTreeDto> roots = service.buildTargetTree();

        assertEquals(1, roots.size());
        PortalTargetTreeDto root = roots.get(0);
        assertEquals("t1", root.getId());
        assertEquals("1", root.getTgtlevel());
        assertEquals(2, root.getValue(), "根面积=叶子后代数 2");
        assertEquals(5, root.getTotalCount(), "子树全部节点 5 个（含自身）");

        PortalTargetTreeDto dept = root.getChildren().get(0);
        assertEquals("t2", dept.getId());
        assertEquals(4, dept.getTotalCount());

        PortalTargetTreeDto post = dept.getChildren().get(0);
        assertEquals("t3", post.getId());
        assertEquals("0", post.getState(), "禁用态原样透传，前端据此灰显");
        assertEquals(2, post.getChildren().size());
        for (PortalTargetTreeDto leaf : post.getChildren()) {
            assertEquals("4", leaf.getTgtlevel());
            assertEquals(1, leaf.getValue());
            assertEquals(1, leaf.getTotalCount());
            assertTrue(leaf.getChildren().isEmpty());
        }
    }

    @Test
    void targetTree_orphanFallsBackAsRoot() {
        //t9 的父 miss 不在全量集合：孤儿不丢，兜底作为根下发，与正常根形成森林
        when(perfTargetService.getMapTargets()).thenReturn(List.of(
                target("t1", "NONE", "公司战略", "1", "1"),
                target("t1c", "t1", "部门目标", "2", "1"),
                target("t9", "miss", "游离目标", "2", "1")));

        List<PortalTargetTreeDto> roots = service.buildTargetTree();

        assertEquals(2, roots.size());
        PortalTargetTreeDto orphan = roots.stream()
                .filter(r -> "t9".equals(r.getId())).findFirst().orElse(null);
        assertNotNull(orphan, "孤儿目标须兜底挂根层，防异常数据丢节点");
        assertEquals(1, orphan.getValue());
        assertEquals(1, orphan.getTotalCount());
    }

    private static <T> Collection<T> anyCollection() {
        return org.mockito.ArgumentMatchers.anyCollection();
    }
}
