package org.farm2.base.db;

import org.farm2.tools.bean.FarmBeanUtils;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P8-2 列名约定锁（审查 S1）：SuperDao 反射链路 FarmBeanUtils.copyProperties 只做 toUpperCase()
 * 不插下划线，Java 驼峰字段 receiverCount 生成的 SQL 列名必须是 RECEIVERCOUNT。
 * 若有人误把 DDL 列建成 RECEIVER_COUNT，本测试失败，拦截"事件日志查询整体 1054"级事故。
 */
class ReceiverCountColumnConventionTest {

    /** 模拟 EventLog 的同名字段（base 测试不反向依赖 farm2-auth） */
    static class SampleEntity {
        private String actiontype;
        private Integer receiverCount;

        Integer getReceiverCount() {
            return receiverCount;
        }

        void setReceiverCount(Integer receiverCount) {
            this.receiverCount = receiverCount;
        }

        String getActiontype() {
            return actiontype;
        }

        void setActiontype(String actiontype) {
            this.actiontype = actiontype;
        }
    }

    @Test
    void insertSql_usesNoUnderscoreReceiverCountColumn() {
        SampleEntity entity = new SampleEntity();
        entity.setActiontype("CONFIRM_ENTER");
        entity.setReceiverCount(12);

        Map<String, Object> values = FarmBeanUtils.copyProperties(entity, new LinkedHashMap<>());
        String sql = DataSQLBuilder.getInsertSql(values, "farm2_auth_eventlog");

        assertTrue(sql.contains("RECEIVERCOUNT"), "反射生成的列名必须是无下划线 RECEIVERCOUNT，实际 SQL：" + sql);
        assertFalse(sql.contains("RECEIVER_COUNT"), "严禁出现下划线列名 RECEIVER_COUNT，实际 SQL：" + sql);
        assertTrue(sql.contains("ACTIONTYPE"), "既有驼峰字段同样走无下划线约定");
    }

    @Test
    void nullReceiverCount_skippedByReflectionAndSqlStaysValid() {
        SampleEntity entity = new SampleEntity();
        entity.setActiontype("START");
        //receiverCount 为 null：FarmBeanUtils 跳过 null 键，无名单事件插入不带该列
        Map<String, Object> values = FarmBeanUtils.copyProperties(entity, new LinkedHashMap<>());
        String sql = DataSQLBuilder.getInsertSql(values, "farm2_auth_eventlog");

        assertFalse(sql.contains("RECEIVERCOUNT"), "null 名单不入 Map，SQL 不含人数列：" + sql);
        assertTrue(sql.contains("ACTIONTYPE"));
    }
}
