package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrPositionRole;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 岗位默认角色映射
 * 注意：不提供物理删除方法，HR 表一律逻辑删（STATE='9'，规则 9）
 *
 * @author farm2-hr
 */
@Repository
public class HrPositionRoleDao extends SuperDao {
    @Autowired
    private HrPositionRoleMapper hrPositionRoleMapper;
    private static String TABLE_NAME = "HR_POSITION_ROLE";
    private static String PRIMARY_KEY = "ID";

    public HrPositionRole findById(String id) {
        return hrPositionRoleMapper.findById(TABLE_NAME, id);
    }

    public void insert(HrPositionRole entity) {
        insert(hrPositionRoleMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrPositionRole entity) {
        update(hrPositionRoleMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(hrPositionRoleMapper, query, generateSelectFields(HrPositionRole.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(hrPositionRoleMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
