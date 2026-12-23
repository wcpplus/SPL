package org.farm2.hr.flow;

import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.hr.domain.HrContract;
import org.farm2.hr.service.HrContractServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 创建合同业务动作单测（S4，静态参数模式）：params 组装实体、SRCKEY 幂等跳过、
 * 复用 insertContractEntity、选填参数 null 透传（由 Service 归一 NONE）、输出 contractId。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrContractCreateBizActionHandlerTest {

    @Mock private HrContractServiceInter hrContractService;

    private HrContractCreateBizActionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new HrContractCreateBizActionHandler(hrContractService);
    }

    private FlowBizActionContext context(String instanceId, Map<String, Object> params) {
        //@AllArgsConstructor：instanceId/flowkey/operatorKey/params/runToken/dynamicArgs
        return new FlowBizActionContext(instanceId, "FLOW_TEST", "tester", params, "runToken1", null);
    }

    @Test
    void declaresStaticParams() {
        List<FlowBizActionParam> params = handler.getParams();
        //必填：员工/类型/编号/起始；选填：到期/附件/备注；附件走静态参数多值标记（multiType=7）
        assertTrue(handler.getDynamicSchema() == null, "固定 schema 不应声明 dynamicSchema");
        assertEquals(7, params.size());
        assertTrue(params.stream().filter(FlowBizActionParam::isRequired)
                .map(FlowBizActionParam::getName).toList()
                .containsAll(List.of("userkey", "cttype", "ctno", "ctstart")));
        FlowBizActionParam files = params.stream()
                .filter(p -> p.getName().equals("ctfiles")).findFirst().orElseThrow();
        assertEquals("7", files.getMultiType());
    }

    @Test
    void serializesFileListParamToCtfiles() {
        //引擎已把附件字段 JSON 数组解码为 List 传入：动作序列化为 CTFILES，随 insert 走注册
        when(hrContractService.getContractBySrckey("FLW:ins4")).thenReturn(null);
        HrContract saved = new HrContract();
        saved.setId("newRow4");
        when(hrContractService.insertContractEntity(any(HrContract.class))).thenReturn(saved);
        Map<String, Object> params = new HashMap<>();
        params.put("userkey", "qa04");
        params.put("cttype", "FIXED_TERM");
        params.put("ctno", "HT-004");
        params.put("ctstart", "20260101");
        params.put("ctfiles", List.of("fileA", "fileB"));
        handler.execute(context("ins4", params));
        ArgumentCaptor<HrContract> captor = ArgumentCaptor.forClass(HrContract.class);
        verify(hrContractService).insertContractEntity(captor.capture());
        assertEquals("[\"fileA\",\"fileB\"]", captor.getValue().getCtfiles());
    }

    @Test
    void emptyOrNullFilesParamLeavesCtfilesNull() {
        //附件选填未映射（null）或空列表：CTFILES 保持 null（台账可后补挂）
        when(hrContractService.getContractBySrckey("FLW:ins5")).thenReturn(null);
        HrContract saved = new HrContract();
        saved.setId("newRow5");
        when(hrContractService.insertContractEntity(any(HrContract.class))).thenReturn(saved);
        Map<String, Object> params = new HashMap<>();
        params.put("userkey", "qa05");
        params.put("cttype", "FIXED_TERM");
        params.put("ctno", "HT-005");
        params.put("ctstart", "20260101");
        params.put("ctfiles", List.of());
        handler.execute(context("ins5", params));
        ArgumentCaptor<HrContract> captor = ArgumentCaptor.forClass(HrContract.class);
        verify(hrContractService).insertContractEntity(captor.capture());
        assertNull(captor.getValue().getCtfiles());
    }

    @Test
    void createsContractWithParams() {
        when(hrContractService.getContractBySrckey("FLW:ins1")).thenReturn(null);
        HrContract saved = new HrContract();
        saved.setId("newRow1");
        saved.setCtno("HT-001");
        when(hrContractService.insertContractEntity(any(HrContract.class))).thenReturn(saved);
        Map<String, Object> params = new HashMap<>();
        params.put("userkey", "qa01");
        params.put("cttype", "FIXED_TERM");
        params.put("ctno", "HT-001");
        params.put("ctstart", "20260101");
        params.put("ctend", "20281231");
        params.put("ctnote", "入职流程自动建档");
        FlowBizActionResult result = handler.execute(context("ins1", params));
        ArgumentCaptor<HrContract> captor = ArgumentCaptor.forClass(HrContract.class);
        verify(hrContractService).insertContractEntity(captor.capture());
        HrContract c = captor.getValue();
        assertEquals("qa01", c.getUserkey());
        assertEquals("FLW:ins1", c.getSrckey());
        assertEquals("FIXED_TERM", c.getCttype());
        assertEquals("HT-001", c.getCtno());
        assertEquals("20260101", c.getCtstart());
        assertEquals("20281231", c.getCtend());
        assertEquals("入职流程自动建档", c.getCtnote());
        assertTrue(result.getMessage().contains("HT-001"));
        assertEquals("newRow1", result.getContextUpdates().get(HrContractCreateBizActionHandler.OUT_CONTRACT_ID));
    }

    @Test
    void optionalParamsNullPassThrough() {
        //选填未映射=参数为 null：保持 null 透传 Service 归一（到期日→NONE），不能变 "null" 字符串
        when(hrContractService.getContractBySrckey("FLW:ins2")).thenReturn(null);
        HrContract saved = new HrContract();
        saved.setId("newRow2");
        when(hrContractService.insertContractEntity(any(HrContract.class))).thenReturn(saved);
        Map<String, Object> params = new HashMap<>();
        params.put("userkey", "qa02");
        params.put("cttype", "OPEN_ENDED");
        params.put("ctno", "HT-002");
        params.put("ctstart", "20260101");
        params.put("ctend", null);
        params.put("ctnote", null);
        handler.execute(context("ins2", params));
        ArgumentCaptor<HrContract> captor = ArgumentCaptor.forClass(HrContract.class);
        verify(hrContractService).insertContractEntity(captor.capture());
        assertNull(captor.getValue().getCtend());
        assertNull(captor.getValue().getCtnote());
    }

    @Test
    void skipsWhenSrckeyAlreadyExists() {
        //崩溃重入/重复执行：同实例已建行→幂等跳过，不重复插入
        HrContract exist = new HrContract();
        exist.setId("existRow1");
        exist.setCtno("HT-001");
        when(hrContractService.getContractBySrckey("FLW:ins1")).thenReturn(exist);
        Map<String, Object> params = new HashMap<>();
        params.put("userkey", "qa01");
        FlowBizActionResult result = handler.execute(context("ins1", params));
        verify(hrContractService, never()).insertContractEntity(any(HrContract.class));
        assertEquals("existRow1", result.getContextUpdates().get(HrContractCreateBizActionHandler.OUT_CONTRACT_ID));
        assertTrue(result.getMessage().contains("幂等跳过"));
    }

    @Test
    void toleratesNullParams() {
        when(hrContractService.getContractBySrckey("FLW:ins3")).thenReturn(null);
        HrContract saved = new HrContract();
        saved.setId("newRow3");
        when(hrContractService.insertContractEntity(any(HrContract.class))).thenReturn(saved);
        FlowBizActionResult result = handler.execute(context("ins3", new HashMap<>()));
        assertEquals("newRow3", result.getContextUpdates().get(HrContractCreateBizActionHandler.OUT_CONTRACT_ID));
    }
}
