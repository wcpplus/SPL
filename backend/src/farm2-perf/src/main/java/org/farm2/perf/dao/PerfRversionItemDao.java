package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfRversionItem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public class PerfRversionItemDao extends SuperDao {
    @Autowired
    private PerfRversionItemMapper mapper;

    public void insert(PerfRversionItem entity) {
        insert(mapper, entity, "PERF_RVERSION_ITEM", "ID");
    }

    public int deleteByCycle(String cycleId) {
        return mapper.deleteByCycle(cycleId);
    }

    public List<PerfRversionItem> listByVersion(String versionId) {
        return mapper.listByVersion(versionId);
    }
}
