package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrEmpProfileValue;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 员工档案值
 *
 * @author SPL
 */
@Repository
public class HrEmpProfileValueDao extends SuperDao {
    @Autowired
    private HrEmpProfileValueMapper hrEmpProfileValueMapper;
    private static String TABLE_NAME = "HR_EMP_PROFILE_VALUE";
    private static String PRIMARY_KEY = "ID";

    public HrEmpProfileValue findById(String id) {
        return hrEmpProfileValueMapper.findById(TABLE_NAME, id);
    }

    public void insert(HrEmpProfileValue entity) {
        insert(hrEmpProfileValueMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrEmpProfileValue entity) {
        update(hrEmpProfileValueMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 用户全部有效值行（按字段、SEQ 排序，保证多值合并顺序稳定） */
    public List<HrEmpProfileValue> findActiveByUserkey(String userkey) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("USERKEY", userkey, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("FIELDKEY", DBSort.SORT_TYPE.ASC))
                        .addSort(new DBSort("SEQ", DBSort.SORT_TYPE.ASC))
                        .setCount(false)
                        .setPageSizeAll()/*档案值可能>10*/)
                .getData(HrEmpProfileValue.class);
    }

    /** 整表保存：用户全部有效值行一次置 9 */
    public void invalidateByUserkey(String userkey, String etime, String euserkey) {
        hrEmpProfileValueMapper.invalidateByUserkey(TABLE_NAME, userkey, etime, euserkey);
    }

    /** 字段级失效：仅指定字段有效值行置 9（merge 写入用） */
    public void invalidateByUserkeyAndFieldkeys(String userkey, List<String> fieldkeys,
                                                String etime, String euserkey) {
        if (fieldkeys == null || fieldkeys.isEmpty()) {
            return;
        }
        hrEmpProfileValueMapper.invalidateByUserkeyAndFieldkeys(
                TABLE_NAME, userkey, fieldkeys, etime, euserkey);
    }

    /** 员工管理动态列 pivot：一批员工 × 一批档案字段的有效值行（空参短路不发 SQL） */
    public List<java.util.Map<String, Object>> findActiveByUserkeysAndFieldkeys(
            List<String> userkeys, List<String> fieldkeys) {
        if (userkeys == null || userkeys.isEmpty() || fieldkeys == null || fieldkeys.isEmpty()) {
            return List.of();
        }
        return hrEmpProfileValueMapper.findActiveByUserkeysAndFieldkeys(TABLE_NAME, userkeys, fieldkeys);
    }

    /** 档案维度统计：字段全部有效 (USERKEY,VALUE) 行（每用户可能多行 SEQ，调用方取首行） */
    public List<java.util.Map<String, Object>> findActiveValuesByFieldkey(String fieldkey) {
        if (fieldkey == null || fieldkey.isBlank()) {
            return List.of();
        }
        return hrEmpProfileValueMapper.findActiveValuesByFieldkey(TABLE_NAME, fieldkey);
    }

    /** 动态筛选：文本模糊命中的员工集合 */
    public List<String> findUserKeysByProfileText(String fieldkey, String likeVal) {
        return hrEmpProfileValueMapper.findUserKeysByProfileText(TABLE_NAME, fieldkey, likeVal);
    }

    /** 动态筛选：值命中集合任一的员工集合（空集合短路，交由调用方零结果语义） */
    public List<String> findUserKeysByProfileValues(String fieldkey, List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return hrEmpProfileValueMapper.findUserKeysByProfileValues(TABLE_NAME, fieldkey, values);
    }

    /** 动态筛选：值区间命中的员工集合（两端皆空短路） */
    public List<String> findUserKeysByProfileRange(String fieldkey, String from, String to) {
        if ((from == null || from.isBlank()) && (to == null || to.isBlank())) {
            return null;//无区间语义，调用方不应缩小集合
        }
        return hrEmpProfileValueMapper.findUserKeysByProfileRange(TABLE_NAME, fieldkey,
                from == null || from.isBlank() ? null : from,
                to == null || to.isBlank() ? null : to);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(hrEmpProfileValueMapper, query,
                generateSelectFields(HrEmpProfileValue.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }
}
