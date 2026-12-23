package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfCycle;

import java.util.List;
import java.util.Map;

/**
 * 考核周期（P4-F1）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfCycleMapper extends SuperMapper<PerfCycle> {

    /**
     * F3-2a M3 批量按 ID 取周期名称（/mine 富化防逐行 N+1）。刻意只取 ID/NAME 两列：
     * CONFJSON 是 mediumtext（每行可达数百 KB，queryData 都专门 ignore），富化场景禁带出。
     * script 块内不等号写 !=（裸 &lt;&gt; 启动期 SAX 炸）。
     */
    @Select({"<script>SELECT ID, NAME FROM PERF_CYCLE WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='i' open='(' separator=',' close=')'>#{i}</foreach>",
            "</script>"})
    List<PerfCycle> findByIds(@Param("ids") List<String> ids);

    /**
     * 申诉列表方案名富化专用窄查：只取 ID/PROJECTID 两列（不碰 findByIds 的 ID/NAME 形状，
     * 也不拖 CSTATE/CONFJSON）。调用端再经 PerfProjectDao.findBriefByIds 批量翻译项目名，
     * 软删项目落空由调用端按 null 处理。script foreach，空集合由 Dao 短路。
     */
    @Select({"<script>SELECT ID, PROJECTID FROM PERF_CYCLE WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='cid' open='(' separator=',' close=')'>#{cid}</foreach></script>"})
    List<PerfCycle> findProjectIdByIds(@Param("ids") List<String> ids);

    /**
     * 申诉处理台任务列表专用：在两列富化形状上补 CSTATE——writable 派生与只读白话原因
     * 都要读周期态，复用 findByIds 会拿到 cstate=null，Set.of 集合 contains(null) 直接 NPE。
     * 仍不带 CONFJSON（mediumtext），与 findConfirmBriefByIds 的六列形状区分，按最小取列原则独立成方法。
     */
    @Select({"<script>SELECT ID, NAME, CSTATE FROM PERF_CYCLE WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='i' open='(' separator=',' close=')'>#{i}</foreach>",
            "</script>"})
    List<PerfCycle> findIdNameCstateByIds(@Param("ids") List<String> ids);

    /**
     * 结果列表等次翻译专用：与上方两列轻量富化查询严格区分，必须带回 CONFJSON 冻结快照。
     * 仅在绩效公示/我的绩效确需解析等次字典时调用，禁止拿去替换普通列表的轻量查询。
     */
    @Select({"<script>SELECT ID, NAME, CONFJSON FROM PERF_CYCLE WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>",
            "</script>"})
    List<PerfCycle> findSnapshotsByIds(@Param("ids") List<String> ids);

    /** 活动周期（ACTIVEGUARD='1'；uk_perf_cycle_active 保证至多一条） */
    @Select("SELECT * FROM PERF_CYCLE WHERE PROJECTID = #{projectId} "
            + "AND ACTIVEGUARD = '1' AND STATE = '1' LIMIT 1")
    PerfCycle findActiveByProject(@Param("projectId") String projectId);

    /** 终态（7已发布/8已强停）同名/同名重启系列周期数：含 -重启M 前缀防计数停在 2（审查 M3） */
    @Select("SELECT COUNT(1) FROM PERF_CYCLE WHERE PROJECTID = #{projectId} "
            + "AND CSTATE IN ('7','8') AND STATE = '1' "
            + "AND (NAME = #{name} OR NAME LIKE CONCAT(#{name}, '-重启%'))")
    int countTerminalSameName(@Param("projectId") String projectId, @Param("name") String name);

    /**
     * 新周期启动：同项目其他周期 ISLATEST 统一翻 0（含强停保留者，详设 §5.4）。
     * 专用窄更新并刷 ETIME（通用 update 跳 null 列，且此处只翻标记不动他列）。
     */
    //裸 @Update（非 <script>）不做 XML 实体转义，不等号直接写 <>（script 内才用 &lt;&gt;）
    @Update("UPDATE PERF_CYCLE SET ISLATEST = '0', ETIME = #{now} "
            + "WHERE PROJECTID = #{projectId} AND ID <> #{excludeId} AND ISLATEST = '1'")
    int flipOthersLatest(@Param("projectId") String projectId,
                         @Param("excludeId") String excludeId,
                         @Param("now") String now);

    /**
     * 刀5 审查 M2 修复：周期行悲观锁，纠错动作（重开）与强停在本行串行化。
     * 必须在 @Transactional 内调用，行不存在/已删返 null。
     */
    @Select("SELECT * FROM PERF_CYCLE WHERE ID = #{id} AND STATE = '1' FOR UPDATE")
    PerfCycle lockById(@Param("id") String id);

    /**
     * 强停（F1-5，详设 §2.2 2~6→8）：终态 8 + ACTIVEGUARD 置 NULL。
     * 必须专用 SQL——SuperDao 通用 update 跳过 null 列，ACTIVEGUARD 永远清不掉；
     * 期望态 WHERE 防并发双停（返回 0 行=已终态或不存在，由服务层分流文案）。
     */
    @Update("UPDATE PERF_CYCLE SET CSTATE = '8', ACTIVEGUARD = NULL, ETIME = #{now}, "
            + "EUSERKEY = #{editor} WHERE ID = #{id} AND STATE = '1' AND CSTATE IN ('2','3','4','5','6')")
    int stopCycle(@Param("id") String id, @Param("now") String now, @Param("editor") String editor);

    /**
     * R48 导航徽标：各项目的有效周期数（PROJECTID→CNT；无周期的项目不出现，前端按 0 兜底）。
     */
    @Select("SELECT PROJECTID, COUNT(1) AS CNT FROM PERF_CYCLE "
            + "WHERE STATE = '1' AND ARCHSTATE=#{archiveScope} GROUP BY PROJECTID")
    List<Map<String, Object>> countByProject(@Param("archiveScope") String archiveScope);

    /**
     * 首组开窗成功：周期 3 执行中→4 评价中（F2a-2）。
     * 条件 UPDATE 幂等——后续组开窗时周期已是 4，返 0 行不报错。
     */
    @Update("UPDATE PERF_CYCLE SET CSTATE = '4', ETIME = #{now} "
            + "WHERE ID = #{id} AND STATE = '1' AND CSTATE = '3'")
    int advanceCycleToEval(@Param("id") String id, @Param("now") String now);

    /*================================= F1b 目标确认（D-71~D-73） =================================*/

    /**
     * F1b 确认列表富化专用窄查：只取 ID/NAME/PROJECTID/CONFIRMDEADLINE/CSTATE/BEGINDATE/ENDDATE
     * （不碰 etask 共享的 findByIds 两列形状）。
     * F4 起加 CSTATE：095「我的绩效」按周期状态分档，行需带周期态供前端显标签与过程沟通只读判断；
     * 加 BEGINDATE/ENDDATE：过程沟通日期选择器限周期区间。
     * 加 PROJECTID：门户 E2 我的绩效卡二次窄查 PERF_PROJECT 取方案名（首标题展示）。
     * script 块 foreach，空集合由 DAO/服务短路，免非法 IN ()。
     */
    @Select({"<script>SELECT ID, NAME, PROJECTID, CONFIRMDEADLINE, CSTATE, BEGINDATE, ENDDATE FROM PERF_CYCLE WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='cid' open='(' separator=',' close=')'>#{cid}</foreach></script>"})
    List<PerfCycle> findConfirmBriefByIds(@Param("ids") List<String> ids);

    /**
     * 全表确认齐→周期 2 确认中→3 执行中（F1b 语句8）：原子 NOT EXISTS，禁 COUNT+UPDATE 两步。
     * 子查询异表（PERF_SHEET）MySQL 合法；仅当周期内再无待确认（SSTATE=1）表时推进，
     * 特殊处理（9 态）表也占 SSTATE=1 之外的态、不阻塞；返 0=尚有未确认表或周期已推进（幂等）。
     */
    @Update("UPDATE PERF_CYCLE SET CSTATE = '3', ETIME = #{now} "
            + "WHERE ID = #{id} AND STATE = '1' AND CSTATE = '2' "
            + "AND NOT EXISTS (SELECT 1 FROM PERF_SHEET "
            + "WHERE CYCLEID = #{id} AND STATE = '1' AND SSTATE = '1')")
    int advanceCycleIfAllConfirmed(@Param("id") String id, @Param("now") String now);

    /**
     * 管理员周期级强制推进（F1b 语句9，域模型 §7.1 承诺的拉幕人）：治全 9 态/零 sheet 等
     * 无签字事件可触发自动推进的死局。仅 CSTATE=2 可推，返 0=周期不在目标确认态（服务层报错）。
     */
    @Update("UPDATE PERF_CYCLE SET CSTATE = '3', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE ID = #{id} AND STATE = '1' AND CSTATE = '2'")
    int forceAdvanceCycle(@Param("id") String id, @Param("now") String now,
                          @Param("editor") String editor);

    /**
     * 确认截止日改期（F1b 语句10）：仅确认中（CSTATE=2）可改，只改本周期不回写项目模板；
     * 返 0=周期不在确认态（服务层护栏先拦并给文案）。
     */
    @Update("UPDATE PERF_CYCLE SET CONFIRMDEADLINE = #{date8}, ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE ID = #{id} AND STATE = '1' AND CSTATE = '2'")
    int updateConfirmDeadline(@Param("id") String id, @Param("date8") String date8,
                              @Param("now") String now, @Param("editor") String editor);

    /**
     * F5 确认兜底车道候选（D-81）：确认中（CSTATE=2）的活动周期，批 50。
     * 扫描器只允许随后调 {@link #advanceCycleIfAllConfirmed} 安全语句（NOT EXISTS，不代签），
     * 严禁接 force 系列；正常情况下 F1b 签字即时推进已闭合，本查询只救异常残留。
     */
    @Select("SELECT * FROM PERF_CYCLE WHERE STATE = '1' AND CSTATE = '2' ORDER BY CTIME LIMIT 50")
    List<PerfCycle> listConfirmPendingCycles();

    /**
     * F6-4 异步刷新候选：在途周期（目标确认 2/评价中 3/4），有界 100 条防全表扫描。
     * 入池刷新只重取这些周期的 7 型单元；已结束（7/8）与强停（8）周期不刷。
     */
    @Select("SELECT * FROM PERF_CYCLE WHERE STATE = '1' AND CSTATE IN ('2','3','4') "
            + "ORDER BY CTIME DESC LIMIT 100")
    List<PerfCycle> listInFlightCycles();

    /** P5 评价收口：冻结外部事实并原子推进 4→5、RESULTREV=1；0 行=周期已被其他事务推进 */
    @Update("UPDATE PERF_CYCLE SET CSTATE='5', RESULTREV=1, RESULTEXTJSON=#{externalJson}, "
            + "ETIME=#{now}, EUSERKEY=#{editor} WHERE ID=#{id} AND STATE='1' AND CSTATE='4'")
    int completeBaseline(@Param("id") String id, @Param("externalJson") String externalJson,
                         @Param("now") String now, @Param("editor") String editor);

    /** P5 完成校准：仅校准中且尚未完成的周期可锁直接校准入口 */
    @Update("UPDATE PERF_CYCLE SET CALIBTIME=#{now}, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND CSTATE='5' AND CALIBTIME IS NULL")
    int completeCalibration(@Param("id") String id, @Param("now") String now,
                            @Param("editor") String editor);

    /** P5 校准提交：以全场结果版本做原子并发闸，成功后只递增一次 */
    @Update("UPDATE PERF_CYCLE SET RESULTREV=RESULTREV+1, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND CSTATE='5' AND CALIBTIME IS NULL "
            + "AND RESULTREV=#{expectedResultRev}")
    int bumpCalibrationResultRev(@Param("id") String id, @Param("expectedResultRev") Integer expectedResultRev,
                                 @Param("now") String now, @Param("editor") String editor);

    /**
     * P5-R3c 申诉办结：公示中（CSTATE=6）的全场结果版本并发闸，与校准口同构但状态谓词平行。
     * 注意 6 态时 CALIBTIME 必然非空，严禁照搬校准口的 CALIBTIME IS NULL（否则永久 0 行）；
     * 0 行=周期已被并发推进或版本过期，服务层必须抛错回滚。R3c 功能笔接线，当前仅平行预留。
     */
    @Update("UPDATE PERF_CYCLE SET RESULTREV=RESULTREV+1, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND CSTATE='6' "
            + "AND RESULTREV=#{expectedResultRev}")
    int bumpAppealResultRev(@Param("id") String id, @Param("expectedResultRev") Integer expectedResultRev,
                            @Param("now") String now, @Param("editor") String editor);

    /**
     * P5-R2a 开始公示：校准中 5→公示中 6 的窄 CAS，一条语句同写三个期限列
     * （PUBLISHBEGIN/PUBLISHEND/APPEALEND，审查 L8）。CALIBTIME IS NOT NULL 同句守卫，
     * 不允许跳过完成校准；返 0=周期已被并发推进或未完成校准，服务层必须抛错回滚。
     */
    @Update("UPDATE PERF_CYCLE SET CSTATE='6', PUBLISHBEGIN=#{publishBegin}, PUBLISHEND=#{publishEnd}, "
            + "APPEALEND=#{appealEnd}, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND CSTATE='5' AND CALIBTIME IS NOT NULL")
    int startPublicity(@Param("id") String id, @Param("publishBegin") String publishBegin,
                       @Param("publishEnd") String publishEnd, @Param("appealEnd") String appealEnd,
                       @Param("now") String now, @Param("editor") String editor);

    /**
     * P5-R4a 正式发布窄 CAS：公示中 6→已发布 7，同写 PUBLISHTIME 并清 ACTIVEGUARD=NULL。
     * 必须专用 SET NULL——SuperDao 通用 update 跳过 null 列，ACTIVEGUARD 永远清不掉（stopCycle 同教训）。
     * 期望态 CSTATE='6' 谓词保证手动/扫描器并发只进一次 7，返 0=已被并发推进，服务层抛冲突整笔回滚。
     */
    @Update("UPDATE PERF_CYCLE SET CSTATE='7', PUBLISHTIME=#{now}, ACTIVEGUARD=NULL, "
            + "ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND CSTATE='6'")
    int publishCycle(@Param("id") String id, @Param("now") String now,
                     @Param("editor") String editor);

    /**
     * P5-R4a 自动发布扫描器候选：公示中且双期限均已严格到期（now &gt; deadline，与
     * PerfPublishGateRules.isExpired 同口径，14 位时间戳字典序即时间序）。
     * 未办结申诉不在 SQL 拦截——候选进发布服务后在周期锁内由第③闸挡回下轮，保持谓词简单可索引。
     * 批 50，单行隔离由服务层 try/catch 保证。
     */
    @Select("SELECT * FROM PERF_CYCLE WHERE STATE='1' AND CSTATE='6' "
            + "AND PUBLISHEND < #{now} AND APPEALEND < #{now} ORDER BY CTIME LIMIT 50")
    List<PerfCycle> listPublishDueCycles(@Param("now") String now);

    /**
     * P5-R4a 补发标志（publish-gate 视图 laterPublished）：同项目是否存在考核期间更晚的已发布周期。
     * 发布前预判只读 ENDDATE（启动即非空）+ID 兜底，不依赖本周期尚为空的 PUBLISHTIME；
     * 返 &gt;0 即当前周期属于"补发旧周期"，发布不追溯、不改变更晚周期已产生的结果事件。
     * ENDDATE 为 8 位 yyyyMMdd 定长字符串，字典序即时间序。
     */
    @Select("SELECT COUNT(1) FROM PERF_CYCLE WHERE STATE='1' AND PROJECTID=#{projectId} AND CSTATE='7' "
            + "AND (ENDDATE > #{endDate} OR (ENDDATE = #{endDate} AND ID > #{cycleId}))")
    int countLaterPublished(@Param("projectId") String projectId, @Param("endDate") String endDate,
                            @Param("cycleId") String cycleId);

    /*================================= P6-4 门户 HR 视图（E3/E4） =================================*/

    /**
     * E3 绩效阶段分布：按 CSTATE 六档（2~7）统计周期数。
     * 待启动(1)/已停止(8)/已归档(ARCHSTATE=1) 在 SQL 内写死排除，不接受调用方放宽；
     * 无周期的档位不返行，由服务层按固定六档补 0。
     */
    @Select("SELECT CSTATE AS ST, COUNT(1) AS CNT FROM PERF_CYCLE "
            + "WHERE STATE='1' AND ARCHSTATE='0' AND CSTATE IN ('2','3','4','5','6','7') GROUP BY CSTATE")
    List<Map<String, Object>> countGroupByCstate();

    /**
     * E4 进行中周期查询共用谓词（COUNT 与分页必须同一来源）：
     * LEFT JOIN 考核项目取项目名（项目被删不拖垮周期行）；动态条件仅单档下钻与关键字，
     * 六档/非归档/有效骨架三道固定谓词不下放。script 内不等号须转义，本块无不等号。
     */
    String ACTIVE_PORTAL_FROM_WHERE = "FROM PERF_CYCLE C "
            + "LEFT JOIN PERF_PROJECT P ON P.ID = C.PROJECTID AND P.STATE = '1' "
            + "WHERE C.STATE = '1' AND C.ARCHSTATE = '0' "
            + "AND C.CSTATE IN ('2','3','4','5','6','7') "
            + "<if test=\"query.cstate != null and query.cstate != ''\">AND C.CSTATE = #{query.cstate} </if>"
            + "<if test=\"query.keyword != null and query.keyword != ''\">"
            + "AND (C.NAME LIKE CONCAT('%',#{query.keyword},'%') "
            + "OR P.NAME LIKE CONCAT('%',#{query.keyword},'%')) </if>";

    /** E4 总数：与分页查询共用同一动态谓词。 */
    @Select("<script>SELECT COUNT(1) " + ACTIVE_PORTAL_FROM_WHERE + "</script>")
    int countActivePortalCycles(@Param("query") org.farm2.perf.dto.cycle.ActiveCycleQuery query);

    /**
     * E4 分页行：只取弹窗所需窄列（无 CONFJSON mediumtext）；参与人数走关联子查询
     * （PERF_SHEET STATE=1 计数），不额外批量查询。CTIME DESC+ID 兜底保证翻页稳定。
     */
    @Select("<script>SELECT C.ID AS id, C.NAME AS name, P.NAME AS projectname, C.CSTATE AS cstate, "
            + "C.BEGINDATE AS begindate, C.ENDDATE AS enddate, "
            + "(SELECT COUNT(1) FROM PERF_SHEET S WHERE S.CYCLEID = C.ID AND S.STATE = '1') AS membercount "
            + ACTIVE_PORTAL_FROM_WHERE
            + "ORDER BY C.CTIME DESC, C.ID LIMIT #{pageSize} OFFSET #{offset}</script>")
    List<org.farm2.perf.dto.cycle.ActiveCycleRowView> pageActivePortalCycles(
            @Param("query") org.farm2.perf.dto.cycle.ActiveCycleQuery query,
            @Param("pageSize") int pageSize, @Param("offset") int offset);

    /**
     * 驾驶舱周期趋势：最近 N 个在途/已发布周期（六档口径，非归档）的参与人次规模。
     * 参与人次走关联子查询（有效考核表数）。不含平均分——跨考核项目评分尺度不一、均分不可比
     * （2026-12 评审结论；同项目内的均分对比仍由分析模块 PerfAnalysis 承担）。
     * SQL 内按考核期间倒序取最近 N 条，服务层反转为时间正序供画图。
     */
    @Select("SELECT C.ID AS cycleId, C.NAME AS cycleName, C.CSTATE AS cstate, "
            + "C.BEGINDATE AS beginDate, C.ENDDATE AS endDate, "
            + "(SELECT COUNT(1) FROM PERF_SHEET S WHERE S.CYCLEID = C.ID AND S.STATE = '1') AS memberCount "
            + "FROM PERF_CYCLE C "
            + "WHERE C.STATE = '1' AND C.ARCHSTATE = '0' AND C.CSTATE IN ('2','3','4','5','6','7') "
            + "ORDER BY C.BEGINDATE DESC, C.ID DESC LIMIT #{limit}")
    List<org.farm2.perf.dto.cycle.PortalCycleTrendPoint> selectPortalCycleTrend(@Param("limit") int limit);

    /**
     * 驾驶舱"最近出结果的周期"：已发布且未归档（CSTATE=7、ARCHSTATE=0），按发布时刻倒序取最近 N 个。
     * 在线明细完整，点击可直接打开分析报表；归档周期明细已物理清理，不在此列。
     * 参与人数走关联子查询（有效考核表数），不带 CONFJSON mediumtext。
     */
    @Select("SELECT C.ID AS cycleId, C.NAME AS cycleName, P.NAME AS projectName, "
            + "C.BEGINDATE AS beginDate, C.ENDDATE AS endDate, C.PUBLISHTIME AS publishTime, "
            + "(SELECT COUNT(1) FROM PERF_SHEET S WHERE S.CYCLEID = C.ID AND S.STATE = '1') AS memberCount "
            + "FROM PERF_CYCLE C "
            + "LEFT JOIN PERF_PROJECT P ON P.ID = C.PROJECTID AND P.STATE = '1' "
            + "WHERE C.STATE = '1' AND C.ARCHSTATE = '0' AND C.CSTATE = '7' "
            + "ORDER BY C.PUBLISHTIME DESC, C.ID DESC LIMIT #{limit}")
    List<org.farm2.perf.dto.cycle.PortalPublishedCyclePoint> selectPortalPublishedCycles(
            @Param("limit") int limit);
}
