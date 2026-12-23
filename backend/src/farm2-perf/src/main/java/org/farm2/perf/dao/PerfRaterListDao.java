package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 360周期候选名单（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfRaterListDao extends SuperDao {
    @Autowired
    private PerfRaterListMapper perfRaterListMapper;
    private static String TABLE_NAME = "PERF_RATER_LIST";
    private static String PRIMARY_KEY = "ID";

    public PerfRaterList findById(String id) {
        return perfRaterListMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfRaterList entity) {
        insert(perfRaterListMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfRaterList entity) {
        update(perfRaterListMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfRaterListMapper.deleteById(TABLE_NAME, id);
    }

    /** R49 周期删除级联 */
    public int deleteByCycleId(String cycleId) {
        return perfRaterListMapper.deleteByCycleId(cycleId);
    }

    /** 开窗 6 型解析：周期内全部选中名单（LSTATE=2） */
    public java.util.List<PerfRaterList> listSelectedByCycle(String cycleId) {
        return perfRaterListMapper.listSelectedByCycle(cycleId);
    }

    /** 圈定工作台（F2b）：单 360 组全量名单（三态全含） */
    public java.util.List<PerfRaterList> listByCycleGroup(String cycleId, String groupId) {
        return perfRaterListMapper.listByCycleGroup(cycleId, groupId);
    }

    /** 圈定/回避状态机批量窄更新（reason 可 null=置空） */
    public int updateStateByIds(java.util.List<String> ids, String lstate, String reason,
                                String auditKey, String now) {
        return perfRaterListMapper.updateStateByIds(ids, lstate, reason, auditKey, now);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfRaterListMapper, query,
                generateSelectFields(PerfRaterList.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    /**
     * 圈定工作台名单分页（F1-5 只读）：联考核表取被评人 OBJNAME；
     * 规则/排序键须带 A. 前缀（联表防歧义）。圈定/回避写操作归 F2b。
     */
    public DataResult queryRaterRows(DataQuery query) {
        //PICKCNT：同考核表×同 360 组的已圈（LSTATE=2）总数，走 uk_biz 的 SHEETID+RATERGROUPID 前缀；
        //供前端总览视图判定被评人评价班子是否达标（≥最少有效票 M），避免前端只数当前页数错跨页。
        //READYCNT：有效评价人数（候选 1+中签 2，回避 3 出局），直发档合规判定用——直发档无圈定动作，
        //PICKCNT 恒 0，达标看可用人数；两列并列，前端按组的 PICKMODE 取对应口径。
        //TOTALCNT：候选总数（三态全计），M/N 皆空的全员档以满员为合规线，回避任何一人即破线。
        return queryData(perfRaterListMapper, query,
                "A.ID,A.CYCLEID,A.SHEETID,A.RATERGROUPID,A.CANDIDATEKEY,A.CANDNAME,"
                        + "A.LSTATE,A.REASON,A.AUDITKEY,A.AUDITTIME,A.CTIME,B.OBJNAME AS OBJNAME,"
                        + "(SELECT COUNT(1) FROM PERF_RATER_LIST C WHERE C.STATE = '1' "
                        + "AND C.SHEETID = A.SHEETID AND C.RATERGROUPID = A.RATERGROUPID "
                        + "AND C.LSTATE = '2') AS PICKCNT,"
                        + "(SELECT COUNT(1) FROM PERF_RATER_LIST D WHERE D.STATE = '1' "
                        + "AND D.SHEETID = A.SHEETID AND D.RATERGROUPID = A.RATERGROUPID "
                        + "AND D.LSTATE IN ('1','2')) AS READYCNT,"
                        + "(SELECT COUNT(1) FROM PERF_RATER_LIST E WHERE E.STATE = '1' "
                        + "AND E.SHEETID = A.SHEETID AND E.RATERGROUPID = A.RATERGROUPID) AS TOTALCNT",
                "PERF_RATER_LIST A LEFT JOIN PERF_SHEET B ON A.SHEETID = B.ID");
    }

    public int countData(DataQuery query) {
        return countData(perfRaterListMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
