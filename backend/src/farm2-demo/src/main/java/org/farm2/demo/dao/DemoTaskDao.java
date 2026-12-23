package org.farm2.demo.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.demo.domain.DemoTask;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 演示任务（单表维护规范验证样例）
 *
 * @author farm2-demo
 */
@Repository
public class DemoTaskDao extends SuperDao {
    @Autowired
    private DemoTaskMapper demoTaskMapper;
    private static String TABLE_NAME = "SPL_DEMO_TASK";
    private static String PRIMARY_KEY = "ID";

    public DemoTask findById(String id) {
        return demoTaskMapper.findById(TABLE_NAME, id);
    }

    public void insert(DemoTask demoTask) {
        insert(demoTaskMapper, demoTask, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(DemoTask demoTask) {
        update(demoTaskMapper, demoTask, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        demoTaskMapper.deleteById(TABLE_NAME, id);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(demoTaskMapper, query, generateSelectFields(DemoTask.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(demoTaskMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
