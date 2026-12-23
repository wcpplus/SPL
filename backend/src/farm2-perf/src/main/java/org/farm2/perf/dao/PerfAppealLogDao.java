package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfAppealLog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 申诉处理日志数据访问（P5-R3）。日志只追加，无 update/delete 业务通道。
 *
 * @author farm2-perf
 */
@Repository
public class PerfAppealLogDao extends SuperDao {

    @Autowired
    private PerfAppealLogMapper perfAppealLogMapper;

    private static final String TABLE_NAME = "PERF_APPEAL_LOG";
    private static final String PRIMARY_KEY = "ID";

    public void insert(PerfAppealLog entity) {
        insert(perfAppealLogMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public List<PerfAppealLog> listByAppeal(String appealId) {
        return perfAppealLogMapper.listByAppeal(appealId);
    }

    /** R3b 物理删除工单全部日志（purge 级联）。 */
    public int deleteByAppeal(String appealId) {
        return perfAppealLogMapper.deleteByAppeal(appealId);
    }
}
