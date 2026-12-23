package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.dao.PerfDataBatchDao;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfDataValue;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.dto.data.PerfDataRegisterSaveDto;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F6-1 数据注册治理服务单测：
 * 快照继承/uk 友好报错/类型白名单/僵尸不阻断/四写路径缓存精准单撕/池行作废审计/列表红标拼列。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfDataRegisterServiceImplTest {

    private static final String IND_ID = "ind1";
    private static final String IND_KEY = "crm_amount";
    private static final String VKEY = "value";
    private static final String REG_ID = "reg1";

    @Mock
    private PerfDataRegisterDao registerDao;
    @Mock
    private PerfDataValueDao valueDao;
    @Mock
    private PerfDataBatchDao batchDao;
    @Mock
    private PerfIvalueDao ivalueDao;
    @Mock
    private PerfIndicatorDao indicatorDao;
    @Mock
    private PerfAuditServiceInter auditService;
    @Mock
    private PerfExtractionRefresher extractionRefresher;

    private PerfDataRegisterServiceImpl service;

    /** 收集 insert 的注册行，findAllActive 实时返回（供 FarmSortUtils 兄弟集） */
    private final List<PerfDataRegister> persisted = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new PerfDataRegisterServiceImpl(registerDao, valueDao, batchDao,
                ivalueDao, indicatorDao, auditService, extractionRefresher);
        //清缓存区本类残留（真实 ehcache 单例，跨用例共享）
        FarmCaches.getInstance().removeBySubKey("PDR", FarmCacheKeys.PERF_DATA_REGISTER);
        persisted.clear();
        //insert 的实体进收集清单，模拟落库后 findAllActive 能查到（FarmSortUtils 兄弟集要求含目标行）
        org.mockito.Mockito.doAnswer(inv -> {
            persisted.add(inv.getArgument(0));
            return null;
        }).when(registerDao).insert(any());
        when(registerDao.findAllActive()).thenAnswer(inv -> new ArrayList<>(persisted));
        when(registerDao.listByCoordinate(anyString(), anyString(), anyString())).thenReturn(List.of());
        when(registerDao.listByCoordinateAllStates(anyString(), anyString(), anyString())).thenReturn(List.of());
        when(ivalueDao.findByIndid(IND_ID)).thenAnswer(inv -> List.of(numberIvalue()));
        when(indicatorDao.findById(IND_ID)).thenReturn(indicator());
    }

    /*--------------------------------- 新建 ---------------------------------*/

    @Test
    void create_numberType_inheritsSnapshotAndAudits() {
        PerfDataRegister saved = invokeCreate(baseDto());

        assertEquals(IND_KEY, saved.getIndkey());
        assertEquals("3", saved.getValuetype());
        assertEquals(new BigDecimal("10.500000"), saved.getMinval());
        assertEquals(new BigDecimal("99.000000"), saved.getMaxval());
        assertEquals(2, saved.getScale());
        assertEquals("1", saved.getState());
        assertEquals(PerfDataConstants.RETAIN_DAYS_DEFAULT, saved.getRetaindays());
        verify(registerDao).insert(saved);
        verify(auditService).append(eq(PerfDataConstants.AUDIT_OBJTYPE), eq(saved.getId()),
                eq(PerfDataConstants.ACT_REG_CREATE), org.mockito.ArgumentMatchers.isNull(), any(Map.class), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void create_optionType_copiesOptionsJson() {
        when(ivalueDao.findByIndid(IND_ID)).thenReturn(List.of(optionIvalue()));
        PerfDataRegisterSaveDto dto = baseDto();
        dto.setSubjecttype("2");

        PerfDataRegister saved = invokeCreate(dto);

        assertEquals("11", saved.getValuetype());
        assertEquals("[{\"label\":\"达标\",\"value\":\"opt_ok\"}]", saved.getOptionsjson());
        assertNull(saved.getMinval());
    }

    @Test
    void create_ivalueMissing_throws() {
        when(ivalueDao.findByIndid(IND_ID)).thenReturn(List.of());
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.create(baseDto()));
        assertTrue(ex.getMessage().contains("指标值不存在或已停用"));
        verify(registerDao, never()).insert(any());
    }

    @Test
    void create_unsupportedValueType_throws() {
        PerfIvalue text = numberIvalue();
        text.setValuetype("1");
        when(ivalueDao.findByIndid(IND_ID)).thenReturn(List.of(text));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.create(baseDto()));
        assertTrue(ex.getMessage().contains("仅数字"));
    }

    @Test
    void create_ukConflict_friendlyMessage() {
        PerfDataRegister occupier = new PerfDataRegister();
        occupier.setRegname("CRM回款金额（旧注册）");
        occupier.setState(PerfDataConstants.REG_STATE_ACTIVE);
        when(registerDao.listByCoordinateAllStates("1", IND_ID, VKEY)).thenReturn(List.of(occupier));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.create(baseDto()));
        assertTrue(ex.getMessage().contains("已存在注册"));
        assertTrue(ex.getMessage().contains("CRM回款金额（旧注册）"));
    }

    @Test
    void create_softDeletedAtCoordinate_pointsToRecycleBin() {
        //软删行仍占 uk 物理键：友好报错指引回收站物理删除，而非抛数据库原始异常
        PerfDataRegister deleted = new PerfDataRegister();
        deleted.setRegname("历史注册行");
        deleted.setState(PerfDataConstants.REG_STATE_DELETED);
        when(registerDao.listByCoordinateAllStates("1", IND_ID, VKEY)).thenReturn(List.of(deleted));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.create(baseDto()));
        assertTrue(ex.getMessage().contains("回收站"));
        verify(registerDao, never()).insert(any());
    }

    @Test
    void create_invalidSubjectType_throws() {
        PerfDataRegisterSaveDto dto = baseDto();
        dto.setSubjecttype("9");
        assertThrows(RuntimeException.class, () -> service.create(dto));
    }

    @Test
    void create_eventBindingKeepsParams_andBlankEventNullsParams() {
        PerfDataRegisterSaveDto dto = baseDto();
        dto.setEventkey("PERF_VALUE.INJECT");
        dto.setValueparam("amount");
        dto.setSubjectparam("loginname");
        dto.setDateparam("occur_date");
        PerfDataRegister withEvent = invokeCreate(dto);
        assertEquals("PERF_VALUE.INJECT", withEvent.getEventkey());
        assertEquals("amount", withEvent.getValueparam());

        PerfDataRegisterSaveDto noEvent = baseDto();
        noEvent.setEventkey("  ");
        noEvent.setValueparam("amount");
        PerfDataRegister withoutEvent = invokeCreate(noEvent);
        assertNull(withoutEvent.getEventkey());
        assertNull(withoutEvent.getValueparam());
        assertNull(withoutEvent.getSubjectparam());
        assertNull(withoutEvent.getDateparam());
    }

    @Test
    void create_invalidAllowedUsersJson_throws() {
        PerfDataRegisterSaveDto dto = baseDto();
        dto.setAllowedusers("not-a-json-array");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.create(dto));
        assertTrue(ex.getMessage().contains("JSON 数组"));
    }

    @Test
    void create_generatesRegKeyAndEvictsRegKeyCache() {
        String expectedRegKey = org.farm2.perf.utils.PerfRegKeyUtils.build("1", IND_KEY, VKEY);
        String cacheKey = PerfDataConstants.regKeyCacheKey(expectedRegKey);
        FarmCaches.getInstance().putCacheData(cacheKey, "stale", FarmCacheKeys.PERF_DATA_REGISTER);

        PerfDataRegister saved = invokeCreate(baseDto());

        //regKey 按坐标确定性生成
        assertEquals(expectedRegKey, saved.getRegkey());
        //四写路径撕 regKey 缓存
        assertNull(FarmCaches.getInstance().getCacheData(cacheKey, FarmCacheKeys.PERF_DATA_REGISTER));
    }

    /*--------------------------------- 修改 ---------------------------------*/

    @Test
    void update_refreshesSnapshotAndDoubleAudit() {
        PerfDataRegister existing = persistedRegister();
        when(registerDao.findById(REG_ID)).thenReturn(existing);
        PerfIvalue changed = numberIvalue();
        changed.setMaxval(new BigDecimal("120.000000"));
        when(ivalueDao.findByIndid(IND_ID)).thenReturn(List.of(changed));

        PerfDataRegisterSaveDto dto = baseDto();
        dto.setRegname("新名称");
        service.update(REG_ID, dto);

        ArgumentCaptor<PerfDataRegister> captor = ArgumentCaptor.forClass(PerfDataRegister.class);
        verify(registerDao).updateEditable(captor.capture());
        assertEquals("新名称", captor.getValue().getRegname());
        assertEquals(new BigDecimal("120.000000"), captor.getValue().getMaxval());
        verify(auditService).append(eq(PerfDataConstants.AUDIT_OBJTYPE), eq(REG_ID),
                eq(PerfDataConstants.ACT_REG_EDIT), any(Map.class), any(Map.class), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void update_zombieRow_keepsOldSnapshot() {
        PerfDataRegister existing = persistedRegister();
        BigDecimal oldMax = existing.getMaxval();
        when(registerDao.findById(REG_ID)).thenReturn(existing);
        when(ivalueDao.findByIndid(IND_ID)).thenReturn(List.of());

        service.update(REG_ID, baseDto());

        ArgumentCaptor<PerfDataRegister> captor = ArgumentCaptor.forClass(PerfDataRegister.class);
        verify(registerDao).updateEditable(captor.capture());
        //指标值已删：快照原样保留，治理字段仍可保存
        assertEquals(oldMax, captor.getValue().getMaxval());
        assertEquals("CRM回款金额", captor.getValue().getRegname());
    }

    @Test
    void update_deletedRow_throws() {
        PerfDataRegister deleted = persistedRegister();
        deleted.setState(PerfDataConstants.REG_STATE_DELETED);
        when(registerDao.findById(REG_ID)).thenReturn(deleted);
        assertThrows(RuntimeException.class, () -> service.update(REG_ID, baseDto()));
        verify(registerDao, never()).updateEditable(any());
    }

    @Test
    void update_rebindEvent_evictsBothOldAndNewEventKey() {
        PerfDataRegister existing = persistedRegister();
        existing.setEventkey("EVT_OLD");
        when(registerDao.findById(REG_ID)).thenReturn(existing);
        FarmCaches caches = FarmCaches.getInstance();
        caches.putCacheData(PerfDataConstants.eventCacheKey("EVT_OLD"), "a", FarmCacheKeys.PERF_DATA_REGISTER);
        caches.putCacheData(PerfDataConstants.eventCacheKey("EVT_NEW"), "b", FarmCacheKeys.PERF_DATA_REGISTER);

        PerfDataRegisterSaveDto dto = baseDto();
        dto.setEventkey("EVT_NEW");
        service.update(REG_ID, dto);

        assertNull(caches.getCacheData(PerfDataConstants.eventCacheKey("EVT_OLD"), FarmCacheKeys.PERF_DATA_REGISTER));
        assertNull(caches.getCacheData(PerfDataConstants.eventCacheKey("EVT_NEW"), FarmCacheKeys.PERF_DATA_REGISTER));
    }

    /*--------------------------------- 删除 ---------------------------------*/

    @Test
    void delete_softDeleteWithAudit() {
        PerfDataRegister existing = persistedRegister();
        when(registerDao.findById(REG_ID)).thenReturn(existing);

        service.delete(List.of(REG_ID));

        ArgumentCaptor<PerfDataRegister> captor = ArgumentCaptor.forClass(PerfDataRegister.class);
        verify(registerDao).updateEditable(captor.capture());
        assertEquals(PerfDataConstants.REG_STATE_DELETED, captor.getValue().getState());
        verify(auditService).append(eq(PerfDataConstants.AUDIT_OBJTYPE), eq(REG_ID),
                eq(PerfDataConstants.ACT_REG_DELETE), any(Map.class), org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void delete_alreadySoftDeleted_isIdempotentNoDuplicateAudit() {
        //双击/重复 ID：STATE=9 行幂等跳过，不报错、不重复审计，renumber 仍正常收尾
        PerfDataRegister deleted = persistedRegister();
        deleted.setState(PerfDataConstants.REG_STATE_DELETED);
        when(registerDao.findById(REG_ID)).thenReturn(deleted);

        service.delete(List.of(REG_ID, REG_ID));

        verify(registerDao, never()).updateEditable(any());
        verify(auditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), org.mockito.ArgumentMatchers.any());
        verify(registerDao).findAllActive();
        //全部命中已删行：坐标集为空，不派刷新
        verify(extractionRefresher, never()).submitCoordRefresh(any(), anyString());
    }

    @Test
    void delete_physicallyMissing_throws() {
        when(registerDao.findById("ghost")).thenReturn(null);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.delete(List.of("ghost")));
        assertTrue(ex.getMessage().contains("注册行不存在"));
        verify(registerDao, never()).updateEditable(any());
    }

    /*--------------------------------- 回收站物理删除 ---------------------------------*/

    @Test
    void purge_softDeletedRow_cascadesPoolRowsAndDeletes() {
        PerfDataRegister deleted = persistedRegister();
        deleted.setState(PerfDataConstants.REG_STATE_DELETED);
        when(registerDao.findById(REG_ID)).thenReturn(deleted);

        service.purge(List.of(REG_ID));

        //先级联物理删池行，再物理删注册行；缓存两维撕毁
        verify(valueDao).deleteByRegisterIds(List.of(REG_ID));
        verify(registerDao).deleteById(REG_ID);
    }

    @Test
    void purge_activeRow_rejectedMustSoftDeleteFirst() {
        PerfDataRegister active = persistedRegister();
        active.setState(PerfDataConstants.REG_STATE_ACTIVE);
        when(registerDao.findById(REG_ID)).thenReturn(active);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.purge(List.of(REG_ID)));
        assertTrue(ex.getMessage().contains("请先删除"));
        verify(valueDao, never()).deleteByRegisterIds(anyList());
        verify(registerDao, never()).deleteById(anyString());
    }

    @Test
    void purge_missingId_throws() {
        when(registerDao.findById("ghost")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.purge(List.of("ghost")));
        verify(valueDao, never()).deleteByRegisterIds(anyList());
    }

    @Test
    void purge_emptyList_throws() {
        assertThrows(RuntimeException.class, () -> service.purge(List.of()));
    }

    /*--------------------------------- 池行作废 ---------------------------------*/

    @Test
    void cancelValues_liveRows_cancelAndAuditEach() {
        PerfDataValue v1 = poolValue("pv1");
        PerfDataValue v2 = poolValue("pv2");
        when(valueDao.findById("pv1")).thenReturn(v1);
        when(valueDao.findById("pv2")).thenReturn(v2);

        service.cancelValues(List.of("pv1", "pv2"), "数据来源纠错");

        verify(valueDao).cancelByIds(eq(List.of("pv1", "pv2")), anyString(), org.mockito.ArgumentMatchers.isNull());
        verify(auditService).append(eq(PerfDataConstants.AUDIT_OBJTYPE), eq("pv1"),
                eq(PerfDataConstants.ACT_VALUE_CANCEL), any(Map.class), org.mockito.ArgumentMatchers.isNull(), eq("数据来源纠错"));
        verify(auditService).append(eq(PerfDataConstants.AUDIT_OBJTYPE), eq("pv2"),
                eq(PerfDataConstants.ACT_VALUE_CANCEL), any(Map.class), org.mockito.ArgumentMatchers.isNull(), eq("数据来源纠错"));
    }

    @Test
    void cancelValues_blankReason_throws() {
        assertThrows(RuntimeException.class, () -> service.cancelValues(List.of("pv1"), "  "));
        verify(valueDao, never()).cancelByIds(anyList(), anyString(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void cancelValues_alreadyCancelled_wholeRollback() {
        when(valueDao.findById("pv1")).thenReturn(poolValue("pv1"));
        PerfDataValue dead = poolValue("pv2");
        dead.setState(PerfDataConstants.POOL_STATE_CANCELLED);
        when(valueDao.findById("pv2")).thenReturn(dead);

        assertThrows(RuntimeException.class, () -> service.cancelValues(List.of("pv1", "pv2"), "纠错"));
        verify(valueDao, never()).cancelByIds(anyList(), anyString(), org.mockito.ArgumentMatchers.isNull());
    }

    /*--------------------------------- F6-5 M2 作废/停用主动刷新 ---------------------------------*/

    @Test
    void cancelValues_submitsCoordRefreshAfterCancel() {
        //甲案拍板：作废提交后按池行所属注册行反查坐标（注册行可能停用，findById 不限状态）派异步刷新
        when(valueDao.findById("pv1")).thenReturn(poolValue("pv1"));
        when(registerDao.findById(REG_ID)).thenReturn(persistedRegister());

        service.cancelValues(List.of("pv1"), "数据来源纠错");

        verify(extractionRefresher).submitCoordRefresh(
                eq(Set.of(new PerfExtractionRefresher.Coord(IND_ID, VKEY))),
                org.mockito.ArgumentMatchers.startsWith("value-cancel:"));
    }

    @Test
    void cancelValues_registerMissing_stillCancelsWithoutRefresh() {
        //注册行已物理删的边缘情形：作废照常，坐标无从派生则不派单（不阻断主操作）
        when(valueDao.findById("pv1")).thenReturn(poolValue("pv1"));
        when(registerDao.findById(REG_ID)).thenReturn(null);

        service.cancelValues(List.of("pv1"), "纠错");

        verify(valueDao).cancelByIds(anyList(), anyString(), org.mockito.ArgumentMatchers.isNull());
        verify(extractionRefresher, never()).submitCoordRefresh(any(), anyString());
    }

    @Test
    void update_disableState_submitsCoordRefresh() {
        PerfDataRegister existing = persistedRegister();
        when(registerDao.findById(REG_ID)).thenReturn(existing);
        when(ivalueDao.findByIndid(IND_ID)).thenReturn(List.of(numberIvalue()));
        PerfDataRegisterSaveDto dto = baseDto();
        dto.setState("0");

        service.update(REG_ID, dto);

        verify(extractionRefresher).submitCoordRefresh(
                eq(Set.of(new PerfExtractionRefresher.Coord(IND_ID, VKEY))),
                eq("register:" + REG_ID));
    }

    @Test
    void update_governanceFieldsOnly_noRefresh() {
        //仅改备注/保留天数等治理字段、状态未翻转：取数口径不变，不派刷新
        PerfDataRegister existing = persistedRegister();
        when(registerDao.findById(REG_ID)).thenReturn(existing);
        when(ivalueDao.findByIndid(IND_ID)).thenReturn(List.of(numberIvalue()));
        PerfDataRegisterSaveDto dto = baseDto();
        dto.setRegname("改名不改状态");

        service.update(REG_ID, dto);

        verify(extractionRefresher, never()).submitCoordRefresh(any(), anyString());
    }

    @Test
    void delete_softDelete_submitsCoordRefresh() {
        PerfDataRegister existing = persistedRegister();
        when(registerDao.findById(REG_ID)).thenReturn(existing);

        service.delete(List.of(REG_ID));

        verify(extractionRefresher).submitCoordRefresh(
                eq(Set.of(new PerfExtractionRefresher.Coord(IND_ID, VKEY))),
                eq("register-delete"));
    }

    @Test
    void purge_softDeletedRow_submitsCoordRefresh() {
        PerfDataRegister deleted = persistedRegister();
        deleted.setState(PerfDataConstants.REG_STATE_DELETED);
        when(registerDao.findById(REG_ID)).thenReturn(deleted);

        service.purge(List.of(REG_ID));

        verify(extractionRefresher).submitCoordRefresh(
                eq(Set.of(new PerfExtractionRefresher.Coord(IND_ID, VKEY))),
                eq("register-purge"));
    }

    /*--------------------------------- 列表红标 ---------------------------------*/

    @Test
    void search_appendsZombieColumns() {
        Map<String, Object> zombieRow = new LinkedHashMap<>();
        zombieRow.put("ID", REG_ID);
        Map<String, Object> healthyRow = new LinkedHashMap<>();
        healthyRow.put("ID", "reg2");
        when(registerDao.queryData(any())).thenReturn(
                new DataResult(new ArrayList<>(List.of(zombieRow, healthyRow)), 2));
        when(registerDao.findZombieFlags()).thenReturn(List.of(
                Map.of("REGISTERID", REG_ID, "REASON", PerfDataConstants.ZOMBIE_IVALUE_LOST)));
        when(valueDao.countValidByRegisterIds(anyList())).thenReturn(List.of(
                Map.of("REGISTERID", REG_ID, "CNT", 7L)));

        DataResult result = service.search(org.farm2.tools.db.DataQuery.getInstance());

        Map<String, Object> first = result.getData().get(0);
        assertEquals("1", first.get("ZOMBIE"));
        assertEquals(PerfDataConstants.ZOMBIE_IVALUE_LOST, first.get("ZOMBIEFLAGS"));
        assertEquals("0", result.getData().get(1).get("ZOMBIE"));
        //数据量：有池行的注册行=统计值，无池行的按 0 兜底（只数 STATE=1）
        assertEquals(7L, first.get("DATACOUNT"));
        assertEquals(0L, result.getData().get(1).get("DATACOUNT"));
    }

    @Test
    void search_emptyPage_returnsWithoutStats() {
        when(registerDao.queryData(any())).thenReturn(
                new DataResult(new ArrayList<>(), 0));
        when(registerDao.findZombieFlags()).thenReturn(List.of());

        DataResult result = service.search(org.farm2.tools.db.DataQuery.getInstance());

        //空页正常返回，无回填列异常
        assertTrue(result.getData().isEmpty());
        verify(valueDao, never()).countValidByRegisterIds(anyList());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfDataRegister invokeCreate(PerfDataRegisterSaveDto dto) {
        String id = service.create(dto);
        return persisted.stream().filter(r -> r.getId().equals(id)).findFirst().orElseThrow();
    }

    private PerfDataRegisterSaveDto baseDto() {
        PerfDataRegisterSaveDto dto = new PerfDataRegisterSaveDto();
        dto.setRegname("CRM回款金额");
        dto.setIndid(IND_ID);
        dto.setValuekey(VKEY);
        dto.setSubjecttype("1");
        return dto;
    }

    private PerfIvalue numberIvalue() {
        PerfIvalue v = new PerfIvalue();
        v.setIndid(IND_ID);
        v.setValuekey(VKEY);
        v.setState("1");
        v.setValuetype("3");
        v.setMinval(new BigDecimal("10.500000"));
        v.setMaxval(new BigDecimal("99.000000"));
        v.setScale(2);
        return v;
    }

    private PerfIvalue optionIvalue() {
        PerfIvalue v = new PerfIvalue();
        v.setIndid(IND_ID);
        v.setValuekey(VKEY);
        v.setState("1");
        v.setValuetype("11");
        v.setOptions("[{\"label\":\"达标\",\"value\":\"opt_ok\"}]");
        return v;
    }

    private PerfIndicator indicator() {
        PerfIndicator ind = new PerfIndicator();
        ind.setId(IND_ID);
        ind.setIndkey(IND_KEY);
        ind.setState("1");
        return ind;
    }

    private PerfDataRegister persistedRegister() {
        PerfDataRegister r = new PerfDataRegister();
        r.setId(REG_ID);
        r.setRegname("CRM回款金额");
        r.setIndid(IND_ID);
        r.setIndkey(IND_KEY);
        r.setValuekey(VKEY);
        r.setValuetype("3");
        r.setSubjecttype("1");
        r.setMinval(new BigDecimal("10.500000"));
        r.setMaxval(new BigDecimal("99.000000"));
        r.setScale(2);
        r.setState("1");
        r.setRetaindays(365);
        r.setSortcode(1);
        return r;
    }

    private PerfDataValue poolValue(String id) {
        PerfDataValue v = new PerfDataValue();
        v.setId(id);
        v.setRegisterid(REG_ID);
        v.setState(PerfDataConstants.POOL_STATE_ACTIVE);
        return v;
    }
}
