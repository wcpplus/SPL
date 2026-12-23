package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfRrun;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 结果规则执行记录（P5-R4b）。
 *
 * <p>通用插入/主键查走 SuperDao 反射通道；runs 分页因 rrun 表无姓名/周期名列，
 * LEFT JOIN PERF_SHEET 取被考核人姓名/机构、LEFT JOIN PERF_CYCLE 取周期名。
 * 过滤条件只允许落在 A 表列（CYCLEID/RSTATE/ACTIONTYPE），故 count 走单表 A 别名仍正确；
 * 姓名/周期名仅用于展示不做 WHERE 过滤（活规则/活周期可能改名，展示以 JOIN 现值为准）。
 *
 * @author farm2-perf
 */
@Repository
public class PerfRrunDao extends SuperDao {

    private static final String TABLE_NAME = "PERF_RRUN";
    private static final String PRIMARY_KEY = "ID";

    @Autowired
    private PerfRrunMapper perfRrunMapper;

    public void insert(PerfRrun entity) {
        insert(perfRrunMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public PerfRrun findByExecKey(String execKey) {
        return perfRrunMapper.findByExecKey(execKey);
    }

    /** 主键查（R4c 手工重试加载记录用，走 SuperMapper 反射通道）。 */
    public PerfRrun findById(String id) {
        return perfRrunMapper.findById(TABLE_NAME, id);
    }

    public int deleteByCycleId(String cycleId) {
        return perfRrunMapper.deleteByCycleId(cycleId);
    }

    /**
     * runs 分页（点码 134）：联考核表取姓名/机构、联周期表取周期名。
     * 规则/排序键须带 A. 前缀（联表防歧义）；SuperDao 分页自动用同一 JOIN from 计数，
     * 过滤条件限定 A 表列故计数正确；白名单 DTO 转换在 Service 层。
     */
    public DataResult queryRuns(DataQuery query) {
        return queryData(perfRrunMapper, query,
                "A.ID,A.CYCLEID,A.SHEETID,A.RULEID,A.EXECKEY,A.ACTIONTYPE,A.RSTATE,A.ATTEMPTS,"
                        + "A.MATCHJSON,A.PARASJSON,A.CLAIMTIME,A.EMITTIME,A.LASTERROR,A.CTIME,A.ETIME,"
                        + "B.OBJNAME AS OBJNAME,B.ORGNAME AS ORGNAME,"
                        + "C.NAME AS CYCLENAME",
                "PERF_RRUN A "
                        + "LEFT JOIN PERF_SHEET B ON A.SHEETID = B.ID "
                        + "INNER JOIN PERF_CYCLE C ON A.CYCLEID = C.ID AND C.ARCHSTATE='0'");
    }
}
