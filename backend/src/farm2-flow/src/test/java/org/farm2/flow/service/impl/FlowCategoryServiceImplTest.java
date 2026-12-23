package org.farm2.flow.service.impl;

import org.farm2.flow.dao.FlowCategoryDao;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.domain.FlowCategory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * 流程分类移动/排序单测：移入子孙（含自身）拒绝、移动后子孙 TREECODE 逐层重建、
 * doSort 插入指定位置后同级 SORTCODE 连续重排、越界位置夹首末、参数校验。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class FlowCategoryServiceImplTest {

    @Mock
    private FlowCategoryDao flowCategoryDao;
    @Mock
    private FlowDefineDao flowDefineDao;

    @InjectMocks
    private FlowCategoryServiceImpl service;

    /** 内存表：findById 统一桩返回可变实体，update 直接改对象即生效 */
    private final Map<String, FlowCategory> table = new HashMap<>();

    private FlowCategory node(String id, String parentid, String treecode, int sortcode) {
        FlowCategory n = new FlowCategory();
        n.setId(id);
        n.setParentid(parentid);
        n.setTreecode(treecode);
        n.setSortcode(sortcode);
        n.setState("1");
        n.setName(id);
        table.put(id, n);
        return n;
    }

    @BeforeEach
    void setUp() {
        lenient().when(flowCategoryDao.findById(anyString())).thenAnswer(inv -> table.get(inv.getArgument(0)));
    }

    //---------------- moveTreeNode ----------------

    @Test
    void moveRejectsTargetInsideOwnSubtree() {
        node("A", "NONE", "A", 1);
        node("B", "A", "AB", 1);// B 是 A 的子节点
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.moveTreeNode(List.of("A"), "B"));
        assertEquals("不能够移动到其子节点下!", ex.getMessage());
    }

    @Test
    void moveRejectsTargetIsSelf() {
        node("A", "NONE", "A", 1);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.moveTreeNode(List.of("A"), "A"));
        assertEquals("不能够移动到其子节点下!", ex.getMessage());
    }

    @Test
    void moveAppendsToTargetLayerEnd() {
        //落目标层末位：同级 max+1（存量撞号也照常取 max），杜绝跨父移动后撞号顺序不确定
        node("A", "NONE", "A", 1);
        node("T", "NONE", "T", 2);
        node("B", "T", "TB", 3);
        node("C", "T", "TC", 1);
        when(flowCategoryDao.findByParentid("T")).thenAnswer(inv -> table.values().stream()
                .filter(n -> "T".equals(n.getParentid()) && "1".equals(n.getState()))
                .toList());
        when(flowCategoryDao.findSubNodes("A")).thenReturn(new ArrayList<>(List.of(table.get("A"))));

        service.moveTreeNode(List.of("A"), "T");

        assertEquals(4, table.get("A").getSortcode());
    }

    @Test
    void moveRejectsMissingSourceOrTarget() {
        node("A", "NONE", "A", 1);
        assertThrows(RuntimeException.class, () -> service.moveTreeNode(List.of("X"), "A"));
        assertThrows(RuntimeException.class, () -> service.moveTreeNode(List.of("A"), "X"));
    }

    @Test
    void moveRejectsBlankParams() {
        //空参必须走业务校验异常（与 doSort 防御对齐），不得 NPE
        assertThrows(RuntimeException.class, () -> service.moveTreeNode(null, "A"));
        assertThrows(RuntimeException.class, () -> service.moveTreeNode(List.of(), "A"));
        assertThrows(RuntimeException.class, () -> service.moveTreeNode(List.of("A"), null));
        assertThrows(RuntimeException.class, () -> service.moveTreeNode(List.of("A"), " "));
    }

    @Test
    void moveRebuildsSubtreeTreecodes() {
        // A(顶级，treecode=A) 下挂 B(treecode=AB)；把 A 移到顶级分类 T 下
        FlowCategory a = node("A", "NONE", "A", 1);
        FlowCategory b = node("B", "A", "AB", 1);
        node("T", "NONE", "T", 1);
        when(flowCategoryDao.findSubNodes("A")).thenReturn(new ArrayList<>(List.of(a, b)));

        service.moveTreeNode(List.of("A"), "T");

        assertEquals("T", a.getParentid());
        assertEquals("TA", a.getTreecode());// 自身重建：新父TREECODE+自身ID
        assertEquals("TAB", b.getTreecode());// 子孙随父链重建
    }

    @Test
    void moveRebuildsThreeLevelSubtree() {
        // A→B→C 三层链（treecode 分别为 A/AB/ABC），把 A 移到顶级分类 T 下
        FlowCategory a = node("A", "NONE", "A", 1);
        FlowCategory b = node("B", "A", "AB", 1);
        FlowCategory c = node("C", "B", "ABC", 1);
        node("T", "NONE", "T", 1);
        when(flowCategoryDao.findSubNodes("A")).thenReturn(new ArrayList<>(List.of(c, a, b)));//乱序返回，验证按深度排序重建

        service.moveTreeNode(List.of("A"), "T");

        assertEquals("TA", a.getTreecode());
        assertEquals("TAB", b.getTreecode());
        assertEquals("TABC", c.getTreecode());// 最深层依赖父链已重建，顺序错了会拿到旧值
    }

    @Test
    void moveToTopLevel() {
        FlowCategory b = node("B", "A", "AB", 1);
        node("A", "NONE", "A", 1);
        when(flowCategoryDao.findSubNodes("B")).thenReturn(new ArrayList<>(List.of(b)));

        service.moveTreeNode(List.of("B"), "NONE");

        assertEquals("NONE", b.getParentid());
        assertEquals("B", b.getTreecode());// 顶级=自身ID
    }

    //---------------- doSort ----------------

    private List<FlowCategory> threeSiblings() {
        FlowCategory a = node("A", "P", "PA", 1);
        FlowCategory b = node("B", "P", "PB", 2);
        FlowCategory c = node("C", "P", "PC", 3);
        return new ArrayList<>(List.of(a, b, c));
    }

    @Test
    void doSortInsertsAtPosition() {
        List<FlowCategory> siblings = threeSiblings();
        when(flowCategoryDao.findByParentid("P")).thenReturn(siblings);

        service.doSort("C", "P", 1);// C 提到第一位

        assertEquals(1, table.get("C").getSortcode());
        assertEquals(2, table.get("A").getSortcode());
        assertEquals(3, table.get("B").getSortcode());
    }

    @Test
    void doSortClampsOverflowToEnd() {
        List<FlowCategory> siblings = threeSiblings();
        when(flowCategoryDao.findByParentid("P")).thenReturn(siblings);

        service.doSort("A", "P", 99);// 越界夹到末位

        assertEquals(1, table.get("B").getSortcode());
        assertEquals(2, table.get("C").getSortcode());
        assertEquals(3, table.get("A").getSortcode());
    }

    @Test
    void doSortRejectsNodeNotUnderParent() {
        List<FlowCategory> siblings = threeSiblings();
        when(flowCategoryDao.findByParentid("P")).thenReturn(siblings);
        assertThrows(RuntimeException.class, () -> service.doSort("X", "P", 1));
    }

    @Test
    void doSortRejectsBlankParas() {
        assertThrows(RuntimeException.class, () -> service.doSort(null, "P", 1));
        assertThrows(RuntimeException.class, () -> service.doSort("A", null, 1));
        assertThrows(RuntimeException.class, () -> service.doSort("A", "P", null));
    }
}
