package org.farm2.perf.service;

import org.farm2.perf.dto.cycle.PerfCycleDetailView;
import org.farm2.perf.dto.cycle.PerfCyclePrepareView;
import org.farm2.perf.dto.cycle.PerfCycleStartDto;
import org.farm2.perf.dto.cycle.PerfCycleStartResult;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

/**
 * 考核周期服务（P4-F1）
 *
 * @author farm2-perf
 */
public interface PerfCycleServiceInter {

    /** 启动向导预览（只读；默认期间名/校验报告/花名册/360规模/窗口/两级闸） */
    public PerfCyclePrepareView prepare(String projectId);

    /** 带临时加人的启动预览；加人与正式启动使用同一启用账号闸和人员画像口径 */
    public PerfCyclePrepareView prepare(String projectId, java.util.List<String> addedLogins);

    /** 带当前加人/剔除调整意图的完整预览，统计与启动闸按最终名单计算 */
    public PerfCyclePrepareView prepare(String projectId, java.util.List<String> addedLogins,
                                        java.util.List<String> removedLogins);

    /** 正式启动（单事务九步，详设 §5.2） */
    public PerfCycleStartResult start(PerfCycleStartDto dto);

    /** 周期分页列表（不含 CONFJSON 大字段；R48：CATEGORYID 规则服务端拦截为子树项目 IN 过滤） */
    public DataResult searchCycle(DataQuery query);

    /** 导航徽标：archiveScope=0非归档/1已归档，项目 ID → 当前档周期数。 */
    public java.util.Map<String, Integer> cycleNavStats(String archiveScope);

    /**
     * 强停（F1-5，详设 §2.2 2~6→8）：必填原因；未交任务→4、窗口→3、台账→4、
     * ACTIVEGUARD 置 NULL、ISLATEST 保留；单事务+audit。
     */
    public void stop(String cycleId, String reason);

    /**
     * R49 删除周期（仅 CSTATE=1 未启动/8 已强停）：单事务内状态闸后第一步级联清本周期过程审计
     * （须先于对象表删除，空 CYCLEID 老审计靠对象表反查认祖归宗），再物理清除九张关联表后删主表，
     * 末尾仅追加并保留 CYCLE.DELETE 追责行；运行中 2~6 与已发布 7 服务端硬拒。
     */
    public void deleteCycle(String cycleId);

    /**
     * R3d 刀3 发布闸只读视图（GET /{id}/publish-gate）：委托申诉域装配双期限到期标志、
     * 未办结申诉分档计数与等待明细、前三道闸综合放行；R4a 起补第④道结果完整性与补发标志。
     */
    public org.farm2.perf.dto.publicity.PerfPublishGateView publishGate(String cycleId);

    /**
     * R4a 正式发布（POST /{id}/publish，点码 125 perfCycle.publish）：周期 6→7 结果定格。
     * 委托 {@code PerfPublishService}，周期锁内重查四道闸（双期限/未办结申诉/结果完整性），
     * 窄 CAS 保证手动入口与自动发布扫描器并发只发布一次；返周期主键包装。
     */
    public org.farm2.perf.dto.process.IdResult publish(String cycleId);

    /**
     * 强制发布（POST /{id}/force-publish，独立点码 138）：只越过公示/申诉双期限；
     * 零未办结申诉与结果完整性仍在周期锁内硬校，原因必填并写 FORCE_PUBLISH 审计。
     */
    public org.farm2.perf.dto.process.IdResult forcePublish(String cycleId, String reason);

    /** 周期详情四区视图（F1-5）：概要/进度/窗口/360 名单分布/台账统计（CONFJSON 冻结名） */
    public PerfCycleDetailView detail(String cycleId);

    /**
     * 手动建窗（F1-5）：无 WINDJSON 评价组手输起止建待开行（WSTATE=1）；
     * 开窗执行（认领→物化任务）归 F2a。
     */
    public void createManualWindow(String cycleId, String unitId, String winBeginD8, String winEndD8);

    /**
     * 窗口改期：仅待开（1）/已开（2）窗口行可改起止，已关定格（3）硬拒；无窗口行硬拒。
     * 不改窗口状态、不动物化任务与已交评价单；F3 评分面填写门禁与 F5 自动关窗将来按新时间生效。
     * 条件 UPDATE 兜底并发关窗，审计 WINDOW_RESCHEDULE 留痕新旧值。
     */
    public void rescheduleWindow(String cycleId, String unitId, String winBeginD8, String winEndD8);

    /**
     * 开窗执行（F2a-2）：条件认领窗口行 1→2，按七型解析评价人并物化 etask，
     * FAILSAFE 处置失败单元，考核表 2→3、周期 3→4 条件推进；窗口已开时幂等返回不重复物化。
     */
    public org.farm2.perf.dto.cycle.PerfWindowOpenResult openWindow(String cycleId, String unitId);

    /**
     * 批量手动建窗（M4 优化轮）：多单元共用一组起止日期建待开行，逐单元独立事务，
     * 部分失败不连坐，结果逐单元回传（已存在窗口行等冲突计入失败项）。
     */
    public org.farm2.perf.dto.cycle.PerfBatchResult<Void> batchCreateWindows(
            String cycleId, java.util.List<String> unitIds, String winBeginD8, String winEndD8);

    /**
     * 批量开窗执行（M4 优化轮）：逐单元独立事务调 openWindow，部分失败不连坐，
     * 每单元带回 PerfWindowOpenResult 计数或失败原因。
     */
    public org.farm2.perf.dto.cycle.PerfBatchResult<org.farm2.perf.dto.cycle.PerfWindowOpenResult>
            batchOpenWindows(String cycleId, java.util.List<String> unitIds);

    /**
     * 批量窗口改期（M4 优化轮）：多单元共用一组起止日期，逐单元独立事务调 rescheduleWindow，
     * 部分失败不连坐；已关定格/无窗口行单元计失败。
     */
    public org.farm2.perf.dto.cycle.PerfBatchResult<Void> batchRescheduleWindows(
            String cycleId, java.util.List<String> unitIds, String winBeginD8, String winEndD8);

    /**
     * 关窗定格（F2a-3 B 刀，详设 §6.3.5）：条件认领窗口行 2→3，未交任务 1→4，
     * 活跃台账（FSTATE 1/2）补 NONE 占位后按系统跳过收口（→3，HANDLERKEY=SYSTEM），
     * 系统票 FROZEN=1，考核表 4→5 条件推进；窗口已关时幂等返回不重复扫尾。
     * F5 扫描器到点自动关窗将来直接复用本方法（SYSTEM 上下文）。
     */
    public org.farm2.perf.dto.cycle.PerfWindowCloseResult closeWindow(String cycleId, String unitId);

    /**
     * 评价收口自动补关（拍板方案 A）：当真人评价票已交齐（无 TSTATE=1 待评任务）但窗口未全关时，
     * 在收口事务内把剩余窗口补齐到已关——已开窗（WSTATE=2）逐个走 {@link #closeWindow} 完整定格，
     * 待开窗（WSTATE=1，从未物化任务）连坐置已关。按 GROUPID+UNITID 固定序处理规避组间死锁；
     * 扫尾后对涉及共评组统一补一次末窗冻结，防止混合窗口下已有共评行漏定格。
     * 有待评任务时拒绝（不能静默丢失待交评价）；返本次补关的窗口总数，全已关时返 0。
     */
    int autoCloseWindowsForClosure(String cycleId);

    /** 失败台账分页查询（F1-5 只读；处置 assign/skip 归 F2a）——query 已含 CYCLEID 作用域规则 */
    public DataResult searchFails(DataQuery query);

    /**
     * P6-4 门户 E3：进行中周期按 CSTATE 六档（2~7）计数。
     * 返回固定六档有序 Map（确认中→已发布），无周期的档位补 0；已排除待启动/已停止/已归档。
     */
    java.util.Map<String, Integer> countActiveGroupByCstate();

    /**
     * P6-4 门户 E4：进行中周期轻量分页（STATE=1、ARCHSTATE=0、CSTATE∈2~7）。
     * 服务层夹取分页参数、白名单校验 cstate、trim 关键字；不取 CONFJSON 大字段。
     */
    org.farm2.perf.dto.cycle.ActiveCyclePageView pageActivePortalCycles(
            org.farm2.perf.dto.cycle.ActiveCycleQuery query);
}
