package org.farm2.perf.service;

import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.dto.etask.EtaskAdminQueryDto;
import org.farm2.perf.dto.etask.EtaskAssignResult;
import org.farm2.perf.dto.etask.MyPendingEtaskView;
import org.farm2.perf.dto.etask.MyTaskQuery;
import org.farm2.perf.dto.etask.SchemeView;
import org.farm2.perf.dto.etask.TicketView;
import org.farm2.perf.dto.etask.UnitRaterView;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 评价任务/人工票服务（F3-1，029 我的评价）。
 * 读路径（mine/getTicket）先行，草稿/提交/撤回/退票随 M3c 后续轮次扩展。
 *
 * @author farm2-perf
 */
public interface PerfEtaskServiceInter {

    /**
     * 我的评价任务分页（强制 RATERKEY=当前登录人属主过滤，点码层拦不住横向越权）。
     *
     * @param query     过滤/分页条件
     * @param loginname 当前登录人（Controller 从 FarmUserContext 取后传入，便于单测）
     */
    DataResult mine(MyTaskQuery query, String loginname);

    /**
     * 门户 E1：我的待评价任务聚合（TSTATE=1 真人票，属主硬条 RATERKEY=登录人）。
     * 行已富化周期名/被评人/组名/单元名/GROUPTYPE/FILLMODE，供门户直接渲染与共评分流。
     */
    MyPendingEtaskView myPendingTasks(String loginname);

    /**
     * 取票（GET /{id}/ticket 后端实现）：属主校验后装配评分大窗全量视图。
     *
     * @param etaskId   评价任务 ID
     * @param loginname 当前登录人（属主硬条）
     */
    TicketView getTicket(String etaskId, String loginname);

    /**
     * 取评分窗方案定义（GET /{id}/scheme，F3-2a M2，D-39）：属主校验后返回任务所在评价组的
     * 挂接指标定义、当前单元配置（可评宇宙三态/回显/锁行/匿名/下限）与前排已交票回显视图。
     * 语义权威=周期冻结快照（与提交校验同源），活表仅补 tipHtml/inputtip/validlen 展示件；
     * 回显 DTO 不含评价人身份字段。
     *
     * @param etaskId   评价任务 ID
     * @param loginname 当前登录人（属主硬条）
     */
    SchemeView getScheme(String etaskId, String loginname);

    /**
     * 存草稿（POST /draft）：属主+任务态+护栏+三校验后全量覆盖草稿，不推任务态、不重算。
     *
     * @param dto       全量票行/动态行
     * @param loginname 当前登录人（属主硬条）
     * @return 新版本 token（etag=perf_score.ETIME 最大值，无票行为 null）
     */
    String saveDraft(DraftSaveDto dto, String loginname);

    /**
     * 提交（POST /submit，点码 088）：行锁+D-30 特许谓词+D-26 护栏+四校验后全量落库，
     * etask 1→2、票行/动态行转正式、清 FORCEFLAG/REOPENFLAG/NOTE、sheet 3→4，
     * 审计 TASK_SUBMIT，afterCommit 重算综合得分。
     *
     * @param dto       全量票行/动态行（与草稿同形状，提交事务内含全量 upsert）
     * @param loginname 当前登录人（属主硬条）
     * @return 新版本 token（etag=perf_score.ETIME 最大值，无票行为 null）
     */
    String submit(DraftSaveDto dto, String loginname);

    /**
     * 本人撤回（POST /withdraw，点码 088）：仅开窗期（WSTATE=2）可撤，窗口行 FOR UPDATE 锁内
     * 复核；etask 2→1、票行/动态行转回草稿、清 SUBMITTIME，sheet 表态不回退，
     * 审计 TASK_WITHDRAW，afterCommit 重算（跌破 MIN_RATER 诚实出空分，D-28）。
     *
     * @return 新版本 token（etag=perf_score.ETIME 最大值，无票行为 null）
     */
    String withdraw(String etaskId, String loginname);

    /**
     * 管理员退回（POST /return，点码 089）：同走窗口行锁，仅开窗期可退；
     * 必填原因落 etask.NOTE，etask 2→1、票行/动态行转草稿，审计 TASK_RETURN，afterCommit 重算。
     * 关窗后退回走 F3-4 统一重开通道（D-34），本方法不接。
     *
     * @param reason 退回原因（必填，≤512 字，纯人类文本）
     */
    void ticketReturn(String etaskId, String reason, String editorLoginname);

    /**
     * 护栏强制放行（POST /force-prereq，点码 091，D-37）：etask.FORCEFLAG=1，
     * 按任务一次性，提交成功后清 0；审计 FORCE_PREREQ。不推任务态、不重算。
     */
    void forcePrereq(String etaskId, String editorLoginname);

    /**
     * F3-4 统一重开（POST /reopen，点码 090 perfEtask.correct）：已交(2)/已关(4) → 待评(1)，
     * 置 REOPENFLAG=1 特许标记（关窗后凭证交票）、SUBMITTIME 置空、NOTE 落可选原因（空白显式置 NULL）。
     * 源 2 返工：票行/动态行转草稿；源 4 补评：草稿原样留存。同事务考核表 5→4（幂等），
     * 审计 TASK_REOPEN，afterCommit 重算。手动通道可救 CLOSESOURCE=2 人工关闭票（自动通道不可）。
     * F7-S3 刀5b 共评组（4 型）分流：不翻票（共评值无评价人维度，原样保留）、按 sheet+group 解冻共评行；
     * 窗口已关（WSTATE=3）时 newWinEndD8 必填（yyyyMMdd，须晚于今天），同事务窗口 3→2；
     * 窗口仍开（WSTATE=2）时必须为空。非共评组传非空值报错。
     *
     * @param reason       重开说明（可选，trim 后空白=清空 NOTE，≤512 字）
     * @param newWinEndD8  共评重开已关窗口的新截止日（yyyyMMdd）；其他场景传 null
     */
    void reopen(String etaskId, String reason, String editorLoginname, String newWinEndD8);

    /**
     * F7-S3 刀5b 共评单人指派（POST /shared-assign，复用点码 086 perfEtask.handle）：
     * 仅共评组（4 型）待评(1)任务、窗口开放期受理；只过户 etask 责任人两列，
     * 不动任务态/特许标记，不迁移 perf_score/dynitem（共评值在 perf_shared_score 无评价人维度）。
     * 目标账号启用闸+同键撞人闸；已交/已关须先重开。审计 ETASK_ASSIGN，不触发重算。
     *
     * @param targetRaterKey 新评价人 loginname（必填，≠当前评价人）
     */
    void assignSharedRater(String etaskId, String targetRaterKey, String editorLoginname);

    /**
     * F3-4 任务改派（POST /reassign，点码 090）：单事务把任务连同评分票、动态行整体过户给新评价人，
     * 任务归一待评(1)、SUBMITTIME 置空、REOPENFLAG 按窗口态给定（关窗=1 特许、开窗=0）、
     * CLOSESOURCE 复位 1；已交票同语句转草稿。目标账号闸+uk 撞键预检（DuplicateKey 兜底）+
     * D-62 同组在途兄弟守卫；不录原因，审计 TASK_REASSIGN 记前后评价人；附件零动作。
     *
     * @param targetRaterKey 新评价人 loginname（必填，不能与当前评价人相同）
     */
    void reassign(String etaskId, String targetRaterKey, String editorLoginname);

    /**
     * F3-4 人工关闭（POST /close，点码 090）：待评(1) → 已关(4)，CLOSESOURCE=2 与关窗定格区分，
     * 同语句清 REOPENFLAG/FORCEFLAG；先清草稿票（含附件归属注销）与草稿动态行（D-62 在途兄弟守卫）。
     * 不联动失败台账；审计 TASK_CLOSE（objtype=ETASK），afterCommit 重算。考核表不自动推进，
     * 管理员确认无待评后走 POST /api/perfsheet/{id}/reclose 手动再关闭。
     *
     * @param reason 关闭原因（可选，trim 后空白=清空 NOTE，≤512 字）
     */
    void manualClose(String etaskId, String reason, String editorLoginname);

    /**
     * F3-4 管理员只读查看取票（GET /admin/{id}/ticket，点码 093 perfEtask.query）：
     * 跳过属主硬条，按属主视角装配完整票视图（含草稿动态行），供 028 评价任务列表"查看"。
     * 写操作仍由员工端点的属主条件 UPDATE 兜底，本方法不产生任何写入。
     */
    TicketView getTicketForAdmin(String etaskId);

    /**
     * F3-4 管理员只读查看取方案（GET /admin/{id}/scheme，点码 093）：
     * 与 {@link #getTicketForAdmin} 配对，跳过属主硬条返回同快照方案面。
     */
    SchemeView getSchemeForAdmin(String etaskId);

    /**
     * 管理员任务查询（POST /query，点码 093 perfEtask.query，D-41/D-44/D-45）：DataQuery 分页，
     * <b>不加 RATERKEY 属主硬条</b>（与 /mine 的本质区别，横向越权防护在点码层——093 不授
     * ROLE-EMP）；过滤规则由前端 rules 携带，服务端补默认排序、人名关键字规则与 PREREQBLOCKED
     * 护栏阻塞标记。行=perf_etask 大写列 DataResult。
     */
    DataResult adminQuery(EtaskAdminQueryDto query);

    /**
     * 单元当前评价人回显（GET /unit-raters，点码 086，D-50）：按锚点任务定位
     * （考核表,单元）键，返回该单元在评真人票（待评 1/已交 2）的登录名/姓名/任务态。
     * NONE 占位与已关闭票不是当前评价人，不进回显；管理处置显真名不过匿名器，严禁下发员工面。
     *
     * @param etaskId 锚点评价任务 ID（同单元任意票行均可）
     */
    List<UnitRaterView> listUnitRaters(String etaskId);

    /**
     * 指定/改派评价人（POST /assign，点码 086，D-50）：集合编辑式差量提交，单事务整笔成败。
     * 仅开窗中单元可操作；raterkeys 为该单元调整后的完整评价人集合——
     * NONE 占位必删、待评票不在集合则撤、已交票被移除硬拦（请先退回）、关闭票撞名重开、
     * 新人建待评票；空集合拒绝（跳过单元走失败台账人工跳过，职责不混）。
     * 同键失败台账 1/2/3 态统一收口已指派（含 SYSTEM 自动跳过死路），审计 ETASK_ASSIGN。
     *
     * @param etaskId          锚点评价任务 ID
     * @param rawRaterKeys     调整后的评价人登录名集合（去空白去重保序由服务层归一）
     * @param editorLoginname  当前管理员登录名
     */
    EtaskAssignResult assignUnitRaters(String etaskId, List<String> rawRaterKeys, String editorLoginname);
}
