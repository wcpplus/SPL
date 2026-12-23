package org.farm2.hr.flow;

import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.EmpAssignDto;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HR_TRANSFER 动作测试（Mockito）：岗位编码解析、DTO 组装、幂等跳过、失败异常上抛由引擎处理。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrTransferBizActionHandlerTest {

    @Mock
    private HrEmpPositionServiceInter empPositionService;
    @Mock
    private HrPositionServiceInter positionService;

    private HrTransferBizActionHandler handler;

    private HrEmpPosition empPosition(String positionid) {
        HrEmpPosition p = new HrEmpPosition();
        p.setUserkey("u1");
        p.setPositionid(positionid);
        return p;
    }

    private HrPosition targetPosition(String id, String code) {
        HrPosition p = new HrPosition();
        p.setId(id);
        p.setCode(code);
        return p;
    }

    private FlowBizActionContext context(String positioncode) {
        return new FlowBizActionContext("ins1", "FLOWKEY", "op1",
                Map.of("userkey", "u1", "positioncode", positioncode), "testjob:1",
                List.of());
    }

    @Test
    void resolvesCodeAndTransferSucceeds() {
        handler = new HrTransferBizActionHandler(empPositionService, positionService);
        when(positionService.getByCode("P_NEW_CODE"))
                .thenReturn(targetPosition("P_NEW", "P_NEW_CODE"));
        when(empPositionService.getCurrentMain("u1")).thenReturn(empPosition("P_OLD"));
        HrEmpPosition newRow = empPosition("P_NEW");
        newRow.setId("np1");
        when(empPositionService.transfer(any())).thenReturn(newRow);

        FlowBizActionResult result = handler.execute(context("P_NEW_CODE"));
        assertTrue(result.isSuccess());

        //声明的输出已回写（key 与 getOutputs 对齐）
        assertEquals("np1", result.getContextUpdates().get(HrTransferBizActionHandler.OUT_NEW_POSITION_ID));
        assertEquals("P_NEW_CODE",
                result.getContextUpdates().get(HrTransferBizActionHandler.OUT_TARGET_POSITION_CODE));
        Object startVal = result.getContextUpdates().get(HrTransferBizActionHandler.OUT_START_DATE);
        assertEquals(8, String.valueOf(startVal).length());
        //输出声明本身存在
        assertEquals(3, handler.getOutputs().size());

        ArgumentCaptor<EmpAssignDto> captor = ArgumentCaptor.forClass(EmpAssignDto.class);
        verify(empPositionService).transfer(captor.capture());
        EmpAssignDto dto = captor.getValue();
        assertEquals("u1", dto.getUserkey());
        //调岗底层收到的是解析后的岗位 ID，不是编码
        assertEquals("P_NEW", dto.getPositionid());
        assertEquals("2", dto.getChangetype());
        assertEquals(8, dto.getStartdate().length());
    }

    @Test
    void unknownCodeFails() {
        handler = new HrTransferBizActionHandler(empPositionService, positionService);
        when(positionService.getByCode("GHOST")).thenReturn(null);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> handler.execute(context("GHOST")));
        assertTrue(e.getMessage().contains("岗位编码不存在"));
        verify(empPositionService, never()).transfer(any());
    }

    @Test
    void alreadyAtTargetSkipsIdempotently() {
        handler = new HrTransferBizActionHandler(empPositionService, positionService);
        when(positionService.getByCode("P_NEW_CODE"))
                .thenReturn(targetPosition("P_NEW", "P_NEW_CODE"));
        when(empPositionService.getCurrentMain("u1")).thenReturn(empPosition("P_NEW"));

        FlowBizActionResult result = handler.execute(context("P_NEW_CODE"));
        assertTrue(result.isSuccess());
        assertTrue(result.getMessage().contains("跳过"));
        verify(empPositionService, never()).transfer(any());
    }

    @Test
    void underlyingFailurePropagates() {
        handler = new HrTransferBizActionHandler(empPositionService, positionService);
        when(positionService.getByCode("P_NEW_CODE"))
                .thenReturn(targetPosition("P_NEW", "P_NEW_CODE"));
        when(empPositionService.getCurrentMain("u1")).thenReturn(empPosition("P_OLD"));
        when(empPositionService.transfer(any()))
                .thenThrow(new RuntimeException("员工当前无有效主岗"));

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> handler.execute(context("P_NEW_CODE")));
        assertTrue(e.getMessage().contains("无有效主岗"));
    }
}
