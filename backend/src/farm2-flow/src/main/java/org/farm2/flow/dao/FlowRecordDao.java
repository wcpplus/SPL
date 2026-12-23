package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.flow.domain.FlowRuntimeRecord;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 流转留痕（只追加）
 *
 * @author SPL
 */
@Repository
public class FlowRecordDao extends SuperDao {
    @Autowired
    private FlowRecordMapper flowRecordMapper;
    private static final String TABLE_NAME = "FLOW_RECORD";
    private static final String PRIMARY_KEY = "ID";

    public void insert(FlowRuntimeRecord entity) {
        insert(flowRecordMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public FlowRuntimeRecord findById(String id) {
        return flowRecordMapper.findById(TABLE_NAME, id);
    }

    /** 实例留痕时间线（按 CTIME 升序） */
    public List<FlowRuntimeRecord> findByInstanceOrderCTime(String instanceid) {
        return queryData(flowRecordMapper, DataQuery.getInstance()
                        .addRule(new DBRule("INSTANCEID", instanceid, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("CTIME", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll(),
                generateSelectFields(FlowRuntimeRecord.class, "A").getTitles(),
                addAlias(TABLE_NAME, "A")).getData(FlowRuntimeRecord.class);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(flowRecordMapper, query,
                generateSelectFields(FlowRuntimeRecord.class, "A").getTitles(),
                addAlias(TABLE_NAME, "A"));
    }

    /** 删除实例下全部留痕（试运行清理用） */
    public void deleteByInstance(String instanceid) {
        flowRecordMapper.delete(TABLE_NAME,
                List.of(new DBRule("INSTANCEID", instanceid, "=")));
    }
}
