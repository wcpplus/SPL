package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.domain.FlowMiBatch;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 会签批次状态行（v0.11.0）。插入/删除走本类；批次锁定/关闭见
 * {@link FlowMiBatchMapper} 的收口协议约定。
 *
 * @author SPL
 */
@Repository
public class FlowMiBatchDao extends SuperDao {
    @Autowired
    private FlowMiBatchMapper flowMiBatchMapper;
    private static final String TABLE_NAME = "FLOW_MI_BATCH";
    private static final String PRIMARY_KEY = "ID";

    public void insert(FlowMiBatch entity) {
        insert(flowMiBatchMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 锁定批次状态行（协议第一步；不存在返回 null） */
    public FlowMiBatch lockByMikey(String mikey) {
        return flowMiBatchMapper.lockByMikey(TABLE_NAME, mikey);
    }

    /** 收口 0→1；返回 0=已关闭/不存在 */
    public int closeByMikey(String mikey) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowMiBatchMapper.closeByMikey(TABLE_NAME, mikey, now(), userkey(user));
    }

    /** 停止实例：全部 open 批次行关闭 */
    public int closeByInstance(String instanceid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowMiBatchMapper.closeByInstance(TABLE_NAME, instanceid, now(), userkey(user));
    }

    /** 删除实例下全部批次行（实例删除/试运行清理级联） */
    public void deleteByInstance(String instanceid) {
        flowMiBatchMapper.delete(TABLE_NAME,
                java.util.List.of(new org.farm2.tools.db.commons.DBRule(
                        "INSTANCEID", instanceid, "=")));
    }

    private String userkey(FarmUserContext user) {
        return user == null ? null : user.getLoginname();
    }

    private String now() {
        return org.farm2.tools.time.FarmTimeTool.getTimeDate14();
    }
}
