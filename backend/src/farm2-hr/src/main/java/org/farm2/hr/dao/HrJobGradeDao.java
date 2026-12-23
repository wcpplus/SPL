package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrJobGrade;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 职等
 * 注意：不提供物理删除方法，HR 表一律逻辑删（STATE='9'，规则 9）
 *
 * @author farm2-hr
 */
@Repository
public class HrJobGradeDao extends SuperDao {
    @Autowired
    private HrJobGradeMapper hrJobGradeMapper;
    private static String TABLE_NAME = "HR_JOB_GRADE";
    private static String PRIMARY_KEY = "ID";

    public HrJobGrade findById(String id) {
        return hrJobGradeMapper.findById(TABLE_NAME, id);
    }

    public void insert(HrJobGrade entity) {
        insert(hrJobGradeMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrJobGrade entity) {
        update(hrJobGradeMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(hrJobGradeMapper, query, generateSelectFields(HrJobGrade.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(hrJobGradeMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
