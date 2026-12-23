package org.farm2.service.portal;

import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dto.confirm.MyPendingConfirmView;
import org.farm2.perf.dto.etask.MyPendingEtaskView;
import org.farm2.perf.dto.interview.InterviewParticipantBrief;
import org.farm2.perf.dto.interview.InterviewTodoItemView;
import org.farm2.perf.service.PerfConfirmServiceInter;
import org.farm2.perf.service.PerfEtaskServiceInter;
import org.farm2.perf.service.PerfInterviewServiceInter;
import org.farm2.perf.service.PerfPublicServiceInter;
import org.farm2.service.portal.dto.PortalMyPerfCycleDto;
import org.farm2.service.portal.dto.PortalPerfConfirmItemDto;
import org.farm2.service.portal.dto.PortalPerfEtaskItemDto;
import org.farm2.service.portal.dto.PortalPerfTodoDto;
import org.farm2.service.portal.service.impl.PortalMeServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * P6-4 第一刀：门户员工绩效装配（E1 待办聚合 / E2 五入口＋公示布尔矩阵）。
 * 统计正确性归 farm2-perf 各 Mapper 单测与真机 SQL，本类锁装配口径：身份收口、
 * 两态拆分、点码门控、阶段规则与 095 页同尺、NONE/空值归一。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PortalMePerfServiceImplTest {

    private static final String LOGIN = "zhangwei";

    @Mock private PerfConfirmServiceInter perfConfirmService;
    @Mock private PerfEtaskServiceInter perfEtaskService;
    @Mock private PerfInterviewServiceInter perfInterviewService;
    @Mock private PerfPublicServiceInter perfPublicService;
    @Mock private ActionPermissionFace actionPermission;
    @InjectMocks private PortalMeServiceImpl service;

    @BeforeEach
    void setUp() {
        FarmUserContext ctx = new FarmUserContext();
        ctx.setLoginname(LOGIN);
        ctx.setName("张伟");
        FarmUserContextLoader.put(ctx);
    }

    @AfterEach
    void clear() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    /*--------------------------------- E1 待办聚合 ---------------------------------*/

    @Test
    void buildPerfTodos_splitsTwoConfirmStatesAndMapsEtask() {
        MyPendingConfirmView confirmView = new MyPendingConfirmView();
        confirmView.setSelfPending(1);
        confirmView.setMgrPending(1);
        Map<String, Object> rowA = confirmRow("sA", "c1", 1L, 0L);
        Map<String, Object> rowB = confirmRow("sB", "c1", 0L, 1L);
        Map<String, Object> rowC = confirmRow("sC", "c2", 1L, 1L);//自管特例：同表双身份
        rowC.put("MGRKEY", "NONE");
        confirmView.setRows(List.of(rowA, rowB, rowC));
        when(perfConfirmService.myPendingConfirm(LOGIN)).thenReturn(confirmView);

        MyPendingEtaskView etaskView = new MyPendingEtaskView();
        etaskView.setPendingCount(1);
        Map<String, Object> etaskRow = new HashMap<>();
        etaskRow.put("ETASKID", "e1");
        etaskRow.put("CYCLEID", "c1");
        etaskRow.put("SHEETID", "sA");
        etaskRow.put("FILLMODE", "shared");
        etaskRow.put("GROUPTYPE", "4");
        etaskRow.put("CYCLENAME", "2026 年度考核");
        etaskRow.put("PROJECTNAME", "2026销售线年度考核方案");
        etaskView.setRows(List.of(etaskRow));
        when(perfEtaskService.myPendingTasks(LOGIN)).thenReturn(etaskView);

        PortalPerfTodoDto dto = service.buildPerfTodos();

        assertEquals(1, dto.getSelfConfirmCount());
        assertEquals(1, dto.getMgrConfirmCount());
        assertEquals(1, dto.getEtaskCount());
        //sA→self、sB→mgr、sC 拆两条，共 4 条且与两态计数对账
        assertEquals(4, dto.getConfirmItems().size());
        List<String> types = dto.getConfirmItems().stream().map(PortalPerfConfirmItemDto::getTodoType).toList();
        assertEquals(2, types.stream().filter("self"::equals).count());
        assertEquals(2, types.stream().filter("mgr"::equals).count());
        PortalPerfConfirmItemDto first = dto.getConfirmItems().get(0);
        assertEquals("sA", first.getSheetId());
        assertEquals("self", first.getTodoType());
        assertEquals("考核方案-c1", first.getProjectName());
        //NONE 上级归一 null（DTO 小驼峰契约）
        PortalPerfConfirmItemDto cMgr = dto.getConfirmItems().stream()
                .filter(i -> "sC".equals(i.getSheetId()) && "mgr".equals(i.getTodoType())).findFirst().orElseThrow();
        assertNull(cMgr.getMgrKey());

        assertEquals(1, dto.getEtaskItems().size());
        PortalPerfEtaskItemDto etaskItem = dto.getEtaskItems().get(0);
        assertEquals("e1", etaskItem.getEtaskId());
        assertEquals("shared", etaskItem.getFillMode());
        assertEquals("2026 年度考核", etaskItem.getCycleName());
        assertEquals("2026销售线年度考核方案", etaskItem.getProjectName());
    }

    @Test
    void buildPerfTodos_mapsPendingInterviewsAsFourthBucket() {
        MyPendingConfirmView confirmView = new MyPendingConfirmView();
        confirmView.setRows(List.of());
        when(perfConfirmService.myPendingConfirm(LOGIN)).thenReturn(confirmView);
        MyPendingEtaskView etaskView = new MyPendingEtaskView();
        etaskView.setRows(List.of());
        when(perfEtaskService.myPendingTasks(LOGIN)).thenReturn(etaskView);
        InterviewTodoItemView first = new InterviewTodoItemView();
        first.setInterviewId("iv1");
        first.setCycleId("c1");
        first.setSheetId("s1");
        first.setCycleName("2026 年度考核");
        first.setProjectName("2026销售线年度考核方案");
        first.setObjKey("li.si");
        first.setObjName("李四");
        when(perfInterviewService.myPendingInterviews(LOGIN)).thenReturn(List.of(first));

        PortalPerfTodoDto dto = service.buildPerfTodos();

        assertEquals(1, dto.getInterviewCount());
        assertEquals(1, dto.getInterviewItems().size());
        var item = dto.getInterviewItems().get(0);
        assertEquals("iv1", item.getInterviewId());
        assertEquals("s1", item.getSheetId());
        assertEquals("李四", item.getObjName());
        assertEquals("2026 年度考核", item.getCycleName());
        assertEquals("2026销售线年度考核方案", item.getProjectName());
        //登录人收口：服务层以会话 loginname 调用，不接受入参污染
        verify(perfInterviewService).myPendingInterviews(LOGIN);
    }

    @Test
    void buildPerfTodos_emptySourcesYieldZeroAndEmptyLists() {
        MyPendingConfirmView confirmView = new MyPendingConfirmView();
        confirmView.setRows(List.of());
        when(perfConfirmService.myPendingConfirm(LOGIN)).thenReturn(confirmView);
        MyPendingEtaskView etaskView = new MyPendingEtaskView();
        etaskView.setRows(List.of());
        when(perfEtaskService.myPendingTasks(LOGIN)).thenReturn(etaskView);

        PortalPerfTodoDto dto = service.buildPerfTodos();

        assertEquals(0, dto.getSelfConfirmCount());
        assertEquals(0, dto.getMgrConfirmCount());
        assertEquals(0, dto.getEtaskCount());
        assertEquals(0, dto.getInterviewCount());
        assertTrue(dto.getConfirmItems().isEmpty());
        assertTrue(dto.getEtaskItems().isEmpty());
        assertTrue(dto.getInterviewItems().isEmpty());
    }

    private Map<String, Object> confirmRow(String sheetId, String cycleId, long selfFlag, long mgrFlag) {
        Map<String, Object> row = new HashMap<>();
        row.put("SHEETID", sheetId);
        row.put("CYCLEID", cycleId);
        row.put("CYCLENAME", "考核周期-" + cycleId);
        row.put("PROJECTNAME", "考核方案-" + cycleId);
        row.put("OBJKEY", LOGIN);
        row.put("OBJNAME", "张伟");
        row.put("MGRKEY", "boss");
        row.put("SSTATE", "1");
        row.put("SELFCONFIRM", "0");
        row.put("MGRCONFIRM", "0");
        row.put("CSTATE", "2");
        row.put("SELFFLAG", selfFlag);
        row.put("MGRFLAG", mgrFlag);
        return row;
    }

    /*--------------------------------- E2 入口布尔矩阵 ---------------------------------*/

    @Test
    void buildMyPerfCycles_assemblesFlagsByPermAndStage() {
        //全部点码持有；E2 已在 perf 模块收口为仅本人考核表，三行覆盖公示/发布/执行三阶段
        when(actionPermission.has(any(String[].class))).thenReturn(true);
        Map<String, Object> publicityRow = cycleRow("s1", "c6", "6", LOGIN);//本人·公示中
        publicityRow.put("OPENAPPEALCOUNT", 2);
        Map<String, Object> publishedRow = cycleRow("s2", "c7", "7", LOGIN);//本人·已发布
        Map<String, Object> runningRow = cycleRow("s3", "c3", "3", LOGIN);//本人·执行中
        when(perfConfirmService.listMineActiveRows(LOGIN))
                .thenReturn(List.of(publicityRow, publishedRow, runningRow));

        InterviewParticipantBrief brief = new InterviewParticipantBrief();
        brief.setInterviewId("i1");
        brief.setCycleId("c6");
        brief.setSheetId("s1");
        when(perfInterviewService.myParticipation(eq(LOGIN), anyList())).thenReturn(List.of(brief));
        when(perfPublicService.publicCountsByCycles(anyList()))
                .thenReturn(Map.of("c6", 8, "c7", 15));

        List<PortalMyPerfCycleDto> list = service.buildMyPerfCycles();
        assertEquals(3, list.size());

        PortalMyPerfCycleDto s1 = list.get(0);
        assertEquals("考核方案-c6", s1.getProjectName());
        assertTrue(s1.isSchemeEntry());
        assertTrue(s1.isResultEntry(), "6 态持点码可见结果");
        assertTrue(s1.isAppealEntry(), "仅公示中 6 可申诉");
        assertTrue(s1.isCheckinEntry(), "本人行过程入口恒开");
        assertTrue(s1.isPublicityVisible(), "公示中 6 态显行内公示按钮");
        assertEquals(8, s1.getPublicityCount(), "公示人数取该周期名单计数");
        assertTrue(s1.isInterviewEntry());
        assertEquals("i1", s1.getInterviewId());
        assertEquals(2, s1.getOpenAppealCount());

        PortalMyPerfCycleDto s2 = list.get(1);
        assertTrue(s2.isResultEntry());
        assertFalse(s2.isAppealEntry(), "7 已发布不可申诉");
        assertTrue(s2.isCheckinEntry());
        assertFalse(s2.isPublicityVisible(), "已发布 7 态不显公示按钮（仅公示中 6 显）");
        assertEquals(15, s2.getPublicityCount(), "非显隐态仍带计数，前端不渲染即可");
        assertFalse(s2.isInterviewEntry());
        assertNull(s2.getInterviewId());

        PortalMyPerfCycleDto s3 = list.get(2);
        assertTrue(s3.isSchemeEntry(), "方案入口恒显，窗内按态只读");
        assertFalse(s3.isResultEntry(), "执行中 3 态不可见结果");
        assertFalse(s3.isAppealEntry());
        assertTrue(s3.isCheckinEntry(), "本人行过程入口恒开");
        assertFalse(s3.isInterviewEntry());
        assertFalse(s3.isPublicityVisible(), "执行中 3 态无公示按钮");
        assertEquals(0, s3.getPublicityCount(), "无名单行的周期计数归 0");
    }

    @Test
    void buildMyPerfCycles_withoutPermsHidesPermGatedEntriesAndSkipsQueries() {
        //不持任何点码：actionPermission 默认返 false，无需 stub
        Map<String, Object> row = cycleRow("s1", "c6", "6", LOGIN);
        when(perfConfirmService.listMineActiveRows(LOGIN)).thenReturn(List.of(row));

        List<PortalMyPerfCycleDto> list = service.buildMyPerfCycles();
        assertEquals(1, list.size());
        PortalMyPerfCycleDto dto = list.get(0);
        assertTrue(dto.isSchemeEntry());
        assertTrue(dto.isCheckinEntry(),"过程入口只认本人行，与点码无关（同 095 页）");
        assertFalse(dto.isResultEntry());
        assertFalse(dto.isAppealEntry());
        assertFalse(dto.isInterviewEntry());
        assertFalse(dto.isPublicityVisible());
        //无点码时整批点评面谈/公示查询直接省掉
        verify(perfInterviewService, never()).myParticipation(anyString(), anyList());
        verify(perfPublicService, never()).publicCountsByCycles(anyList());
    }

    @Test
    void buildMyPerfCycles_emptyRowsReturnEmptyAndTouchNoPerm() {
        when(perfConfirmService.listMineActiveRows(LOGIN)).thenReturn(List.of());

        List<PortalMyPerfCycleDto> list = service.buildMyPerfCycles();

        assertTrue(list.isEmpty());
        verify(actionPermission, never()).has(any(String[].class));
    }

    private Map<String, Object> cycleRow(String sheetId, String cycleId, String cstate, String objKey) {
        Map<String, Object> row = new HashMap<>();
        row.put("ID", sheetId);
        row.put("CYCLEID", cycleId);
        row.put("CYCLENAME", "考核周期-" + cycleId);
        row.put("PROJECTNAME", "考核方案-" + cycleId);
        row.put("CSTATE", cstate);
        row.put("SSTATE", "2");
        row.put("SELFCONFIRM", "1");
        row.put("MGRCONFIRM", "1");
        row.put("OBJKEY", objKey);
        row.put("OBJNAME", "张伟");
        row.put("MGRKEY", "boss");
        row.put("CONFIRMDEADLINE", "20261231");
        row.put("BEGINDATE", "20260101");
        row.put("ENDDATE", "20261231");
        row.put("OPENAPPEALCOUNT", 0);
        return row;
    }
}
