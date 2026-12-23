package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.domain.FlowTaskWarn;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 人工任务预警队列（v0.18.0 SLA；排队/作废/扫描取数）。
 *
 * @author SPL
 */
@Repository
public class FlowTaskWarnDao extends SuperDao {
    @Autowired
    private FlowTaskWarnMapper flowTaskWarnMapper;
    private static final String TABLE_NAME = "FLOW_TASK_WARN";
    private static final String PRIMARY_KEY = "ID";

    public void insert(FlowTaskWarn entity) {
        insert(flowTaskWarnMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 到点认领（0→1）；返回 1=认领成功，0=已被他人认领 */
    public int claim(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTaskWarnMapper.claim(TABLE_NAME, id, now(), userkey(user));
    }

    /** 认领后护栏失败（1→9：任务已办/实例已停，不补发） */
    public int cancelClaimed(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTaskWarnMapper.cancelClaimed(TABLE_NAME, id, now(), userkey(user));
    }

    /** 任务终结联动作废（完成/驳回/转办旧任务：该任务待发行 0→9） */
    public int cancelPendingByTaskKey(String taskkey) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTaskWarnMapper.cancelPendingByTaskKey(TABLE_NAME, taskkey, now(), userkey(user));
    }

    /** 普通完成路径作废（实例+节点维度：含 voidOthers 作废的同节点候选任务） */
    public int cancelPendingByInstanceNode(String instanceid, String nodeid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTaskWarnMapper.cancelPendingByInstanceNode(
                TABLE_NAME, instanceid, nodeid, now(), userkey(user));
    }

    /** 实例终止作废（该实例全部待发行 0→9） */
    public int cancelPendingByInstance(String instanceid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTaskWarnMapper.cancelPendingByInstance(TABLE_NAME, instanceid, now(), userkey(user));
    }

    /** 到期待发行（一批；findDue SQL 已含任务在办+实例运行+DEBUG='0' 三重过滤） */
    public List<FlowTaskWarn> findDue(int limit) {
        return flowTaskWarnMapper.findDue(TABLE_NAME, now(), limit);
    }

    private String userkey(FarmUserContext user) {
        return user == null ? null : user.getLoginname();
    }

    private String now() {
        return org.farm2.tools.time.FarmTimeTool.getTimeDate14();
    }
}
