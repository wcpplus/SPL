package org.farm2.perf.service;

import org.farm2.perf.dto.confirm.ConfirmSchemeView;
import org.farm2.perf.dto.confirm.ConfirmStatsView;
import org.farm2.perf.dto.confirm.ConfirmTodoQuery;
import org.farm2.perf.dto.confirm.MyPendingConfirmView;
import org.farm2.perf.dto.cycle.PerfBatchResult;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;

/**
 * 目标确认服务（F1b D-66~D-73）：员工/上级两签、管理员强制与改期、混排待办与进度统计。
 * 控制器只做 HTTP 胶水，全部护栏/状态机/审计在实现层；写操作均要求周期处于确认中（CSTATE=2）。
 *
 * @author farm2-perf
 */
public interface PerfConfirmServiceInter {

    /**
     * 095 我的绩效混排列表（本人确认行+上级复核行）。
     * scope=normal（CSTATE∈1~7，默认，含未结束与已发布）/stopped（CSTATE=8）；
     * 关键字仍走富化后内存过滤。
     */
    DataResult mineConfirm(ConfirmTodoQuery query, String loginname);

    /**
     * 门户 E1：我的待目标确认聚合（本人待签/上级待复核两计数＋明细行）。
     * 仅 SSTATE=1 且周期非归档；明细行带 SELFFLAG/MGRFLAG 身份标志。
     */
    MyPendingConfirmView myPendingConfirm(String loginname);

    /**
     * 门户 E2：当前登录人<b>本人作为被考核人</b>的全部非归档"绩效记录"档考核表（CSTATE∈1~7，
     * 仅 OBJKEY=本人，不含其作为上级复核的下属表——下属复核走 095 后台页；2026-11-30 走查收紧）。
     * 不分页（在途周期数有界），走与 mineConfirm 同一套富化（周期名/CSTATE/截止日/未办结申诉数等）。
     */
    List<Map<String, Object>> listMineActiveRows(String loginname);

    /** 本人目标确认（属主硬条，097） */
    void selfConfirm(String sheetId, String loginname);

    /** 上级复核确认（MGRKEY 硬条，NONE 先拦，098） */
    void mgrConfirm(String sheetId, String loginname);

    /** 管理员单/批强制确认编排：逐人独立事务、部分失败不连坐（点码 083） */
    PerfBatchResult<Void> forceConfirm(List<String> ids, String reason, String operLogin);

    /** 单人强制确认（经 Spring 代理独立事务，由 {@link #forceConfirm} 循环调用，勿直接调） */
    String forceConfirmSingle(String sheetId, String reason, String operLogin);

    /** 周期级强制推进（全 9 态/零 sheet 死局拉幕人，点码 083） */
    void forceAdvanceCycle(String cycleId, String operLogin);

    /** 确认截止日改期（护栏：仅 CSTATE=2、不早于当天，点码 083） */
    void changeDeadline(String cycleId, String deadline, String operLogin);

    /** 确认窗口卡片三胶囊+特殊处理计数（非确认态只读展示也可调） */
    ConfirmStatsView confirmStats(String cycleId);

    /** 员工/上级知情卡（096）：仅本人（OBJKEY）或其直属上级（MGRKEY）可读，横向越权服务层硬拦 */
    ConfirmSchemeView getConfirmScheme(String sheetId, String loginname);

    /** 管理员只读旁路（081 perfSheet.query）：无属主条，点码层拦横向越权，方法本身零写入 */
    ConfirmSchemeView getConfirmSchemeForAdmin(String sheetId);
}
