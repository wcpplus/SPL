package org.farm2.service.agent.perf;

import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.service.portal.dto.PortalMyPerfCycleDto;
import org.farm2.service.portal.dto.PortalPerfConfirmItemDto;
import org.farm2.service.portal.dto.PortalPerfTodoDto;
import org.farm2.service.portal.service.PortalMeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 待办/周期/目标确认工具：门户同源、空态、已签与未签区分、逾期提示。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfMyPortalToolsTest {

    @Mock
    private PortalMeService portalMeService;

    private PerfMyTodosTool todosTool;
    private PerfMyCyclesTool cyclesTool;
    private PerfTargetConfirmTool confirmTool;
    private AiAgentToolContext ctx;

    @BeforeEach
    void setUp() {
        todosTool = new PerfMyTodosTool(portalMeService);
        cyclesTool = new PerfMyCyclesTool(portalMeService);
        confirmTool = new PerfTargetConfirmTool(portalMeService);
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("alice");
        ctx = new AiAgentToolContext(user, null);
    }

    @Test
    void todos_zero_returnsNoTodo() {
        when(portalMeService.buildPerfTodos()).thenReturn(new PortalPerfTodoDto());
        assertTrue(todosTool.execute("{}", ctx).contains("没有绩效待办"));
    }

    @Test
    void todos_countsAndConfirmDetails_rendered() {
        PortalPerfTodoDto dto = new PortalPerfTodoDto();
        dto.setSelfConfirmCount(1);
        dto.setMgrConfirmCount(2);
        dto.setEtaskCount(3);
        dto.setInterviewCount(4);
        PortalPerfConfirmItemDto item = new PortalPerfConfirmItemDto();
        item.setTodoType("self");
        item.setProjectName("销售线年度考核方案");
        item.setCycleName("2026 上半年");
        item.setObjName("爱丽丝");
        dto.setConfirmItems(List.of(item));
        when(portalMeService.buildPerfTodos()).thenReturn(dto);

        String out = todosTool.execute("{}", ctx);
        assertTrue(out.contains("10 项绩效待办"));
        assertTrue(out.contains("待本人目标确认：1"));
        assertTrue(out.contains("待评价票：3"));
        assertTrue(out.contains("待我点评面谈：4"));
        assertTrue(out.contains("本人目标确认"));
        assertTrue(out.contains("2026 上半年"));
        //方案名前置作主识别，周期名降为后半段
        assertTrue(out.contains("方案「销售线年度考核方案」｜周期「2026 上半年」"));
    }

    @Test
    void cycles_rendersStateAndEntries() {
        PortalMyPerfCycleDto row = cycle("2026 上半年", "2", "1");
        row.setProjectName("销售线年度考核方案");
        row.setResultEntry(false);
        row.setAppealEntry(false);
        when(portalMeService.buildMyPerfCycles()).thenReturn(List.of(row));

        String out = cyclesTool.execute("{}", ctx);
        assertTrue(out.contains("2026 上半年"));
        //方案名前置作主识别，周期名保留在同一行
        assertTrue(out.contains("方案「销售线年度考核方案」／周期「2026 上半年」"));
        assertTrue(out.contains("确认中"));
        assertTrue(out.contains("待目标确认"));
        assertTrue(out.contains("仅查看/确认"));
    }

    @Test
    void confirm_pendingSelfAndOverdue_reported() {
        PortalMyPerfCycleDto row = cycle("2026 上半年", "2", "1");
        row.setSelfConfirm("0");
        row.setMgrConfirm("1");
        row.setConfirmDeadline("20200101");
        when(portalMeService.buildMyPerfCycles()).thenReturn(List.of(row));

        String out = confirmTool.execute("{}", ctx);
        assertTrue(out.contains("1 个周期待本人签字"));
        assertTrue(out.contains("未签字"));
        assertTrue(out.contains("已过截止日"));
    }

    @Test
    void confirm_allSigned_doesNotClaimPending() {
        PortalMyPerfCycleDto row = cycle("2026 上半年", "3", "2");
        row.setSelfConfirm("1");
        row.setMgrConfirm("1");
        when(portalMeService.buildMyPerfCycles()).thenReturn(List.of(row));

        String out = confirmTool.execute("{}", ctx);
        assertTrue(out.contains("未见未完成的目标确认签署"));
    }

    @Test
    void confirm_disabledProject_flagsZero_areNotPending() {
        // 免确认项目直接 CSTATE=3/SSTATE=2，签字位默认 0，不能误报待签
        PortalMyPerfCycleDto row = cycle("免确认周期", "3", "2");
        row.setSelfConfirm("0");
        row.setMgrConfirm("0");
        when(portalMeService.buildMyPerfCycles()).thenReturn(List.of(row));

        String out = confirmTool.execute("{}", ctx);
        assertTrue(out.contains("未见未完成的目标确认签署"));
    }

    @Test
    void confirm_specialSheet_flagsZero_areNotPending() {
        PortalMyPerfCycleDto row = cycle("特殊处理周期", "2", "9");
        row.setSelfConfirm("0");
        row.setMgrConfirm("0");
        when(portalMeService.buildMyPerfCycles()).thenReturn(List.of(row));

        String out = confirmTool.execute("{}", ctx);
        assertTrue(out.contains("未见未完成的目标确认签署"));
    }

    @Test
    void confirm_noRows_saysUnknown_notCompleted() {
        when(portalMeService.buildMyPerfCycles()).thenReturn(List.of());
        String out = confirmTool.execute("{}", ctx);
        assertTrue(out.contains("无法判断目标确认状态"));
    }

    private static PortalMyPerfCycleDto cycle(String name, String cstate, String sstate) {
        PortalMyPerfCycleDto row = new PortalMyPerfCycleDto();
        row.setCycleName(name);
        row.setCstate(cstate);
        row.setSstate(sstate);
        return row;
    }
}
