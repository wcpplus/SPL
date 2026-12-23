package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 员工生命周期
 * 常规删除一律逻辑删（STATE='9'）；deleteAllByUserkey 仅供管理员"清理HR数据"物理删除
 *
 * @author farm2-hr
 */
@Repository
public class HrEmpLifecycleDao extends SuperDao {
    @Autowired
    private HrEmpLifecycleMapper hrEmpLifecycleMapper;
    private static String TABLE_NAME = "HR_EMP_LIFECYCLE";
    private static String PRIMARY_KEY = "ID";

    public HrEmpLifecycle findById(String id) {
        return hrEmpLifecycleMapper.findById(TABLE_NAME, id);
    }

    /** 按用户物理删除全部生命周期记录（清理HR数据用） */
    public void deleteAllByUserkey(String userkey) {
        hrEmpLifecycleMapper.delete(TABLE_NAME,
                DBRuleList.getInstance().add(new DBRule("USERKEY", userkey, "=")).toList());
    }

    public void insert(HrEmpLifecycle entity) {
        insert(hrEmpLifecycleMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrEmpLifecycle entity) {
        update(hrEmpLifecycleMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 全员有效入职事件：USERKEY/EVENTDATE（yyyyMMdd），员工管理入职日富化与区间筛选共用 */
    public java.util.List<java.util.Map<String, Object>> findActiveOnboardDates() {
        return hrEmpLifecycleMapper.findActiveOnboardDates(TABLE_NAME);
    }

    /** 区间内有效事件按 EVENT 计数，行键 EVENT/CNT */
    public java.util.List<java.util.Map<String, Object>> countEventsByRange(String from, String to) {
        return hrEmpLifecycleMapper.countEventsByRange(TABLE_NAME, from, to);
    }

    /** 区间内按月聚合入职/离职事件，行键 MON/ENTRY_CNT/LEAVE_CNT（缺月不返回） */
    public java.util.List<java.util.Map<String, Object>> monthlyEntryLeave(String from, String to) {
        return hrEmpLifecycleMapper.monthlyEntryLeave(TABLE_NAME, from, to);
    }

    /** 区间内发生过指定事件的去重登录名；事件集合为空返回空集（免非法 IN ()） */
    public java.util.Set<String> findActiveUserKeysByEventRange(String from, String to,
                                                                java.util.Collection<String> events) {
        if (events == null || events.isEmpty()) {
            return new java.util.HashSet<>();
        }
        return new java.util.HashSet<>(
                hrEmpLifecycleMapper.findActiveUserKeysByEventRange(TABLE_NAME, from, to, events));
    }

    public DataResult queryData(DataQuery query) {
        return queryData(hrEmpLifecycleMapper, query, generateSelectFields(HrEmpLifecycle.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(hrEmpLifecycleMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
