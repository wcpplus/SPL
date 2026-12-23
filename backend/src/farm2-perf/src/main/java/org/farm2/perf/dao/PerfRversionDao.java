package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfRversion;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public class PerfRversionDao extends SuperDao {
    @Autowired
    private PerfRversionMapper mapper;

    public void insert(PerfRversion entity) {
        insert(mapper, entity, "PERF_RVERSION", "ID");
    }

    public List<String> listIdsByCycle(String cycleId) {
        return mapper.listIdsByCycle(cycleId);
    }

    public int deleteByCycle(String cycleId) {
        return mapper.deleteByCycle(cycleId);
    }

    public PerfRversion findById(String id) {
        return mapper.findVersionById(id);
    }

    public List<PerfRversion> listBySheet(String sheetId) {
        return mapper.listBySheet(sheetId);
    }

    public int nextVersionNo(String sheetId) {
        Integer max = mapper.maxVersionNo(sheetId);
        return max == null ? 1 : max + 1;
    }

    /** R3b 本考核表有效结果版本数（分派窗变更提示）。 */
    public int countBySheet(String sheetId) {
        return mapper.countBySheet(sheetId);
    }

    public List<PerfRversion> listByCycle(String cycleId) {
        return mapper.listByCycle(cycleId);
    }

    public List<PerfRversion> listLinkedBySheet(String sheetId) {
        return mapper.listLinkedBySheet(sheetId);
    }
}
