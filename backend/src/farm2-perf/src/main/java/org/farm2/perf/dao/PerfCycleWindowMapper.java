package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfCycleWindow;

import java.util.List;

/**
 * 评价窗口运行态（F2c-2 起每评价人单元一窗）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfCycleWindowMapper extends SuperMapper<PerfCycleWindow> {

    /** 周期内全部窗口行（详情四区/补建过滤/冻结闸；STATE 恒 1） */
    @Select("SELECT * FROM PERF_CYCLE_WINDOW WHERE CYCLEID = #{cycleId} AND STATE = '1' ORDER BY GROUPID, UNITID")
    List<PerfCycleWindow> listByCycle(@Param("cycleId") String cycleId);

    /** P5 评价收口：未关闭窗口数，必须为 0 */
    @Select("SELECT COUNT(1) FROM PERF_CYCLE_WINDOW WHERE CYCLEID=#{cycleId} AND STATE='1' AND WSTATE != '3'")
    int countOpenByCycle(@Param("cycleId") String cycleId);

    /** 启动期窗口待开行批量写入（F2c-2 含 UNITID；500/批，固定列） */
    @Insert("<script>"
            + "INSERT INTO PERF_CYCLE_WINDOW (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,UNITID,GROUPID,WINBEGIN,WINEND) VALUES "
            + "<foreach collection='list' item='it' separator=','>"
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.state},"
            + "#{it.cycleid},#{it.unitid},#{it.groupid},#{it.winbegin},#{it.winend})"
            + "</foreach></script>")
    void batchInsert(@Param("list") List<PerfCycleWindow> list);

    /**
     * 开窗认领（F2c-2 按单元）：WSTATE 1→2，条件 UPDATE 多实例/双击安全，返 0=已开过/不存在。
     */
    @Update("UPDATE PERF_CYCLE_WINDOW SET WSTATE = '2', OPENTIME = #{now}, OPENBY = #{editor}, ETIME = #{now} "
            + "WHERE CYCLEID = #{cycleId} AND UNITID = #{unitId} AND STATE = '1' AND WSTATE = '1'")
    int claimForOpen(@Param("cycleId") String cycleId, @Param("unitId") String unitId,
                     @Param("now") String now, @Param("editor") String editor);

    /**
     * 关窗认领（F2c-2 按单元）：WSTATE 2→3，期望态 WHERE 多实例/双击安全，返 0=已关窗或行不存在。
     */
    @Update("UPDATE PERF_CYCLE_WINDOW SET WSTATE = '3', CLOSETIME = #{now}, ETIME = #{now} "
            + "WHERE CYCLEID = #{cycleId} AND UNITID = #{unitId} AND STATE = '1' AND WSTATE = '2'")
    int claimForClose(@Param("cycleId") String cycleId, @Param("unitId") String unitId,
                      @Param("now") String now, @Param("editor") String editor);

    /**
     * 窗口改期：仅待开（1）/已开（2）可改起止，条件 UPDATE 防并发关窗后误改，返 0=已关定格或行不存在。
     * 不动 WSTATE/OPENTIME/CLOSETIME——已开行改期不影响已物化任务与已交评价单。
     */
    @Update("UPDATE PERF_CYCLE_WINDOW SET WINBEGIN = #{winBegin}, WINEND = #{winEnd}, ETIME = #{now} "
            + "WHERE CYCLEID = #{cycleId} AND UNITID = #{unitId} AND STATE = '1' AND WSTATE IN ('1','2')")
    int reschedule(@Param("cycleId") String cycleId, @Param("unitId") String unitId,
                   @Param("winBegin") String winBegin, @Param("winEnd") String winEnd,
                   @Param("now") String now);

    /**
     * 强停：未关窗口统一置已关并记关窗时间（F1-5；WSTATE 1/2 都收，待开行同连坐；全周期不涉单元维度）
     */
    @Update("UPDATE PERF_CYCLE_WINDOW SET WSTATE = '3', CLOSETIME = #{now}, ETIME = #{now} "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' AND WSTATE IN ('1','2')")
    int closeActiveByCycle(@Param("cycleId") String cycleId, @Param("now") String now, @Param("editor") String editor);

    /**
     * 评价收口自动补关：仅连坐从未开窗（WSTATE=1）的窗口行。
     * 待开窗未物化任何评价任务/系统票/共评定格，无定格动作可做，与强停同口径直接置已关；
     * 已开窗（WSTATE=2）必须走 closeWindow 完整定格链路，不在本语句范围。
     */
    @Update("UPDATE PERF_CYCLE_WINDOW SET WSTATE = '3', CLOSETIME = #{now}, ETIME = #{now} "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' AND WSTATE = '1'")
    int closeUnopenedByCycle(@Param("cycleId") String cycleId, @Param("now") String now);

    /**
     * 两阶段组锁·阶段一（无锁）：取本组窗口行 UNITID 集合，走 idx_pcw_group 快照读不加锁。
     * UNITID/GROUPID 运行期不可变（窗口行只改状态/时间，不增删改单元归属），故快照读取锚安全。
     */
    @Select("SELECT UNITID FROM PERF_CYCLE_WINDOW WHERE CYCLEID = #{cycleId} AND GROUPID = #{groupId} "
            + "AND STATE = '1' ORDER BY UNITID")
    List<String> listUnitIdsByCycleGroup(@Param("cycleId") String cycleId, @Param("groupId") String groupId);

    /**
     * 两阶段组锁·阶段二：按 UNITID 集合走 uk_perf_cycle_window(CYCLEID,UNITID) 唯一索引 FOR UPDATE，
     * 先锁 uk 索引条目、再回表锁主键，多行按 UNITID 固定序——与 lockByUnit/claimForClose 等
     * 全部窗口写路径同一加锁顺序。必须在 @Transactional 内调用。
     */
    @Select("<script>SELECT * FROM PERF_CYCLE_WINDOW WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND UNITID IN "
            + "<foreach collection='unitIds' item='uid' open='(' separator=',' close=')'>#{uid}</foreach> "
            + "ORDER BY UNITID FOR UPDATE</script>")
    List<PerfCycleWindow> lockByUnitIds(@Param("cycleId") String cycleId, @Param("unitIds") List<String> unitIds);

    /**
     * 刀5 审查 M1 修复：末窗判定锁——锁同组全部窗口行（不限 WSTATE，UNITID 固定序防死锁），
     * 调用方在锁内做当前读判定是否全部已关。RR 隔离下普通快照读会让并发双关双双漏冻，
     * 必须 FOR UPDATE 拿当前读并把同组关窗串行化。必须在 @Transactional 内调用。
     *
     * <p>2026-11-20 M1 真机并发复演根治（保留原签名，service 调用点与单测零改动）：
     * 旧实现单条 SQL 按 GROUPID 走 idx_pcw_group 二级索引加锁（先锁 idx_pcw_group 条目再回表主键），
     * 与共评重开 lockByUnit、关窗认领 claimForClose 走 uk 索引的"先 uk 后主键"顺序相反，
     * 同秒并发在同一行上形成 uk↔PRIMARY 交叉等待，真机 1213 死锁（InnoDB LATEST DETECTED DEADLOCK 实证，
     * mock 单测无法模拟索引级加锁）。改为 default 方法两阶段：先无锁取本组 UNITID，再按 uk 唯一索引
     * 加锁——全表加锁/更新路径自此统一为"先 uk 索引、再回表主键、多行 UNITID 字典序"，消除索引级交叉环。
     */
    default List<PerfCycleWindow> lockByCycleGroup(String cycleId, String groupId) {
        List<String> unitIds = listUnitIdsByCycleGroup(cycleId, groupId);
        if (unitIds == null || unitIds.isEmpty()) {
            return List.of();
        }
        return lockByUnitIds(cycleId, unitIds);
    }

    /**
     * 独立审查 M1 修复（2026-11-20）：单元窗口行任意态 FOR UPDATE（共评重开专用）。
     * 共评重开会联动窗口行（已关窗重开/开窗态顺带改期），窗口锁必须前置到任务行锁之前，
     * 与关窗（lockByCycleGroup）/共评保存（lockOpenUnitWindows）的 W→E 锁序同向，
     * 消除重开路径 etask→window 反向边与自动关窗并发成 1213 死锁环。
     * 唯一键 uk_perf_cycle_window(CYCLEID,UNITID) 命中，仅记录锁无间隙锁；必须在 @Transactional 内调用。
     */
    @Select("SELECT * FROM PERF_CYCLE_WINDOW WHERE CYCLEID = #{cycleId} AND UNITID = #{unitId} "
            + "AND STATE = '1' FOR UPDATE")
    PerfCycleWindow lockByUnit(@Param("cycleId") String cycleId, @Param("unitId") String unitId);

    /**
     * F7-S3 刀5b 共评重开：已关窗口（WSTATE=3）重新开窗，给新的未来截止时间，清关窗时间。
     * 期望态 WHERE 防并发：0 行=窗口态已变（被强停/改期），调用方转业务异常整笔回滚。
     * OPENTIME 保留首次开窗值不动。
     */
    @Update("UPDATE PERF_CYCLE_WINDOW SET WSTATE = '2', WINEND = #{winEnd14}, CLOSETIME = NULL, "
            + "ETIME = #{now} WHERE CYCLEID = #{cycleId} AND UNITID = #{unitId} "
            + "AND STATE = '1' AND WSTATE = '3'")
    int reopenWindow(@Param("cycleId") String cycleId, @Param("unitId") String unitId,
                     @Param("winEnd14") String winEnd14, @Param("now") String now);

    /** R49 周期删除级联：物理清除周期全部窗口 */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_CYCLE_WINDOW WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    /**
     * F2c-2 对账悲观锁（单元维度）：锁定入参单元中开窗中（WSTATE=2）的窗口行，FOR UPDATE。
     * 待开（1）归开窗全量物化、已关（3）定格零触碰，均不在此结果集（S2 硬口径）。
     */
    @Select("<script>SELECT * FROM PERF_CYCLE_WINDOW WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND WSTATE = '2' AND UNITID IN "
            + "<foreach collection='unitIds' item='uid' open='(' separator=',' close=')'>#{uid}</foreach> "
            + "ORDER BY UNITID FOR UPDATE</script>")
    List<PerfCycleWindow> lockOpenUnitWindows(@Param("cycleId") String cycleId,
                                              @Param("unitIds") List<String> unitIds);

    /** F2c-2 台账处置门禁（单元维度）：取该单元开窗中（WSTATE=2）窗口行，待开/已关返回 null */
    @Select("SELECT * FROM PERF_CYCLE_WINDOW WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND UNITID = #{unitId} AND WSTATE = '2' LIMIT 1")
    PerfCycleWindow findOpenWindow(@Param("cycleId") String cycleId, @Param("unitId") String unitId);

    /**
     * F3-1 锁空预读（L3，§20.3/§20.8-7）：取该单元任意态窗口行（不限 WSTATE）。
     * lockOpenUnitWindows 只锁 WSTATE=2 返空集时，用本方法非锁预读区分"无窗行/已关窗"，
     * 已关窗按拒绝处理，杜绝无锁放行撤回/退回造成 WSTATE=3+TSTATE=1 悬挂。
     */
    @Select("SELECT * FROM PERF_CYCLE_WINDOW WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND UNITID = #{unitId} LIMIT 1")
    PerfCycleWindow findByUnitAnyState(@Param("cycleId") String cycleId, @Param("unitId") String unitId);

    /*--------------------------------- F5 扫描器候选查询 ------------------------------*/

    /**
     * F5 到点开窗候选（D-77）：待开（WSTATE=1）且窗起已到，JOIN 周期只捞评价阶段 CSTATE 3/4——
     * 确认中（CSTATE=2）的到点窗口静默不捞，确认完成后下一轮自动补开。
     * 定宽 varchar14 字典序=时间序，字符串比较即可（禁用 MySQL 日期函数）；批 50 由扫描器单行隔离。
     */
    @Select("SELECT w.* FROM PERF_CYCLE_WINDOW w "
            + "INNER JOIN PERF_CYCLE c ON c.ID = w.CYCLEID AND c.STATE = '1' "
            + "WHERE w.STATE = '1' AND w.WSTATE = '1' AND w.WINBEGIN <= #{now14} "
            + "AND c.CSTATE IN ('3','4') ORDER BY w.WINBEGIN LIMIT 50")
    List<PerfCycleWindow> findDueOpen(@Param("now14") String now14);

    /**
     * F5 到点关窗候选：已开（WSTATE=2）且窗止已过，同样只捞评价阶段周期
     * （强停后窗口已被 closeActiveByCycle 置 3，天然不命中）。
     */
    @Select("SELECT w.* FROM PERF_CYCLE_WINDOW w "
            + "INNER JOIN PERF_CYCLE c ON c.ID = w.CYCLEID AND c.STATE = '1' "
            + "WHERE w.STATE = '1' AND w.WSTATE = '2' AND w.WINEND <= #{now14} "
            + "AND c.CSTATE IN ('3','4') ORDER BY w.WINEND LIMIT 50")
    List<PerfCycleWindow> findDueClose(@Param("now14") String now14);

    /**
     * F5 催办车道全集：所有评价阶段周期下开窗中（WSTATE=2）的窗口行。
     * 催办天数 N 是项目级配置、因项目而异，无法一条 SQL 带 N 过滤，故全量捞回 Java 判定
     * （量级=在途开窗数，有限集合，LIMIT 200 兜底）；已关窗 WSTATE=3 天然排除，不会对截止后窗口催办。
     */
    @Select("SELECT w.* FROM PERF_CYCLE_WINDOW w "
            + "INNER JOIN PERF_CYCLE c ON c.ID = w.CYCLEID AND c.STATE = '1' "
            + "WHERE w.STATE = '1' AND w.WSTATE = '2' AND c.CSTATE IN ('3','4') "
            + "ORDER BY w.WINEND LIMIT 200")
    List<PerfCycleWindow> listOpenForWarn();
}
