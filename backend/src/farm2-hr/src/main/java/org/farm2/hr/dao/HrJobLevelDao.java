package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrJobLevel;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 职级
 * 注意：不提供物理删除方法，HR 表一律逻辑删（STATE='9'，规则 9）
 *
 * @author farm2-hr
 */
@Repository
public class HrJobLevelDao extends SuperDao {
    @Autowired
    private HrJobLevelMapper hrJobLevelMapper;
    private static String TABLE_NAME = "HR_JOB_LEVEL";
    private static String PRIMARY_KEY = "ID";

    public HrJobLevel findById(String id) {
        return hrJobLevelMapper.findById(TABLE_NAME, id);
    }

    public void insert(HrJobLevel entity) {
        insert(hrJobLevelMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrJobLevel entity) {
        update(hrJobLevelMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(hrJobLevelMapper, query, generateSelectFields(HrJobLevel.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(hrJobLevelMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /**
     * 查同序列职级（排序作用域，排除逻辑删除 STATE='9'，按 SORTCODE 升序）
     */
    public List<HrJobLevel> findBySeriesId(String seriesid) {
        return hrJobLevelMapper.findBySeriesId(TABLE_NAME, seriesid);
    }
}
