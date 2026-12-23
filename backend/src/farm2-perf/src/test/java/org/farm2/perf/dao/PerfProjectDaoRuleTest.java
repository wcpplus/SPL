package org.farm2.perf.dao;

import org.farm2.tools.db.commons.SqlRule;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R48 回归：分类 IN 过滤必须走参数化 SqlRule——DBRule 比较符白名单
 * （FarmSqls.wipeVirus_compara）不含 IN，真机曾抛"非法比较操作符"。
 *
 * @author farm2-perf
 */
class PerfProjectDaoRuleTest {

    @Test
    void categoryInRuleIsParameterizedSqlRule() {
        SqlRule rule = PerfProjectDao.categoryInRule(List.of("c1", "c2"));
        //框架把 ? 转成 V0/V1 命名占位符，实参在 getSafeValues
        String sql = rule.getSafeSql("?");
        assertTrue(sql.contains("A.CATEGORYID IN (V0,V1)"), sql);
        Map<String, Object> values = rule.getSafeValues();
        assertEquals("c1", values.get("V0"));
        assertEquals("c2", values.get("V1"));
    }

    @Test
    void emptyCategorySetRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> PerfProjectDao.categoryInRule(List.of()));
    }
}
