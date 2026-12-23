package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 流程定义
 *
 * @author SPL
 */
@Repository
public class FlowDefineDao extends SuperDao {
    @Autowired
    private FlowDefineMapper flowDefineMapper;
    private static String TABLE_NAME = "FLOW_DEFINE";
    private static String PRIMARY_KEY = "ID";

    public FlowDefine findById(String id) {
        return flowDefineMapper.findById(TABLE_NAME, id);
    }

    public void insert(FlowDefine entity) {
        insert(flowDefineMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FlowDefine entity) {
        update(flowDefineMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        flowDefineMapper.deleteById(TABLE_NAME, id);
    }

    /** 清空图标列（通用 update 跳过 null 字段，清除需专用语句） */
    public void clearIcon(String id) {
        flowDefineMapper.clearIcon(TABLE_NAME, id);
    }

    /** 清空门户系统流程类型列（同图标，清除需专用语句） */
    public void clearPortalTypes(String id) {
        flowDefineMapper.clearPortalTypes(TABLE_NAME, id);
    }

    /** 引用了指定业务分组的定义数（业务分组删除保护用，FIND_IN_SET 精确匹配） */
    public int countByPortaltypeKey(String typekey) {
        return flowDefineMapper.countByPortaltypeKey(TABLE_NAME, typekey);
    }

    /** 同 countByPortaltypeKey，追加定义状态过滤（模板包安装检测=启用定义口径） */
    public int countByPortaltypeKeyAndState(String typekey, String state) {
        return flowDefineMapper.countByPortaltypeKeyAndState(TABLE_NAME, typekey, state);
    }

    /** 按流程标识查有效定义（业务发起入口） */
    public FlowDefine findByKey(String flowkey) {
        List<FlowDefine> rows = queryData(DataQuery.getInstance()
                        .addRule(new DBRule("FLOWKEY", flowkey, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false))
                .getData(FlowDefine.class);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 分类下有效流程定义数（分类删除保护用；口径=非删除，与列表一致） */
    public int countByCategoryid(String categoryid) {
        return countData(DataQuery.getInstance()
                .addRule(new DBRule("CATEGORYID", categoryid, "="))
                .addRule(new DBRule("STATE", "9", "<>")));
    }

    public DataResult queryData(DataQuery query) {
        return queryData(flowDefineMapper, query,
                generateSelectFields(FlowDefine.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(flowDefineMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
