package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfTalign;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.SqlRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 目标对齐关系
 *
 * @author farm2-perf
 */
@Repository
public class PerfTalignDao extends SuperDao {
    @Autowired
    private PerfTalignMapper perfTalignMapper;
    private static String TABLE_NAME = "PERF_TALIGN";
    private static String PRIMARY_KEY = "ID";

    public PerfTalign findById(String id) {
        return perfTalignMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfTalign entity) {
        insert(perfTalignMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfTalignMapper.deleteById(TABLE_NAME, id);
    }

    /** 精确查一对目标某类型的对齐行（重复预检/找反向行用） */
    public PerfTalign findByPair(String srcid, String dstid, String aligntype) {
        List<PerfTalign> rows = queryData(DataQuery.getInstance()
                        .addRule(new DBRule("SRCID", srcid, "="))
                        .addRule(new DBRule("DSTID", dstid, "="))
                        .addRule(new DBRule("ALIGNTYPE", aligntype, "="))
                        .setCount(false))
                .getData(PerfTalign.class);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 某目标参与的全部对齐行（SRC 或 DST 任一命中；事件载荷受影响面用；须全量——默认 pageSize=10 会截断） */
    public List<PerfTalign> findRowsByTarget(String targetId) {
        return queryData(DataQuery.getInstance()
                        .addRule(new SqlRule(" and (A.SRCID=? or A.DSTID=?)", targetId, targetId))
                        .setCount(false).setPageSizeAll())
                .getData(PerfTalign.class);
    }

    /** 全部对齐行（关系图 /relation 端点用；setPageSizeAll 全量——默认 pageSize=10 会截断关系线） */
    public List<PerfTalign> findAllRows() {
        return queryData(DataQuery.getInstance().setCount(false).setPageSizeAll()).getData(PerfTalign.class);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfTalignMapper, query,
                generateSelectFields(PerfTalign.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfTalignMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
