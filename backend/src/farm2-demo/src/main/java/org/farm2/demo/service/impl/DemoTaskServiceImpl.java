package org.farm2.demo.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.demo.dao.DemoTaskDao;
import org.farm2.demo.domain.DemoTask;
import org.farm2.demo.service.DemoTaskServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 演示任务（单表维护规范验证样例）
 *
 * @author farm2-demo
 */
@Service
@Slf4j
public class DemoTaskServiceImpl implements DemoTaskServiceInter {

    @Autowired
    private DemoTaskDao demoTaskDao;

    @Transactional
    @Override
    public DemoTask insertDemoTaskEntity(DemoTask demoTask) {
        // 审计字段自动填充，禁止手工赋值
        FarmDbFields.initInsertBean(demoTask, FarmUserContextLoader.getCurrentUser());
        // 主键由 SuperDao 生成 UUID hex
        demoTaskDao.insert(demoTask);
        return demoTask;
    }

    @Transactional
    @Override
    public DemoTask editDemoTaskEntity(DemoTask demoTask) {
        DemoTask saveDemoTask = getDemoTaskById(demoTask.getId());
        FarmExceptionUtils.throwNullEx(saveDemoTask, I18n.msg("演示任务不存在:?", demoTask.getId()));
        // 只复制允许编辑的字段（白名单），不整体覆盖；TYPE 创建后不可改
        saveDemoTask.setTitle(demoTask.getTitle());
        saveDemoTask.setContent(demoTask.getContent());
        saveDemoTask.setPlandate(demoTask.getPlandate());
        saveDemoTask.setState(demoTask.getState());
        saveDemoTask.setNote(demoTask.getNote());
        FarmDbFields.initUpdateBean(saveDemoTask, FarmUserContextLoader.getCurrentUser());
        demoTaskDao.update(saveDemoTask);
        return saveDemoTask;
    }

    @Transactional
    @Override
    public void delDemoTask(String id) {
        demoTaskDao.deleteById(id);
    }

    @Override
    public DemoTask getDemoTaskById(String id) {
        return demoTaskDao.findById(id);
    }

    @Override
    public List<DemoTask> getDemoTasks(DataQuery query) {
        return demoTaskDao.queryData(query.setCount(false)).getData(DemoTask.class);
    }

    @Transactional
    @Override
    public DataResult searchDemoTask(DataQuery query) {
        DataResult result = demoTaskDao.queryData(query);
        return result;
    }

    @Override
    public int getDemoTaskNum(DataQuery query) {
        return demoTaskDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return demoTaskDao.countData(query);
    }
}
