package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrPosition;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 岗位
 * 注意：不提供物理删除方法，HR 表一律逻辑删（STATE='9'，规则 9）
 *
 * @author farm2-hr
 */
@Repository
public class HrPositionDao extends SuperDao {
    @Autowired
    private HrPositionMapper hrPositionMapper;
    private static String TABLE_NAME = "HR_POSITION";
    private static String PRIMARY_KEY = "ID";

    public HrPosition findById(String id) {
        return hrPositionMapper.findById(TABLE_NAME, id);
    }

    public void insert(HrPosition entity) {
        insert(hrPositionMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrPosition entity) {
        update(hrPositionMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(hrPositionMapper, query, generateSelectFields(HrPosition.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(hrPositionMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /**
     * 查同机构岗位（排序作用域，排除逻辑删除 STATE='9'，按 SORTCODE 升序）
     */
    public List<HrPosition> findByOrgId(String orgid) {
        return hrPositionMapper.findByOrgId(TABLE_NAME, orgid);
    }

    /**
     * 按 ID 批量查岗位（排除逻辑删；F2a-1）：null/空入参返空单免非法 IN ()，
     * 去空白去重保序，超 500 自动分批防 SQL 过长。
     */
    public List<HrPosition> findByIds(java.util.Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<String> keys = ids.stream()
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
        if (keys.isEmpty()) {
            return List.of();
        }
        List<HrPosition> rows = new java.util.ArrayList<>();
        for (int from = 0; from < keys.size(); from += 500) {
            rows.addAll(hrPositionMapper.findByIds(TABLE_NAME,
                    keys.subList(from, Math.min(from + 500, keys.size()))));
        }
        return rows;
    }

    /**
     * 按机构分组统计岗位数（排除逻辑删除 STATE='9'）
     *
     * @return key=机构ID(ORGID)，value=该机构直属岗位数
     */
    public Map<String, Integer> countPositionsGroupByOrg() {
        Map<String, Integer> counts = new HashMap<>();
        for (Map<String, Object> row : hrPositionMapper.countPositionsGroupByOrg(TABLE_NAME)) {
            Object orgid = row.get("ORGID");
            Object cnt = row.get("CNT");
            if (orgid != null && cnt instanceof Number) {
                counts.put(orgid.toString(), ((Number) cnt).intValue());
            }
        }
        return counts;
    }
}
