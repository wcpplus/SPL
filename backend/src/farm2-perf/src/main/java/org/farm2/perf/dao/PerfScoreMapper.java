package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfScore;

import java.util.List;

/**
 * 评分明细（P4-F1）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfScoreMapper extends SuperMapper<PerfScore> {

    /** 该考核表已有评分行数（移除 sheet 双闸之一：零 score 才允许级联物理删，F1-5） */
    @Select("SELECT COUNT(1) FROM PERF_SCORE WHERE SHEETID = #{sheetId}")
    int countBySheet(@Param("sheetId") String sheetId);

    /**
     * F3-1 正式侧 Provider 取票（P4-详设 §7.4/§20.8-7）：该考核表全部已提交票（SUBMITTED=1，
     * 不 join etask——系统票 RATERKEY=NONE 同口径）。固定 ORDER BY CTIME,ID：
     * TicketNormalizer 同单元多票 putIfAbsent 取首张依赖确定性输入序，黄金值对照的硬约束。
     */
    @Select("SELECT * FROM PERF_SCORE WHERE SHEETID = #{sheetId} AND STATE = '1' AND SUBMITTED = '1' "
            + "ORDER BY CTIME, ID")
    List<PerfScore> listSubmittedBySheet(@Param("sheetId") String sheetId);

    /** P5 校准提交：锁本表全部正式评分行，固定 ID 序防跨表锁序漂移 */
    @Select("SELECT * FROM PERF_SCORE WHERE SHEETID = #{sheetId} AND STATE = '1' AND SUBMITTED = '1' "
            + "ORDER BY ID FOR UPDATE")
    List<PerfScore> lockSubmittedBySheet(@Param("sheetId") String sheetId);

    /** P5 人工纠错行：出生即已提交且定格，不创建/翻转 etask */
    @Insert("INSERT INTO PERF_SCORE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,NOTE,"
            + "CYCLEID,SHEETID,GROUPID,UNITID,INDKEY,RATERKEY,DYNID,VALUESJSON,SUBMITTED,FROZEN,FREEZETIME,SRCIDS) "
            + "VALUES (#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.cusername},#{it.eusername},"
            + "#{it.state},#{it.note},#{it.cycleid},#{it.sheetid},#{it.groupid},#{it.unitid},#{it.indkey},"
            + "#{it.raterkey},#{it.dynid},#{it.valuesjson},'1','1',#{it.freezetime},#{it.srcids})")
    int insertCalibrationRow(@Param("it") PerfScore row);

    /** P5 正式冻行窄更新：按真实 ID+原 ETIME，绝不套 FROZEN=0 草稿条件 */
    @Update("UPDATE PERF_SCORE SET VALUESJSON=#{it.valuesjson}, ETIME=#{now}, EUSERKEY=#{editor}, "
            + "EUSERNAME=#{editorName} WHERE ID=#{it.id} AND SHEETID=#{it.sheetid} AND STATE='1' "
            + "AND SUBMITTED='1' AND ETIME=#{expectedEtime}")
    int updateCalibrationValues(@Param("it") PerfScore row, @Param("expectedEtime") String expectedEtime,
                                @Param("now") String now, @Param("editor") String editor,
                                @Param("editorName") String editorName);

    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_SCORE WHERE ID=#{id} AND SHEETID=#{sheetId} AND STATE='1'")
    int deleteCalibrationById(@Param("id") String id, @Param("sheetId") String sheetId);

    /**
     * F3-1 草稿/录入行 upsert（M3，§20.8-3）：业务键 uk_perf_score_biz 冲突则覆盖 VALUESJSON。
     * 仓内 ON DUPLICATE 先例 FlowVariableMapper；不动 SUBMITTED/FROZEN/SCORE——
     * 状态翻转走专门的 mark 方法，引擎投影走 updateScore，职责分离。
     * 服务层保证仅在任务 TSTATE=1 时调用，已交票不会被草稿写覆盖。
     */
    @Insert("INSERT INTO PERF_SCORE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
            + "CYCLEID,SHEETID,GROUPID,UNITID,INDKEY,RATERKEY,DYNID,VALUESJSON,SUBMITTED,FROZEN) VALUES "
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.cusername},#{it.eusername},"
            + "#{it.state},#{it.cycleid},#{it.sheetid},#{it.groupid},#{it.unitid},#{it.indkey},"
            + "#{it.raterkey},#{it.dynid},#{it.valuesjson},'0','0') "
            + "ON DUPLICATE KEY UPDATE VALUESJSON = VALUES(VALUESJSON), ETIME = VALUES(ETIME), "
            + "EUSERKEY = VALUES(EUSERKEY), EUSERNAME = VALUES(EUSERNAME)")
    int upsertDraftRow(@Param("it") PerfScore row);

    /**
     * F3-1 提交翻转（M3）：该任务全部票行 草稿 0→已交 1，人工票提交即锁 FROZEN=1。
     * 期望态 SUBMITTED=0 防重复提交；返行数供服务层校验。
     */
    @Update("UPDATE PERF_SCORE SET SUBMITTED = '1', FROZEN = '1', FREEZETIME = #{now}, ETIME = #{now} "
            + "WHERE STATE = '1' AND SHEETID = #{sheetId} AND UNITID = #{unitId} AND RATERKEY = #{raterKey} "
            + "AND SUBMITTED = '0'")
    int markSubmitted(@Param("sheetId") String sheetId, @Param("unitId") String unitId,
                      @Param("raterKey") String raterKey, @Param("now") String now);

    /**
     * F3-1 撤回/退回翻转（M3）：已交 1→草稿 0，人工票 FROZEN 复位 0、FREEZETIME 置空
     * （专用 SET NULL，避免 SUBMITTED=0+FROZEN=1 矛盾组合，D-28/20.3）。数据行保留不删。
     */
    @Update("UPDATE PERF_SCORE SET SUBMITTED = '0', FROZEN = '0', FREEZETIME = NULL, ETIME = #{now} "
            + "WHERE STATE = '1' AND SHEETID = #{sheetId} AND UNITID = #{unitId} AND RATERKEY = #{raterKey} "
            + "AND SUBMITTED = '1'")
    int markDraft(@Param("sheetId") String sheetId, @Param("unitId") String unitId,
                  @Param("raterKey") String raterKey, @Param("now") String now);

    /** F3-1 撤任务清草稿（M1 挂账提前，§20.4）：物理删该任务未交票，防 uk 撞键与陈旧草稿复活 */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND UNITID = #{unitId} AND RATERKEY = #{raterKey} AND SUBMITTED = '0'")
    int deleteDraftByTask(@Param("sheetId") String sheetId, @Param("unitId") String unitId,
                          @Param("raterKey") String raterKey);

    /**
     * F3-3 附件平衡：删草稿前查回待删行（只取平衡所需两列），供附件归属注销。
     * 与 {@link #deleteDraftByTask} 同 WHERE 口径，必须在同一事务内先查后删。
     */
    @Select("SELECT ID, VALUESJSON FROM PERF_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND UNITID = #{unitId} AND RATERKEY = #{raterKey} AND SUBMITTED = '0'")
    List<PerfScore> listDraftByTask(@Param("sheetId") String sheetId, @Param("unitId") String unitId,
                                    @Param("raterKey") String raterKey);

    /**
     * F3-3 附件平衡：周期物理删前查回全量票行（只取平衡所需两列），供附件归属注销。
     */
    @Select("SELECT ID, VALUESJSON FROM PERF_SCORE WHERE STATE = '1' AND CYCLEID = #{cycleId}")
    List<PerfScore> listIdValuesByCycle(@Param("cycleId") String cycleId);

    /**
     * F3-1 取票（M3，GET /{id}/ticket）：该任务全部票行（含草稿），
     * 固定 INDKEY/DYNID/CTIME/ID 序，前端按指标分组装配；etag 版本取最大 ETIME 在服务层聚合。
     */
    @Select("SELECT * FROM PERF_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} AND UNITID = #{unitId} "
            + "AND RATERKEY = #{raterKey} ORDER BY INDKEY, DYNID, CTIME, ID")
    List<PerfScore> listByTask(@Param("sheetId") String sheetId, @Param("unitId") String unitId,
                               @Param("raterKey") String raterKey);

    /**
     * B 切片（他人动态行灰条附件）：按动态行 ID 集批量取<b>本单元</b>票行。
     * 附件注册锚=票行 ID，而票行 DYNID=perf_dynitem.ID，本查询搭起"动态行→票行"桥。
     * <b>UNITID 为硬条件</b>：uk_perf_score_biz 含 UNITID/RATERKEY，同一 DYNID 跨单元本就有多条票
     * （动态行是组级共享池，他单元评价人可对同一动态行打分），不带单元条件会把他单元附件错挂进
     * 本单元灰条（跨单元信息泄露）。服务层保证 dynIds 非空才调用（空 IN 语法非法），一次 IN 查零 N+1；
     * 显式 ORDER BY 保确定性，与 listByTask 同口径。
     */
    @Select("<script>SELECT * FROM PERF_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND UNITID = #{unitId} AND DYNID IN "
            + "<foreach collection='dynIds' item='id' open='(' separator=',' close=')'>#{id}</foreach> "
            + "ORDER BY INDKEY, DYNID, CTIME, ID</script>")
    List<PerfScore> listByDynIds(@Param("sheetId") String sheetId, @Param("unitId") String unitId,
                                 @Param("dynIds") java.util.Collection<String> dynIds);

    /**
     * F3-1 删动态行硬拦（D-29）：统计其他单元对某动态行的已交引用票。
     * >0 则禁止本人删除该 dynitem 行，服务层据此点名引用单元。
     */
    @Select("SELECT COUNT(1) FROM PERF_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND DYNID = #{dynId} AND SUBMITTED = '1' AND UNITID <> #{unitId}")
    int countDynIdRefFromOtherUnits(@Param("sheetId") String sheetId, @Param("dynId") String dynId,
                                    @Param("unitId") String unitId);

    /** R49 周期删除级联：物理清除该周期全部评分 */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_SCORE WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    /**
     * F6-4 刷新定格守卫：该 sheet×unit 是否已存在定格系统票（关窗后池变更不刷）。
     * 计数语句便于 Mockito 打桩，调用方按 >0 判定。
     */
    @Select("SELECT COUNT(1) FROM PERF_SCORE WHERE SHEETID = #{sheetId} AND UNITID = #{unitId} "
            + "AND RATERKEY = 'NONE' AND FROZEN = '1' AND STATE = '1'")
    int countFrozenSystemTickets(@Param("sheetId") String sheetId, @Param("unitId") String unitId);

    /**
     * F6-5 M2 撤票（单指标）：物理删除该 sheet×unit×指标的未定格系统票。
     * 系统票是池数据的派生物（可随时重取重建），物理删避免 uk_perf_score_biz 占键与陈旧票复活；
     * FROZEN='0' SQL 层硬闸，定格票绝不被作废/停用/重取前置流程删除（refetch 须先破冻结）。
     * 返删除行数，0 行合法（本就无系统票），调用方不做下限断言。
     */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND UNITID = #{unitId} AND RATERKEY = 'NONE' AND DYNID = 'NONE' AND FROZEN = '0' "
            + "AND INDKEY = #{indKey}")
    int retractSystemTicket(@Param("sheetId") String sheetId, @Param("unitId") String unitId,
                            @Param("indKey") String indKey);

    /**
     * F6-5 M2 撤票（整单元，SKIP 结局用）：物理删除该单元全部未定格系统票，定格硬闸同上。
     * 用于空值策略=跳过：整单元不产出任何票，历史系统票必须同步清场，权重才会重新分摊。
     */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND UNITID = #{unitId} AND RATERKEY = 'NONE' AND DYNID = 'NONE' AND FROZEN = '0'")
    int retractSystemTicketsByUnit(@Param("sheetId") String sheetId, @Param("unitId") String unitId);

    /**
     * F6-5 重采破冻结：该单元定格系统票 FROZEN 1→0、FREEZETIME 专用 SET NULL。
     * 只动 RATERKEY/DYNID=NONE 的系统票，人工票提交即锁不在此入口；0 行合法（开窗中本就未定格）。
     */
    @Update("UPDATE PERF_SCORE SET FROZEN = '0', FREEZETIME = NULL, ETIME = #{now} WHERE STATE = '1' "
            + "AND SHEETID = #{sheetId} AND UNITID = #{unitId} "
            + "AND RATERKEY = 'NONE' AND DYNID = 'NONE' AND FROZEN = '1'")
    int unfreezeSystemByUnit(@Param("sheetId") String sheetId, @Param("unitId") String unitId,
                             @Param("now") String now);

    /**
     * F6-5 重采审计快照：查该单元全部系统票（含定格），固定 INDKEY/DYNID/CTIME/ID 序，
     * 供 SCORE_REFETCH 前后值比对，不做任何写入。
     */
    @Select("SELECT * FROM PERF_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} AND UNITID = #{unitId} "
            + "AND RATERKEY = 'NONE' AND DYNID = 'NONE' ORDER BY INDKEY, DYNID, CTIME, ID")
    List<PerfScore> listSystemTicketsByUnit(@Param("sheetId") String sheetId, @Param("unitId") String unitId);

    /**
     * F6-5 进度看板四态：周期内全部系统票（RATERKEY/DYNID=NONE），服务层内存按
     * 评价组×单元×考核表聚合。量级=人数×提取单元×指标，单周期有界，一次查回免 N+1。
     * SRCIDS 空串=默认值票，非空=真实取数；FROZEN=1 配合池行状态映射判定格来源失效。
     */
    @Select("SELECT * FROM PERF_SCORE WHERE STATE = '1' AND CYCLEID = #{cycleId} "
            + "AND RATERKEY = 'NONE' AND DYNID = 'NONE' ORDER BY GROUPID, UNITID, SHEETID, INDKEY, CTIME, ID")
    List<PerfScore> listSystemTicketsByCycle(@Param("cycleId") String cycleId);

    /**
     * F6-4 系统票专用 upsert：RATERKEY='NONE'/DYNID='NONE'，插入即 SUBMITTED='1'、FROZEN='0'，
     * SRCIDS 记来源池行（defval 票为空串）。uk_perf_score_biz 幂等：重取覆盖 VALUESJSON/SRCIDS，
     * 定格守卫（FROZEN=1 跳过）由调用方负责，refetch 须先 unfreeze 再调本语句。
     */
    @Insert("INSERT INTO PERF_SCORE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,"
            + "CYCLEID,SHEETID,GROUPID,UNITID,INDKEY,RATERKEY,DYNID,VALUESJSON,SUBMITTED,FROZEN,SRCIDS) VALUES "
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.cusername},#{it.eusername},'1',"
            + "#{it.cycleid},#{it.sheetid},#{it.groupid},#{it.unitid},#{it.indkey},"
            + "#{it.raterkey},#{it.dynid},#{it.valuesjson},'1','0',#{it.srcids}) "
            //L1 竞态收口：定格（FROZEN=1）的既有行在数据库层拒绝任何刷新覆盖，
            //IF 条件让 ON DUPLICATE 对定格行变成空更新，应用层 countFrozen 守卫之外的第二道闸
            + "ON DUPLICATE KEY UPDATE "
            + "VALUESJSON = IF(FROZEN = '0', VALUES(VALUESJSON), VALUESJSON), "
            + "SRCIDS = IF(FROZEN = '0', VALUES(SRCIDS), SRCIDS), "
            + "ETIME = IF(FROZEN = '0', VALUES(ETIME), ETIME), "
            + "EUSERKEY = IF(FROZEN = '0', VALUES(EUSERKEY), EUSERKEY), "
            + "EUSERNAME = IF(FROZEN = '0', VALUES(EUSERNAME), EUSERNAME)")
    int upsertSystemRow(@Param("it") PerfScore row);

    /** F2c-2 关窗定格（单元维度）：该单元系统票（RATERKEY='NONE'）未定格者 FROZEN 0→1。
     * F3/F6 评分面上线前 0 行生效，F6 初取/刷新票落库后自动接通；人工票提交即锁不在此入口。 */
    @org.apache.ibatis.annotations.Update("UPDATE PERF_SCORE SET FROZEN = '1', FREEZETIME = #{now}, ETIME = #{now} "
            + "WHERE CYCLEID = #{cycleId} AND UNITID = #{unitId} AND STATE = '1' "
            + "AND RATERKEY = 'NONE' AND FROZEN = '0'")
    int freezeSystemByUnit(@Param("cycleId") String cycleId, @Param("unitId") String unitId,
                           @Param("now") String now);

    /**
     * F3-4 任务改派：一条复合 UPDATE 把该任务全部票行换属主，已交行同语句转草稿——
     * SUBMITTED/FROZEN 用 CASE WHEN 只翻 '1' 的行，FREEZETIME 专用 SET NULL，
     * 杜绝"TSTATE=1 待评 + 已锁票行"矛盾组合（审查 S1）。行 ID 不变，附件注册锚不受影响。
     * 0 行合法（源任务无票场景），调用方不做下限断言（审查 L2）。
     */
    @Update("UPDATE PERF_SCORE SET RATERKEY = #{newRater}, "
            + "SUBMITTED = CASE WHEN SUBMITTED = '1' THEN '0' ELSE SUBMITTED END, "
            + "FROZEN = CASE WHEN FROZEN = '1' THEN '0' ELSE FROZEN END, "
            + "FREEZETIME = NULL, ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND CYCLEID = #{cycleId} AND SHEETID = #{sheetId} "
            + "AND UNITID = #{unitId} AND RATERKEY = #{oldRater}")
    int reassignRaterByTask(@Param("cycleId") String cycleId, @Param("sheetId") String sheetId,
                            @Param("unitId") String unitId, @Param("oldRater") String oldRater,
                            @Param("newRater") String newRater,
                            @Param("now") String now, @Param("editor") String editor);
}
