package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.domain.FlowBranchToken;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 并行支路令牌（v0.10.0）。插入/查询走本类；到达三段式与护栏见
 * {@link FlowBranchMapper} 各条件 SQL 的时序约定。
 *
 * @author SPL
 */
@Repository
public class FlowBranchDao extends SuperDao {
    @Autowired
    private FlowBranchMapper flowBranchMapper;
    private static final String TABLE_NAME = "FLOW_BRANCH";
    private static final String PRIMARY_KEY = "ID";

    public void insert(FlowBranchToken entity) {
        insert(flowBranchMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 锁定该 join 全部令牌（到达三段式第一步；调用方校验行数与状态） */
    public List<FlowBranchToken> lockJoinTokens(String instanceid, String joinnodeid) {
        return flowBranchMapper.lockJoinTokens(TABLE_NAME, instanceid, joinnodeid);
    }

    /** 到达置位（0→1）；返回 0=令牌非进行中（调用方必须抛异常回滚） */
    public int arrive(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowBranchMapper.arrive(TABLE_NAME, id, now(), userkey(user));
    }

    /** 支路办理护栏（令牌存活且游标停驻该节点才命中） */
    public int casTouchBranch(String instanceid, String edgeid, String nodeid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowBranchMapper.casTouchBranch(TABLE_NAME, instanceid, edgeid, nodeid,
                now(), userkey(user));
    }

    /** 支路游标推进（幂等；仅进行中令牌生效） */
    public int updateCurrentNode(String instanceid, String edgeid, String nodeid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowBranchMapper.updateCurrentNode(TABLE_NAME, instanceid, edgeid, nodeid,
                now(), userkey(user));
    }

    /** 管理员停止实例：全部进行中令牌 0→9（停止锁序先于任务作废） */
    public int voidByInstance(String instanceid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowBranchMapper.voidByInstance(TABLE_NAME, instanceid, now(), userkey(user));
    }

    /** 实例全部进行中令牌（状态透出/徽标装饰） */
    public List<FlowBranchToken> findActiveByInstance(String instanceid) {
        return flowBranchMapper.findActiveByInstance(TABLE_NAME, instanceid);
    }

    /** 批量取一批实例的进行中令牌（列表装饰） */
    public List<FlowBranchToken> findActiveByInstances(List<String> instanceids) {
        if (instanceids == null || instanceids.isEmpty()) {
            return List.of();
        }
        return flowBranchMapper.findActiveByInstances(TABLE_NAME, instanceids);
    }

    /** 按支路边定位进行中令牌（护栏定位/TESTACTION 反查） */
    public FlowBranchToken findActiveByEdge(String instanceid, String edgeid) {
        return flowBranchMapper.findActiveByEdge(TABLE_NAME, instanceid, edgeid);
    }

    /** 按支路游标定位进行中令牌（支路互斥保证唯一） */
    public FlowBranchToken findActiveByNode(String instanceid, String nodeid) {
        return flowBranchMapper.findActiveByNode(TABLE_NAME, instanceid, nodeid);
    }

    /** 删除实例下全部令牌（实例删除/试运行清理级联） */
    public void deleteByInstance(String instanceid) {
        flowBranchMapper.delete(TABLE_NAME, List.of(new DBRule("INSTANCEID", instanceid, "=")));
    }

    private String userkey(FarmUserContext user) {
        return user == null ? null : user.getLoginname();
    }

    private String now() {
        return org.farm2.tools.time.FarmTimeTool.getTimeDate14();
    }
}
