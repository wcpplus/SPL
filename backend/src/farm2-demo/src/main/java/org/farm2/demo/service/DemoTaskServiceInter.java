package org.farm2.demo.service;

import org.farm2.demo.domain.DemoTask;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 演示任务（单表维护规范验证样例）
 *
 * @author farm2-demo
 */
public interface DemoTaskServiceInter {

    public DemoTask insertDemoTaskEntity(DemoTask demoTask);

    public DemoTask editDemoTaskEntity(DemoTask demoTask);

    public void delDemoTask(String id);

    public DemoTask getDemoTaskById(String id);

    public List<DemoTask> getDemoTasks(DataQuery query);

    public DataResult searchDemoTask(DataQuery query);

    public int getDemoTaskNum(DataQuery query);

    public int getNum(DataQuery query);
}
