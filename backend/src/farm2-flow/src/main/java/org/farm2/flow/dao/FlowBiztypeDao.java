package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.flow.domain.FlowBiztype;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 流程业务分组
 *
 * @author SPL
 */
@Repository
public class FlowBiztypeDao extends SuperDao {
    @Autowired
    private FlowBiztypeMapper flowBiztypeMapper;
    private static String TABLE_NAME = "FLOW_BIZTYPE";
    private static String PRIMARY_KEY = "ID";

    public FlowBiztype findById(String id) {
        return flowBiztypeMapper.findById(TABLE_NAME, id);
    }

    public void insert(FlowBiztype entity) {
        insert(flowBiztypeMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FlowBiztype entity) {
        update(flowBiztypeMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        flowBiztypeMapper.deleteById(TABLE_NAME, id);
    }

    /** 清空图标列（通用 update 跳过 null 字段，清除需专用语句） */
    public void clearIcon(String id) {
        flowBiztypeMapper.clearIcon(TABLE_NAME, id);
    }

    /** 按分组标识查（唯一） */
    public FlowBiztype findByTypekey(String typekey) {
        List<FlowBiztype> rows = queryData(DataQuery.getInstance()
                        .addRule(new DBRule("TYPEKEY", typekey, "="))
                        .setCount(false))
                .getData(FlowBiztype.class);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 全表按排序号升序（位次制作用域=全表；整表缓存的源数据） */
    public List<FlowBiztype> findAll() {
        return queryData(DataQuery.getInstance()
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false))
                .getData(FlowBiztype.class);
    }

    /** 全表行数（启动自愈判空用） */
    public int countAll() {
        return countData(DataQuery.getInstance());
    }

    public DataResult queryData(DataQuery query) {
        return queryData(flowBiztypeMapper, query,
                generateSelectFields(FlowBiztype.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(flowBiztypeMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
