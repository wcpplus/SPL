package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfDynitem;

import java.util.List;

/**
 * 动态指标行（P4-F1；F3-1 加 ROWSTATE/RATERKEY 草稿态，D-29）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfDynitemMapper extends SuperMapper<PerfDynitem> {

    /** P5 锁前定位行动态操作作用域 */
    @Select("SELECT * FROM PERF_DYNITEM WHERE STATE='1' AND CYCLEID=#{cycleId} AND SHEETID=#{sheetId} "
            + "ORDER BY GROUPID,INDKEY,SORTCODE,CTIME,ID")
    List<PerfDynitem> listBySheet(@Param("cycleId") String cycleId, @Param("sheetId") String sheetId);

    /** R49 周期删除级联：物理清除该周期全部动态指标行 */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_DYNITEM WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    /**
     * F3-1 作用域内动态行（M3）：按 (SHEETID,GROUPID,INDKEY) 查全量，
     * 草稿隔离（ROWSTATE=1 仅属主可见）由 Service 按 RATERKEY/ROWSTATE 内存过滤；
     * 排序 SORTCODE,CTIME,ID 保证多评价人看到的正式行顺序一致。
     */
    @Select("SELECT * FROM PERF_DYNITEM WHERE STATE = '1' AND CYCLEID = #{cycleId} "
            + "AND SHEETID = #{sheetId} AND GROUPID = #{groupId} AND INDKEY = #{indkey} "
            + "ORDER BY SORTCODE, CTIME, ID")
    List<PerfDynitem> listByScope(@Param("cycleId") String cycleId, @Param("sheetId") String sheetId,
                                  @Param("groupId") String groupId, @Param("indkey") String indkey);

    /**
     * F3-1 写路径专用锁读（代码审查二轮中2）：同 (sheet,group,indkey) 作用域的并发写
     * 借 InnoDB RR 下 idx_perf_dynitem_scope 的 gap lock 串行化，防跨 etask 同作用域双插。
     * 必须在 @Transactional 内调用；读路径（getTicket）继续用无锁 listByScope。
     */
    @Select("SELECT * FROM PERF_DYNITEM WHERE STATE = '1' AND CYCLEID = #{cycleId} "
            + "AND SHEETID = #{sheetId} AND GROUPID = #{groupId} AND INDKEY = #{indkey} "
            + "ORDER BY SORTCODE, CTIME, ID FOR UPDATE")
    List<PerfDynitem> listByScopeForUpdate(@Param("cycleId") String cycleId, @Param("sheetId") String sheetId,
                                           @Param("groupId") String groupId, @Param("indkey") String indkey);

    /**
     * F3-1 全量 diff 删除（M3，D-29/D-36）：SQL 层硬带属主条件，不依赖调用方内存过滤，
     * 防新调用方漏过滤横向删他人行。空集合服务层短路（否则 IN () 语法错）。
     */
    @org.apache.ibatis.annotations.Delete("<script>DELETE FROM PERF_DYNITEM WHERE STATE = '1' "
            + "AND RATERKEY = #{raterKey} AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int deleteByIds(@Param("ids") List<String> ids, @Param("raterKey") String raterKey);

    /**
     * F3-1 草稿动态行插入（M3，D-29）：新行恒 ROWSTATE=1 草稿、RATERKEY=属主。
     * 骨架字段由 Service 用 FarmDbFields+FarmUUID 预填。
     */
    @Insert("INSERT INTO PERF_DYNITEM (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
            + "GROUPID,INDKEY,VALUESJSON,SORTCODE,ROWSTATE,RATERKEY) VALUES "
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.state},"
            + "#{it.cycleid},#{it.sheetid},#{it.groupid},#{it.indkey},#{it.valuesjson},#{it.sortcode},"
            + "#{it.rowstate},#{it.raterkey})")
    int insertDraftRow(@Param("it") PerfDynitem row);

    /**
     * F7-S3 共评动态行插入：SQL 写死 ROWSTATE='2'（出生即正式，共评行无草稿翻转语义）、
     * RATERKEY='SHARED'（组级共享，第一位单元多人平等共写，挂真人 loginname 会让同单元他人删不了）。
     * 与 {@link #insertDraftRow} 显式分语句，不挪用草稿契约（审查 L5）；
     * 'SHARED' 与 SharedTicketNormalizer.SHARED_RATER_KEY 同值。
     */
    @Insert("INSERT INTO PERF_DYNITEM (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
            + "GROUPID,INDKEY,VALUESJSON,SORTCODE,ROWSTATE,RATERKEY) VALUES "
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.state},"
            + "#{it.cycleid},#{it.sheetid},#{it.groupid},#{it.indkey},#{it.valuesjson},#{it.sortcode},"
            + "'2','SHARED')")
    int insertSharedRow(@Param("it") PerfDynitem row);

    /** P5 系统纠错行：ROWSTATE=2；环评 RATERKEY=NONE、普通组=SHARED，由服务层限定 */
    @Insert("INSERT INTO PERF_DYNITEM (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
            + "GROUPID,INDKEY,VALUESJSON,SORTCODE,ROWSTATE,RATERKEY) VALUES "
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.state},"
            + "#{it.cycleid},#{it.sheetid},#{it.groupid},#{it.indkey},#{it.valuesjson},#{it.sortcode},"
            + "'2',#{it.raterkey})")
    int insertCalibrationRow(@Param("it") PerfDynitem row);

    /** P5 正式行值与位次窄更新，不降草稿、不改属主 */
    @Update("UPDATE PERF_DYNITEM SET VALUESJSON=#{it.valuesjson}, SORTCODE=#{it.sortcode}, "
            + "ETIME=#{now}, EUSERKEY=#{editor} WHERE ID=#{it.id} AND SHEETID=#{it.sheetid} "
            + "AND STATE='1' AND ETIME=#{expectedEtime}")
    int updateCalibrationRow(@Param("it") PerfDynitem row, @Param("expectedEtime") String expectedEtime,
                             @Param("now") String now, @Param("editor") String editor);

    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_DYNITEM WHERE ID=#{id} AND SHEETID=#{sheetId} AND STATE='1'")
    int deleteCalibrationById(@Param("id") String id, @Param("sheetId") String sheetId);

    /**
     * F7-S3 共评动态行物理删：SQL 硬带 RATERKEY='SHARED'，真人属主行永不可被本语句删除
     * （纵深防御，服务层另有属主校验）；空集合由服务层短路，免非法 IN ()。
     */
    @org.apache.ibatis.annotations.Delete("<script>DELETE FROM PERF_DYNITEM WHERE STATE = '1' "
            + "AND RATERKEY = 'SHARED' AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int deleteSharedByIds(@Param("ids") List<String> ids);

    /**
     * F3-1 草稿动态行更新（D-36）：SQL 层硬带属主+草稿行态双条件，
     * 正式行（ROWSTATE=2，可能已被他单元已交票引用）在草稿口不可改，只能新建/删草稿。
     */
    @Update("UPDATE PERF_DYNITEM SET VALUESJSON = #{it.valuesjson}, SORTCODE = #{it.sortcode}, "
            + "ETIME = #{it.etime}, EUSERKEY = #{it.euserkey} WHERE STATE = '1' AND ID = #{it.id} "
            + "AND RATERKEY = #{it.raterkey} AND ROWSTATE = '1'")
    int updateRow(@Param("it") PerfDynitem row);

    /**
     * F3-2b 组级共享行修订：本人正式行（ROWSTATE=2）在另一个同组待评任务的草稿口被修改时，
     * 更新内容并降回草稿态，待该任务提交时再随 markFormal 统一转正。
     * 硬带属主条件，他人正式行不可触碰；行 ID 不变，他单元 score 快照引用不受影响。
     */
    @Update("UPDATE PERF_DYNITEM SET VALUESJSON = #{it.valuesjson}, SORTCODE = #{it.sortcode}, "
            + "ROWSTATE = '1', ETIME = #{it.etime}, EUSERKEY = #{it.euserkey} "
            + "WHERE STATE = '1' AND ID = #{it.id} AND RATERKEY = #{it.raterkey} AND ROWSTATE = '2'")
    int updateFormalRowToDraft(@Param("it") PerfDynitem row);

    /** F3-1 提交翻转：本人在该作用域的草稿行 1→2 正式（空集合服务层短路） */
    @Update("<script>UPDATE PERF_DYNITEM SET ROWSTATE = '2', ETIME = #{now} WHERE STATE = '1' "
            + "AND RATERKEY = #{raterKey} AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int markFormal(@Param("ids") List<String> ids, @Param("raterKey") String raterKey,
                   @Param("now") String now);

    /** F3-1 撤回/退回翻转：本人正式行 2→1 草稿 */
    @Update("<script>UPDATE PERF_DYNITEM SET ROWSTATE = '1', ETIME = #{now} WHERE STATE = '1' "
            + "AND RATERKEY = #{raterKey} AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int markDraft(@Param("ids") List<String> ids, @Param("raterKey") String raterKey,
                  @Param("now") String now);

    /**
     * F3-1 查本人在该 (sheet,group) 的指定行态动态行 ID（M3c-4，审查 M10 加 GROUPID 收窄+ROWSTATE 谓词）。
     * 提交翻 ROWSTATE=1 草稿行、撤回/退回翻 ROWSTATE=2 正式行；不带组条件会把同 sheet 他组行误翻，
     * 行态谓词收在 SQL 内防双向翻转误伤。空集合由服务层短路，免 IN () 语法错。
     */
    @Select("SELECT ID FROM PERF_DYNITEM WHERE STATE = '1' AND CYCLEID = #{cycleId} AND SHEETID = #{sheetId} "
            + "AND GROUPID = #{groupId} AND RATERKEY = #{raterKey} AND ROWSTATE = #{rowstate}")
    List<String> listIdsByOwner(@Param("cycleId") String cycleId, @Param("sheetId") String sheetId,
                                @Param("groupId") String groupId, @Param("raterKey") String raterKey,
                                @Param("rowstate") String rowstate);

    /**
     * F3-1 撤任务清理（审查二轮中4）：删 etask 后调用。仅清该评价人在同 (sheet,group) 的
     * 草稿行（ROWSTATE=1），且其在该组已无任何任务（NOT EXISTS）——同组另有单元任务时保留，
     * 防误删共享动态行。正式行（已提交）不在撤离场景出现，双保险不匹配 ROWSTATE=2。
     */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_DYNITEM WHERE STATE = '1' AND CYCLEID = #{cycleId} "
            + "AND SHEETID = #{sheetId} AND GROUPID = #{groupId} AND RATERKEY = #{raterKey} "
            + "AND ROWSTATE = '1' AND NOT EXISTS (SELECT 1 FROM PERF_ETASK e WHERE e.STATE = '1' "
            + "AND e.SHEETID = PERF_DYNITEM.SHEETID AND e.GROUPID = PERF_DYNITEM.GROUPID "
            + "AND e.RATERKEY = PERF_DYNITEM.RATERKEY)")
    int deleteOwnerDraftWhenNoTask(@Param("cycleId") String cycleId, @Param("sheetId") String sheetId,
                                   @Param("groupId") String groupId, @Param("raterKey") String raterKey);

    /**
     * F3-4 任务改派：同（周期,考核表,评价组）作用域内旧属主的动态行整体换属主，
     * 一律降回草稿（ROWSTATE=1，D-36 口径），行 ID 不变——他单元 score 快照按行 ID 引用不受影响。
     * 动态行作用域不含单元（组级共享池），服务层 D-62 兄弟守卫通过后才调本语句；
     * 0 行合法（源任务无动态行场景），不做下限断言。
     */
    @Update("UPDATE PERF_DYNITEM SET RATERKEY = #{newRater}, ROWSTATE = '1', "
            + "ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND CYCLEID = #{cycleId} AND SHEETID = #{sheetId} "
            + "AND GROUPID = #{groupId} AND RATERKEY = #{oldRater}")
    int reassignOwnerByScope(@Param("cycleId") String cycleId, @Param("sheetId") String sheetId,
                             @Param("groupId") String groupId, @Param("oldRater") String oldRater,
                             @Param("newRater") String newRater,
                             @Param("now") String now, @Param("editor") String editor);

    /**
     * F3-4 人工关闭专用草稿窄删（D-62）：仅删该属主在同组的草稿动态行，
     * 且 NOT EXISTS 守卫只认"在途兄弟任务"（TSTATE 1/2，排除当前被关闭任务）——
     * 现成 {@link #deleteOwnerDraftWhenNoTask} 判"无任何任务行"，人工关闭后任务行仍在（转 4），
     * 其口径不适用本场景。正式行（ROWSTATE=2）不在删除面，已交引用不受影响。
     */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_DYNITEM WHERE STATE = '1' AND CYCLEID = #{cycleId} "
            + "AND SHEETID = #{sheetId} AND GROUPID = #{groupId} AND RATERKEY = #{raterKey} "
            + "AND ROWSTATE = '1' AND NOT EXISTS (SELECT 1 FROM PERF_ETASK e WHERE e.STATE = '1' "
            + "AND e.SHEETID = PERF_DYNITEM.SHEETID AND e.GROUPID = PERF_DYNITEM.GROUPID "
            + "AND e.RATERKEY = PERF_DYNITEM.RATERKEY AND e.TSTATE IN ('1','2') "
            + "AND e.ID <> #{excludeEtaskId})")
    int deleteDraftByOwnerWithGuard(@Param("cycleId") String cycleId, @Param("sheetId") String sheetId,
                                    @Param("groupId") String groupId, @Param("raterKey") String raterKey,
                                    @Param("excludeEtaskId") String excludeEtaskId);
}
