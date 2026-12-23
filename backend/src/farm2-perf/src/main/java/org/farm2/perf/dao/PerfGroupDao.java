package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 项目内分组（F2：组树即时 CRUD；根组随项目同事务生成，CRUD 不开放）
 *
 * @author farm2-perf
 */
@Repository
public class PerfGroupDao extends SuperDao {
    @Autowired
    private PerfGroupMapper perfGroupMapper;
    private static String TABLE_NAME = "PERF_GROUP";
    private static String PRIMARY_KEY = "ID";

    public PerfGroup findById(String id) {
        return perfGroupMapper.findById(TABLE_NAME, id);
    }

    /** F3-2b：批量取评价组（/mine 富化组名），空集合短路免非法 IN () */
    public List<PerfGroup> findByIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return perfGroupMapper.findByIds(ids);
    }

    public void insert(PerfGroup entity) {
        insert(perfGroupMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfGroup entity) {
        update(perfGroupMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfGroupMapper.deleteById(TABLE_NAME, id);
    }

    public PerfGroup findRootByProject(String projectId) {
        return perfGroupMapper.findRootByProject(projectId);
    }

    /** 项目内全部有效组（/design、/tree 数据源；前端同父按 SORTCODE 组树） */
    public List<PerfGroup> findAllByProject(String projectId) {
        return perfGroupMapper.findAllByProject(projectId);
    }

    public PerfGroup findByProjectAndGrpKey(String projectId, String grpkey) {
        return perfGroupMapper.findByProjectAndGrpKey(projectId, grpkey);
    }

    /** 直接子组（有效，按 SORTCODE 升序；落末位/删除计数用） */
    public List<PerfGroup> findByParentid(String parentId) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("PARENTID", parentId, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(PerfGroup.class);
    }

    /** 有效直接子组数（删除保护/isLeaf） */
    public int countChildren(String parentId) {
        return countData(DataQuery.getInstance()
                .addRule(new DBRule("PARENTID", parentId, "="))
                .addRule(new DBRule("STATE", "1", "=")));
    }

    /** [tree] 所有子孙（TREECODE 前缀匹配，含自身；移动后重建子孙 TREECODE 用；走 SuperMapper 两参版） */
    public List<PerfGroup> findSubNodes(String id) {
        return perfGroupMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }

    public int deleteByProjectId(String projectId) {
        return perfGroupMapper.deleteByProjectId(projectId);
    }

    /** 显式清空权重（通用 update 跳过 null） */
    public void clearWeight(String id) {
        perfGroupMapper.clearWeight(id);
    }

    /** 显式清空组上限分 */
    public void clearMaxscore(String id) {
        perfGroupMapper.clearMaxscore(id);
    }

    /** 显式清空正向加减分封顶（R5/F3） */
    public void clearCapplus(String id) {
        perfGroupMapper.clearCapplus(id);
    }

    /** 显式清空负向加减分封顶（R5/F3） */
    public void clearCapminus(String id) {
        perfGroupMapper.clearCapminus(id);
    }

    /** 显式清空只读他组引用（F4 起可写） */
    public void clearRefgroups(String id) {
        perfGroupMapper.clearRefgroups(id);
    }

    /** 显式清空组公式（F5） */
    public void clearFormula(String id) {
        perfGroupMapper.clearFormula(id);
    }

    /** 显式清空外部参数声明（F5） */
    public void clearParamjson(String id) {
        perfGroupMapper.clearParamjson(id);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfGroupMapper, query,
                generateSelectFields(PerfGroup.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfGroupMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
