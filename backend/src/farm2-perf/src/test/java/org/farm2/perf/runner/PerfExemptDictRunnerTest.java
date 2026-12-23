package org.farm2.perf.runner;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfProcessConstants;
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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 特殊处理原因字典自供给 Runner 单测（PERF_EXEMPT_TYPE）。
 * 不 mock FarmUserContextLoader：身份专测依赖真实 ThreadLocal 验证 SYSTEM 身份装配与 finally 清理。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfExemptDictRunnerTest {

    @Mock
    private DicEntityServiceInter dicEntityService;
    @Mock
    private DicTypeServiceInter dicTypeService;

    private PerfExemptDictRunner runner;

    @BeforeEach
    void setUp() {
        runner = new PerfExemptDictRunner(dicEntityService, dicTypeService);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        //兜底：任何用例泄漏上下文都会污染同线程后续测试
        SecurityContextHolder.clearContext();
    }

    private DicEntity entity(String id) {
        DicEntity e = new DicEntity();
        e.setId(id);
        e.setKeyid(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY);
        return e;
    }

    private DicType dicType(String key) {
        DicType t = new DicType();
        t.setKeyid(key);
        return t;
    }

    @Test
    void entityMissing_createsEntityWithExplicitTypeThenThreeReasons() {
        when(dicEntityService.getDicEntityByKeyId(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY)).thenReturn(null);
        //模拟真实 service：insert 回填主键
        doAnswer(inv -> {
            DicEntity e = inv.getArgument(0);
            e.setId("ent-new");
            return e;
        }).when(dicEntityService).insertDicEntityEntity(any());
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());

        runner.run(null);

        ArgumentCaptor<DicEntity> entityCaptor = ArgumentCaptor.forClass(DicEntity.class);
        verify(dicEntityService).insertDicEntityEntity(entityCaptor.capture());
        DicEntity created = entityCaptor.getValue();
        assertEquals(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY, created.getKeyid());
        assertEquals(PerfProcessConstants.EXEMPT_DICT_ENTITY_NAME, created.getName());
        //框架默认值逻辑已注释，TYPE 不允许为空
        assertEquals(PerfProcessConstants.DICT_ENTITY_TYPE, created.getType());

        ArgumentCaptor<DicType> typeCaptor = ArgumentCaptor.forClass(DicType.class);
        verify(dicTypeService, org.mockito.Mockito.times(3)).insertDicTypeEntity(typeCaptor.capture());
        List<DicType> inserted = typeCaptor.getAllValues();
        assertEquals("ent-new", inserted.get(0).getEntityid());
        //内置三项与增量 SQL 种子严格对齐；0/4 是代码内置键，绝不能由 Runner 入库
        assertEquals(List.of("1", "2", "3"),
                inserted.stream().map(DicType::getKeyid).toList());
        assertEquals(List.of("试用期不定档", "病事假超半年", "立案未结"),
                inserted.stream().map(DicType::getName).toList());
        assertEquals(List.of(1, 2, 3),
                inserted.stream().map(DicType::getSortcode).toList());
    }

    @Test
    void entityExists_skipsEntityCreate() {
        when(dicEntityService.getDicEntityByKeyId(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY))
                .thenReturn(entity("ent1"));
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());

        runner.run(null);

        verify(dicEntityService, never()).insertDicEntityEntity(any());
        verify(dicTypeService, org.mockito.Mockito.times(3)).insertDicTypeEntity(any());
    }

    @Test
    void missingReasons_insertedAsDiff_withEntityIdAndSequentialSortcode() {
        when(dicEntityService.getDicEntityByKeyId(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY))
                .thenReturn(entity("ent1"));
        //已存在原因 1，差集应为 2/3
        when(dicTypeService.getDicTypes(any()))
                .thenReturn(List.of(dicType("1")));

        runner.run(null);

        ArgumentCaptor<DicType> captor = ArgumentCaptor.forClass(DicType.class);
        verify(dicTypeService, org.mockito.Mockito.times(2)).insertDicTypeEntity(captor.capture());
        List<DicType> inserted = captor.getAllValues();
        assertEquals(List.of("2", "3"),
                inserted.stream().map(DicType::getKeyid).toList());
        for (DicType t : inserted) {
            assertEquals("ent1", t.getEntityid(), "ENTITYID 为 Mandatory，必须显式带实体主键");
            assertNotNull(t.getName());
        }
        //原因 1 占排序 1 后，新项排序 2/3
        assertEquals(List.of(2, 3),
                inserted.stream().map(DicType::getSortcode).toList());
    }

    @Test
    void allReasonsPresent_noTypeInsert() {
        when(dicEntityService.getDicEntityByKeyId(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY))
                .thenReturn(entity("ent1"));
        when(dicTypeService.getDicTypes(any()))
                .thenReturn(List.of(dicType("1"), dicType("2"), dicType("3")));

        runner.run(null);

        verify(dicTypeService, never()).insertDicTypeEntity(any());
    }

    /**
     * 身份专测：起步时线程无登录上下文（不 stub 任何静态方法），
     * Runner 必须自行合成 SYSTEM(type=9) 身份，让真实字典 service 链路拿到非空审计字段。
     * 在 mock insert 的瞬间读真实 ThreadLocal 断言身份。
     */
    @Test
    void run_synthsSystemIdentityUnderEmptyContext() {
        assertNull(FarmUserContextLoader.getCurrentUser().getLoginname(), "前置：测试线程确实无登录人");
        when(dicEntityService.getDicEntityByKeyId(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY))
                .thenReturn(entity("ent1"));
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());

        doAnswer(inv -> {
            FarmUserContext ctx = FarmUserContextLoader.getCurrentUser();
            assertEquals(PerfProcessConstants.SYSTEM_LOGIN, ctx.getLoginname());
            assertEquals(PerfProcessConstants.SYSTEM_TYPE, ctx.getType());
            assertEquals(PerfProcessConstants.SYSTEM_NAME, ctx.getName());
            return inv.getArgument(0);
        }).when(dicTypeService).insertDicTypeEntity(any());

        runner.run(null);
    }

    @Test
    void contextCleared_afterRun() {
        when(dicEntityService.getDicEntityByKeyId(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY))
                .thenReturn(entity("ent1"));
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());

        runner.run(null);

        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "finally 必须清理合成身份，防线程复用泄漏");
    }

    @Test
    void entityLookupThrows_runDoesNotThrowAndClearsContext() {
        when(dicEntityService.getDicEntityByKeyId(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY))
                .thenThrow(new RuntimeException("数据库不可用"));

        assertDoesNotThrow(() -> runner.run(null));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(dicTypeService, never()).insertDicTypeEntity(any());
    }

    @Test
    void typeInsertThrows_runDoesNotThrowAndClearsContext() {
        when(dicEntityService.getDicEntityByKeyId(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY))
                .thenReturn(entity("ent1"));
        when(dicTypeService.getDicTypes(any())).thenReturn(new ArrayList<>());
        doThrow(new RuntimeException("唯一键冲突")).when(dicTypeService)
                .insertDicTypeEntity(any());

        assertDoesNotThrow(() -> runner.run(null));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void rerun_isIdempotent_partialDiffLeavesNoDuplicate() {
        //第二轮：库中已有 1/2 两项，只补原因 3 且 key 不重复
        when(dicEntityService.getDicEntityByKeyId(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY))
                .thenReturn(entity("ent1"));
        when(dicTypeService.getDicTypes(any()))
                .thenReturn(List.of(dicType("1"), dicType("2")));

        runner.run(null);

        ArgumentCaptor<DicType> captor = ArgumentCaptor.forClass(DicType.class);
        verify(dicTypeService, org.mockito.Mockito.times(1)).insertDicTypeEntity(captor.capture());
        List<String> keys = captor.getAllValues().stream().map(DicType::getKeyid).toList();
        assertEquals(List.of("3"), keys);
        assertEquals(keys.size(), keys.stream().distinct().count(), "不得插入重复 key");
        assertTrue(keys.stream().noneMatch(k -> k.equals("0") || k.equals("4")),
                "0 正常/4 其他是代码内置键，不得入库");
    }
}
