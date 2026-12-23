package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfRaterList;

import java.util.List;
import java.util.Map;

/**
 * 360周期候选名单（P4-F1）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfRaterListMapper extends SuperMapper<PerfRaterList> {

    /**
     * 启动期名单冻结批量写入（F1-4，500/批）：固定列多值 INSERT。
     * 调用方负责预生成 ID、initInsertBean、emoji；list 必须非空。
     */
    @Insert("<script>INSERT INTO PERF_RATER_LIST "
            + "(ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
            + "CYCLEID,SHEETID,RATERGROUPID,CANDIDATEKEY,CANDNAME,LSTATE,REASON,AUDITKEY) VALUES "
            + "<foreach collection='list' item='it' separator=','>"
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.state},"
            + "#{it.cycleid},#{it.sheetid},#{it.ratergroupid},#{it.candidatekey},"
            + "#{it.candname},#{it.lstate},#{it.reason},#{it.auditkey})"
            + "</foreach></script>")
    void batchInsert(@Param("list") List<PerfRaterList> list);

    /** 详情四区·圈定工作台：按 360 组×名单态分组计数（F1-5 只读展示） */
    @Select("SELECT RATERGROUPID AS GID, LSTATE AS LS, COUNT(1) AS CNT FROM PERF_RATER_LIST "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' GROUP BY RATERGROUPID, LSTATE")
    List<Map<String, Object>> statsGroupByCycle(@Param("cycleId") String cycleId);

    /** R49 周期删除级联：物理清除该周期全部 360 名单 */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_RATER_LIST WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    /**
     * 开窗解析 6 型单元（F2a-2）：周期内候选(1)/选中(2)名单一次拉回，回避(3)排除；
     * 是否发卷由 ResolveContext.selectedOf 按组配置判定：直发档（PICKMODE=1）态 1/2 均发卷
     * （态 1=待发卷，非回避即入选），HR 圈定档（PICKMODE=2）仅态 2 发卷。
     * 按 考核表×360 组 分组，避免逐单元查询。
     */
    @Select("SELECT * FROM PERF_RATER_LIST WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND LSTATE IN ('1','2')")
    List<PerfRaterList> listSelectedByCycle(@Param("cycleId") String cycleId);

    /**
     * 圈定工作台（F2b）：单 360 组全量名单（三态全含，含回避/未中签），
     * 供模板应用、全选匹配模式的内存态判定。组内名单量=被评人数×候选规模，常规千行内。
     */
    @Select("SELECT * FROM PERF_RATER_LIST WHERE CYCLEID = #{cycleId} "
            + "AND RATERGROUPID = #{groupId} AND STATE = '1'")
    List<PerfRaterList> listByCycleGroup(@Param("cycleId") String cycleId,
                                         @Param("groupId") String groupId);

    /**
     * 圈定/回避状态机批量窄更新（F2b）：只动名单态四列+骨架编辑列；
     * reason 传 null 时专用 SQL 直接 SET NULL（通用 update 跳 null 列，不能走 SuperDao）。
     * 期望态 STATE='1' 防逻辑删行；500/批由调用方切分。
     */
    @Update("<script>UPDATE PERF_RATER_LIST SET LSTATE = #{lstate}, REASON = #{reason}, "
            + "AUDITKEY = #{auditKey}, AUDITTIME = #{now}, ETIME = #{now}, EUSERKEY = #{auditKey} "
            + "WHERE STATE = '1' AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "</script>")
    int updateStateByIds(@Param("ids") List<String> ids, @Param("lstate") String lstate,
                         @Param("reason") String reason, @Param("auditKey") String auditKey,
                         @Param("now") String now);
}
