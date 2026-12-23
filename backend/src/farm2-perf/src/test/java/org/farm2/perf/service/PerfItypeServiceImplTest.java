package org.farm2.perf.service;

import org.farm2.perf.dao.PerfItypeDao;
import org.farm2.perf.domain.PerfItype;
import org.farm2.perf.service.impl.PerfItypeServiceImpl;
import org.farm2.perf.utils.PerfItypeConstants;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfItypeServiceImpl 规则分支测试（Mockito，无需 DB）：
 * 名称/父级校验、删除双保护（子分类/指标引用）、移动防环与落位、编辑白名单（parentid 不可改）、autoSort。
 * （新建成功路径走 FarmUserContextLoader 登录上下文，不在单测覆盖，由手工走查验证）
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfItypeServiceImplTest {

    @Mock
    private PerfItypeDao perfItypeDao;

    @InjectMocks
    private PerfItypeServiceImpl service;

    private PerfItype node(String id, String name, Integer sortcode) {
        PerfItype t = new PerfItype();
        t.setId(id);
        t.setName(name);
        t.setState("1");
        t.setParentid("NONE");
        t.setTreecode(id);
        t.setSortcode(sortcode);
        return t;
    }

    @Test
    void insertRejectsBlankName() {
        PerfItype entity = node(null, "  ", null);
        assertThrows(RuntimeException.class, () -> service.insertPerfItype(entity));
        verify(perfItypeDao, never()).insert(any());
    }

    @Test
    void insertRejectsMissingParent() {
        PerfItype entity = node(null, "新分类", null);
        entity.setParentid("nope");
        when(perfItypeDao.findById("nope")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.insertPerfItype(entity));
        verify(perfItypeDao, never()).insert(any());
    }

    @Test
    void deleteRejectsWhenHasChildren() {
        when(perfItypeDao.findById("t1")).thenReturn(node("t1", "有子分类", 1));
        when(perfItypeDao.countChildren("t1")).thenReturn(1);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.delPerfItype("t1"));
        assertTrue(ex.getMessage().contains("请先删除子分类"));
        verify(perfItypeDao, never()).deleteById(any());
    }

    @Test
    void deleteRejectsWhenReferencedByIndicatorWithCount() {
        when(perfItypeDao.findById("t1")).thenReturn(node("t1", "被引用", 1));
        when(perfItypeDao.countChildren("t1")).thenReturn(0);
        when(perfItypeDao.countIndicatorRefs("t1")).thenReturn(3);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.delPerfItype("t1"));
        assertTrue(ex.getMessage().contains("3"), "拒绝提示应带出指标数，实际:" + ex.getMessage());
        verify(perfItypeDao, never()).deleteById(any());
    }

    @Test
    void deleteSucceedsWhenLeafAndNoRefs() {
        when(perfItypeDao.findById("t1")).thenReturn(node("t1", "可删", 1));
        when(perfItypeDao.countChildren("t1")).thenReturn(0);
        when(perfItypeDao.countIndicatorRefs("t1")).thenReturn(0);
        service.delPerfItype("t1");
        verify(perfItypeDao).deleteById("t1");
    }

    @Test
    void moveRejectsMovingIntoOwnDescendant() {
        PerfItype src = node("aaa", "源", 1);
        PerfItype target = node("aaabbb", "源之孙", 1);
        target.setParentid("aaa");
        target.setTreecode("aaaxxxbbb");//包含源 treecode "aaa"
        when(perfItypeDao.findById("aaa")).thenReturn(src);
        when(perfItypeDao.findById("aaaxxxbbb")).thenReturn(target);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.moveTreeNode(List.of("aaa"), "aaaxxxbbb"));
        assertTrue(ex.getMessage().contains("子节点"));
        verify(perfItypeDao, never()).update(any());
    }

    @Test
    void moveToRootAppendsAtEndAndRebuildsTreecode() {
        PerfItype src = node("aaa", "源", 2);
        src.setParentid("oldp");
        when(perfItypeDao.findById("aaa")).thenReturn(src);
        when(perfItypeDao.findByParentid("NONE")).thenReturn(List.of(node("r1", "根1", 5)));
        //findSubNodes 走 TREECODE 前缀 LIKE，结果含节点自身——蓝本据此在移动后重建自身 TREECODE
        //（DAO 实际返回可变 ArrayList，service 会按 treecode 长度排序，这里照生产口径用 ArrayList）
        when(perfItypeDao.findSubNodes("aaa")).thenReturn(new java.util.ArrayList<>(List.of(src)));
        service.moveTreeNode(List.of("aaa"), "NONE");
        assertEquals("NONE", src.getParentid());
        assertEquals(6, src.getSortcode(), "应落目标层 max(5)+1=6");
        assertEquals("aaa", src.getTreecode(), "移到根后自身 TREECODE 重建为自身ID");
        //第一次=移动主体（parentid+sortcode），第二次=initTreeCode 重建自身
        verify(perfItypeDao, org.mockito.Mockito.times(2)).update(src);
    }

    @Test
    void editKeepsParentidButAllowsNameAndNote() {
        PerfItype exist = node("t1", "旧名", 1);
        exist.setParentid("p1");
        when(perfItypeDao.findById("t1")).thenReturn(exist);
        PerfItype submitted = node("t1", "新名", null);
        submitted.setParentid("evil");//白名单外，必须被忽略
        submitted.setNote("备注x");
        service.editPerfItype(submitted);
        assertEquals("新名", exist.getName());
        assertEquals("备注x", exist.getNote());
        assertEquals("p1", exist.getParentid());
        verify(perfItypeDao).update(exist);
    }

    @Test
    void editWithNullNoteClearsViaDedicatedUpdate() {
        PerfItype exist = node("t1", "名", 1);
        exist.setNote("旧备注");
        when(perfItypeDao.findById("t1")).thenReturn(exist);
        PerfItype submitted = node("t1", "名", null);
        submitted.setNote(null);//API 直调省略 note 字段
        service.editPerfItype(submitted);
        //通用 update 跳过 null，须走专用 SET NULL 语句
        verify(perfItypeDao).clearNote("t1");
    }

    @Test
    void autoSortNumbersFromFirstNodeSortcode() {
        PerfItype a = node("a", "甲", 3);
        PerfItype b = node("b", "乙", 9);
        when(perfItypeDao.findById("a")).thenReturn(a);
        when(perfItypeDao.findById("b")).thenReturn(b);
        service.autoSort(List.of("a", "b"));
        assertEquals(3, a.getSortcode());
        assertEquals(4, b.getSortcode());
    }

    /*------------ 树查询：「未分类」虚拟节点 ------------*/

    private DataQuery queryWithParentid(String parentid) {
        return DataQuery.getInstance().addRule(new DBRule("PARENTID", parentid, "="));
    }

    @Test
    void treeRootLevelIncludesUncategorizedFirst() {
        when(perfItypeDao.countUncategorizedIndicators()).thenReturn(3);
        when(perfItypeDao.countIndicatorRefGroup()).thenReturn(Map.of("r1", 2));
        when(perfItypeDao.findByParentid("NONE")).thenReturn(List.of(node("r1", "根分类1", 1)));
        when(perfItypeDao.countChildren("r1")).thenReturn(0);

        DataResult result = service.getTreeData(queryWithParentid("NONE"));
        List<Map<String, Object>> rows = result.getData();
        assertEquals(2, rows.size());
        //首位固定「未分类」虚拟节点：叶子、徽标=未分类计数
        assertEquals(PerfItypeConstants.UNCATEGORIZED_ID, rows.get(0).get("ID"));
        assertEquals("未分类", rows.get(0).get("NAME"));
        assertEquals(true, rows.get(0).get("isLeaf"));
        assertEquals(3, rows.get(0).get("INDICATORCOUNT"));
        //真实分类不受影响
        assertEquals("r1", rows.get(1).get("ID"));
        assertEquals(2, rows.get(1).get("INDICATORCOUNT"));
    }

    @Test
    void treeNonRootLevelExcludesUncategorized() {
        when(perfItypeDao.countIndicatorRefGroup()).thenReturn(Map.of());
        when(perfItypeDao.findByParentid("t1")).thenReturn(List.of(node("c1", "子分类", 1)));
        when(perfItypeDao.countChildren("c1")).thenReturn(0);

        DataResult result = service.getTreeData(queryWithParentid("t1"));
        List<Map<String, Object>> rows = result.getData();
        assertEquals(1, rows.size());
        assertEquals("c1", rows.get(0).get("ID"));
        //非根层不出现虚拟节点，也不触发未分类计数查询
        verify(perfItypeDao, never()).countUncategorizedIndicators();
    }

    @Test
    void treeWithoutParentidReturnsSingleVirtualRoot() {
        when(perfItypeDao.countChildren("NONE")).thenReturn(1);
        when(perfItypeDao.countAllIndicators()).thenReturn(19);

        DataResult result = service.getTreeData(DataQuery.getInstance());
        List<Map<String, Object>> rows = result.getData();
        assertEquals(1, rows.size());
        assertEquals("NONE", rows.get(0).get("ID"));
        assertEquals(19, rows.get(0).get("INDICATORCOUNT"));
        verify(perfItypeDao, never()).countUncategorizedIndicators();
    }
}
