package org.farm2.flow.service.impl;

import org.farm2.flow.dao.FlowBiztypeDao;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.domain.FlowBiztype;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowBiztypeServiceImpl：CRUD 约束（TYPEKEY 锁定/种子禁删/引用禁删）+
 * normalize 口径（含禁用放行、按表排序号排列）+ 启动自愈补种。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class FlowBiztypeServiceImplTest {

    @Mock
    private FlowBiztypeDao flowBiztypeDao;
    @Mock
    private FlowDefineDao flowDefineDao;
    @InjectMocks
    private FlowBiztypeServiceImpl service;

    /** 与服务内 CACHE_KEY 同口径（整表缓存跨用例共享，每个用例前清，防缓存串数据） */
    private static final String CACHE_KEY = FarmCaches.getKey("FLOW_BIZTYPE", "ALL");

    @BeforeEach
    void clearCache() {
        FarmCaches.getInstance().removeCacheData(CACHE_KEY, FarmCacheKeys.FLOW_BIZTYPE);
    }

    private FlowBiztype row(String id, String typekey, String issys, String state, Integer sortcode) {
        FlowBiztype t = new FlowBiztype();
        t.setId(id);
        t.setTypekey(typekey);
        t.setName(typekey + "-name");
        t.setIssys(issys);
        t.setState(state);
        t.setPlevel("NORMAL");
        t.setSortcode(sortcode);
        return t;
    }

    //---------------- 新增 ----------------

    @Test
    void insertRejectsInvalidTypekey() {
        FlowBiztype t = row(null, "Onboard", "0", "1", 0);
        assertThrows(RuntimeException.class, () -> service.insert(t));
        FlowBiztype t2 = row(null, "a,b", "0", "1", 0);
        assertThrows(RuntimeException.class, () -> service.insert(t2));
        verify(flowBiztypeDao, never()).insert(any());
    }

    @Test
    void insertRejectsDuplicateTypekey() {
        when(flowBiztypeDao.findByTypekey("onboard")).thenReturn(row("x", "onboard", "1", "1", 1));
        FlowBiztype t = row(null, "onboard", "0", "1", 0);
        assertThrows(RuntimeException.class, () -> service.insert(t));
        verify(flowBiztypeDao, never()).insert(any());
    }

    @Test
    void insertForcesIssysZeroAndAppendsSort() {
        //模拟 SuperDao 主键生成（mock 不会真赋 ID，doSort 需要目标在 siblings 中且 ID 非空）
        doAnswer(inv -> {
            FlowBiztype b = inv.getArgument(0);
            b.setId("newid");
            return null;
        }).when(flowBiztypeDao).insert(any());
        FlowBiztype existing = row("e1", "onboard", "1", "1", 1);
        FlowBiztype t = row(null, "transfer", "1", null, null);
        when(flowBiztypeDao.findAll()).thenAnswer(inv -> new ArrayList<>(List.of(existing, t)));

        FlowBiztype saved = service.insert(t);

        assertEquals("0", saved.getIssys());
        assertEquals("1", saved.getState());
        assertEquals(2, saved.getSortcode());
    }

    //---------------- 修改 ----------------

    @Test
    void updateRejectsTypekeyChange() {
        when(flowBiztypeDao.findById("e1")).thenReturn(row("e1", "onboard", "1", "1", 1));
        FlowBiztype t = row("e1", "onboard2", "1", "1", 1);
        assertThrows(RuntimeException.class, () -> service.update(t));
        verify(flowBiztypeDao, never()).update(any());
    }

    @Test
    void updateAppliesWhitelistAndRejectsBadPlevel() {
        FlowBiztype existing = row("e1", "onboard", "1", "1", 1);
        when(flowBiztypeDao.findById("e1")).thenReturn(existing);
        FlowBiztype t = row("e1", "onboard", "0", "0", 1);
        t.setName("入职办理");
        t.setPlevel("SUPER");
        assertThrows(RuntimeException.class, () -> service.update(t));

        t.setPlevel("URGENT");
        FlowBiztype saved = service.update(t);
        //白名单生效：名称/级别/状态可改；issys 不被入参覆盖（库值 1 保留）
        assertEquals("入职办理", saved.getName());
        assertEquals("URGENT", saved.getPlevel());
        assertEquals("0", saved.getState());
        assertEquals("1", saved.getIssys());
    }

    //---------------- 删除 ----------------

    @Test
    void deleteRejectsSysRow() {
        when(flowBiztypeDao.findById("e1")).thenReturn(row("e1", "onboard", "1", "1", 1));
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.delete("e1"));
        assertTrue(e.getMessage().contains("系统保留"));
        verify(flowBiztypeDao, never()).deleteById(any());
    }

    @Test
    void deleteRejectsReferenced() {
        when(flowBiztypeDao.findById("e2")).thenReturn(row("e2", "transfer", "0", "1", 4));
        when(flowDefineDao.countByPortaltypeKey("transfer")).thenReturn(3);
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.delete("e2"));
        assertTrue(e.getMessage().contains("3 个流程引用"));
        verify(flowBiztypeDao, never()).deleteById(any());
    }

    @Test
    void deleteOkRenumbers() {
        when(flowBiztypeDao.findById("e2")).thenReturn(row("e2", "transfer", "0", "1", 2));
        when(flowDefineDao.countByPortaltypeKey("transfer")).thenReturn(0);
        when(flowBiztypeDao.findAll()).thenReturn(new ArrayList<>());

        service.delete("e2");

        verify(flowBiztypeDao).deleteById("e2");
    }

    //---------------- normalize / key 集合 ----------------

    private void stubAll(List<FlowBiztype> rows) {
        when(flowBiztypeDao.findAll()).thenReturn(rows);
    }

    @Test
    void normalizeBlankReturnsNull() {
        assertNull(service.normalizePortalTypes(null));
        assertNull(service.normalizePortalTypes("  "));
        assertNull(service.normalizePortalTypes(" , ,"));
    }

    @Test
    void normalizeDedupesAndOrdersBySortcode() {
        stubAll(List.of(row("e1", "onboard", "1", "1", 1),
                row("e2", "regular", "1", "1", 2),
                row("e3", "leave", "1", "1", 3)));
        //乱序+重复+空白 → 按表排序号重排、去重
        assertEquals("onboard,regular,leave",
                service.normalizePortalTypes(" leave, onboard,regular, onboard ,regular"));
    }

    @Test
    void normalizeAcceptsDisabledButRejectsUnknown() {
        stubAll(List.of(row("e1", "onboard", "1", "0", 1)));
        //禁用 key 放行（存量标签不因禁用报错）
        assertEquals("onboard", service.normalizePortalTypes("onboard"));
        //不存在的 key 拒绝
        assertThrows(RuntimeException.class, () -> service.normalizePortalTypes("onboard,foo"));
    }

    @Test
    void keySetsSplitByState() {
        stubAll(List.of(row("e1", "onboard", "1", "1", 1),
                row("e2", "transfer", "0", "0", 2)));
        assertEquals(Set.of("onboard", "transfer"), service.allKeys());
        assertEquals(Set.of("onboard"), service.enabledKeys());
    }

    //---------------- 启动自愈 ----------------

    @Test
    void seedSkippedWhenTableNotEmpty() {
        when(flowBiztypeDao.countAll()).thenReturn(2);
        service.seedIfEmpty();
        verify(flowBiztypeDao, never()).insert(any());
    }

    @Test
    void seedInsertsThreeSysRowsWhenEmpty() {
        when(flowBiztypeDao.countAll()).thenReturn(0);
        List<FlowBiztype> inserted = new ArrayList<>();
        doAnswer(inv -> {
            inserted.add(inv.getArgument(0));
            return null;
        }).when(flowBiztypeDao).insert(any());

        service.seedIfEmpty();

        assertEquals(3, inserted.size());
        assertEquals("onboard", inserted.get(0).getTypekey());
        assertEquals("regular", inserted.get(1).getTypekey());
        assertEquals("leave", inserted.get(2).getTypekey());
        for (FlowBiztype row : inserted) {
            assertEquals("1", row.getIssys());
            assertEquals("1", row.getState());
            //启动期无登录用户：审计字段手工置 SYS（列 NOT NULL）
            assertEquals("SYS", row.getCuserkey());
        }
    }
}
