package org.farm2.tools.db;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FarmSortUtils 位次制重排：插入位次/夹紧/null 兜底/连续重编号/异常分支。
 */
class FarmSortUtilsTest {

    /** 简易记录：update 回调只收集被持久化的 id 顺序 */
    private static class Row {
        final String id;
        Integer sortcode;

        Row(String id, Integer sortcode) {
            this.id = id;
            this.sortcode = sortcode;
        }

        String getId() {
            return id;
        }

        Integer getSortcode() {
            return sortcode;
        }

        void setSortcode(Integer s) {
            this.sortcode = s;
        }
    }

    private static List<String> runDoSort(List<Row> rows, String targetId, Integer sort) {
        List<String> updated = new ArrayList<>();
        FarmSortUtils.doSort(rows, targetId, sort, Row::getId, Row::getSortcode, Row::setSortcode,
                r -> updated.add(r.getId()));
        return updated;
    }

    @Test
    void doSortReturnsTargetFinalPosition() {
        //返回值=目标重排后的最终位次（HR 序列/职级/岗位需要回写实体）
        List<Row> rows = new ArrayList<>(List.of(new Row("a", 1), new Row("b", 2), new Row("c", 3)));
        int pos = FarmSortUtils.doSort(rows, "c", 1, Row::getId, Row::getSortcode, Row::setSortcode, r -> {
        });
        assertEquals(1, pos);
        int pos2 = FarmSortUtils.doSort(rows, "c", 99, Row::getId, Row::getSortcode, Row::setSortcode, r -> {
        });
        assertEquals(3, pos2);
    }

    @Test
    void renumberHealsGapsWithoutMoving() {
        //纯收编断号：顺序不动，只从 1 连续重编号
        List<Row> rows = new ArrayList<>(List.of(new Row("a", 3), new Row("b", 7), new Row("c", null)));
        FarmSortUtils.renumber(rows, Row::getSortcode, Row::setSortcode, r -> {
        });
        assertEquals(List.of("c", "a", "b"), rows.stream().map(Row::getId).toList());//null 按最前兜底
        assertEquals(List.of(1, 2, 3), rows.stream().map(Row::getSortcode).toList());
    }

    @Test
    void insertMiddleShiftsSiblingsAndRenumbers() {
        //a1 b2 c3，把 c 提到第 1 位 → c1 a2 b3
        List<Row> rows = new ArrayList<>(List.of(new Row("a", 1), new Row("b", 2), new Row("c", 3)));
        List<String> updated = runDoSort(rows, "c", 1);
        assertEquals(List.of("c", "a", "b"), updated);
        assertEquals(1, rows.get(0).getSortcode());
        assertEquals(2, rows.get(1).getSortcode());
        assertEquals(3, rows.get(2).getSortcode());
    }

    @Test
    void clampOutOfRangePositions() {
        //位次 0/负数夹到首位；超大位次夹到末位
        List<Row> rows = new ArrayList<>(List.of(new Row("a", 1), new Row("b", 2), new Row("c", 3)));
        runDoSort(rows, "c", 0);
        assertEquals(List.of("c", "a", "b"), rows.stream().map(Row::getId).toList());

        List<Row> rows2 = new ArrayList<>(List.of(new Row("a", 1), new Row("b", 2), new Row("c", 3)));
        runDoSort(rows2, "a", 99);
        assertEquals(List.of("b", "c", "a"), rows2.stream().map(Row::getId).toList());
        assertEquals(3, rows2.get(2).getSortcode());
    }

    @Test
    void nullSortcodeTreatedAsHeadAndHealed() {
        //历史 null/断号数据参与重排后被连续编号自愈
        List<Row> rows = new ArrayList<>(List.of(new Row("a", null), new Row("b", 5), new Row("c", null)));
        runDoSort(rows, "b", 1);
        assertEquals(List.of("b", "a", "c"), rows.stream().map(Row::getId).toList());
        assertEquals(List.of(1, 2, 3), rows.stream().map(Row::getSortcode).toList());
    }

    @Test
    void doSortToEndAppendsTarget() {
        List<Row> rows = new ArrayList<>(List.of(new Row("a", 1), new Row("b", 2)));
        FarmSortUtils.doSortToEnd(rows, "a", Row::getId, Row::getSortcode, Row::setSortcode, r -> {
        });
        assertEquals(List.of("b", "a"), rows.stream().map(Row::getId).toList());
        assertEquals(List.of(1, 2), rows.stream().map(Row::getSortcode).toList());
    }

    @Test
    void targetNotInGroupThrows() {
        List<Row> rows = new ArrayList<>(List.of(new Row("a", 1)));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> runDoSort(rows, "ghost", 1));
        assertTrue(ex.getMessage().contains("ghost"));
    }

    @Test
    void emptyGroupThrowsTargetNotFound() {
        //空组必然不含目标，与目标不存在同口径抛错（不放行假成功）
        assertThrows(RuntimeException.class, () -> runDoSort(new ArrayList<>(), "a", 1));
    }

    @Test
    void doSortToEndRejectsTargetNotInGroup() {
        List<Row> rows = new ArrayList<>(List.of(new Row("a", 1)));
        assertThrows(RuntimeException.class, () -> FarmSortUtils.doSortToEnd(rows, "ghost",
                Row::getId, Row::getSortcode, Row::setSortcode, r -> {
                }));
    }

    @Test
    void singleElementGroupRenumbersToOne() {
        List<Row> rows = new ArrayList<>(List.of(new Row("a", 7)));
        int pos = FarmSortUtils.doSort(rows, "a", 99, Row::getId, Row::getSortcode, Row::setSortcode, r -> {
        });
        assertEquals(1, pos);
        assertEquals(1, rows.get(0).getSortcode());
    }

    @Test
    void unchangedRowsSkipUpdate() {
        //b 已在第 2 位：重排后无行变化，零写库
        List<Row> rows = new ArrayList<>(List.of(new Row("a", 1), new Row("b", 2)));
        List<String> updated = new ArrayList<>();
        FarmSortUtils.doSort(rows, "b", 2, Row::getId, Row::getSortcode, Row::setSortcode,
                r -> updated.add(r.getId()));
        assertTrue(updated.isEmpty());
    }

    @Test
    void blankParamsThrow() {
        List<Row> rows = new ArrayList<>(List.of(new Row("a", 1)));
        assertThrows(RuntimeException.class, () -> runDoSort(rows, " ", 1));
        assertThrows(RuntimeException.class, () -> runDoSort(rows, "a", null));
    }
}
