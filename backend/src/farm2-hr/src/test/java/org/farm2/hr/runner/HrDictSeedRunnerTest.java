package org.farm2.hr.runner;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.constant.HrDictSeedConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HR 字典启动自供给 Runner 单测：两本字典（合同类型 4 项/证件类型 5 项）的实体自建、
 * 差集补齐、幂等重跑、SYSTEM 身份装配与清理、单本失败隔离。不连真库，全 Mockito。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HrDictSeedRunnerTest {

    @Mock
    private DicEntityServiceInter dicEntityService;
    @Mock
    private DicTypeServiceInter dicTypeService;

    private HrDictSeedRunner runner;

    @BeforeEach
    void setUp() {
        runner = new HrDictSeedRunner(dicEntityService, dicTypeService);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        //兜底：任何用例泄漏上下文都会污染同线程后续测试
        SecurityContextHolder.clearContext();
    }

    private DicEntity entity(String id, String key) {
        DicEntity e = new DicEntity();
        e.setId(id);
        e.setKeyid(key);
        return e;
    }

    private DicType dicType(String key) {
        DicType t = new DicType();
        t.setKeyid(key);
        return t;
    }

    /** 合同字典 4 个 key 的期望集合 */
    private static final Set<String> CONTRACT_KEYS = Set.of("FIXED_TERM", "OPEN_ENDED", "TASK_BASED", "INTERN");
    /** 证件字典 5 个 key 的期望集合 */
    private static final Set<String> ID_KEYS = Set.of("ID_CARD", "PASSPORT", "HK_MACAO_PASS", "TAIWAN_PASS", "OTHER");

    @Test
    void bothEntitiesMissing_createsTwoEntitiesAndNineItems() {
        when(dicEntityService.getDicEntityByKeyId(anyString())).thenReturn(null);
        //模拟真实 service：insert 按字典 key 回填不同主键
        doAnswer(inv -> {
            DicEntity e = inv.getArgument(0);
            e.setId(HrDictSeedConstants.DICT_CONTRACT_TYPE.equals(e.getKeyid()) ? "ent-contract" : "ent-id");
            return e;
        }).when(dicEntityService).insertDicEntityEntity(any());
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());

        runner.run(null);

        //① 两本字典实体各建一次，TYPE 显式赋值
        ArgumentCaptor<DicEntity> entityCaptor = ArgumentCaptor.forClass(DicEntity.class);
        verify(dicEntityService, org.mockito.Mockito.times(2)).insertDicEntityEntity(entityCaptor.capture());
        Set<String> entityKeys = entityCaptor.getAllValues().stream().map(DicEntity::getKeyid).collect(Collectors.toSet());
        assertEquals(Set.of(HrDictSeedConstants.DICT_CONTRACT_TYPE, HrDictSeedConstants.DICT_ID_TYPE), entityKeys);
        for (DicEntity e : entityCaptor.getAllValues()) {
            assertEquals(HrDictSeedConstants.DICT_ENTITY_TYPE, e.getType(), "TYPE 为 Mandatory，必须显式给值");
        }

        //② 9 个字典项全补，ENTITYID 挂到各自新建实体
        ArgumentCaptor<DicType> typeCaptor = ArgumentCaptor.forClass(DicType.class);
        verify(dicTypeService, org.mockito.Mockito.times(9)).insertDicTypeEntity(typeCaptor.capture());
        List<DicType> inserted = typeCaptor.getAllValues();
        Set<String> allKeys = inserted.stream().map(DicType::getKeyid).collect(Collectors.toSet());
        assertEquals(9, allKeys.size(), "9 个 key 互不重复");
        assertTrue(allKeys.containsAll(CONTRACT_KEYS));
        assertTrue(allKeys.containsAll(ID_KEYS));
        Set<String> entityIds = inserted.stream().map(DicType::getEntityid).collect(Collectors.toSet());
        assertEquals(Set.of("ent-contract", "ent-id"), entityIds, "字典项必须挂到对应字典实体的新主键");
    }

    @Test
    void entitiesExist_skipsEntityCreateAndSeedsAllItems() {
        when(dicEntityService.getDicEntityByKeyId(anyString()))
                .thenAnswer(inv -> entity("ent-" + inv.getArgument(0), inv.getArgument(0)));
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());

        runner.run(null);

        verify(dicEntityService, never()).insertDicEntityEntity(any());
        verify(dicTypeService, org.mockito.Mockito.times(9)).insertDicTypeEntity(any());
    }

    @Test
    void partialItems_insertedAsDiffWithSequentialSortcode() {
        when(dicEntityService.getDicEntityByKeyId(eq(HrDictSeedConstants.DICT_CONTRACT_TYPE)))
                .thenReturn(entity("ent-c", HrDictSeedConstants.DICT_CONTRACT_TYPE));
        when(dicEntityService.getDicEntityByKeyId(eq(HrDictSeedConstants.DICT_ID_TYPE)))
                .thenReturn(entity("ent-i", HrDictSeedConstants.DICT_ID_TYPE));
        //合同字典前两项已存在（证件字典本不含这些 key，对证件而言等于全缺）
        when(dicTypeService.getDicTypes(any()))
                .thenReturn(List.of(dicType("FIXED_TERM"), dicType("OPEN_ENDED")));

        runner.run(null);

        ArgumentCaptor<DicType> captor = ArgumentCaptor.forClass(DicType.class);
        verify(dicTypeService, org.mockito.Mockito.times(7)).insertDicTypeEntity(captor.capture());
        List<DicType> contractInserts = captor.getAllValues().stream()
                .filter(t -> "ent-c".equals(t.getEntityid())).toList();
        //合同字典差集恰为后两项，排序位接 3/4
        assertEquals(List.of("TASK_BASED", "INTERN"),
                contractInserts.stream().map(DicType::getKeyid).toList());
        assertEquals(List.of(3, 4),
                contractInserts.stream().map(DicType::getSortcode).toList());
        //证件字典 5 项全补
        List<DicType> idInserts = captor.getAllValues().stream()
                .filter(t -> "ent-i".equals(t.getEntityid())).toList();
        assertEquals(5, idInserts.size());
        assertEquals(ID_KEYS, idInserts.stream().map(DicType::getKeyid).collect(Collectors.toSet()));
    }

    @Test
    void allItemsPresent_noTypeInsert() {
        when(dicEntityService.getDicEntityByKeyId(anyString()))
                .thenAnswer(inv -> entity("ent1", inv.getArgument(0)));
        List<DicType> full = new ArrayList<>();
        CONTRACT_KEYS.forEach(k -> full.add(dicType(k)));
        ID_KEYS.forEach(k -> full.add(dicType(k)));
        when(dicTypeService.getDicTypes(any())).thenReturn(full);

        runner.run(null);

        verify(dicTypeService, never()).insertDicTypeEntity(any());
        verify(dicEntityService, never()).insertDicEntityEntity(any());
    }

    @Test
    void rerun_isIdempotent_leavesNoDuplicate() {
        when(dicEntityService.getDicEntityByKeyId(anyString()))
                .thenAnswer(inv -> entity("ent1", inv.getArgument(0)));
        //第二轮：库中已有全部 9 项
        List<DicType> full = new ArrayList<>();
        CONTRACT_KEYS.forEach(k -> full.add(dicType(k)));
        ID_KEYS.forEach(k -> full.add(dicType(k)));
        when(dicTypeService.getDicTypes(any())).thenReturn(full);

        runner.run(null);
        runner.run(null);

        verify(dicTypeService, never()).insertDicTypeEntity(any());
    }

    /**
     * 起步线程无登录上下文，Runner 必须自行合成 SYSTEM(type=9) 身份，
     * 让真实字典 service 链路拿到非空审计字段。
     */
    @Test
    void run_synthsSystemIdentityUnderEmptyContext() {
        assertNull(FarmUserContextLoader.getCurrentUser().getLoginname(), "前置：测试线程确实无登录人");
        when(dicEntityService.getDicEntityByKeyId(anyString()))
                .thenAnswer(inv -> entity("ent1", inv.getArgument(0)));
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());

        doAnswer(inv -> {
            FarmUserContext ctx = FarmUserContextLoader.getCurrentUser();
            assertEquals(HrDictSeedConstants.SYSTEM_LOGIN, ctx.getLoginname());
            assertEquals(HrDictSeedConstants.SYSTEM_TYPE, ctx.getType());
            assertEquals(HrDictSeedConstants.SYSTEM_NAME, ctx.getName());
            return inv.getArgument(0);
        }).when(dicTypeService).insertDicTypeEntity(any());

        runner.run(null);
    }

    @Test
    void contextCleared_afterRun() {
        when(dicEntityService.getDicEntityByKeyId(anyString()))
                .thenAnswer(inv -> entity("ent1", inv.getArgument(0)));
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());

        runner.run(null);

        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "finally 必须清理合成身份，防线程复用泄漏");
    }

    /**
     * 单本字典失败隔离：合同字典查询就抛异常，证件字典仍应正常供给，run 整体不抛出。
     */
    @Test
    void oneDictThrows_otherStillSeededAndRunDoesNotThrow() {
        when(dicEntityService.getDicEntityByKeyId(eq(HrDictSeedConstants.DICT_CONTRACT_TYPE)))
                .thenThrow(new RuntimeException("数据库不可用"));
        when(dicEntityService.getDicEntityByKeyId(eq(HrDictSeedConstants.DICT_ID_TYPE)))
                .thenReturn(entity("ent-i", HrDictSeedConstants.DICT_ID_TYPE));
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());

        assertDoesNotThrow(() -> runner.run(null));

        //合同字典：实体与字典项均零写入
        verify(dicEntityService, never()).insertDicEntityEntity(
                org.mockito.ArgumentMatchers.argThat(e -> e != null
                        && HrDictSeedConstants.DICT_CONTRACT_TYPE.equals(e.getKeyid())));
        ArgumentCaptor<DicType> captor = ArgumentCaptor.forClass(DicType.class);
        verify(dicTypeService, org.mockito.Mockito.times(5)).insertDicTypeEntity(captor.capture());
        assertEquals(ID_KEYS, captor.getAllValues().stream().map(DicType::getKeyid).collect(Collectors.toSet()));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void itemInsertThrows_runDoesNotThrowAndClearsContext() {
        when(dicEntityService.getDicEntityByKeyId(anyString()))
                .thenAnswer(inv -> entity("ent1", inv.getArgument(0)));
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());
        doThrow(new RuntimeException("唯一键冲突")).when(dicTypeService).insertDicTypeEntity(any());

        assertDoesNotThrow(() -> runner.run(null));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
