package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.dto.rater.SheetUnitKey;

import java.util.List;

/**
 * 评价任务（P4-F1）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfEtaskMapper extends SuperMapper<PerfEtask> {

    /**
     * 开窗任务批量物化（F2a-2，500/批）：固定列多值 INSERT。
     * 调用方负责预生成 ID、initInsertBean；SUBMITTIME 不带落 NULL。
     * 幂等由窗口条件认领（WSTATE 1→2）保证：同组重入不再物化，uk_perf_etask_biz 为双保险。
     */
    @Insert("<script>INSERT INTO PERF_ETASK "
            + "(ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,NOTE,"
            + "CYCLEID,SHEETID,GROUPID,UNITID,RATERKEY,RATERNAME,ANONYMOUS,TSTATE,WARNED) VALUES "
            + "<foreach collection='list' item='it' separator=','>"
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},"
            + "#{it.cusername},#{it.eusername},#{it.state},#{it.note},"
            + "#{it.cycleid},#{it.sheetid},#{it.groupid},#{it.unitid},"
            + "#{it.raterkey},#{it.ratername},#{it.anonymous},#{it.tstate},#{it.warned})"
            + "</foreach></script>")
    void batchInsert(@Param("list") List<PerfEtask> list);

    /**
     * 强停：未交任务（TSTATE=1）统一关闭（F1-5，详设 §2.2）；
     * 已交（2）/跳过（3）保留原态，强停不清数据只封流程。
     * F3-4：同语句清 REOPENFLAG/FORCEFLAG——重开特许后又强停的任务可达此句，
     * 不清标记会让看板"待再关闭"角标在已终结任务上常亮（审查 M1）。
     */
    @Update("UPDATE PERF_ETASK SET TSTATE = '4', REOPENFLAG = '0', FORCEFLAG = '0', "
            + "ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE CYCLEID = #{cycleId} AND TSTATE = '1'")
    int closeUnsubmittedByCycle(@Param("cycleId") String cycleId,
                                @Param("now") String now, @Param("editor") String editor);

    /** P5 评价收口：仍待评价任务数，必须为 0 */
    @Select("SELECT COUNT(1) FROM PERF_ETASK WHERE CYCLEID=#{cycleId} AND STATE='1' AND TSTATE='1'")
    int countPendingByCycle(@Param("cycleId") String cycleId);

    /** R49 周期删除级联：物理清除该周期全部评价任务 */
    @Delete("DELETE FROM PERF_ETASK WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    /**
     * F2c-2 关窗定格（单元维度）：该评价人单元未交任务 TSTATE 1→4，不波及同组其他单元；
     * 已交(2)/跳过占位(3)/已关闭(4) 不动。与强停全周期口径 {@link #closeUnsubmittedByCycle} 区分。
     */
    @Update("UPDATE PERF_ETASK SET TSTATE = '4', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE CYCLEID = #{cycleId} AND UNITID = #{unitId} AND STATE = '1' AND TSTATE = '1'")
    int closeUnsubmittedByCycleUnit(@Param("cycleId") String cycleId, @Param("unitId") String unitId,
                                    @Param("now") String now, @Param("editor") String editor);

    /**
     * F2b-2 对账基准：按（考核表,单元）成对键查存量任务，全 TSTATE 取数不带状态过滤——
     * 已提交(2)/已关闭(4) 行必须对 diff 可见，否则撤除时只以 uk 冲突的裸 SQL 异常冒出。
     * 行构造器 IN 为成对语义，避免两个独立 IN 的笛卡尔积误命中；空集合服务层短路。
     */
    @Select("<script>SELECT * FROM PERF_ETASK WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND (SHEETID, UNITID) IN "
            + "<foreach collection='keys' item='k' open='(' separator=',' close=')'>"
            + "(#{k.sheetId},#{k.unitId})</foreach></script>")
    List<PerfEtask> listByKeys(@Param("cycleId") String cycleId,
                               @Param("keys") List<SheetUnitKey> keys);

    /**
     * F2b-2 撤任务物理窄删（开窗中名单联动）：仅删骨架有效行，500/批由服务层切分。
     * TSTATE IN ('1','3') SQL 硬守卫（代码审查 S1）：已提交(2)/已关闭(4) 即使混进入参也不删，
     * 防"快照后并发提交"的 TOCTOU——当前读在锁等待后按最新行重算 WHERE，无此守卫会物理删掉刚提交的任务。
     * 四个生产调用点（对账/台账指派/跳过/恢复）入参均只含待评(1)真人任务或占位(3)，守卫纯增益。
     * 服务层必须比对返行数与预期，少删按并发冲突整笔回滚。
     */
    @Delete("<script>DELETE FROM PERF_ETASK WHERE STATE = '1' AND TSTATE IN ('1','3') AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int deleteByIds(@Param("ids") List<String> ids);

    /**
     * F2b-2 关闭任务重开（自动通道：对账/集合编辑/台账指派三处调用）：
     * 期望态 TSTATE=4 条件 UPDATE。F3-4（N8）起追加 CLOSESOURCE='1' 谓词——
     * 自动通道永不恢复管理员人工关闭票（CLOSESOURCE=2），人工纠错只能走 090 专用重开端点；
     * F3-4 后 WSTATE=2 下 TSTATE=4 已可达（人工关闭不关窗），原"不可达"前提过时。
     * 调用方必须比对返行数与入参数，不符=混有人工关闭任务，点名整笔回滚防假成功。
     */
    @Update("<script>UPDATE PERF_ETASK SET TSTATE = '1', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND TSTATE = '4' AND CLOSESOURCE = '1' AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int reopenByIds(@Param("ids") List<String> ids,
                    @Param("now") String now, @Param("editor") String editor);

    /**
     * F2a-3 台账分页富化：按（考核表,单元）成对键查当前在评真人任务（待评/已交），
     * 排除 NONE 占位与 TSTATE=4 关闭任务（关闭者不再是当前评价人）；空集合服务层短路。
     */
    @Select("<script>SELECT SHEETID AS SID, UNITID AS UID, RATERKEY, RATERNAME FROM PERF_ETASK "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' AND RATERKEY &lt;&gt; 'NONE' "
            + "AND TSTATE IN ('1','2') AND (SHEETID, UNITID) IN "
            + "<foreach collection='keys' item='k' open='(' separator=',' close=')'>"
            + "(#{k.sheetId},#{k.unitId})</foreach></script>")
    List<java.util.Map<String, Object>> listAssigneesByKeys(@Param("cycleId") String cycleId,
                                                            @Param("keys") List<SheetUnitKey> keys);

    /**
     * F3-1 正式侧 Provider 匿名脱敏（工程审查 L7）：周期内全部有效任务，
     * Provider 构造 (sheetId,unitId,raterKey)→ANONYMOUS 映射，匿名单元票的 raterKey 置空。
     */
    @Select("SELECT * FROM PERF_ETASK WHERE CYCLEID = #{cycleId} AND STATE = '1'")
    List<PerfEtask> listByCycle(@Param("cycleId") String cycleId);

    /**
     * F3-1 同任务写串行锁（S2，代码审查）：事务内 SELECT ... FOR UPDATE 锁 etask 行，
     * 双击/多设备并发 saveDraft 互斥，防 dynitem 无 uk 下重复插入与全量覆盖漏删。
     * 必须在 @Transactional 内调用，锁随事务提交释放。
     */
    @Select("SELECT * FROM PERF_ETASK WHERE ID = #{id} AND STATE = '1' FOR UPDATE")
    PerfEtask lockById(@Param("id") String id);

    /**
     * F3-1 填写顺序护栏（D-26）：该考核表在给定源单元集合中，仍存在真人待评任务
     * （RATERKEY≠NONE 且 TSTATE=1）的单元去重列表。返回非空=护栏未就绪，
     * 服务层据此置灰/硬校，FORCEFLAG=1 或管理员强制放行可旁路。空集合入参由服务层短路。
     */
    @Select("<script>SELECT DISTINCT UNITID FROM PERF_ETASK WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND RATERKEY &lt;&gt; 'NONE' AND TSTATE = '1' AND UNITID IN "
            + "<foreach collection='unitIds' item='uid' open='(' separator=',' close=')'>#{uid}</foreach></script>")
    List<String> listBlockingPrereqUnits(@Param("sheetId") String sheetId,
                                         @Param("unitIds") List<String> unitIds);

    /**
     * F3-1 skippedUnitIds 第一来源（P4-详设 §7.4/§20.8-4）：本周期跳过任务（TSTATE=3，
     * 含 FAILSAFE 跳过的 NONE 占位）所属单元去重。与 PerfResolveFailMapper.listSkippedUnitIds
     * 在 Service 层 Java 内存并集，不写跨表 SQL。单值列直接返 String，避开泛型 Map 坑。
     */
    @Select("SELECT DISTINCT UNITID FROM PERF_ETASK "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' AND TSTATE = '3'")
    List<String> listSkippedUnitIds(@Param("cycleId") String cycleId);

    /**
     * F3-1 提交认领（M3）：待评 1→已交 2。WHERE 带属主 RATERKEY+期望态，
     * 0 行=任务不存在/非本人/状态已变（并发提交或已撤回），服务层转"无权操作或状态已变更"。
     */
    @Update("UPDATE PERF_ETASK SET TSTATE = '2', SUBMITTIME = #{now}, ETIME = #{now}, EUSERKEY = #{raterKey} "
            + "WHERE STATE = '1' AND ID = #{id} AND RATERKEY = #{raterKey} AND TSTATE = '1'")
    int claimSubmit(@Param("id") String id, @Param("raterKey") String raterKey, @Param("now") String now);

    /**
     * F3-1 本人撤回认领（M3）：已交 2→待评 1，属主+期望态双闸。
     * SUBMITTIME 专用 SET NULL（SuperDao 通用 update 跳 null 列）；TOTALSCORE 重算由 afterCommit 处理。
     */
    @Update("UPDATE PERF_ETASK SET TSTATE = '1', SUBMITTIME = NULL, ETIME = #{now}, EUSERKEY = #{raterKey} "
            + "WHERE STATE = '1' AND ID = #{id} AND RATERKEY = #{raterKey} AND TSTATE = '2'")
    int claimWithdraw(@Param("id") String id, @Param("raterKey") String raterKey, @Param("now") String now);

    /**
     * F3-1 管理员退回认领（M3，点码 089）：已交 2→待评 1，不校验属主（管理员权限在 Controller 闸）。
     * 退回原因同语句落 NOTE（纯人类文本，机器标记走 REOPENFLAG/FORCEFLAG），清 SUBMITTIME。
     */
    @Update("UPDATE PERF_ETASK SET TSTATE = '1', SUBMITTIME = NULL, NOTE = #{reason}, "
            + "ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND ID = #{id} AND TSTATE = '2'")
    int claimReturn(@Param("id") String id, @Param("reason") String reason,
                    @Param("now") String now, @Param("editor") String editor);

    /**
     * F3-1 提交成功后清机器标记（M3c-4，代码审查必做项）：FORCEFLAG/REOPENFLAG 同事务置 0、
     * NOTE 置 NULL（退票原因不残留到 029 列表）。NOTE 清空必须专用 SET NULL——
     * SuperDao 通用 update 跳 null 列。0 行=任务已变，调用方断言 1 行。
     */
    @Update("UPDATE PERF_ETASK SET FORCEFLAG = '0', REOPENFLAG = '0', NOTE = NULL, "
            + "ETIME = #{now}, EUSERKEY = #{editor} WHERE STATE = '1' AND ID = #{id}")
    int clearSubmitFlags(@Param("id") String id, @Param("now") String now, @Param("editor") String editor);

    /**
     * F3-1 护栏强制放行（D-37，点码 091）：FORCEFLAG=1，按任务一次性，
     * 提交成功后由 {@link #clearSubmitFlags} 清 0。仅待评 TSTATE=1 可设，
     * 重复设置幂等（已为 1 仍命中 1 行）；0 行=任务不存在/已交/已关闭。
     */
    @Update("UPDATE PERF_ETASK SET FORCEFLAG = '1', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND ID = #{id} AND TSTATE = '1'")
    int forceFlag(@Param("id") String id, @Param("now") String now, @Param("editor") String editor);

    /**
     * F3-2a M3（D-40）有效票轻量计数：同考核表+单元下真人已交任务数
     * （TSTATE='2' 且 RATERKEY≠NONE）。撤回确认框"撤回后有效票 X/下限 Y"取数口；
     * 提交口必填硬校+覆盖性核对下残票已交不可达，COUNT 与引擎有效票在可达状态下等价。
     */
    //裸 @Select（非 <script>）不做 XML 实体转义，不等号直接写 <>（script 内才用 !=/&lt;&gt;）
    @Select("SELECT COUNT(1) FROM PERF_ETASK WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND UNITID = #{unitId} AND TSTATE = '2' AND RATERKEY <> 'NONE'")
    int countValidVotes(@Param("sheetId") String sheetId, @Param("unitId") String unitId);

    /**
     * F2a-3 进度看板：按 评价组×单元 条件聚合一次扫出。NONE 占位=跳过（TSTATE=3），
     * 真人任务按任务态分待评/已交/关闭；应评=三类真人任务之和（含关闭任务，关闭仍是应评事实）。
     */
    @Select("SELECT GROUPID AS GID, UNITID AS UID, "
            + "SUM(CASE WHEN RATERKEY = 'NONE' THEN 1 ELSE 0 END) AS EXEMPT_CNT, "
            + "SUM(CASE WHEN RATERKEY <> 'NONE' AND TSTATE = '1' THEN 1 ELSE 0 END) AS PENDING_CNT, "
            + "SUM(CASE WHEN RATERKEY <> 'NONE' AND TSTATE = '2' THEN 1 ELSE 0 END) AS SUBMITTED_CNT, "
            + "SUM(CASE WHEN RATERKEY <> 'NONE' AND TSTATE = '4' THEN 1 ELSE 0 END) AS CLOSED_CNT, "
            //F3-4 D-61：待再关闭=重开特许且仍待评；带 TSTATE='1' 护栏，标记残留的已关闭票不点亮角标
            + "SUM(CASE WHEN REOPENFLAG = '1' AND TSTATE = '1' THEN 1 ELSE 0 END) AS REOPEN_CNT "
            + "FROM PERF_ETASK WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "GROUP BY GROUPID, UNITID")
    List<java.util.Map<String, Object>> statsProgressByCycle(@Param("cycleId") String cycleId);

    /*--------------------------------- F3-4 管理员任务纠错 ------------------------------*/

    /**
     * F3-4 统一重开认领（点码 090）：已交(2)/已关闭(4) → 待评(1)，同语句置重开特许标记，
     * SUBMITTIME 专用 SET NULL（SuperDao 通用 update 跳 null 列），NOTE 显式落参——
     * reason 传 null 即清空旧退票/关闭文本，不留残留。不带 CLOSESOURCE 谓词：
     * 人工关错了，手动纠错通道本身要能救回（与自动通道 reopenByIds 的双轨语义）。
     * 0 行=任务态已变，调用方断言 1 行。
     */
    @Update("UPDATE PERF_ETASK SET TSTATE = '1', REOPENFLAG = '1', SUBMITTIME = NULL, "
            + "NOTE = #{reason}, ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND ID = #{id} AND TSTATE IN ('2','4')")
    int claimReopen(@Param("id") String id, @Param("now") String now,
                    @Param("editor") String editor, @Param("reason") String reason);

    /**
     * F3-4 人工关闭认领（点码 090）：待评(1) → 已关闭(4)，CLOSESOURCE=2 与关窗定格区分，
     * 同语句清 REOPENFLAG/FORCEFLAG 杜绝标记残留点亮看板角标（审查 M1），NOTE 显式落参。
     * 0 行=任务态已变，调用方断言 1 行。
     */
    @Update("UPDATE PERF_ETASK SET TSTATE = '4', CLOSESOURCE = '2', REOPENFLAG = '0', FORCEFLAG = '0', "
            + "NOTE = #{reason}, ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND ID = #{id} AND TSTATE = '1'")
    int claimManualClose(@Param("id") String id, @Param("now") String now,
                         @Param("editor") String editor, @Param("reason") String reason);

    /**
     * F3-4 任务改派认领（点码 090，审查 S1 重写）：换评价人的同时把任务归一到待评(1)——
     * 只换 RATERKEY 不动 TSTATE 会让新人 /mine 看不到票、claimSubmit 不认、看板虚计已交。
     * SUBMITTIME 置空；REOPENFLAG 由服务层按窗口态显式给定（关窗 3→'1' 特许、开窗 2→'0'），
     * 落实 D-34 标记随任务迁移；CLOSESOURCE 复位 '1'，新人后续被关窗按定格口径走。
     * 0 行=任务态已变，调用方断言 1 行；uk 撞键由服务层预检+DuplicateKeyException 双保险。
     */
    @Update("UPDATE PERF_ETASK SET RATERKEY = #{newRater}, RATERNAME = #{newName}, TSTATE = '1', "
            + "SUBMITTIME = NULL, REOPENFLAG = #{reopenFlag}, CLOSESOURCE = '1', "
            + "ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND ID = #{id} AND TSTATE IN ('1','2','4')")
    int reassignRater(@Param("id") String id, @Param("newRater") String newRater,
                      @Param("newName") String newName, @Param("reopenFlag") String reopenFlag,
                      @Param("now") String now, @Param("editor") String editor);

    /**
     * F7-S3 刀5b 共评单人指派：只过户责任人两列，不动任务态/特许标记/票/动态行
     * （共评值在 perf_shared_score 无评价人维度、dynitem 属主钉 SHARED）。
     * 仅待评(1)可过户，已交/已关须先走重开；0 行=任务态已变，调用方转业务异常。
     */
    @Update("UPDATE PERF_ETASK SET RATERKEY = #{newRater}, RATERNAME = #{newName}, "
            + "ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND ID = #{id} AND TSTATE = '1'")
    int reassignSharedRater(@Param("id") String id, @Param("newRater") String newRater,
                            @Param("newName") String newName,
                            @Param("now") String now, @Param("editor") String editor);

    /**
     * F3-4 改派撞键预检：uk_perf_etask_biz(SHEETID,UNITID,RATERKEY) 不含 STATE，
     * 目标人在同（考核表,单元）已有任意态任务即会撞键，提前点名友好报错。
     * 预检与 UPDATE 间存在竞态窗口，DuplicateKeyException 兜底仍由服务层保留。
     */
    @Select("SELECT COUNT(1) FROM PERF_ETASK WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND UNITID = #{unitId} AND RATERKEY = #{raterKey}")
    int existsByBizKey(@Param("sheetId") String sheetId, @Param("unitId") String unitId,
                       @Param("raterKey") String raterKey);

    /**
     * F3-4 D-62 兄弟任务守卫：该评价人在同（考核表,评价组）下、排除当前任务后，
     * 仍有在途（待评1/已交2）任务的数量。动态行是组级共享池（作用域不含单元），
     * 有兄弟在途时改派过户/人工关闭清草稿会误伤兄弟任务，服务层据此拦截点名。
     */
    @Select("SELECT COUNT(1) FROM PERF_ETASK WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND GROUPID = #{groupId} AND RATERKEY = #{raterKey} "
            + "AND TSTATE IN ('1','2') AND ID <> #{excludeEtaskId}")
    int countSiblingTasks(@Param("sheetId") String sheetId, @Param("groupId") String groupId,
                          @Param("raterKey") String raterKey, @Param("excludeEtaskId") String excludeEtaskId);

    /**
     * F3-4 再关闭清残留（D-34，M2）：同考核表全部重开特许标记置 0，不限任务态（连残留一起清），
     * 无标记时 0 行合法，调用方不校验返行数。
     */
    @Update("UPDATE PERF_ETASK SET REOPENFLAG = '0', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND SHEETID = #{sheetId} AND REOPENFLAG = '1'")
    int clearReopenFlagsBySheet(@Param("sheetId") String sheetId, @Param("now") String now,
                                @Param("editor") String editor);

    /*--------------------------------- F5 扫描器催办与关窗 ------------------------------*/

    /**
     * F5 催办候选（D-78）：指定开窗中单元内、真人（RATERKEY!=NONE）待评且未催办过的票。
     * WSTATE=2 的窗口闸由服务层保证（只对 findDueClose/在途开窗单元调用）；NONE 占位/系统票/
     * 已交/跳过/已关闭天然不命中。
     */
    @Select("SELECT * FROM PERF_ETASK WHERE STATE = '1' AND CYCLEID = #{cycleId} AND UNITID = #{unitId} "
            + "AND TSTATE = '1' AND WARNED = '0' AND RATERKEY != 'NONE'")
    List<PerfEtask> findWarnCandidates(@Param("cycleId") String cycleId, @Param("unitId") String unitId);

    /**
     * F5 催办认领：WARNED 0→1 条件 UPDATE，多实例/多轮扫描只一行成功，返 0=已被抢发，跳过不发事件。
     */
    @Update("UPDATE PERF_ETASK SET WARNED = '1', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND ID = #{id} AND WARNED = '0'")
    int claimWarned(@Param("id") String id, @Param("now") String now, @Param("editor") String editor);

    /**
     * F5 催办标记批量复位（D-78 挂点①窗口改期）：该单元已催过的票重置为未催，按新窗时间可再催一次。
     * 带 WARNED='1' 谓词减少无效写入；0 行=本就无已催票，合法。
     */
    @Update("UPDATE PERF_ETASK SET WARNED = '0', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND CYCLEID = #{cycleId} AND UNITID = #{unitId} AND WARNED = '1'")
    int resetWarnedByWindow(@Param("cycleId") String cycleId, @Param("unitId") String unitId,
                            @Param("now") String now, @Param("editor") String editor);

    /**
     * F5 催办标记单票复位（D-78 挂点②任务重开、③任务改派）：新人接手视同新周期待办，可再被催。
     */
    @Update("UPDATE PERF_ETASK SET WARNED = '0', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND ID = #{id}")
    int resetWarnedByTask(@Param("id") String id, @Param("now") String now,
                          @Param("editor") String editor);

    /**
     * F5 关窗逐人事件名单（D-79，TASK.CLOSE 先查后关）：本单元即将被 closeUnsubmittedByCycleUnit
     * 1→4 关闭的真人待评票；NONE 占位不发事件故排除。必须在关窗 UPDATE 之前同事务调用。
     */
    @Select("SELECT * FROM PERF_ETASK WHERE STATE = '1' AND CYCLEID = #{cycleId} AND UNITID = #{unitId} "
            + "AND TSTATE = '1' AND RATERKEY != 'NONE'")
    List<PerfEtask> findRealOpenTasksBeforeClose(@Param("cycleId") String cycleId,
                                                 @Param("unitId") String unitId);

    /**
     * 动态行同单元可见性（刀7 修复）：某考核表某单元当前有效任务的全部真人评价人 key（去重）。
     * 动态行注册表 PERF_DYNITEM 按组共享且无单元列，票视图据此把他人正式行限定在同单元评价人内——
     * 跨单元评价人的正式行走 SHOWUNITS 前排回显通道，不混入"已提交行（只读）"灰条；NONE 占位排除。
     */
    @Select("SELECT DISTINCT RATERKEY FROM PERF_ETASK WHERE STATE = '1' "
            + "AND CYCLEID = #{cycleId} AND SHEETID = #{sheetId} AND UNITID = #{unitId} "
            + "AND RATERKEY != 'NONE'")
    List<String> listRaterKeysByUnit(@Param("cycleId") String cycleId,
                                     @Param("sheetId") String sheetId,
                                     @Param("unitId") String unitId);

    /*--------------------------------- P6-4 门户绩效待办（E1） ---------------------------------*/

    /**
     * 门户员工待办·待评票数：属主硬条 RATERKEY=我，仅有效骨架（STATE=1）待评（TSTATE=1）。
     * 关窗后带重开特许的补评票仍为 TSTATE=1，自然计入；归档周期在线行已物理清理，
     * JOIN 周期 ARCHSTATE=0 仅作一致性双保险。
     */
    @Select("SELECT COUNT(1) FROM PERF_ETASK E "
            + "JOIN PERF_CYCLE C ON C.ID = E.CYCLEID AND C.STATE = '1' AND C.ARCHSTATE = '0' "
            + "WHERE E.STATE = '1' AND E.TSTATE = '1' AND E.RATERKEY = #{login}")
    int countMyPendingEtask(@Param("login") String login);

    /**
     * 门户员工待办·待评明细（与 {@link #countMyPendingEtask} 同谓词）。
     * JOIN 一次取齐周期名/方案名/被评人/组名/单元名/组型，服务层按组型派生 FILLMODE 供前端共评分流；
     * 注销组/单元 LEFT JOIN 落空时名称为 null，组型 null 由前端兜底环评窗。
     * 方案名同走 LEFT JOIN（项目软删落空为 null），门户待办以方案名为首标题、周期名降副行。
     */
    @Select("SELECT E.ID AS ETASKID, E.CYCLEID AS CYCLEID, E.SHEETID AS SHEETID, "
            + "E.GROUPID AS GROUPID, E.UNITID AS UNITID, E.RATERKEY AS RATERKEY, E.TSTATE AS TSTATE, "
            + "C.NAME AS CYCLENAME, P.NAME AS PROJECTNAME, S.OBJNAME AS OBJNAME, "
            + "G.NAME AS GROUPNAME, G.GROUPTYPE AS GROUPTYPE, U.NAME AS UNITNAME "
            + "FROM PERF_ETASK E "
            + "JOIN PERF_CYCLE C ON C.ID = E.CYCLEID AND C.STATE = '1' AND C.ARCHSTATE = '0' "
            + "LEFT JOIN PERF_PROJECT P ON P.ID = C.PROJECTID AND P.STATE = '1' "
            + "LEFT JOIN PERF_SHEET S ON S.ID = E.SHEETID AND S.STATE = '1' "
            + "LEFT JOIN PERF_GROUP G ON G.ID = E.GROUPID AND G.STATE = '1' "
            + "LEFT JOIN PERF_EUNIT U ON U.ID = E.UNITID AND U.STATE = '1' "
            + "WHERE E.STATE = '1' AND E.TSTATE = '1' AND E.RATERKEY = #{login} "
            + "ORDER BY E.CTIME DESC, E.ID")
    List<java.util.Map<String, Object>> listMyPendingEtask(@Param("login") String login);

    /**
     * P6-4 第三刀·绩效驾驶舱全局 KPI：在途周期内真人评价票（RATERKEY&lt;&gt;'NONE'）统计，一条 SQL 出两数。
     * total=有效评价票总数；submitted=已提交票（TSTATE='2'，不含跳过 3/关闭 4），
     * 供评价完成率=submitted/total。恒返一行，无票时 SUM 为 NULL（服务层归 0）。
     */
    @Select("SELECT COUNT(1) AS total, "
            + "COALESCE(SUM(CASE WHEN E.TSTATE = '2' THEN 1 ELSE 0 END), 0) AS submitted "
            + "FROM PERF_ETASK E "
            + "JOIN PERF_CYCLE C ON C.ID = E.CYCLEID AND C.STATE = '1' AND C.ARCHSTATE = '0' "
            + "AND C.CSTATE IN ('2','3','4','5','6','7') "
            + "WHERE E.STATE = '1' AND E.RATERKEY <> 'NONE'")
    java.util.Map<String, Object> countPortalEtaskStats();
}
