package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F6-3 注册行定位器单测：事件身份读穿透短缓存（含空结果缓存挡洪流）、
 * 不可变返回防线，以及 REGKEY 路径既有缓存口径不回归。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfRegisterLocatorTest {

    private static final String EVENT_KEY = "USER.UPDATE";

    @Mock
    private PerfDataRegisterDao registerDao;

    private PerfRegisterLocator locator;

    @BeforeEach
    void setUp() {
        locator = new PerfRegisterLocator(registerDao);
        FarmCaches.getInstance().removeBySubKey("PDR", FarmCacheKeys.PERF_DATA_REGISTER);
    }

    @Test
    void eventKey_blank_returnsEmptyWithoutDao() {
        assertTrue(locator.locateByEventKey(null).isEmpty());
        assertTrue(locator.locateByEventKey("  ").isEmpty());

        verify(registerDao, never()).findEnabledByEventKey(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void eventKey_firstMiss_queriesDaoAndSecondHitServesCache() {
        PerfDataRegister reg = new PerfDataRegister();
        reg.setId("reg1");
        reg.setRegkey("P-att-rate");
        when(registerDao.findEnabledByEventKey(EVENT_KEY)).thenReturn(List.of(reg));

        List<PerfDataRegister> first = locator.locateByEventKey(EVENT_KEY);
        List<PerfDataRegister> again = locator.locateByEventKey(EVENT_KEY);

        assertEquals(1, first.size());
        assertEquals("reg1", again.get(0).getId());
        //第二次必须命中缓存：事件高频通道，库只打一次
        verify(registerDao, times(1)).findEnabledByEventKey(EVENT_KEY);
    }

    @Test
    void eventKey_emptyBindingResult_isCachedToShieldIrrelevantEvents() {
        when(registerDao.findEnabledByEventKey(EVENT_KEY)).thenReturn(new ArrayList<>());

        assertTrue(locator.locateByEventKey(EVENT_KEY).isEmpty());
        assertTrue(locator.locateByEventKey(EVENT_KEY).isEmpty());
        assertTrue(locator.locateByEventKey(EVENT_KEY).isEmpty());

        //无人绑定的事件占总线流量绝大多数，空结果不缓存则每个无关事件都打一次库
        verify(registerDao, times(1)).findEnabledByEventKey(EVENT_KEY);
    }

    @Test
    void eventKey_cachedList_isImmutable() {
        PerfDataRegister reg = new PerfDataRegister();
        reg.setId("reg1");
        when(registerDao.findEnabledByEventKey(EVENT_KEY)).thenReturn(List.of(reg));

        List<PerfDataRegister> cached = locator.locateByEventKey(EVENT_KEY);

        //缓存对象被多个事件线程共享，必须不可变防调用方污染
        assertThrows(UnsupportedOperationException.class, () -> cached.add(new PerfDataRegister()));
    }

    @Test
    void eventKey_cacheEvicted_byRegisterWritePathKey() {
        PerfDataRegister reg = new PerfDataRegister();
        reg.setId("reg1");
        when(registerDao.findEnabledByEventKey(EVENT_KEY)).thenReturn(List.of(reg));
        locator.locateByEventKey(EVENT_KEY);

        //模拟注册行四写路径的精准单撕（与 PerfDataRegisterServiceImpl.evictRegisterCache 同 key）
        FarmCaches.getInstance().removeCacheData(
                PerfDataConstants.eventCacheKey(EVENT_KEY), FarmCacheKeys.PERF_DATA_REGISTER);

        locator.locateByEventKey(EVENT_KEY);
        verify(registerDao, times(2)).findEnabledByEventKey(EVENT_KEY);
    }

    @Test
    void eventKey_cachedNonListValue_selfHealsByReloadingDao() {
        //同 key 空间被误塞非列表对象时（生产见注册服务测试塞字符串场景），instanceof 失败应回源查库并覆盖缓存
        FarmCaches.getInstance().putCacheData(
                PerfDataConstants.eventCacheKey(EVENT_KEY), "stale-string", FarmCacheKeys.PERF_DATA_REGISTER);
        PerfDataRegister reg = new PerfDataRegister();
        reg.setId("reg1");
        when(registerDao.findEnabledByEventKey(EVENT_KEY)).thenReturn(List.of(reg));

        List<PerfDataRegister> result = locator.locateByEventKey(EVENT_KEY);

        assertEquals(1, result.size());
        assertEquals("reg1", result.get(0).getId());
        //回源后缓存被正确列表覆盖，第二次命中缓存不再打库
        locator.locateByEventKey(EVENT_KEY);
        verify(registerDao, times(1)).findEnabledByEventKey(EVENT_KEY);
    }

    @Test
    void listEnabledAllowed_filtersStateWhitelistNameAndType_withSortedOrder() {
        //r1 启用+白名单为空（任意账号可见）；r2 停用；r3 他账号专属；r4 当前账号专属；r5 启用公开
        when(registerDao.findAllActive()).thenReturn(List.of(
                register("r1", "1", null, "CRM回款", "1", 1),
                register("r2", "0", null, "已停用注册", "1", 2),
                register("r3", "1", "[\"api002\"]", "他账号专属", "2", 3),
                register("r4", "1", "[\"api001\"]", "CRM考勤", "2", 5),
                register("r5", "1", "  ", "公开注册", "1", 4)));

        //无过滤：停用 r2 与他账号专属 r3 都不出现，存在性不外露；按 sortcode 升序
        List<PerfDataRegister> all = locator.listEnabledAllowed("api001", null, null);
        assertEquals(List.of("r1", "r5", "r4"), all.stream().map(PerfDataRegister::getId).toList());

        //注册名包含匹配（空白过滤词等同不过滤）
        List<PerfDataRegister> byName = locator.listEnabledAllowed("api001", " CRM ", null);
        assertEquals(List.of("r1", "r4"), byName.stream().map(PerfDataRegister::getId).toList());

        //主体类型精确过滤
        List<PerfDataRegister> byType = locator.listEnabledAllowed("api001", null, "2");
        assertEquals(List.of("r4"), byType.stream().map(PerfDataRegister::getId).toList());

        //别的账号视角：r4 不可见、r3 可见，证明白名单按调用身份收口
        List<PerfDataRegister> otherView = locator.listEnabledAllowed("api002", null, null);
        assertEquals(List.of("r1", "r3", "r5"), otherView.stream().map(PerfDataRegister::getId).toList());
    }

    @Test
    void listEnabledAllowed_nullSortCode_sinksToLastWithoutNpe() {
        PerfDataRegister withSort = register("r1", "1", null, "有位次", "1", 5);
        PerfDataRegister nullSort = register("r2", "1", null, "无位次", "1", null);
        when(registerDao.findAllActive()).thenReturn(List.of(nullSort, withSort));

        //Comparator.nullsLast：SORTCODE 为 null 的行沉底且不抛 NPE，入参乱序不影响结果
        List<PerfDataRegister> result = locator.listEnabledAllowed("api001", null, null);

        assertEquals(List.of("r1", "r2"), result.stream().map(PerfDataRegister::getId).toList());
    }

    private PerfDataRegister register(String id, String state, String allowedUsers,
                                      String regName, String subjectType, Integer sortcode) {
        PerfDataRegister reg = new PerfDataRegister();
        reg.setId(id);
        reg.setRegkey("P-" + id + "-v");
        reg.setState(state);
        reg.setAllowedusers(allowedUsers);
        reg.setRegname(regName);
        reg.setSubjecttype(subjectType);
        reg.setSortcode(sortcode);
        return reg;
    }

    @Test
    void regKey_locateEnabled_cachesAndNullNotCached() {
        PerfDataRegister reg = new PerfDataRegister();
        reg.setId("reg9");
        when(registerDao.findEnabledByRegKey("P-x-v")).thenReturn(reg);

        assertEquals("reg9", locator.locateEnabled("P-x-v").getId());
        assertEquals("reg9", locator.locateEnabled("P-x-v").getId());
        verify(registerDao, times(1)).findEnabledByRegKey("P-x-v");

        //null 不缓存（既有口径：防缓存空值语义歧义），miss 每次打库
        assertNull(locator.locateEnabled("P-missing"));
        assertNull(locator.locateEnabled("P-missing"));
        verify(registerDao, times(2)).findEnabledByRegKey("P-missing");
    }
}
