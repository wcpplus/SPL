package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.flow.domain.FlowNode;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 流程节点参数
 *
 * @author SPL
 */
@Repository
public class FlowNodeDao extends SuperDao {
    @Autowired
    private FlowNodeMapper flowNodeMapper;
    private static String TABLE_NAME = "FLOW_NODE";
    private static String PRIMARY_KEY = "ID";

    public FlowNode findById(String id) {
        return flowNodeMapper.findById(TABLE_NAME, id);
    }

    public void insert(FlowNode entity) {
        insert(flowNodeMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FlowNode entity) {
        update(flowNodeMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 查版本下全部节点参数（草稿载入/发布复制用） */
    public List<FlowNode> findByVersionid(String versionid) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("VERSIONID", versionid, "="))
                        .setCount(false).setPageSizeAll())
                .getData(FlowNode.class);
    }

    /** 按版本+图内节点 ID 精确取行（运行时不解析整图） */
    public FlowNode findByVersionidAndNodeid(String versionid, String nodeid) {
        List<FlowNode> rows = queryData(DataQuery.getInstance()
                        .addRule(new DBRule("VERSIONID", versionid, "="))
                        .addRule(new DBRule("NODEID", nodeid, "="))
                        .setCount(false))
                .getData(FlowNode.class);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * 全量有效节点参数（AI 应用引用扫描用；内部系统小表，排除已删行）。
     */
    public List<FlowNode> findAllValid() {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "1", "="))
                        .addRule(new DBRule("NODETYPE",
                                org.farm2.flow.enums.FlowNodeType.AI_NODE, "="))
                        .setCount(false).setPageSizeAll())
                .getData(FlowNode.class);
    }

    /** 物理删除版本下全部节点参数（草稿重建用） */
    public void deleteByVersionid(String versionid) {
        List<FlowNode> rows = findByVersionid(versionid);
        for (FlowNode row : rows) {
            flowNodeMapper.deleteById(TABLE_NAME, row.getId());
        }
    }

    public DataResult queryData(DataQuery query) {
        return queryData(flowNodeMapper, query,
                generateSelectFields(FlowNode.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(flowNodeMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
