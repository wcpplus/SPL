package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.dto.rater.SheetUnitKey;

import java.util.List;
import java.util.Map;

/**
 * 解析/取数异常处置台账（P4-F1）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfResolveFailMapper extends SuperMapper<PerfResolveFail> {

    /**
     * 启动期台账批量写入（F1-4，FAILTYPE=4 候选不足，按引用单元 fan-out；500/批）。
     * ASSIGNKEY/HANDLERKEY 默认 'NONE' 走列 DEFAULT，ASSIGNNAME/HANDLETIME 落 NULL；
     * list 必须非空。
     */
    @Insert("<script>INSERT INTO PERF_RESOLVE_FAIL "
            + "(ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,NOTE,"
            + "CYCLEID,SHEETID,GROUPID,UNITID,EVALTYPE,FAILTYPE,REASON,FAILSAFE,FSTATE) VALUES "
            + "<foreach collection='list' item='it' separator=','>"
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.state},#{it.note},"
            + "#{it.cycleid},#{it.sheetid},#{it.groupid},#{it.unitid},#{it.evaltype},"
            + "#{it.failtype},#{it.reason},#{it.failsafe},#{it.fstate})"
            + "</foreach></script>")
    void batchInsert(@Param("list") List<PerfResolveFail> list);

    /**
     * 详情四区：按处置态分组计数（F1-5）。别名必须为 FS——服务层 detail() 按 FS 取值，
     * 2026-11-06 真机修复：原别名 ST 与取值键不一致导致 pending 恒 0（mock 桩同错键未暴露）。
     */
    @Select("SELECT FSTATE AS FS, COUNT(1) AS CNT FROM PERF_RESOLVE_FAIL "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' GROUP BY FSTATE")
    List<Map<String, Object>> statsFstateByCycle(@Param("cycleId") String cycleId);

    /**
     * F2a-3 结案台账计数：已废弃（FSTATE=4）+ 系统自动跳过（FSTATE=3/HANDLERKEY=SYSTEM）。
     * 两类均无操作入口、不计待处理红胶囊，台账默认视图隐藏，标题以「已结案 N」提示可展开。
     */
    @Select("SELECT COUNT(1) AS CNT FROM PERF_RESOLVE_FAIL WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND (FSTATE = '4' OR (FSTATE = '3' AND HANDLERKEY = 'SYSTEM'))")
    int countClosedByCycle(@Param("cycleId") String cycleId);

    /** P5 评价收口：待处理/已指派活跃台账数，必须为 0 */
    @Select("SELECT COUNT(1) FROM PERF_RESOLVE_FAIL WHERE CYCLEID=#{cycleId} AND STATE='1' AND FSTATE IN ('1','2')")
    int countActiveByCycle(@Param("cycleId") String cycleId);

    /** 强停：待处理/已指派台账统一废弃（F1-5，详设 §2.2 resolve_fail→4） */
    @Update("UPDATE PERF_RESOLVE_FAIL SET FSTATE = '4', HANDLERKEY = #{editor}, "
            + "HANDLETIME = #{now}, ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE CYCLEID = #{cycleId} AND FSTATE IN ('1','2')")
    int discardActiveByCycle(@Param("cycleId") String cycleId,
                             @Param("now") String now, @Param("editor") String editor);

    /** R49 周期删除级联：物理清除该周期全部失败台账 */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_RESOLVE_FAIL WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    /**
     * 关窗定格（F2a-3 B 刀）：该评价组仍活跃（FSTATE 1待处理/2已指派）的台账行，
     * 服务层据此补 NONE 占位后统一收口；FSTATE 3已跳过/4已废弃 不在内（终态不碰）。
     */
    /** F2c-2 关窗定格（单元维度）：该单元活跃台账 FSTATE 1/2→3 系统跳过 */
    @Select("SELECT * FROM PERF_RESOLVE_FAIL WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND UNITID = #{unitId} AND FSTATE IN ('1','2')")
    List<PerfResolveFail> listActiveByUnit(@Param("cycleId") String cycleId,
                                           @Param("unitId") String unitId);

    /** F2c-2 关窗定格收口（单元维度）：FSTATE 1/2→3，HANDLERKEY=SYSTEM，期望态 WHERE 防并发 */
    @Update("UPDATE PERF_RESOLVE_FAIL SET FSTATE = '3', HANDLERKEY = 'SYSTEM', HANDLETIME = #{now}, "
            + "ETIME = #{now}, EUSERKEY = 'SYSTEM' WHERE CYCLEID = #{cycleId} AND UNITID = #{unitId} "
            + "AND STATE = '1' AND FSTATE IN ('1','2')")
    int closeActiveByUnit(@Param("cycleId") String cycleId, @Param("unitId") String unitId,
                          @Param("now") String now);

    /**
     * 开窗台账批量写入（F2a-2）：与启动期 batchInsert 区别在带 HANDLERKEY/HANDLETIME
     * （FAILSAFE=1 自动跳过=FSTATE=3+SYSTEM；转人工=FSTATE=1 两列落 NULL）。list 必须非空。
     */
    @Insert("<script>INSERT INTO PERF_RESOLVE_FAIL "
            + "(ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,NOTE,"
            + "CYCLEID,SHEETID,GROUPID,UNITID,EVALTYPE,FAILTYPE,REASON,FAILSAFE,FSTATE,"
            + "HANDLERKEY,HANDLETIME) VALUES "
            + "<foreach collection='list' item='it' separator=','>"
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.state},#{it.note},"
            + "#{it.cycleid},#{it.sheetid},#{it.groupid},#{it.unitid},#{it.evaltype},"
            + "#{it.failtype},#{it.reason},#{it.failsafe},#{it.fstate},"
            + "#{it.handlerkey},#{it.handletime})"
            + "</foreach></script>")
    void batchInsertWithHandler(@Param("list") List<PerfResolveFail> list);

    /**
     * 开窗防重（F2a-2）：周期内仍待处理（FSTATE=1）台账的 考核表|单元 键集，
     * 启动期 6 型不足下限已登记的单元开窗再次失败时不重复写行。
     */
    @Select("SELECT DISTINCT SHEETID AS SID, UNITID AS UID FROM PERF_RESOLVE_FAIL "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' AND FSTATE = '1'")
    List<Map<String, Object>> listPendingKeys(@Param("cycleId") String cycleId);

    /**
     * F2b-2 对账：按（考核表,单元）成对键查全处置态台账（内存判定生命周期用），
     * 行构造器 IN 保成对语义；空集合服务层短路。
     */
    @Select("<script>SELECT * FROM PERF_RESOLVE_FAIL WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND (SHEETID, UNITID) IN "
            + "<foreach collection='keys' item='k' open='(' separator=',' close=')'>"
            + "(#{k.sheetId},#{k.unitId})</foreach></script>")
    List<PerfResolveFail> listByKeys(@Param("cycleId") String cycleId,
                                     @Param("keys") List<SheetUnitKey> keys);

    /**
     * F2b-2 台账自动废弃（待处理）：单元重新解析成功/策略转换后，同键 FSTATE=1 行
     * 统一置废弃（不限 FAILTYPE——失败事实已消除，拍板口径）；FSTATE=2 已指派行不碰。
     * 四列戳记对齐 {@link #discardActiveByCycle}。
     */
    @Update("<script>UPDATE PERF_RESOLVE_FAIL SET FSTATE = '4', HANDLERKEY = #{handler}, "
            + "HANDLETIME = #{now}, ETIME = #{now}, EUSERKEY = #{handler} "
            + "WHERE STATE = '1' AND FSTATE = '1' AND (SHEETID, UNITID) IN "
            + "<foreach collection='keys' item='k' open='(' separator=',' close=')'>"
            + "(#{k.sheetId},#{k.unitId})</foreach></script>")
    int discardPendingByKeys(@Param("keys") List<SheetUnitKey> keys,
                             @Param("now") String now, @Param("handler") String handler);

    /**
     * F2b-2 台账自动废弃（系统跳过）：单元离开 SKIP 后，同键 FSTATE=3 且 HANDLERKEY=SYSTEM
     * 的自动行废弃，防止陈旧跳过台账毒化引擎 skippedUnitIds（人工跳过行的恢复归 F2a-3）。
     */
    @Update("<script>UPDATE PERF_RESOLVE_FAIL SET FSTATE = '4', HANDLERKEY = #{handler}, "
            + "HANDLETIME = #{now}, ETIME = #{now}, EUSERKEY = #{handler} "
            + "WHERE STATE = '1' AND FSTATE = '3' AND HANDLERKEY = 'SYSTEM' "
            + "AND (SHEETID, UNITID) IN "
            + "<foreach collection='keys' item='k' open='(' separator=',' close=')'>"
            + "(#{k.sheetId},#{k.unitId})</foreach></script>")
    int discardAutoSkippedByKeys(@Param("keys") List<SheetUnitKey> keys,
                                 @Param("now") String now, @Param("handler") String handler);

    /**
     * F2a-3 首次指派（FSTATE 1→2）：落首个指派人键/姓名 + 处理人戳记。
     * 期望态 WHERE 防并发重复处置，0 行=台账状态已变由服务层转友好文案。
     */
    @Update("UPDATE PERF_RESOLVE_FAIL SET FSTATE = '2', ASSIGNKEY = #{assignKey}, "
            + "ASSIGNNAME = #{assignName}, HANDLERKEY = #{handler}, HANDLETIME = #{now}, "
            + "ETIME = #{now}, EUSERKEY = #{handler} "
            + "WHERE ID = #{id} AND STATE = '1' AND FSTATE = '1'")
    int assignFirst(@Param("id") String id, @Param("assignKey") String assignKey,
                    @Param("assignName") String assignName,
                    @Param("now") String now, @Param("handler") String handler);

    /**
     * F2a-3 追加指派（FSTATE 已=2）：仅刷处理人戳记，ASSIGNKEY/ASSIGNNAME 保留首个指派人
     * （完整指派事实以同键评价任务行为准，免 varchar(32) 多人存储溢出与双写漂移）。
     */
    @Update("UPDATE PERF_RESOLVE_FAIL SET HANDLERKEY = #{handler}, HANDLETIME = #{now}, "
            + "ETIME = #{now}, EUSERKEY = #{handler} "
            + "WHERE ID = #{id} AND STATE = '1' AND FSTATE = '2'")
    int assignMore(@Param("id") String id, @Param("now") String now, @Param("handler") String handler);

    /**
     * F2a-3 人工跳过（FSTATE 1/2→3）：HANDLERKEY 落操作人登录名（区别于系统自动的 SYSTEM），
     * 历史 ASSIGNKEY/ASSIGNNAME 保留作指派留痕。期望态 WHERE 防并发。
     */
    @Update("UPDATE PERF_RESOLVE_FAIL SET FSTATE = '3', HANDLERKEY = #{handler}, "
            + "HANDLETIME = #{now}, ETIME = #{now}, EUSERKEY = #{handler} "
            + "WHERE ID = #{id} AND STATE = '1' AND FSTATE IN ('1','2')")
    int manualSkip(@Param("id") String id, @Param("now") String now, @Param("handler") String handler);

    /**
     * F2a-3 人工跳过恢复（FSTATE 3→1）：仅人工行可恢复，SQL 层同步硬拒 SYSTEM 自动行；
     * HANDLETIME 显式置 NULL（SuperDao 通用 update 跳过 null 列，必须专用语句）。
     */
    @Update("UPDATE PERF_RESOLVE_FAIL SET FSTATE = '1', HANDLERKEY = 'NONE', HANDLETIME = NULL, "
            + "ETIME = #{now}, EUSERKEY = #{handler} "
            + "WHERE ID = #{id} AND STATE = '1' AND FSTATE = '3' AND HANDLERKEY <> 'SYSTEM'")
    int reviveManualSkip(@Param("id") String id, @Param("now") String now, @Param("handler") String handler);

    /**
     * D-50 评价任务面指定/改派联动收口：同（考核表,单元）键台账统一置已指派（FSTATE=2），
     * 覆盖待处理(1)/已指派(2)/已跳过(3) 三态——含 HANDLERKEY=SYSTEM 的系统自动跳过行，
     * 这是目前唯一能打通系统跳过死路的人工入口；已废弃(4) 不碰。
     * 首个新评价人落 ASSIGNKEY/ASSIGNNAME（与 assignFirst 同范式），处理人落当前管理员。
     */
    @Update("UPDATE PERF_RESOLVE_FAIL SET FSTATE = '2', ASSIGNKEY = #{assignKey}, "
            + "ASSIGNNAME = #{assignName}, HANDLERKEY = #{handler}, HANDLETIME = #{now}, "
            + "ETIME = #{now}, EUSERKEY = #{handler} "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' AND FSTATE IN ('1','2','3') "
            + "AND SHEETID = #{sheetId} AND UNITID = #{unitId}")
    int settleAssignedByKey(@Param("cycleId") String cycleId,
                            @Param("sheetId") String sheetId,
                            @Param("unitId") String unitId,
                            @Param("assignKey") String assignKey,
                            @Param("assignName") String assignName,
                            @Param("now") String now, @Param("handler") String handler);

    /**
     * F3-1 skippedUnitIds 第二来源（P4-详设 §7.4/§20.8-4）：本周期已跳过台账（FSTATE=3，
     * 含 FAILTYPE=7 数据缺失自动跳过的 SYSTEM 行与人工跳过行）所属单元去重。
     * 与 PerfEtaskMapper.listSkippedUnitIds 在 Service 层 Java 内存并集。
     */
    @Select("SELECT DISTINCT UNITID FROM PERF_RESOLVE_FAIL "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' AND FSTATE = '3'")
    List<String> listSkippedUnitIds(@Param("cycleId") String cycleId);

    /**
     * F3-2b M4（备注列）：周期内全部已跳过（FSTATE=3）台账的成对键与原因，
     * 服务层按 考核表|单元 建映射给 NONE 跳过占位任务补 EXEMPTREASON；同键多行取首条。
     */
    @Select("SELECT SHEETID AS SID, UNITID AS UID, REASON AS RSN FROM PERF_RESOLVE_FAIL "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' AND FSTATE = '3'")
    List<Map<String, Object>> listSkippedReasons(@Param("cycleId") String cycleId);

    /**
     * F2a-3 进度看板：周期内台账按 评价组×单元×处置态 聚合（STATE 骨架恒 1）。
     */
    @Select("SELECT GROUPID AS GID, UNITID AS UID, FSTATE AS FS, COUNT(1) AS CNT "
            + "FROM PERF_RESOLVE_FAIL WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "GROUP BY GROUPID, UNITID, FSTATE")
    List<Map<String, Object>> statsByUnit(@Param("cycleId") String cycleId);

    /**
     * F6-5 进度看板四态：数据提取零行跳过台账（FAILTYPE=7、FSTATE=3 系统自动跳过终态）
     * 按 评价组×单元 聚合。人工跳过（其他 FAILTYPE）不计入，7 型单元的"跳过"态只认本口径。
     */
    @Select("SELECT GROUPID AS GID, UNITID AS UID, COUNT(1) AS CNT "
            + "FROM PERF_RESOLVE_FAIL WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND FAILTYPE = '7' AND FSTATE = '3' GROUP BY GROUPID, UNITID")
    List<Map<String, Object>> statsExtractSkipByUnit(@Param("cycleId") String cycleId);

    /** P5 阻断缺采护栏：跳过排除键精确到 考核表|单元，不能因他人 skip 漏掉本人 block */
    @Select("SELECT SHEETID AS SID, UNITID AS UID FROM PERF_RESOLVE_FAIL "
            + "WHERE CYCLEID=#{cycleId} AND STATE='1' AND FAILTYPE='7' AND FSTATE='3'")
    List<Map<String, Object>> listExtractSkipSheetKeys(@Param("cycleId") String cycleId);
}
