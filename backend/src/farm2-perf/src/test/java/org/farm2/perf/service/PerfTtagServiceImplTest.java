package org.farm2.perf.service;

import org.farm2.perf.dao.PerfTtagDao;
import org.farm2.perf.domain.PerfTtag;
import org.farm2.perf.service.impl.PerfTtagServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfTtagServiceImpl 规则分支测试（Mockito，无需 DB）：
 * tagkey 格式/占用/不可改、色板校验、删除引用保护、删除后收编断号、按 ids 重排。
 * （成功插入路径走 FarmUserContextLoader 登录上下文，不在单测覆盖，由手工走查验证）
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfTtagServiceImplTest {

    @Mock
    private PerfTtagDao perfTtagDao;

    @InjectMocks
    private PerfTtagServiceImpl service;

    private PerfTtag tag(String id, String tagkey, Integer sortcode) {
        PerfTtag t = new PerfTtag();
        t.setId(id);
        t.setTagkey(tagkey);
        t.setName("标签" + tagkey);
        t.setState("1");
        t.setSortcode(sortcode);
        return t;
    }

    @Test
    void insertRejectsInvalidTagkey() {
        PerfTtag entity = tag(null, "1bad", null);
        assertThrows(RuntimeException.class, () -> service.insertPerfTtagEntity(entity));
        verify(perfTtagDao, never()).insert(any());
    }

    @Test
    void insertRejectsDuplicatedTagkey() {
        when(perfTtagDao.findByTagkey("sales")).thenReturn(tag("id1", "sales", 1));
        PerfTtag entity = tag(null, "sales", null);
        assertThrows(RuntimeException.class, () -> service.insertPerfTtagEntity(entity));
        verify(perfTtagDao, never()).insert(any());
    }

    @Test
    void insertRejectsInvalidColor() {
        when(perfTtagDao.findByTagkey("sales")).thenReturn(null);
        PerfTtag entity = tag(null, "sales", null);
        //RED 已是合法色板值（红橙黄入板拍板），非法值用 BLACK 验证
        entity.setColor("BLACK");
        assertThrows(RuntimeException.class, () -> service.insertPerfTtagEntity(entity));
        verify(perfTtagDao, never()).insert(any());
    }

    @Test
    void editRejectsTagkeyChange() {
        when(perfTtagDao.findById("id1")).thenReturn(tag("id1", "sales", 1));
        PerfTtag entity = tag("id1", "sales_new", 1);
        assertThrows(RuntimeException.class, () -> service.editPerfTtagEntity(entity));
        verify(perfTtagDao, never()).update(any());
    }

    @Test
    void editRejectsNotFound() {
        when(perfTtagDao.findById("none")).thenReturn(null);
        PerfTtag entity = tag("none", "sales", 1);
        assertThrows(RuntimeException.class, () -> service.editPerfTtagEntity(entity));
        verify(perfTtagDao, never()).update(any());
    }

    @Test
    void editClearsColorViaDedicatedStatement() {
        //库值 BLUE → 新值 null（前端"无"选项）：通用 update 跳过 null，须补 clearColor 专用语句
        PerfTtag db = tag("id1", "sales", 1);
        db.setColor("BLUE");
        db.setNote("备注");
        when(perfTtagDao.findById("id1")).thenReturn(db);
        PerfTtag entity = tag("id1", "sales", 1);
        entity.setColor(null);
        entity.setNote(null);
        service.editPerfTtagEntity(entity);
        verify(perfTtagDao).clearColor("id1");
        verify(perfTtagDao).clearNote("id1");
    }

    @Test
    void editKeepsStateWhenNotProvided() {
        //局部更新不传 state：保留库值（防静默启用禁用标签），仅 insert 缺省=启用
        PerfTtag db = tag("id1", "sales", 1);
        db.setState("0");
        when(perfTtagDao.findById("id1")).thenReturn(db);
        PerfTtag entity = tag("id1", "sales", 1);
        entity.setState(null);
        PerfTtag saved = service.editPerfTtagEntity(entity);
        assertEquals("0", saved.getState());
    }

    @Test
    void deleteRejectsWhenReferenced() {
        when(perfTtagDao.findById("id1")).thenReturn(tag("id1", "sales", 1));
        when(perfTtagDao.countTargetRefs("sales")).thenReturn(3);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.delPerfTtag("id1"));
        assertEquals("标签已被 3 个目标引用，请先解除引用后再删除:标签sales", ex.getMessage());
        verify(perfTtagDao, never()).deleteById(any());
    }

    @Test
    void deleteRenumbersSiblings() {
        when(perfTtagDao.findById("id1")).thenReturn(tag("id1", "sales", 1));
        when(perfTtagDao.countTargetRefs("sales")).thenReturn(0);
        PerfTtag b = tag("id2", "biz", 2);
        PerfTtag c = tag("id3", "cool", 3);
        //renumber 内部会 sort 列表，生产为 MyBatis ArrayList（可变），测试同样给可变副本
        when(perfTtagDao.findAll()).thenReturn(new java.util.ArrayList<>(List.of(b, c)));
        service.delPerfTtag("id1");
        verify(perfTtagDao).deleteById("id1");
        //收编断号：b/c 重排为 1/2
        assertEquals(1, b.getSortcode());
        assertEquals(2, c.getSortcode());
    }

    @Test
    void sortByGivenIdsThenRest() {
        PerfTtag a = tag("id1", "aa", 1);
        PerfTtag b = tag("id2", "bb", 2);
        PerfTtag c = tag("id3", "cc", 3);
        when(perfTtagDao.findAll()).thenReturn(List.of(a, b, c));
        service.sortPerfTtags(List.of("id3", "id1"));
        //传入 ids 在前：c=1、a=2；未传入的 b 保持相对顺序排尾：b=3
        assertEquals(1, c.getSortcode());
        assertEquals(2, a.getSortcode());
        assertEquals(3, b.getSortcode());
        verify(perfTtagDao, times(3)).update(any());
    }
}
