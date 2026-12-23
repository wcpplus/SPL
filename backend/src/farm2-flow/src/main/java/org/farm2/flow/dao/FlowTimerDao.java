package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.domain.FlowTimer;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 定时等待队列。
 *
 * @author SPL
 */
@Repository
public class FlowTimerDao extends SuperDao {
    @Autowired
    private FlowTimerMapper flowTimerMapper;
    private static final String TABLE_NAME = "FLOW_TIMER";
    private static final String PRIMARY_KEY = "ID";

    public void insert(FlowTimer entity) {
        insert(flowTimerMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 按主键查行，无则 null（到期事件立即认领用） */
    public FlowTimer findById(String id) {
        return flowTimerMapper.findById(TABLE_NAME, id);
    }

    /** 到期认领（0→1）；返回 1=认领成功，0=已被他人认领 */
    public int claim(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTimerMapper.claim(TABLE_NAME, id, now(), userkey(user));
    }

    /** 防御性释放认领（1→0） */
    public int releaseClaim(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTimerMapper.releaseClaim(TABLE_NAME, id, now(), userkey(user));
    }

    /** 单条取消（1→9：认领后护栏失败） */
    public int cancel(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTimerMapper.cancel(TABLE_NAME, id, now(), userkey(user));
    }

    /** 管理员停止实例：该实例全部待触发行 0→9 */
    public int cancelByInstance(String instanceid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTimerMapper.cancelByInstance(TABLE_NAME, instanceid, now(), userkey(user));
    }

    /** 到期待触发行（一批；按实例 DEBUG：1 试运行 / 0 正式） */
    public List<FlowTimer> findDue(int limit, String debug) {
        return flowTimerMapper.findDue(TABLE_NAME, now(), limit, debug);
    }

    /** 实例当前待触发行（最新 STATE=0），无则 null */
    public FlowTimer findActiveByInstance(String instanceid) {
        return flowTimerMapper.findActiveByInstance(TABLE_NAME, instanceid);
    }

    /** 实例全部待触发行（v0.10.0 多支路） */
    public List<FlowTimer> findActiveListByInstance(String instanceid) {
        return flowTimerMapper.findActiveListByInstance(TABLE_NAME, instanceid);
    }

    /** 批量取实例当前待触发行（列表装饰用） */
    public List<FlowTimer> findActiveByInstances(List<String> instanceids) {
        if (instanceids == null || instanceids.isEmpty()) {
            return List.of();
        }
        return flowTimerMapper.findActiveByInstances(TABLE_NAME, instanceids);
    }

    /** 删除实例下全部定时行（实例删除/试运行清理级联） */
    public void deleteByInstance(String instanceid) {
        flowTimerMapper.delete(TABLE_NAME, List.of(new DBRule("INSTANCEID", instanceid, "=")));
    }

    private String userkey(FarmUserContext user) {
        return user == null ? null : user.getLoginname();
    }

    private String now() {
        return org.farm2.tools.time.FarmTimeTool.getTimeDate14();
    }
}
