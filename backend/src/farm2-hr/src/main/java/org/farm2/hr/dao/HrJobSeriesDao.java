package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrJobSeries;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 岗位序列
 * 注意：不提供物理删除方法，HR 表一律逻辑删（STATE='9'，规则 9）
 *
 * @author farm2-hr
 */
@Repository
public class HrJobSeriesDao extends SuperDao {
    @Autowired
    private HrJobSeriesMapper hrJobSeriesMapper;
    private static String TABLE_NAME = "HR_JOB_SERIES";
    private static String PRIMARY_KEY = "ID";

    public HrJobSeries findById(String id) {
        return hrJobSeriesMapper.findById(TABLE_NAME, id);
    }

    public void insert(HrJobSeries entity) {
        insert(hrJobSeriesMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrJobSeries entity) {
        update(hrJobSeriesMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(hrJobSeriesMapper, query, generateSelectFields(HrJobSeries.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(hrJobSeriesMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /**
     * 查全部有效序列（全局排序作用域，排除逻辑删除 STATE='9'，按 SORTCODE 升序）
     */
    public List<HrJobSeries> findActive() {
        return hrJobSeriesMapper.findActive(TABLE_NAME);
    }
}
