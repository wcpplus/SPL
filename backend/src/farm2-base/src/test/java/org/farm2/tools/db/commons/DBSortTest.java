package org.farm2.tools.db.commons;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * DBSort.getSql 单测：多字段时每个字段都必须带各自的方向
 * （旧实现只在末位字段后拼方向，多字段时前面的字段静默退化为 ASC）。
 */
class DBSortTest {

    @Test
    void 空列表不产出ORDERBY() {
        assertEquals("", DBSort.getSql(List.of()));
    }

    @Test
    void 单字段带方向() {
        assertEquals(" ORDER BY A.CTIME DESC",
                DBSort.getSql(List.of(new DBSort("A.CTIME", DBSort.SORT_TYPE.DESC))));
    }

    @Test
    void 多字段各自带方向() {
        String sql = DBSort.getSql(List.of(
                new DBSort("A.CTIME", DBSort.SORT_TYPE.DESC),
                new DBSort("A.LOGINNAME", DBSort.SORT_TYPE.DESC)));
        assertEquals(" ORDER BY A.CTIME DESC,A.LOGINNAME DESC", sql);
    }

    @Test
    void 多字段混合方向不退化() {
        String sql = DBSort.getSql(List.of(
                new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC),
                new DBSort("CTIME", DBSort.SORT_TYPE.DESC)));
        assertEquals(" ORDER BY SORTCODE ASC,CTIME DESC", sql);
    }
}
