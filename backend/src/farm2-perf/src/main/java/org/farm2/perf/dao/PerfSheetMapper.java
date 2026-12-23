package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfSheet;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 考核表（P4-F1）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfSheetMapper extends SuperMapper<PerfSheet> {

    /**
     * 周期启动批量物化（F1-4，500/批）：固定列多值 INSERT。
     * 调用方负责预生成 ID、initInsertBean、emoji 处理；list 必须非空。
     * REVISION/GRADE/ORIGRADE/SELFCONFIRM/MGRCONFIRM 走列 DEFAULT，
     * TOTALSCORE/RANKNO 等可空列不带（落 NULL）。
     */
    @Insert("<script>INSERT INTO PERF_SHEET "
            + "(ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,NOTE,"
            + "CYCLEID,OBJKEY,OBJNAME,ORGID,ORGNAME,POSTID,POSTNAME,MGRKEY,"
            + "SSTATE,COEF,EXEMPTTYPE) VALUES "
            + "<foreach collection='list' item='it' separator=','>"
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},"
            + "#{it.cusername},#{it.eusername},#{it.state},#{it.note},"
            + "#{it.cycleid},#{it.objkey},#{it.objname},"
            + "#{it.orgid},#{it.orgname},#{it.postid},#{it.postname},#{it.mgrkey},"
            + "#{it.sstate},#{it.coef},#{it.exempttype})"
            + "</foreach></script>")
    void batchInsert(@Param("list") List<PerfSheet> list);

    /** 详情四区：按表态分组计数（F1-5） */
    @Select("SELECT SSTATE AS ST, COUNT(1) AS CNT FROM PERF_SHEET "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' GROUP BY SSTATE")
    List<Map<String, Object>> statsSstateByCycle(@Param("cycleId") String cycleId);

    /** 详情四区：特殊处理（EXEMPTTYPE≠0）人数（F1-5） */
    @Select("SELECT COUNT(1) FROM PERF_SHEET "
            + "WHERE CYCLEID = #{cycleId} AND STATE = '1' AND EXEMPTTYPE <> '0'")
    int countExemptByCycle(@Param("cycleId") String cycleId);

    /** 补建查重：周期内已存在的考核对象（F1-5） */
    @Select("<script>SELECT OBJKEY FROM PERF_SHEET WHERE CYCLEID = #{cycleId} "
            + "AND OBJKEY IN "
            + "<foreach collection='logins' item='l' open='(' separator=',' close=')'>#{l}</foreach>"
            + "</script>")
    List<String> findObjkeysByCycle(@Param("cycleId") String cycleId, @Param("logins") List<String> logins);

    /**
     * 个人说明清空（F1-5）：通用 update 跳 null 列，NOTE 置空必须专用 SET NULL 语句。
     */
    @Update("UPDATE PERF_SHEET SET NOTE = NULL, ETIME = #{now} WHERE ID = #{id}")
    void clearNote(@Param("id") String id, @Param("now") String now);

    /** R49 周期删除级联：物理清除该周期全部考核表行 */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_SHEET WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    /** 开窗装配：周期内全部有效考核表（F2a-2，逐表解析评价人） */
    @Select("SELECT * FROM PERF_SHEET WHERE CYCLEID = #{cycleId} AND STATE = '1'")
    List<PerfSheet> listByCycle(@Param("cycleId") String cycleId);

    /**
     * F3-2a M3 批量按 ID 取考核表（/mine 富化被评人姓名防逐行 N+1）。
     * 只取 ID/OBJNAME 两列，富化场景不需要表全字段。script 块不等号写 !=。
     */
    @Select({"<script>SELECT ID, OBJNAME FROM PERF_SHEET WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='i' open='(' separator=',' close=')'>#{i}</foreach>",
            "</script>"})
    List<PerfSheet> findByIds(@Param("ids") List<String> ids);

    /**
     * 共填视图头部横幅：按考核表 ID 取被评人登录名（窄列只读，不走 FOR UPDATE；
     * 供 SharedViewDto.objkey 富化，前端凭此调免权限 userdetail 取头像）。行不存在返 null。
     */
    @Select("SELECT OBJKEY FROM PERF_SHEET WHERE ID = #{id} AND STATE = '1'")
    String findObjkeyById(@Param("id") String id);

    /**
     * F3-2b M4（D-45）：被评人关键字反查考核表 ID——OBJNAME 姓名/OBJKEY 登录名模糊命中。
     * 不限周期：调用方的 DataQuery 已带 CYCLEID 规则，IN 集合与其 AND 后天然收口；
     * 只取 ID 窄列，参数由服务层包 %kw%，空命中返空集合由 WhereInRule 落永假。
     */
    @Select("SELECT ID FROM PERF_SHEET WHERE STATE = '1' AND (OBJNAME LIKE #{kw} OR OBJKEY LIKE #{kw})")
    List<String> searchIdsByKeyword(@Param("kw") String kw);

    /**
     * F7-S3 共同锁：考核表行 FOR UPDATE（共评保存/提交在窗口行、任务行之后锁本行，
     * 刀5 关窗/强停/手动关闭复用同一锁序）。必须在 @Transactional 内调用，行不存在返 null。
     */
    @Select("SELECT * FROM PERF_SHEET WHERE ID = #{id} AND STATE = '1' FOR UPDATE")
    PerfSheet lockById(@Param("id") String id);

    /**
     * 开窗后考核表推进 2 执行中→3 待评价（F2a-2）：条件 UPDATE 只推执行中表，
     * 待目标确认(1)/特殊处理(9)等其他态不动；空集合由 Dao 层拦截免非法 IN ()。
     */
    @Update("<script>UPDATE PERF_SHEET SET SSTATE = '3', ETIME = #{now} "
            + "WHERE STATE = '1' AND SSTATE = '2' AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int advanceToPendingEval(@Param("ids") List<String> ids, @Param("now") String now);

    /**
     * 关窗定格（F2a-3 B 刀）：考核表 SSTATE 4 评价中→5 待校准条件推进——
     * 仅当该表全周期已无待评任务（TSTATE=1，任一评价组仍开窗都不推）。
     * 7 型提取单元缺采（block）护栏属 F6；F3 评分面上线前无 4 态表，0 行生效为校准阶段预备。
     * 子查询为 PERF_ETASK 异表，MySQL 允许同语句引用。
     */
    @Update("UPDATE PERF_SHEET SET SSTATE = '5', ETIME = #{now} "
            + "WHERE STATE = '1' AND SSTATE = '4' AND CYCLEID = #{cycleId} AND ID NOT IN ("
            + "SELECT DISTINCT SHEETID FROM PERF_ETASK WHERE CYCLEID = #{cycleId} AND STATE = '1' "
            + "AND TSTATE = '1')")
    int advanceToCalibration(@Param("cycleId") String cycleId, @Param("now") String now);

    /**
     * F3-1 首票提交推进（M3）：待评价 3→评价中 4，期望态 WHERE 防重入（多票提交只首张生效）。
     */
    @Update("UPDATE PERF_SHEET SET SSTATE = '4', ETIME = #{now} "
            + "WHERE STATE = '1' AND SSTATE = '3' AND ID = #{id}")
    int advanceToEvalInProgress(@Param("id") String id, @Param("now") String now);

    /**
     * F3-4 纠错回退（M1 依赖前置）：待校准 5→评价中 4，重开/关窗改派同事务调用。
     * 期望态 WHERE 天然幂等——开窗期表本就是 4、同表多任务先后纠错仅首次生效，返 0 调用方忽略。
     */
    @Update("UPDATE PERF_SHEET SET SSTATE = '4', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND ID = #{id} AND SSTATE = '5'")
    int revertToEvalInProgress(@Param("id") String id, @Param("now") String now,
                               @Param("editor") String editor);

    /**
     * F3-4 手动再关闭（M2，点码 090）：评价中 4→待校准 5 的单表原子版，
     * 仿 {@link #advanceToCalibration} 把 NOT IN 待评子查询嵌进 UPDATE 本体——
     * 禁止先 COUNT 后 UPDATE（RR 隔离下两语句之间可插入待评任务，造出 SSTATE=5 仍有待评票）。
     * 返 0=表态非 4 或仍有待评（TSTATE=1）任务，调用方按预读态分流点名。
     */
    @Update("UPDATE PERF_SHEET SET SSTATE = '5', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE STATE = '1' AND ID = #{id} AND SSTATE = '4' AND ID NOT IN ("
            + "SELECT DISTINCT SHEETID FROM PERF_ETASK WHERE STATE = '1' AND TSTATE = '1')")
    int closeToCalibrationAtomic(@Param("id") String id, @Param("now") String now,
                                 @Param("editor") String editor);

    /**
     * F3-1 重算回写（M3，REVISION CAS 乐观锁）：#{totalScore} 允许为 null
     * （注解 SQL 直传不受 SuperDao 跳 null 列影响；pending 置空走本语句）。
     * 冲突（REVISION 已被他事务推进）返 0，调用方重读重试一轮。
     */
    @Update("UPDATE PERF_SHEET S INNER JOIN PERF_CYCLE C ON C.ID = S.CYCLEID "
            + "AND C.STATE = '1' AND C.CSTATE < '5' "
            + "SET S.TOTALSCORE = #{totalScore}, S.REVISION = S.REVISION + 1, S.ETIME = #{now} "
            + "WHERE S.STATE = '1' AND S.ID = #{id} AND S.REVISION = #{expectedRevision}")
    int casUpdateTotal(@Param("id") String id, @Param("totalScore") BigDecimal totalScore,
                       @Param("expectedRevision") Integer expectedRevision, @Param("now") String now);

    /** 按 REVISION 读当前版本（CAS 重试前重读） */
    @Select("SELECT REVISION AS REV, TOTALSCORE AS TOTAL FROM PERF_SHEET WHERE ID = #{id} AND STATE = '1'")
    Map<String, Object> findRevisionById(@Param("id") String id);

    /*================================= F1b 目标确认（D-66~D-73） =================================*/

    /**
     * 本人目标确认（F1b 语句1）：属主硬条 OBJKEY + 待确认态双闸（STATE=1 且 SSTATE=1）+ 幂等位。
     * 特殊处理（SSTATE=9）表被 SSTATE 闸挡住签不了；返 0=非属主/已签/非待确认态，服务层预读给精准文案。
     */
    @Update("UPDATE PERF_SHEET SET SELFCONFIRM = '1', SELFCONFIRMTIME = #{now}, ETIME = #{now} "
            + "WHERE ID = #{id} AND STATE = '1' AND SSTATE = '1' "
            + "AND OBJKEY = #{login} AND SELFCONFIRM = '0'")
    int confirmSelf(@Param("id") String id, @Param("login") String login, @Param("now") String now);

    /**
     * 上级复核确认（F1b 语句2）：MGRKEY 硬条 + 待确认态双闸 + 幂等位。
     * MGRKEY='NONE' 由服务层先拦；返 0=非该表上级/已复核/非待确认态。
     */
    @Update("UPDATE PERF_SHEET SET MGRCONFIRM = '1', MGRCONFIRMTIME = #{now}, ETIME = #{now} "
            + "WHERE ID = #{id} AND STATE = '1' AND SSTATE = '1' "
            + "AND MGRKEY = #{login} AND MGRCONFIRM = '0'")
    int confirmMgr(@Param("id") String id, @Param("login") String login, @Param("now") String now);

    /**
     * 双签齐条件推进 1 待目标确认→2 执行中（F1b 语句3）：单句同时要求两签位=1，
     * 仅本人模式启动已占位 MGRCONFIRM=1，故双模式共用同一句、无需模式入参；返 0=未齐或已推进（幂等）。
     */
    @Update("UPDATE PERF_SHEET SET SSTATE = '2', ETIME = #{now} "
            + "WHERE ID = #{id} AND STATE = '1' AND SSTATE = '1' "
            + "AND SELFCONFIRM = '1' AND MGRCONFIRM = '1'")
    int advanceIfConfirmed(@Param("id") String id, @Param("now") String now);

    /**
     * 管理员强制确认（F1b 语句4）：CASE 只翻仍为 '0' 的签字位，已签位保留原时间不覆盖；
     * maskSelf/maskMgr 为 1 才动对应位（仅本人模式只翻本人位）。带 STATE+SSTATE 双闸，9 态表不可强制。
     * 列顺序刻意"时间列在前、签字位列在后"：MySQL UPDATE 的 SET 从左到右求值，若先翻签字位，
     * 后面时间列 CASE 里的 签字位='0' 会读到已更新的 '1' 导致时间永不写入（真机事务预演抓获）。
     */
    @Update("UPDATE PERF_SHEET SET "
            + "SELFCONFIRMTIME = CASE WHEN #{maskSelf} = 1 AND SELFCONFIRM = '0' THEN #{now} "
            + "ELSE SELFCONFIRMTIME END, "
            + "SELFCONFIRM = CASE WHEN #{maskSelf} = 1 AND SELFCONFIRM = '0' THEN '1' ELSE SELFCONFIRM END, "
            + "MGRCONFIRMTIME = CASE WHEN #{maskMgr} = 1 AND MGRCONFIRM = '0' THEN #{now} "
            + "ELSE MGRCONFIRMTIME END, "
            + "MGRCONFIRM = CASE WHEN #{maskMgr} = 1 AND MGRCONFIRM = '0' THEN '1' ELSE MGRCONFIRM END, "
            + "ETIME = #{now} "
            + "WHERE ID = #{id} AND STATE = '1' AND SSTATE = '1'")
    int forceConfirm(@Param("id") String id, @Param("now") String now,
                     @Param("maskSelf") int maskSelf, @Param("maskMgr") int maskMgr);

    /**
     * 仅本人模式占位（F1b 语句6）：启动与补建两条造表路径同事务调用，置 MGRCONFIRM=1/时间 NULL。
     * 语义是"无需复核"而非"已复核"，故时间列显式 NULL；service 负责空集短路与 500 分批。
     */
    @Update({"<script>UPDATE PERF_SHEET SET MGRCONFIRM = '1', MGRCONFIRMTIME = NULL, ETIME = #{now} ",
            "WHERE CYCLEID = #{cycleId} AND ID IN ",
            "<foreach collection='ids' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></script>"})
    int markNoMgrConfirm(@Param("cycleId") String cycleId,
                         @Param("ids") List<String> ids, @Param("now") String now);

    /**
     * 确认进度聚合（F1b 语句7，单行四数）：due=正常表（EXEMPTTYPE=0）总数、done=双签齐正常表、
     * pending=仍在待确认态（SSTATE=1）正常表、exempt=特殊处理人数（另计，不进胶囊分母）。
     * 恒返一行（无表时各数为 0），SUM 在 MyBatis Map 下可能给 Long/BigDecimal，服务层转 int。
     */
    @Select("SELECT "
            + "SUM(CASE WHEN EXEMPTTYPE = '0' THEN 1 ELSE 0 END) AS dueTotal, "
            + "SUM(CASE WHEN EXEMPTTYPE = '0' AND SELFCONFIRM = '1' AND MGRCONFIRM = '1' THEN 1 ELSE 0 END) AS doneCount, "
            + "SUM(CASE WHEN EXEMPTTYPE = '0' AND SSTATE = '1' THEN 1 ELSE 0 END) AS pendingCount, "
            + "SUM(CASE WHEN EXEMPTTYPE <> '0' THEN 1 ELSE 0 END) AS exemptCount "
            + "FROM PERF_SHEET WHERE CYCLEID = #{cycleId} AND STATE = '1'")
    Map<String, Object> countConfirmStats(@Param("cycleId") String cycleId);

    /** P5 基线专用结果 Writer：同句校验输入 REVISION 与周期 CSTATE=4，推进 REVISION */
    @Update("UPDATE PERF_SHEET S INNER JOIN PERF_CYCLE C ON C.ID=S.CYCLEID AND C.STATE='1' AND C.CSTATE='4' "
            + "SET S.TOTALSCORE=#{totalScore}, S.GRADE=#{grade}, S.ORIGRADE=#{oriGrade}, S.RANKNO=#{rankNo}, "
            + "S.RESULTJSON=#{resultJson}, S.REVISION=S.REVISION+1, S.ETIME=#{now}, S.EUSERKEY=#{editor} "
            + "WHERE S.ID=#{id} AND S.STATE='1' AND S.REVISION=#{expectedRevision}")
    int writeBaselineResult(@Param("id") String id, @Param("totalScore") BigDecimal totalScore,
                            @Param("grade") String grade, @Param("oriGrade") String oriGrade,
                            @Param("rankNo") Integer rankNo, @Param("resultJson") String resultJson,
                            @Param("expectedRevision") Integer expectedRevision,
                            @Param("now") String now, @Param("editor") String editor);

    /** P5 校准人员系数：周期锁内专用窄写，不调用评价期 /perfsheet/coef */
    @Update("UPDATE PERF_SHEET S INNER JOIN PERF_CYCLE C ON C.ID=S.CYCLEID AND C.STATE='1' "
            + "AND C.CSTATE='5' AND C.CALIBTIME IS NULL "
            + "SET S.COEF=#{coef}, S.ETIME=#{now}, S.EUSERKEY=#{editor} "
            + "WHERE S.ID=#{id} AND S.STATE='1' AND S.REVISION=#{expectedRevision}")
    int writeCalibrationCoef(@Param("id") String id, @Param("coef") BigDecimal coef,
                             @Param("expectedRevision") Integer expectedRevision,
                             @Param("now") String now, @Param("editor") String editor);

    /** P5 校准结果 Writer：写全结果并推进 REVISION；周期完成锁与输入版本同句校验 */
    @Update("UPDATE PERF_SHEET S INNER JOIN PERF_CYCLE C ON C.ID=S.CYCLEID AND C.STATE='1' "
            + "AND C.CSTATE='5' AND C.CALIBTIME IS NULL "
            + "SET S.TOTALSCORE=#{totalScore}, S.GRADE=#{grade}, S.ORIGRADE=#{oriGrade}, S.RANKNO=#{rankNo}, "
            + "S.RESULTJSON=#{resultJson}, S.REVISION=S.REVISION+1, S.ETIME=#{now}, S.EUSERKEY=#{editor} "
            + "WHERE S.ID=#{id} AND S.STATE='1' AND S.REVISION=#{expectedRevision}")
    int writeCalibrationResult(@Param("id") String id, @Param("totalScore") BigDecimal totalScore,
                               @Param("grade") String grade, @Param("oriGrade") String oriGrade,
                               @Param("rankNo") Integer rankNo, @Param("resultJson") String resultJson,
                               @Param("expectedRevision") Integer expectedRevision,
                               @Param("now") String now, @Param("editor") String editor);

    /**
     * P5-R3c 申诉结果 Writer：与校准口同签名同写列，仅周期谓词平行换成 CSTATE='6'。
     * 公示期 CALIBTIME 已非空，禁止带 CALIBTIME IS NULL（风险登记：漏改谓词永久 0 行）；
     * 方法名 writeAppeal* 与校准口隔离，审查按名核对 SQL 状态。R3c 功能笔接线，当前仅平行预留。
     */
    @Update("UPDATE PERF_SHEET S INNER JOIN PERF_CYCLE C ON C.ID=S.CYCLEID AND C.STATE='1' "
            + "AND C.CSTATE='6' "
            + "SET S.TOTALSCORE=#{totalScore}, S.GRADE=#{grade}, S.ORIGRADE=#{oriGrade}, S.RANKNO=#{rankNo}, "
            + "S.RESULTJSON=#{resultJson}, S.REVISION=S.REVISION+1, S.ETIME=#{now}, S.EUSERKEY=#{editor} "
            + "WHERE S.ID=#{id} AND S.STATE='1' AND S.REVISION=#{expectedRevision}")
    int writeAppealResult(@Param("id") String id, @Param("totalScore") BigDecimal totalScore,
                          @Param("grade") String grade, @Param("oriGrade") String oriGrade,
                          @Param("rankNo") Integer rankNo, @Param("resultJson") String resultJson,
                          @Param("expectedRevision") Integer expectedRevision,
                          @Param("now") String now, @Param("editor") String editor);

    /**
     * P5-R2c 本人结果：按周期+登录名取本人有效考核表（不看 SSTATE，6 公示中/9 特殊处理都算）。
     * uk_perf_sheet_obj(CYCLEID,OBJKEY) 保证至多一条，LIMIT 1 仅作防御。
     */
    @Select("SELECT * FROM PERF_SHEET WHERE STATE='1' AND CYCLEID=#{cycleId} AND OBJKEY=#{login} LIMIT 1")
    PerfSheet findByCycleAndObjkey(@Param("cycleId") String cycleId, @Param("login") String login);

    /*================================= P6-4 门户绩效待办（E1） =================================*/

    /**
     * 门户员工待办·待目标确认两态计数（一条 SQL 双 SUM）：
     * selfPending=本人待签（OBJKEY=我且 SELFCONFIRM=0）、mgrPending=上级待复核（MGRKEY=我且 MGRCONFIRM=0）。
     * 仅 SSTATE=1 待目标确认表，JOIN 周期强制非归档（ARCHSTATE=0）；SUM 在 MyBatis Map 下可能给
     * Long/BigDecimal，服务层统一转 int。恒返一行，零待办时各 SUM 为 NULL（服务层归 0）。
     */
    @Select("SELECT "
            + "SUM(CASE WHEN S.OBJKEY = #{login} AND S.SELFCONFIRM = '0' THEN 1 ELSE 0 END) AS SELFPENDING, "
            + "SUM(CASE WHEN S.MGRKEY = #{login} AND S.MGRCONFIRM = '0' THEN 1 ELSE 0 END) AS MGRPENDING "
            + "FROM PERF_SHEET S "
            + "JOIN PERF_CYCLE C ON C.ID = S.CYCLEID AND C.STATE = '1' AND C.ARCHSTATE = '0' "
            + "WHERE S.STATE = '1' AND S.SSTATE = '1' "
            + "AND ((S.OBJKEY = #{login} AND S.SELFCONFIRM = '0') "
            + "OR (S.MGRKEY = #{login} AND S.MGRCONFIRM = '0'))")
    Map<String, Object> countMyPendingConfirm(@Param("login") String login);

    /**
     * 门户员工待办·待目标确认明细行（与 {@link #countMyPendingConfirm} 同谓词，保证计数与可点条目可对账）。
     * 同一张表可能同时命中本人/上级两身份（自管特例），服务层按 SELFFLAG/MGRFLAG 拆成两条待办。
     * 只取开窗所需窄列：确认窗按 ID 自取知情卡详情，其余列为按钮显隐与标题展示件。
     * LEFT JOIN 考核项目带方案名（周期名跨方案易重名，门户待办以方案名为首标题）；项目软删时落空为 null。
     */
    @Select("SELECT S.ID AS SHEETID, S.CYCLEID AS CYCLEID, C.NAME AS CYCLENAME, "
            + "P.NAME AS PROJECTNAME, "
            + "S.OBJKEY AS OBJKEY, S.OBJNAME AS OBJNAME, S.MGRKEY AS MGRKEY, "
            + "S.SSTATE AS SSTATE, S.SELFCONFIRM AS SELFCONFIRM, S.MGRCONFIRM AS MGRCONFIRM, "
            + "C.CSTATE AS CSTATE, C.BEGINDATE AS BEGINDATE, C.ENDDATE AS ENDDATE, "
            + "C.CONFIRMDEADLINE AS CONFIRMDEADLINE, "
            + "CASE WHEN S.OBJKEY = #{login} AND S.SELFCONFIRM = '0' THEN 1 ELSE 0 END AS SELFFLAG, "
            + "CASE WHEN S.MGRKEY = #{login} AND S.MGRCONFIRM = '0' THEN 1 ELSE 0 END AS MGRFLAG "
            + "FROM PERF_SHEET S "
            + "JOIN PERF_CYCLE C ON C.ID = S.CYCLEID AND C.STATE = '1' AND C.ARCHSTATE = '0' "
            + "LEFT JOIN PERF_PROJECT P ON P.ID = C.PROJECTID AND P.STATE = '1' "
            + "WHERE S.STATE = '1' AND S.SSTATE = '1' "
            + "AND ((S.OBJKEY = #{login} AND S.SELFCONFIRM = '0') "
            + "OR (S.MGRKEY = #{login} AND S.MGRCONFIRM = '0')) "
            + "ORDER BY C.CTIME DESC, S.ID")
    List<Map<String, Object>> listMyPendingConfirm(@Param("login") String login);

    /**
     * P5-R2a 开始公示批量推进：待校准 5→公示中 6（详设 §4.2 三类落点）。
     * WHERE 自带落点语义：普通表（含基线冻结 resigned=true 的离职正常表，其 SSTATE 同样在 5）
     * 随批迁移；EXEMPTTYPE≠0 的特殊处理表恒为 9 态被本句自然排除，不抹特殊身份。
     * 返实际迁移行数；全场皆特殊处理时 0 行合法，不构成失败。
     */
    @Update("UPDATE PERF_SHEET SET SSTATE='6', ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE STATE='1' AND CYCLEID=#{cycleId} AND SSTATE='5'")
    int advanceToPublicity(@Param("cycleId") String cycleId, @Param("now") String now,
                           @Param("editor") String editor);

    /**
     * P5-R4a 正式发布批量推进：公示中 6→已发布 7（详设 §4.3 落点）。
     * WHERE 自带落点语义：普通表（含冻结离职正常表）随批迁移；EXEMPTTYPE≠0 的特殊处理表恒为
     * 9 态被 SSTATE='6' 谓词自然排除，不抹特殊身份；全场皆特殊处理时 0 行合法，不构成失败。
     * 返实际迁移行数，写入发布审计。
     */
    @Update("UPDATE PERF_SHEET SET SSTATE='7', ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE STATE='1' AND CYCLEID=#{cycleId} AND SSTATE='6'")
    int publishSheets(@Param("cycleId") String cycleId, @Param("now") String now,
                      @Param("editor") String editor);

    /**
     * P5-R4d 点评面谈完成：正常考核表已发布 7→已完成 8，EXEMPTTYPE='0' 同句守住特殊身份。
     * 返 0=表态已被并发改变，调用方必须抛错回滚，不允许完成时间与表态分叉。
     */
    @Update("UPDATE PERF_SHEET SET SSTATE='8',ETIME=#{now},EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND SSTATE='7' AND EXEMPTTYPE='0'")
    int completeInterview(@Param("id") String id, @Param("now") String now,
                          @Param("editor") String editor);

    /** P5-R4d 点评面谈重开：仅正常已完成表 8→7；特殊处理 9 由服务层保持不动。 */
    @Update("UPDATE PERF_SHEET SET SSTATE='7',ETIME=#{now},EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND SSTATE='8' AND EXEMPTTYPE='0'")
    int reopenInterview(@Param("id") String id, @Param("now") String now,
                        @Param("editor") String editor);

    /** 本人点评面谈列表批量富化：只取展示与只读判定所需窄列，空集合由 Dao 短路。 */
    @Select({"<script>SELECT ID,CYCLEID,OBJKEY,OBJNAME,ORGNAME,SSTATE,EXEMPTTYPE FROM PERF_SHEET ",
            "WHERE STATE='1' AND ID IN ",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "</script>"})
    List<PerfSheet> findInterviewBriefByIds(@Param("ids") List<String> ids);

    /**
     * P5 正式引用事实：同一员工在被引项目中的已发布根组总分。
     * 外部项目取 ENDDATE 落入本周期窗口的实例；本项目历史取 ENDDATE 早于本周期开始日的实例。
     * 排序键 ENDDATE,PUBLISHTIME,ID 是 last 聚合的确定性时序。RESULTJSON.resigned 为 null/true
     * 的正常人员不算历史参与；特殊处理按 SSTATE=9 分支保留。
     */
    @Select({"<script>SELECT C.ID AS CYCLEID, C.NAME AS CYCLENAME, C.ENDDATE AS ENDDATE, ",
            "C.PUBLISHTIME AS PUBLISHTIME, S.TOTALSCORE AS TOTALSCORE ",
            "FROM PERF_CYCLE C JOIN PERF_SHEET S ON S.CYCLEID = C.ID ",
            "WHERE C.STATE = '1' AND C.PROJECTID = #{projectId} AND C.CSTATE = '7' ",
            "AND C.ID != #{currentCycleId} AND S.STATE = '1' AND S.OBJKEY = #{objkey} ",
            "AND S.TOTALSCORE IS NOT NULL ",
            "<choose><when test='historyOnly'>AND C.ENDDATE &lt; #{beginDate}</when>",
            "<otherwise>AND C.ENDDATE BETWEEN #{beginDate} AND #{endDate}</otherwise></choose> ",
            "AND ((S.EXEMPTTYPE = '0' AND S.SSTATE IN ('7','8') ",
            "AND JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.resigned')) = 'false') ",
            "OR (S.EXEMPTTYPE != '0' AND S.SSTATE = '9')) ",
            "ORDER BY C.ENDDATE, C.PUBLISHTIME, C.ID</script>"})
    List<Map<String, Object>> listPublishedScores(@Param("projectId") String projectId,
                                                  @Param("currentCycleId") String currentCycleId,
                                                  @Param("objkey") String objkey,
                                                  @Param("beginDate") String beginDate,
                                                  @Param("endDate") String endDate,
                                                  @Param("historyOnly") boolean historyOnly);

    /**
     * P6-4 第三刀·绩效驾驶舱全局 KPI：在途周期（CSTATE 2~7、非归档）内有效考核表统计，一条 SQL 出两数。
     * total=考核覆盖表数（工作量口径，跨周期不去重）；confirmed=本人已签字表数（SELFCONFIRM='1'），
     * 供目标确认率=confirmed/total。恒返一行，无表时 SUM 为 NULL（服务层归 0）。
     */
    @Select("SELECT COUNT(1) AS total, "
            + "COALESCE(SUM(CASE WHEN S.SELFCONFIRM = '1' THEN 1 ELSE 0 END), 0) AS confirmed, "
            + "COUNT(DISTINCT S.OBJKEY) AS coveredUsers "
            + "FROM PERF_SHEET S "
            + "JOIN PERF_CYCLE C ON C.ID = S.CYCLEID AND C.STATE = '1' AND C.ARCHSTATE = '0' "
            + "AND C.CSTATE IN ('2','3','4','5','6','7') "
            + "WHERE S.STATE = '1'")
    java.util.Map<String, Object> countPortalSheetStats();

    /**
     * 驾驶舱考核表状态分布：在途周期（六档、非归档）内有效考核表按 SSTATE 九态分组。
     * 只返回有行的状态，零值档由前端按 SSTATE_DICT 补齐翻译。
     */
    @Select("SELECT S.SSTATE AS sstate, COUNT(1) AS count "
            + "FROM PERF_SHEET S "
            + "JOIN PERF_CYCLE C ON C.ID = S.CYCLEID AND C.STATE = '1' AND C.ARCHSTATE = '0' "
            + "AND C.CSTATE IN ('2','3','4','5','6','7') "
            + "WHERE S.STATE = '1' GROUP BY S.SSTATE")
    List<org.farm2.perf.dto.cycle.PortalSheetStateCount> selectPortalSheetStateDistribution();

    /**
     * 人员历次考核结果序列（本人结果窗点码 149 与用户详情绩效 tab 共用）。
     * 保密闸与 /mine 同尺：周期 CSTATE∈(6,7)＋指定 OBJKEY 双条件；TOTALSCORE 已发布落库非空才入线，
     * 不定档/纯记录型自然排除。刻意不加 ARCHSTATE 过滤——归档周期两张主档在线保留，历史线需全覆盖。
     * PROJECTID/PROJECTNAME 供按考核方案分组（LEFT JOIN 防项目主档异常丢周期行）；
     * 排序键与 listPublishedScores 同构：ENDDATE(yyyyMMdd 字典序即时间序),PUBLISHTIME,ID。
     */
    @Select("SELECT C.ID AS CYCLEID, C.NAME AS CYCLENAME, C.CSTATE AS CSTATE, "
            + "C.ARCHSTATE AS ARCHSTATE, C.BEGINDATE AS BEGINDATE, C.ENDDATE AS ENDDATE, "
            + "C.PROJECTID AS PROJECTID, P.NAME AS PROJECTNAME, S.OBJNAME AS OBJNAME, "
            + "S.ID AS SHEETID, S.TOTALSCORE AS TOTALSCORE, S.GRADE AS GRADE, "
            + "S.RANKNO AS RANKNO, S.EXEMPTTYPE AS EXEMPTTYPE "
            + "FROM PERF_SHEET S "
            + "JOIN PERF_CYCLE C ON C.ID = S.CYCLEID AND C.STATE = '1' "
            + "LEFT JOIN PERF_PROJECT P ON P.ID = C.PROJECTID "
            + "WHERE S.STATE = '1' AND S.OBJKEY = #{login} "
            + "AND C.CSTATE IN ('6','7') AND S.TOTALSCORE IS NOT NULL "
            + "ORDER BY C.ENDDATE, C.PUBLISHTIME, C.ID")
    List<Map<String, Object>> listMyHistoryScores(@Param("login") String login);

}
