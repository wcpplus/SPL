package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.enums.FlowVersionState;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 流程版本
 *
 * @author SPL
 */
@Repository
public class FlowVersionDao extends SuperDao {
    @Autowired
    private FlowVersionMapper flowVersionMapper;
    private static String TABLE_NAME = "FLOW_VERSION";
    private static String PRIMARY_KEY = "ID";

    public FlowVersion findById(String id) {
        return flowVersionMapper.findById(TABLE_NAME, id);
    }

    public void insert(FlowVersion entity) {
        insert(flowVersionMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FlowVersion entity) {
        update(flowVersionMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 按 id 物理删版本行（试运行快照清理用） */
    public void deleteById(String id) {
        flowVersionMapper.deleteById(TABLE_NAME, id);
    }

    /** 查定义下指定状态的版本（如 0 草稿、1 当前发布） */
    public List<FlowVersion> findByDefineidAndState(String defineid, String state) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("DEFINEID", defineid, "="))
                        .addRule(new DBRule("STATE", state, "="))
                        .setCount(false))
                .getData(FlowVersion.class);
    }

    /** 查定义下全部版本（按版本号倒序，历史列表/取最大版本用） */
    public List<FlowVersion> findByDefineid(String defineid) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("DEFINEID", defineid, "="))
                        .addSort(new DBSort("VERSION", DBSort.SORT_TYPE.DESC))
                        .setCount(false).setPageSizeAll())
                .getData(FlowVersion.class);
    }

    /**
     * 批量取多个定义的当前发布版本（流程列表补"发布状态"列用，一次查询避免逐行 N+1）：
     * DEFINEID IN(...) AND STATE='1'。无发布版本的定义不出现。
     */
    public List<FlowVersion> findPublishedByDefineids(java.util.Set<String> defineids) {
        if (defineids == null || defineids.isEmpty()) {
            return List.of();
        }
        return queryData(DataQuery.getInstance()
                        .addRule(new org.farm2.tools.db.commons.WhereInRule("DEFINEID", defineids))
                        .addRule(new DBRule("STATE", FlowVersionState.PUBLISHED, "="))
                        .setCount(false).setPageSizeAll())
                .getData(FlowVersion.class);
    }

    /**
     * 全量非试运行版本（AI 应用引用扫描用；排除 TEST 临时快照：其引用不应阻断应用删除）。
     */
    public List<FlowVersion> findAllNonTest() {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", FlowVersionState.TEST, "!="))
                        .setCount(false).setPageSizeAll())
                .getData(FlowVersion.class);
    }

    /** 定义下版本数（含草稿/历史） */
    public int countByDefineid(String defineid) {
        return countData(DataQuery.getInstance()
                .addRule(new DBRule("DEFINEID", defineid, "=")));
    }

    /** 物理删除定义下全部版本行（流程定义级联删除用；节点参数须先清） */
    public void deleteByDefineid(String defineid) {
        flowVersionMapper.delete(TABLE_NAME,
                DBRuleList.getInstance().add(new DBRule("DEFINEID", defineid, "=")).toList());
    }

    /** 删除定义下全部试运行快照版本（开始新试运行/清理时用，节点参数行须先清） */
    public void deleteTestSnapshots(String defineid) {
        flowVersionMapper.delete(TABLE_NAME,
                DBRuleList.getInstance()
                        .add(new DBRule("DEFINEID", defineid, "="))
                        .add(new DBRule("STATE", FlowVersionState.TEST, "=")).toList());
    }

    public DataResult queryData(DataQuery query) {
        return queryData(flowVersionMapper, query,
                generateSelectFields(FlowVersion.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(flowVersionMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
