package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrDuty;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 职务
 * 注意：不提供物理删除方法，HR 表一律逻辑删（STATE='9'，规则 9）
 *
 * @author farm2-hr
 */
@Repository
public class HrDutyDao extends SuperDao {
    @Autowired
    private HrDutyMapper hrDutyMapper;
    private static String TABLE_NAME = "HR_DUTY";
    private static String PRIMARY_KEY = "ID";

    public HrDuty findById(String id) {
        return hrDutyMapper.findById(TABLE_NAME, id);
    }

    /**
     * 按 ID 批量查职务（排除逻辑删；F2a-1）：null/空入参返空单免非法 IN ()，
     * 去空白去重保序，超 500 自动分批防 SQL 过长。
     */
    public java.util.List<HrDuty> findByIds(java.util.Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<String> keys = ids.stream()
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
        if (keys.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<HrDuty> rows = new java.util.ArrayList<>();
        for (int from = 0; from < keys.size(); from += 500) {
            rows.addAll(hrDutyMapper.findByIds(TABLE_NAME,
                    keys.subList(from, Math.min(from + 500, keys.size()))));
        }
        return rows;
    }

    public void insert(HrDuty entity) {
        insert(hrDutyMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrDuty entity) {
        update(hrDutyMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(hrDutyMapper, query, generateSelectFields(HrDuty.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    /**
     * 列表查询：LEFT JOIN 职等表带出「职等名称 GRADENAME / 职等数值 GRADELEVEL」，供列表展示与排序。
     * B 派生表只暴露 GID/GRADENAME/GRADELEVEL，避免与 A 的 NAME/STATE/ID 等同名列在 WHERE 规则里歧义；
     * UNION 补一行 NONE 哨兵，使未挂职等（GRADEID=NONE）的职务也能匹配，GRADELEVEL=999999 排在最后，
     * 同时保证每个 A 恰好匹配一个 B（COUNT 行数不膨胀）。
     */
    public DataResult searchList(DataQuery query) {
        String select = generateSelectFields(HrDuty.class, "A").getTitles()
                + ", B.GRADENAME GRADENAME, B.GRADELEVEL GRADELEVEL";
        String from = TABLE_NAME + " A LEFT JOIN ("
                + " SELECT ID GID, NAME GRADENAME, LEVELNUM GRADELEVEL FROM HR_JOB_GRADE"
                + " UNION ALL"
                + " SELECT 'NONE', '无', 999999"
                + " ) B ON A.GRADEID = B.GID";
        return queryData(hrDutyMapper, query, select, from);
    }

    public int countData(DataQuery query) {
        return countData(hrDutyMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
