package org.farm2.hr.flow;

import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.luser.dto.ContactCollectResult;
import org.farm2.luser.dto.LocalContactDto;
import org.farm2.luser.service.LocalContactsServiceInter;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 收集联系方式业务动作单测：静态参数声明、多类型组装、全空中止、
 * 空白参数不收集、SRCKEY 幂等回带、输出变量。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrContactsCollectBizActionHandlerTest {

    @Mock private LocalContactsServiceInter localContactsService;

    private HrContactsCollectBizActionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new HrContactsCollectBizActionHandler(localContactsService);
    }

    private FlowBizActionContext context(String instanceId, Map<String, Object> params) {
        return new FlowBizActionContext(instanceId, "FLOW_TEST", "tester", params, "runToken1", null);
    }

    @Test
    void declaresStaticParams() {
        List<FlowBizActionParam> params = handler.getParams();
        assertEquals(7, params.size(), "userkey + 6 类型");
        assertTrue(handler.getDynamicSchema() == null, "固定 schema 不应声明 dynamicSchema");
        FlowBizActionParam userkey = params.get(0);
        assertEquals("userkey", userkey.getName());
        assertTrue(userkey.isRequired());
        assertTrue(params.stream().skip(1).noneMatch(FlowBizActionParam::isRequired), "6 个类型参数全部选填");
    }

    @Test
    void collectsMultipleMappedTypesWithSrckey() {
        when(localContactsService.collect(eq("qa01"), anyList(), eq("FLW:ins1:runToken1"))).thenAnswer(inv -> {
            ContactCollectResult r = new ContactCollectResult();
            @SuppressWarnings("unchecked")
            List<LocalContactDto> sent = inv.getArgument(1, List.class);
            for (LocalContactDto item : sent) {
                r.getCreatedIds().add("id-" + item.getModel());
            }
            return r;
        });
        Map<String, Object> params = new HashMap<>();
        params.put("userkey", "qa01");
        params.put("mobile", "13800000001");
        params.put("email", "a@b.com");
        FlowBizActionResult result = handler.execute(context("ins1", params));

        ArgumentCaptor<List<LocalContactDto>> captor = itemsCaptor();
        verify(localContactsService).collect(eq("qa01"), captor.capture(), eq("FLW:ins1:runToken1"));
        List<LocalContactDto> items = captor.getValue();
        assertEquals(2, items.size());
        assertEquals("MOBILE", items.get(0).getModel());
        assertEquals("13800000001", items.get(0).getContact());
        assertTrue(items.stream().anyMatch(i -> "EMAIL".equals(i.getModel())));
        assertEquals(2, result.getContextUpdates().get(HrContactsCollectBizActionHandler.OUT_CREATED_COUNT));
        assertEquals("id-MOBILE,id-EMAIL",
                result.getContextUpdates().get(HrContactsCollectBizActionHandler.OUT_CREATED_IDS));
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<List<LocalContactDto>> itemsCaptor() {
        return ArgumentCaptor.forClass(List.class);
    }

    @Test
    void blankOptionalValuesAreNotCollected() {
        when(localContactsService.collect(eq("qa01"), anyList(), eq("FLW:ins2:runToken1")))
                .thenReturn(new ContactCollectResult());
        Map<String, Object> params = new HashMap<>();
        params.put("userkey", "qa01");
        params.put("mobile", "  ");
        params.put("email", null);
        params.put("qq", "12345");
        handler.execute(context("ins2", params));
        ArgumentCaptor<List<LocalContactDto>> captor = itemsCaptor();
        verify(localContactsService).collect(eq("qa01"), captor.capture(), eq("FLW:ins2:runToken1"));
        assertEquals(List.of("QQ"), captor.getValue().stream().map(LocalContactDto::getModel).toList());
    }

    @Test
    void abortsWhenNothingMapped() {
        Map<String, Object> params = new HashMap<>();
        params.put("userkey", "qa01");
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> handler.execute(context("ins3", params)));
        assertTrue(ex.getMessage().contains("至少"));
        verify(localContactsService, never()).collect(eq("qa01"), anyList(), eq("FLW:ins3:runToken1"));
    }

    @Test
    void abortsWhenUserkeyMissing() {
        Map<String, Object> params = new HashMap<>();
        params.put("mobile", "13800000001");
        assertThrows(IllegalStateException.class, () -> handler.execute(context("ins4", params)));
        verify(localContactsService, never()).collect(any(), anyList(), any());
    }

    @Test
    void reportsIdempotentReentry() {
        ContactCollectResult hit = new ContactCollectResult();
        hit.setIdempotentHit(true);
        hit.getExistingIds().addAll(List.of("old1", "old2"));
        when(localContactsService.collect(eq("qa01"), anyList(), eq("FLW:ins5:runToken1"))).thenReturn(hit);
        Map<String, Object> params = new HashMap<>();
        params.put("userkey", "qa01");
        params.put("mobile", "13800000001");
        FlowBizActionResult result = handler.execute(context("ins5", params));
        assertTrue(result.getMessage().contains("幂等跳过"));
        assertEquals(0, result.getContextUpdates().get(HrContactsCollectBizActionHandler.OUT_CREATED_COUNT));
    }
}
