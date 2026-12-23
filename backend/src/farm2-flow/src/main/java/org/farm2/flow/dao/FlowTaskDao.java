package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.enums.FlowTaskState;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 人工任务
 *
 * @author SPL
 */
@Repository
public class FlowTaskDao extends SuperDao {
    @Autowired
    private FlowTaskMapper flowTaskMapper;
    private static final String TABLE_NAME = "FLOW_TASK";
    private static final String PRIMARY_KEY = "ID";

    /** 实例全部待办（v0.10.0 多支路：不再只查游标节点） */
    public List<FlowRuntimeTask> findTodoByInstance(String instanceid) {
        return queryData(flowTaskMapper, DataQuery.getInstance()
                        .addRule(new DBRule("INSTANCEID", instanceid, "="))
                        .addRule(new DBRule("STATE", FlowTaskState.TODO, "="))
                        .setCount(false).setPageSizeAll(),
                generateSelectFields(FlowRuntimeTask.class, "A").getTitles(),
                addAlias(TABLE_NAME, "A")).getData(FlowRuntimeTask.class);
    }

    /** 待办/已办列表 join：实例标题/流程标识/实例状态从 flow_instance 取（SNAPSHOT 大字段不随行走，走 done/snapshot 懒拉） */
    private static final String TODO_SELECT =
            "A.ID,A.CTIME,A.ETIME,A.CUSERKEY,A.EUSERKEY,A.STATE,A.NOTE,A.INSTANCEID,A.NODEID,"
            + "A.TASKTYPE,A.ASSIGNEEKEY,A.SOURCETASKID,A.DECISION,A.COMMENT,A.DONETIME,A.BRANCHEDGE,"
            + "A.MIKEY,"
            + "B.TITLE AS INSTANCETITLE,B.FLOWKEY AS FLOWKEY,B.STATE AS INSTANCESTATE";
    private static final String TODO_FROM =
            "FLOW_TASK AS A LEFT JOIN FLOW_INSTANCE AS B ON A.INSTANCEID=B.ID";

    public FlowRuntimeTask findById(String id) {
        return flowTaskMapper.findById(TABLE_NAME, id);
    }

    public void insert(FlowRuntimeTask entity) {
        insert(flowTaskMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /**
     * 完成任务：decision=按钮 value（正常办理）或 TRANSFER（转交）；comment 仅转交备注使用；
     * snapshot=办理表单快照 JSON（转交传 null）。
     */
    public int complete(String id, String decision, String comment, String snapshot) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String now = FarmTimeTool.getTimeDate14();
        return flowTaskMapper.complete(TABLE_NAME, id, decision, comment, snapshot, now, now,
                user == null ? null : user.getLoginname());
    }

    /**
     * or-sign：同实例同节点其余待办作废。
     */
    public int voidOthers(String instanceid, String nodeid, String excludeId) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTaskMapper.voidOthers(TABLE_NAME, instanceid, nodeid, excludeId,
                FarmTimeTool.getTimeDate14(), user == null ? null : user.getLoginname());
    }

    /** 某实例某节点的全部待办（办理/转交校验用） */
    public List<FlowRuntimeTask> findTodoByInstanceAndNode(String instanceid, String nodeid) {
        return queryData(flowTaskMapper, DataQuery.getInstance()
                        .addRule(new DBRule("INSTANCEID", instanceid, "="))
                        .addRule(new DBRule("NODEID", nodeid, "="))
                        .addRule(new DBRule("STATE", FlowTaskState.TODO, "="))
                        .setCount(false).setPageSizeAll(),
                generateSelectFields(FlowRuntimeTask.class, "A").getTitles(),
                addAlias(TABLE_NAME, "A")).getData(FlowRuntimeTask.class);
    }

    /** 待办中心分页查询（规则须带 A. 别名；服务层预置 A.STATE='1' AND A.ASSIGNEEKEY） */
    public DataResult todoQueryData(DataQuery query) {
        return queryData(flowTaskMapper, query, TODO_SELECT, TODO_FROM);
    }

    /** 已办归属校验：该执行人在该实例存在已完成（STATE='2'）任务（我已办的详情放行判断） */
    public boolean existsDoneByInstanceAndAssignee(String instanceid, String assigneekey) {
        return countData(flowTaskMapper, DataQuery.getInstance()
                        .addRule(new DBRule("INSTANCEID", instanceid, "="))
                        .addRule(new DBRule("ASSIGNEEKEY", assigneekey, "="))
                        .addRule(new DBRule("STATE", FlowTaskState.DONE, "="))
                        .setCount(true),
                TABLE_NAME) > 0;
    }

    public int todoCountData(DataQuery query) {
        return countData(flowTaskMapper, query, TODO_FROM);
    }

    /** 删除实例下全部任务（试运行清理用） */
    public void deleteByInstance(String instanceid) {
        flowTaskMapper.delete(TABLE_NAME,
                List.of(new DBRule("INSTANCEID", instanceid, "=")));
    }

    /** 整实例待办作废（管理员停止实例用） */
    public void voidAllByInstance(String instanceid) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        flowTaskMapper.voidAllByInstance(TABLE_NAME, instanceid,
                FarmTimeTool.getTimeDate14(), user == null ? null : user.getLoginname());
    }

    /** 单任务作废（追加指派与办理并发的兜底清理） */
    public void voidById(String id) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        flowTaskMapper.voidById(TABLE_NAME, id,
                FarmTimeTool.getTimeDate14(), user == null ? null : user.getLoginname());
    }

    /** 会签协议：锁定本批全部任务行（锁集 Java 侧计数；当前读） */
    public List<FlowRuntimeTask> lockByMikey(String instanceid, String mikey) {
        return flowTaskMapper.lockByMikey(TABLE_NAME, instanceid, mikey);
    }

    /** 会签收口：本批剩余待办作废（reason=SHORT_CIRCUIT/STOP） */
    public int voidByMikey(String instanceid, String mikey, String reason) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return flowTaskMapper.voidByMikey(TABLE_NAME, instanceid, mikey, reason,
                FarmTimeTool.getTimeDate14(), user == null ? null : user.getLoginname());
    }

    /** 会签批次轻量计数（列表装饰用；MIKEY→{C_TOTAL,C_DONE}） */
    public java.util.Map<String, long[]> countBatchTotals(String instanceid) {
        java.util.Map<String, long[]> r = new java.util.HashMap<>();
        for (java.util.Map<String, Object> row : flowTaskMapper.countBatchTotals(
                TABLE_NAME, instanceid)) {
            r.put(String.valueOf(row.get("MIKEY")),
                    new long[]{((Number) row.get("C_TOTAL")).longValue(),
                            ((Number) row.get("C_DONE")).longValue()});
        }
        return r;
    }

    /**
     * 全员在途申请单计数（HR 门户驾驶舱分组用，不按办理人过滤）。
     * portalType 为 flow_biztype.TYPEKEY（如 onboard/regular/leave），合法性由服务层把关。
     */
    public int countActiveInstancesByPortalType(String portalType) {
        return flowTaskMapper.countActiveInstancesByPortalType(TABLE_NAME, portalType);
    }

    /**
     * "其他流程"兜底组计数：未打任何内置 HR 标签的在途申请单（excludeKeys=枚举全集，服务层生成）。
     */
    public int countActiveInstancesOther(java.util.Collection<String> excludeKeys) {
        return flowTaskMapper.countActiveInstancesOther(TABLE_NAME, excludeKeys);
    }

    /**
     * 门户待办分页（三模式互斥：portalTypes 非空=命中合集；excludePortalTypes 非空=其他流程反选；
     * 两者皆 null=真全量；keyword 为已包 % 的模糊值或 null）。
     * currentUserKey=当前登录人 loginname，用于行级 CANHANDLE（是否本人待办；null 时全为 0）。
     */
    public List<java.util.Map<String, Object>> pagePortalTodos(java.util.Collection<String> portalTypes,
                                                               java.util.Collection<String> excludePortalTypes,
                                                               String keyword, int offset, int limit,
                                                               String currentUserKey) {
        return flowTaskMapper.pagePortalTodos(TABLE_NAME, portalTypes, excludePortalTypes,
                keyword, offset, limit, currentUserKey);
    }

    public int countPortalTodos(java.util.Collection<String> portalTypes,
                                java.util.Collection<String> excludePortalTypes, String keyword) {
        return flowTaskMapper.countPortalTodos(TABLE_NAME, portalTypes, excludePortalTypes, keyword);
    }

    /** 门户在途实例分页（EXISTS 人工待办，行=去重实例） */
    public List<java.util.Map<String, Object>> pagePortalInstances(java.util.Collection<String> portalTypes,
                                                                   String keyword, int offset, int limit,
                                                                   String currentUserKey) {
        return flowTaskMapper.pagePortalInstances(TABLE_NAME, portalTypes, keyword, offset, limit, currentUserKey);
    }

    public int countPortalInstances(java.util.Collection<String> portalTypes, String keyword) {
        return flowTaskMapper.countPortalInstances(TABLE_NAME, portalTypes, keyword);
    }

    /** 实例全部任务（管理端任务列表；按创建时间升序） */
    public List<FlowRuntimeTask> findByInstance(String instanceid) {
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("INSTANCEID", instanceid, "="))
                .setCount(false).setPageSizeAll();
        query.addDefaultSort(new org.farm2.tools.db.commons.DBSort("CTIME",
                org.farm2.tools.db.commons.DBSort.SORT_TYPE.ASC));
        return queryData(flowTaskMapper, query,
                generateSelectFields(FlowRuntimeTask.class, "A").getTitles(),
                addAlias(TABLE_NAME, "A")).getData(FlowRuntimeTask.class);
    }
}
