package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfRrule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 结果运用规则（物理删除，同 perf_group 口径）。
 *
 * @author farm2-perf
 */
@Repository
public class PerfRruleDao extends SuperDao {

    @Autowired
    private PerfRruleMapper mapper;
    private static final String TABLE_NAME = "PERF_RRULE";
    private static final String PRIMARY_KEY = "ID";

    public PerfRrule findById(String id) {
        return mapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfRrule entity) {
        insert(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfRrule entity) {
        update(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        mapper.deleteById(TABLE_NAME, id);
    }

    public void deleteByProjectId(String projectId) {
        mapper.deleteByProjectId(projectId);
    }

    public List<PerfRrule> findByProject(String projectId) {
        return mapper.findByProject(projectId);
    }

    public int countDuplicate(String projectId, String grade, String triggerType, Integer trigNum,
                              String actionType, String excludeId) {
        return mapper.countDuplicate(projectId, grade, triggerType, trigNum, actionType, excludeId);
    }

    public int countByGrades(String projectId, List<String> grades) {
        if (grades == null || grades.isEmpty()) {
            return 0;
        }
        return mapper.countByGrades(projectId, grades);
    }

    /** 清空触发次数（通用 update 跳过 null 列，清空走专用 SET NULL） */
    public void clearTrignum(String id) {
        mapper.clearTrignum(id);
    }

    /** 清空事件静态参数 */
    public void clearParasjson(String id) {
        mapper.clearParasjson(id);
    }
}
