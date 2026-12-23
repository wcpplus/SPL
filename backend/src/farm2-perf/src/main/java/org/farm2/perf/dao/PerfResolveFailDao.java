package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 解析失败台账（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfResolveFailDao extends SuperDao {
    @Autowired
    private PerfResolveFailMapper perfResolveFailMapper;
    private static String TABLE_NAME = "PERF_RESOLVE_FAIL";
    private static String PRIMARY_KEY = "ID";

    public PerfResolveFail findById(String id) {
        return perfResolveFailMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfResolveFail entity) {
        insert(perfResolveFailMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfResolveFail entity) {
        update(perfResolveFailMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfResolveFailMapper.deleteById(TABLE_NAME, id);
    }

    /** R49 周期删除级联 */
    public int deleteByCycleId(String cycleId) {
        return perfResolveFailMapper.deleteByCycleId(cycleId);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfResolveFailMapper, query,
                generateSelectFields(PerfResolveFail.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    /**
     * 失败台账分页（F1-5 详情四区·只读）：联考核表取被考核人 OBJNAME；
     * 组名/单元名不在库里现取，由前端用 CONFJSON 冻结映射（detail.groupNames/unitNames）回填，
     * 改方案定义不影响本场展示。规则/排序键须带 A. 前缀（联表防歧义）。
     */
    public DataResult queryFailRows(DataQuery query) {
        return queryData(perfResolveFailMapper, query,
                "A.ID,A.CYCLEID,A.SHEETID,A.GROUPID,A.UNITID,A.EVALTYPE,A.FAILTYPE,A.REASON,"
                        + "A.FAILSAFE,A.FSTATE,A.ASSIGNKEY,A.ASSIGNNAME,A.HANDLERKEY,A.HANDLETIME,"
                        + "A.CTIME,B.OBJNAME AS OBJNAME",
                "PERF_RESOLVE_FAIL A LEFT JOIN PERF_SHEET B ON A.SHEETID = B.ID");
    }

    public int countData(DataQuery query) {
        return countData(perfResolveFailMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
