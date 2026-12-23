package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.flow.domain.FlowAiSnapshot;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * AI 节点执行快照（只追加）。
 *
 * @author SPL
 */
@Repository
public class FlowAiSnapshotDao extends SuperDao {
    @Autowired
    private FlowAiSnapshotMapper flowAiSnapshotMapper;
    private static final String TABLE_NAME = "FLOW_AI_SNAPSHOT";
    private static final String PRIMARY_KEY = "ID";

    public void insert(FlowAiSnapshot entity) {
        insert(flowAiSnapshotMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public FlowAiSnapshot findById(String id) {
        return flowAiSnapshotMapper.findById(TABLE_NAME, id);
    }

    /** 同实例同节点已有快照数（RUNSEQ=count+1；同事务内可见刚插入行） */
    public int countByInstanceNode(String instanceid, String nodeid) {
        return queryData(flowAiSnapshotMapper, DataQuery.getInstance()
                        .addRule(new DBRule("INSTANCEID", instanceid, "="))
                        .addRule(new DBRule("NODEID", nodeid, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(true),
                "ID", addAlias(TABLE_NAME, "A")).getTotalSize();
    }

    /**
     * 实例快照轻量行（不含 SNAPSHOT 大字段；timeline 关联用），按 CTIME 升序。
     */
    public List<FlowAiSnapshot> findMetaByInstanceOrderCTime(String instanceid) {
        return queryData(flowAiSnapshotMapper, DataQuery.getInstance()
                        .addRule(new DBRule("INSTANCEID", instanceid, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("CTIME", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll(),
                "ID,NODEID,CTIME,SUCCESS",
                addAlias(TABLE_NAME, "A")).getData(FlowAiSnapshot.class);
    }

    /** 删除实例下全部快照（试运行清理用） */
    public void deleteByInstance(String instanceid) {
        flowAiSnapshotMapper.delete(TABLE_NAME,
                List.of(new DBRule("INSTANCEID", instanceid, "=")));
    }
}
