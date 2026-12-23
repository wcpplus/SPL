package org.farm2.perf.service.resolve;

import org.farm2.auth.face.FarmParameter;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealHandlerMapper;
import org.farm2.perf.domain.NameRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 处理人解析服务单测（P5-R3a）。
 *
 * <p>SQL 五语义（管理员/精确授权/默认角色虚拟合并/通配不收口/账号闸）的真机对照在
 * Failsafe IT（-Pperf-it）永久对撞用例；本类钉死服务层职责：参数归一化、三消费方委托、
 * 空入参防护。严格 Mockito：异参调用用 anyList() 统一桩分流。
 */
@ExtendWith(MockitoExtension.class)
class PerfAppealHandlerResolverTest {

    @Mock
    private PerfAppealHandlerMapper handlerMapper;
    @Mock
    private FarmParameter farmParameter;
    @InjectMocks
    private PerfAppealHandlerResolver resolver;

    private void stubDefaults(List<String> roleKeys, List<String> menuKeys) {
        when(farmParameter.getStringListParameter(PerfAppealHandlerResolver.PARAM_DEFAULT_ROLES))
                .thenReturn(roleKeys);
        when(farmParameter.getStringListParameter(PerfAppealHandlerResolver.PARAM_DEFAULT_MENUS))
                .thenReturn(menuKeys);
    }

    @Test
    void findCandidates_normalizesDefaultsAndDelegates() {
        stubDefaults(List.of("ROLE-EMP", " NONE ", " "), List.of("NONE"));
        NameRow row = new NameRow();
        row.setUserkey("zhangsan");
        row.setName("张三");
        when(handlerMapper.findCandidates(eq(PerfAppealConstants.ACTION_HANDLE),
                eq(List.of("ROLE-EMP")), eq(List.of())))
                .thenReturn(List.of(row));

        List<NameRow> candidates = resolver.findCandidates(PerfAppealConstants.ACTION_HANDLE);

        assertEquals(1, candidates.size());
        assertEquals("zhangsan", candidates.get(0).getUserkey());
        //NONE/空白项必须剔除，不透传 SQL
        verify(handlerMapper).findCandidates(eq(PerfAppealConstants.ACTION_HANDLE),
                eq(List.of("ROLE-EMP")), eq(List.of()));
    }

    @Test
    void hasHandler_trueWhenCountPositive() {
        stubDefaults(List.of("NONE"), List.of("NONE"));
        when(handlerMapper.countCandidates(eq(PerfAppealConstants.ACTION_HANDLE),
                anyList(), anyList())).thenReturn(2);

        assertTrue(resolver.hasHandler(PerfAppealConstants.ACTION_HANDLE));
    }

    @Test
    void hasHandler_falseWhenZero() {
        stubDefaults(List.of(), List.of());
        when(handlerMapper.countCandidates(eq(PerfAppealConstants.ACTION_HANDLE),
                eq(List.of()), eq(List.of()))).thenReturn(0);

        assertFalse(resolver.hasHandler(PerfAppealConstants.ACTION_HANDLE));
    }

    @Test
    void isEnabledHolder_delegatesCounting() {
        stubDefaults(List.of("ROLE-EMP"), List.of());
        when(handlerMapper.countHolding(eq("lisi"), eq(PerfAppealConstants.ACTION_HANDLE),
                eq(List.of("ROLE-EMP")), eq(List.of()))).thenReturn(1);

        assertTrue(resolver.isEnabledHolder("lisi", PerfAppealConstants.ACTION_HANDLE));
    }

    @Test
    void isEnabledHolder_blankInputsRejectWithoutDb() {
        assertFalse(resolver.isEnabledHolder("  ", PerfAppealConstants.ACTION_HANDLE));
        assertFalse(resolver.isEnabledHolder("lisi", " "));
        //空白入参必须短路，不触库
        verify(handlerMapper, never()).countHolding(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), anyList(), anyList());
    }

    @Test
    void nullParameterListBecomesEmpty() {
        when(farmParameter.getStringListParameter(PerfAppealHandlerResolver.PARAM_DEFAULT_ROLES))
                .thenReturn(null);
        when(farmParameter.getStringListParameter(PerfAppealHandlerResolver.PARAM_DEFAULT_MENUS))
                .thenReturn(null);
        when(handlerMapper.countCandidates(eq(PerfAppealConstants.ACTION_HANDLE),
                eq(List.of()), eq(List.of()))).thenReturn(0);

        assertEquals(0, resolver.handlerCount(PerfAppealConstants.ACTION_HANDLE));
    }
}
