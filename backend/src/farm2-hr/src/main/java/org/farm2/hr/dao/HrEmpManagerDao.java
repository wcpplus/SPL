package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 员工汇报关系
 * 常规删除一律逻辑删（STATE='9'，规则 9）；deleteAllByUserkey 仅供管理员"清理HR数据"物理删除
 *
 * @author farm2-hr
 */
@Repository
public class HrEmpManagerDao extends SuperDao {
    @Autowired
    private HrEmpManagerMapper hrEmpManagerMapper;
    private static String TABLE_NAME = "HR_EMP_MANAGER";
    private static String PRIMARY_KEY = "ID";

    public HrEmpManager findById(String id) {
        return hrEmpManagerMapper.findById(TABLE_NAME, id);
    }

    /** 按用户物理删除全部汇报关系（清理HR数据用，绕过只追加/逻辑删约定） */
    public void deleteAllByUserkey(String userkey) {
        hrEmpManagerMapper.delete(TABLE_NAME,
                DBRuleList.getInstance().add(new DBRule("USERKEY", userkey, "=")).toList());
    }

    public void insert(HrEmpManager entity) {
        insert(hrEmpManagerMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrEmpManager entity) {
        update(hrEmpManagerMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(hrEmpManagerMapper, query, generateSelectFields(HrEmpManager.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    /** 下链单跳：某主管现行直接下属登录名（自动/手工线均含），全层级由服务层 BFS 展开。 */
    public java.util.List<String> findDirectSubordinateKeys(String managerKey) {
        return hrEmpManagerMapper.findDirectSubordinateKeys(managerKey);
    }

    public int countData(DataQuery query) {
        return countData(hrEmpManagerMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
