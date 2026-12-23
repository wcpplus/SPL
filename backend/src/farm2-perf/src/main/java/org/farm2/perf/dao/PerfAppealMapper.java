package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.AppealCountRow;
import org.farm2.perf.domain.PerfAppeal;

import java.util.List;

/**
 * 申诉工单自定义 SQL（P5-R3，详设 §9.3/§20）。
 * 通用 insert/update/findById 走 SuperMapper + SuperDao 反射通道；
 * 本接口只放条件更新、属主硬条查询等专用语句，方法名禁止与 SuperMapper 继承方法同名
 * （MyBatis statement id 不含参数签名，同名只在真机启动暴露）。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfAppealMapper extends SuperMapper<PerfAppeal> {

    /**
     * 本人申诉列表（OBJKEY 属主硬条，STATE='1' 骨架闸）；
     * cycleId 可空，空=跨周期全量，按提交时间倒序。
     */
    @Select("<script>SELECT * FROM PERF_APPEAL A WHERE A.STATE='1' AND A.OBJKEY=#{login} "
            + "AND EXISTS (SELECT 1 FROM PERF_CYCLE C WHERE C.ID=A.CYCLEID AND C.STATE='1' AND C.ARCHSTATE='0') "
            + "<if test=\"cycleId != null and cycleId != ''\">AND A.CYCLEID=#{cycleId} </if>"
            + "ORDER BY A.CTIME DESC, A.ID DESC</script>")
    List<PerfAppeal> listMine(@Param("login") String login, @Param("cycleId") String cycleId);

    /**
     * 本人单条详情（属主硬条；查不到=非本人单或不存在，服务层统一拒）。
     */
    @Select("SELECT * FROM PERF_APPEAL WHERE STATE='1' AND ID=#{id} AND OBJKEY=#{login}")
    PerfAppeal findMineById(@Param("id") String id, @Param("login") String login);

    /**
     * 本人撤回条件 UPDATE（§20.2 四谓词：1 态 + SOURCE=1 + 本人 + 骨架有效）。
     * 返 0=状态已变/非本人单/代登记单，服务层按中文文案分流；双击天然幂等。
     * 清 NULL 列（WORKGUARD 本就为 NULL）不在本语句；撤回不动 DRAFTEDITREV（1 态无草稿）。
     */
    @Update("UPDATE PERF_APPEAL SET ASTATE='5', CANCELSOURCE='SELF', CANCELTIME=#{now}, "
            + "ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND ASTATE='1' AND SOURCE='1' AND OBJKEY=#{login}")
    int withdrawSelf(@Param("id") String id, @Param("login") String login,
                     @Param("now") String now, @Param("editor") String editor);

    /**
     * 同考核表未办结工单数（1/2/3 态）；重复提单友好提示与排队展示用，不做硬拒。
     */
    @Select("SELECT COUNT(1) FROM PERF_APPEAL WHERE STATE='1' AND SHEETID=#{sheetId} "
            + "AND ASTATE IN ('1','2','3')")
    int countOpenBySheet(@Param("sheetId") String sheetId);

    /**
     * 批量考核表未办结工单数（一次 GROUP BY，我的绩效列表富化列用，禁逐行 countOpenBySheet）。
     * 空集合由服务层短路；无未办结单的 sheet 不出现在结果里，调用方按缺省 0 处理。
     */
    @Select("<script>SELECT SHEETID AS sheetid, COUNT(1) AS cnt FROM PERF_APPEAL "
            + "WHERE STATE='1' AND ASTATE IN ('1','2','3') AND SHEETID IN "
            + "<foreach collection='sheetIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach> "
            + "GROUP BY SHEETID</script>")
    List<AppealCountRow> countOpenBySheets(@Param("sheetIds") java.util.Collection<String> sheetIds);

    /**
     * 同考核表待受理队列中，排在本单之前的工单数（不含自身）；
     * 排队第 N 位 = 该计数 + 1（仅 ASTATE='1' 参与排队，2/3 态已占修改通道不在队列）。
     * 同秒（CTIME 相等）按 ID 字典序兜底，ID 显式排除自身防把自己计入。
     * 注意：本语句是普通 @Select 字符串（无 &lt;script&gt; 标签），比较符直接写
     * {@code <}/{@code <=} 字面字符——XML 实体转义只在 script 内生效，写 &amp;lt; 会原样入库报语法错。
     */
    @Select("SELECT COUNT(1) FROM PERF_APPEAL WHERE STATE='1' AND SHEETID=#{sheetId} "
            + "AND ASTATE='1' AND ID <> #{id} "
            + "AND (CTIME < #{ctime} OR (CTIME = #{ctime} AND ID < #{id}))")
    int countPendingBefore(@Param("sheetId") String sheetId,
                           @Param("ctime") String ctime, @Param("id") String id);

    /** 周期内全部工单（强停扫描/删除级联/属主聚合用，R3d 完整接线）。 */
    @Select("SELECT * FROM PERF_APPEAL WHERE STATE='1' AND CYCLEID=#{cycleId} ORDER BY ID")
    List<PerfAppeal> listByCycle(@Param("cycleId") String cycleId);

    /**
     * R3d 刀3 发布闸：周期内未办结工单（ASTATE 1/2/3，即 OPEN_ASTATES 单点谓词），
     * 按提交时间、ID 升序供等待明细展示；4 已办结/5 已终止不入。
     */
    @Select("SELECT * FROM PERF_APPEAL WHERE STATE='1' AND CYCLEID=#{cycleId} "
            + "AND ASTATE IN ('1','2','3') ORDER BY CTIME, ID")
    List<PerfAppeal> listOpenByCycle(@Param("cycleId") String cycleId);

    /**
     * R3d 删周期级联：按周期物理清空全部工单（不带 STATE 谓词，活表行本就 STATE='1'，
     * 不带谓词可兼防历史脏行漏网）。日志/快照块/附件归属在服务层逐单清理后调本语句收口。
     */
    @Delete("DELETE FROM PERF_APPEAL WHERE CYCLEID=#{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    /**
     * R3c 端点 18·办结锁序第三级：申诉单行 FOR UPDATE（周期→sheet→appeal，§7.9 第 1 条）。
     * 等待锁后必须以本当前读为准做属主/状态硬校，禁止使用预读状态；骨架外或已删返 null。
     */
    @Select("SELECT * FROM PERF_APPEAL WHERE ID = #{id} AND STATE = '1' FOR UPDATE")
    PerfAppeal lockById(@Param("id") String id);

    /**
     * R3b 端点 9·分派：1 态条件更新为 2 态并占修改通道（WORKGUARD='1'）。
     * uk_perf_appeal_work(SHEETID,WORKGUARD) 多 NULL 共存：同 sheet 已有 2/3 态单时本语句撞唯一键，
     * 服务层捕 DuplicateKeyException 翻中文友好提示；返 0=状态已被并发改变。
     */
    @Update("UPDATE PERF_APPEAL SET ASTATE='2', RESOLVERKEY=#{resolverKey}, RESOLVERNAME=#{resolverName}, "
            + "WORKGUARD='1', ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND ASTATE='1'")
    int assignPending(@Param("id") String id,
                      @Param("resolverKey") String resolverKey,
                      @Param("resolverName") String resolverName,
                      @Param("now") String now, @Param("editor") String editor);

    /**
     * R3b 端点 9·改派：2/3 态且 RESOLVERKEY=旧处理人谓词，防迟到请求把第三人的工单再改派。
     * 草稿清理由 {@link #clearDraftForReassign} 在块属主转 LOG 之后单独执行（改派不释放 WORKGUARD）。
     */
    @Update("UPDATE PERF_APPEAL SET RESOLVERKEY=#{newKey}, RESOLVERNAME=#{newName}, "
            + "ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND ASTATE IN ('2','3') AND RESOLVERKEY=#{oldKey}")
    int reassignWritable(@Param("id") String id,
                         @Param("oldKey") String oldKey,
                         @Param("newKey") String newKey,
                         @Param("newName") String newName,
                         @Param("now") String now, @Param("editor") String editor);

    /**
     * R3b 改派草稿归档后的清场：草稿三列清 NULL、DRAFTEDITREV+1、3 态回落 2 态（新处理人无草稿）。
     * 必须在块属主转移（APPEAL→LOG）成功之后调用，返 0=状态已变，服务层按冲突处理。
     */
    @Update("UPDATE PERF_APPEAL SET ASTATE='2', DRAFTMETAJSON=NULL, DRAFTREV=NULL, DRAFTTIME=NULL, "
            + "DRAFTEDITREV=DRAFTEDITREV+1, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND ASTATE IN ('2','3')")
    int clearDraftForReassign(@Param("id") String id,
                              @Param("now") String now, @Param("editor") String editor);

    /**
     * R3c 端点 13·保存草稿条件 UPDATE（写口四步硬校的 SQL 落点）。
     * 四谓词同句：ID＋骨架＋ASTATE∈2/3＋RESOLVERKEY=本人＋DRAFTEDITREV=期望值，
     * 任一不满足返 0（被改派/作废/他人已保存/ABA 旧编辑版本全部落到中文冲突）。
     * 首存 2 态与续存 3 态同一条语句：ASTATE 恒置 3 完成首存翻转；DRAFTEDITREV 只增不复用；
     * DRAFTREV 每次重盖为当前全场 RESULTREV（续命）。WORKGUARD 不动（分派时已占）。
     */
    @Update("UPDATE PERF_APPEAL SET ASTATE='3', DRAFTMETAJSON=#{metaJson}, DRAFTREV=#{draftRev}, "
            + "DRAFTTIME=#{now}, DRAFTEDITREV=DRAFTEDITREV+1, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND ASTATE IN ('2','3') "
            + "AND RESOLVERKEY=#{login} AND DRAFTEDITREV=#{expectedEditRev}")
    int saveDraft(@Param("id") String id, @Param("login") String login,
                  @Param("expectedEditRev") Integer expectedEditRev,
                  @Param("metaJson") String metaJson, @Param("draftRev") Integer draftRev,
                  @Param("now") String now, @Param("editor") String editor);

    /**
     * R3c 端点 17·退回受理：2/3 态回 1 待受理，释放修改通道与处理人、清草稿三列、EDITREV+1。
     * 四谓词同句（ID＋骨架＋ASTATE 2/3＋RESOLVERKEY＋DRAFTEDITREV），0 行=状态/属主/版本已变。
     * 不动 CANCEL*（退回不是终止）、不碰正式输入与结果；清 NULL 专用 SQL 不依赖通用 update。
     */
    @Update("UPDATE PERF_APPEAL SET ASTATE='1', RESOLVERKEY='NONE', RESOLVERNAME=NULL, "
            + "WORKGUARD=NULL, DRAFTMETAJSON=NULL, DRAFTREV=NULL, DRAFTTIME=NULL, "
            + "DRAFTEDITREV=DRAFTEDITREV+1, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND ASTATE IN ('2','3') "
            + "AND RESOLVERKEY=#{login} AND DRAFTEDITREV=#{expectedEditRev}")
    int returnToPending(@Param("id") String id, @Param("login") String login,
                        @Param("expectedEditRev") Integer expectedEditRev,
                        @Param("now") String now, @Param("editor") String editor);

    /**
     * R3c 端点 18·办结条件 UPDATE：2/3 态→4 已办结并收口全部处理列。
     * 五谓词同句（ID＋骨架＋ASTATE 2/3＋RESOLVERKEY＋DRAFTEDITREV），0 行=被改派/作废/
     * 他人已办结/ABA 旧编辑版本，服务层统一中文冲突并指引"重新预览→保存→办结"。
     * 清场口径：WORKGUARD 释放（排队单可补占）、草稿三列置 NULL（块已先转 FINISH 日志留档）、
     * EDITREV+1 只增不复用；RESOLVERKEY/RESOLVERNAME 保留作历史责任人；CANCEL* 不碰。
     */
    @Update("UPDATE PERF_APPEAL SET ASTATE='4', WORKGUARD=NULL, "
            + "DRAFTMETAJSON=NULL, DRAFTREV=NULL, DRAFTTIME=NULL, "
            + "FINISHTIME=#{now}, RESULT=#{result}, VERSIONID=#{versionId}, "
            + "DRAFTEDITREV=DRAFTEDITREV+1, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND ASTATE IN ('2','3') "
            + "AND RESOLVERKEY=#{login} AND DRAFTEDITREV=#{expectedEditRev}")
    int finishAppeal(@Param("id") String id, @Param("login") String login,
                     @Param("expectedEditRev") Integer expectedEditRev,
                     @Param("result") String result, @Param("versionId") String versionId,
                     @Param("now") String now, @Param("editor") String editor);

    /**
     * 终止简路径（1 态）：无草稿无处理通道，只翻终止态与三渠道共用列，
     * DRAFTEDITREV 不动（§20.2 表：1 态不动）。DESK 受理作废与 STOP 周期强停共用，
     * CANCELSOURCE 由服务层常量入参（白名单 SELF/DESK/STOP），谓词只有一份防渠道漂移。
     */
    @Update("UPDATE PERF_APPEAL SET ASTATE='5', CANCELSOURCE=#{cancelSource}, CANCELTIME=#{now}, "
            + "CANCELREASON=#{reason}, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND ASTATE='1'")
    int cancelPending(@Param("id") String id, @Param("cancelSource") String cancelSource,
                      @Param("reason") String reason,
                      @Param("now") String now, @Param("editor") String editor);

    /**
     * 终止处理中单（2/3 态）：草稿三列清 NULL、DRAFTEDITREV+1、WORKGUARD 释放
     * （排队单可随后补占修改通道）；块属主转移必须先于本语句完成。
     * DESK 受理作废与 STOP 周期强停共用，CANCELSOURCE 由服务层常量入参。
     */
    @Update("UPDATE PERF_APPEAL SET ASTATE='5', CANCELSOURCE=#{cancelSource}, CANCELTIME=#{now}, "
            + "CANCELREASON=#{reason}, DRAFTMETAJSON=NULL, DRAFTREV=NULL, DRAFTTIME=NULL, "
            + "DRAFTEDITREV=DRAFTEDITREV+1, WORKGUARD=NULL, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND ASTATE IN ('2','3')")
    int cancelWritable(@Param("id") String id, @Param("cancelSource") String cancelSource,
                       @Param("reason") String reason,
                       @Param("now") String now, @Param("editor") String editor);

    /**
     * P6-4 第三刀·绩效驾驶舱全局 KPI：在途周期内未办结申诉工单数（ASTATE 1 待受理/2 处理中/3 待补充）。
     * 直接经 CYCLEID JOIN 周期限定在途六档、非归档；办结（4）/撤回（5）不计。
     */
    /**
     * 门户申诉分类计数（一次查询出两档）：
     * receiveCnt=待受理（ASTATE=1），handleCnt=待处理（已分派/处理中 ASTATE=2,3）。
     * 供绩效驾驶舱"申诉数量"卡片拆分展示，两档之和即未办结申诉总数。
     * 口径：在途周期（CSTATE 2~7、非归档）内未办结工单。
     */
    @Select("SELECT SUM(CASE WHEN A.ASTATE = '1' THEN 1 ELSE 0 END) AS receiveCnt, "
            + "SUM(CASE WHEN A.ASTATE IN ('2','3') THEN 1 ELSE 0 END) AS handleCnt "
            + "FROM PERF_APPEAL A "
            + "JOIN PERF_CYCLE C ON C.ID = A.CYCLEID AND C.STATE = '1' AND C.ARCHSTATE = '0' "
            + "AND C.CSTATE IN ('2','3','4','5','6','7') "
            + "WHERE A.STATE = '1' AND A.ASTATE IN ('1','2','3')")
    java.util.Map<String, Object> countPortalAppealStats();
}
