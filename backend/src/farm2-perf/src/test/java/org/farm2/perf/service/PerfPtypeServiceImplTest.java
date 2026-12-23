package org.farm2.perf.service;

import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.service.impl.PerfPtypeServiceImpl;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfPtypeServiceImpl 规则分支测试（Mockito，无需 DB）：删除双保护（子分类/项目）、
 * 移动防环、编辑白名单、祖先链路径。蓝本=PerfItypeServiceImplTest。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfPtypeServiceImplTest {

    @Mock
    private PerfPtypeDao perfPtypeDao;

    @InjectMocks
    private PerfPtypeServiceImpl service;

    private PerfPtype node(String id, String name, Integer sortcode) {
        PerfPtype t = new PerfPtype();
        t.setId(id);
        t.setName(name);
        t.setState("1");
        t.setParentid("NONE");
        t.setTreecode(id);
        t.setSortcode(sortcode);
        return t;
    }

    @Test
    void deleteRejectsWhenHasChildren() {
        when(perfPtypeDao.findById("t1")).thenReturn(node("t1", "有子", 1));
        when(perfPtypeDao.countChildren("t1")).thenReturn(1);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.delPerfPtype("t1"));
        assertTrue(ex.getMessage().contains("请先删除子分类"));
        verify(perfPtypeDao, never()).deleteById(any());
    }

    @Test
    void deleteRejectsWhenProjectsExistWithCount() {
        when(perfPtypeDao.findById("t1")).thenReturn(node("t1", "有项目", 1));
        when(perfPtypeDao.countChildren("t1")).thenReturn(0);
        when(perfPtypeDao.countProjects("t1")).thenReturn(2);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.delPerfPtype("t1"));
        assertTrue(ex.getMessage().contains("2"), "拒绝提示应带出项目数，实际:" + ex.getMessage());
        verify(perfPtypeDao, never()).deleteById(any());
    }

    @Test
    void deleteSucceedsWhenLeafAndEmpty() {
        when(perfPtypeDao.findById("t1")).thenReturn(node("t1", "可删", 1));
        when(perfPtypeDao.countChildren("t1")).thenReturn(0);
        when(perfPtypeDao.countProjects("t1")).thenReturn(0);
        service.delPerfPtype("t1");
        verify(perfPtypeDao).deleteById("t1");
    }

    @Test
    void moveRejectsMovingIntoOwnDescendant() {
        PerfPtype src = node("a".repeat(32), "源", 1);
        PerfPtype grand = node("c".repeat(32), "孙", 1);
        grand.setParentid("b".repeat(32));
        grand.setTreecode("a".repeat(32) + "b".repeat(32) + "c".repeat(32));
        when(perfPtypeDao.findById(src.getId())).thenReturn(src);
        when(perfPtypeDao.findById(grand.getId())).thenReturn(grand);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.moveTreeNode(List.of(src.getId()), grand.getId()));
        assertTrue(ex.getMessage().contains("子节点"));
        verify(perfPtypeDao, never()).update(any());
    }

    @Test
    void editKeepsParentidButAllowsName() {
        PerfPtype exist = node("t1", "旧名", 1);
        exist.setParentid("p1");
        when(perfPtypeDao.findById("t1")).thenReturn(exist);
        PerfPtype submitted = node("t1", "新名", null);
        submitted.setParentid("evil");
        service.editPerfPtype(submitted);
        assertEquals("新名", exist.getName());
        assertEquals("p1", exist.getParentid());
        verify(perfPtypeDao).update(exist);
    }

    @Test
    void getPathReturnsAncestorsShallowFirst() {
        String idA = "a".repeat(32);
        String idB = "b".repeat(32);
        PerfPtype self = node(idB, "子", 1);
        self.setParentid(idA);
        self.setTreecode(idA + idB);
        PerfPtype parent = node(idA, "父", 1);
        when(perfPtypeDao.findById(idB)).thenReturn(self);
        //queryData 为 SuperDao 具体方法；mock 下直接桩回 DataResult 行（大写列 Map，顺序故意倒置）
        List<java.util.Map<String, Object>> rows = new ArrayList<>();
        rows.add(java.util.Map.of("ID", idB, "TREECODE", idA + idB, "PARENTID", idA));
        rows.add(java.util.Map.of("ID", idA, "TREECODE", idA, "PARENTID", "NONE"));
        when(perfPtypeDao.queryData(any())).thenReturn(new DataResult(rows, 2));
        List<PerfPtype> path = service.getPath(idB);
        assertEquals(2, path.size());
        assertEquals(idA, path.get(0).getId());
        assertEquals(idB, path.get(1).getId());
    }
}
