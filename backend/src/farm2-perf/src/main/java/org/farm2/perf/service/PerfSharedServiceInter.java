package org.farm2.perf.service;

import org.farm2.perf.dto.SharedSaveDto;
import org.farm2.perf.dto.SharedViewDto;

/**
 * 共评组（GROUPTYPE=4）运行时共填服务（F7-S3，点码 117~120）。
 *
 * <p>与环评票 {@link PerfEtaskServiceInter} 的边界：共评多通道合填同一张当前值表
 * perf_shared_score（无评价人列），保存是"按本通道宇宙合并槽位"而非全量覆盖，
 * 个人提交只锁自己的 etask 任务行、不锁格子（N15）。四端点先断言任务所属组为 4 型，
 * etaskId 只以路径为准；员工视图带属主硬条，管理员视图跳过属主。
 *
 * @author farm2-perf
 */
public interface PerfSharedServiceInter {

    /**
     * 员工共填视图（点码 117 perfShared.mine）：当前值/修改痕迹/本通道宇宙/只读展示槽/
     * 动态行/窗口任务冻结态；已交(2)/已关(4)态只读可达。属主硬条在服务层。
     */
    SharedViewDto view(String etaskId, String loginname);

    /**
     * 管理员只读视图（点码 119 perfShared.adminView，不授 ROLE-EMP）：跳过属主硬条，
     * 仍断言组型=4，零写入。
     */
    SharedViewDto adminView(String etaskId);

    /**
     * 共填保存（点码 118 perfShared.save）：共同锁内只合入本通道可写槽，
     * 不改任务态；逐槽 diff 审计，事务提交后重算。
     */
    void save(String etaskId, SharedSaveDto dto, String loginname);

    /**
     * 共填提交（点码 120 perfShared.submit）：同事务先保存，再按本通道宇宙做
     * 3/11 型必需槽覆盖+必填校验（与引擎 N20 一把尺），通过后 etask 1→2、
     * 清机器标记、sheet 3→4、TASK_SUBMIT 审计、afterCommit 重算。
     */
    void submit(String etaskId, SharedSaveDto dto, String loginname);

    /*--------------------------------- 刀5a 定格旁路（§4.3 共同锁） ---------------------------------*/

    /**
     * 关窗末窗定格：本组所有评价人窗口均已关闭（无 WSTATE&lt;&gt;3 窗口）时，
     * 按 cycle+group 批量冻结共评行；仍有在窗通道返 0 不冻。共同锁（sheet→共评行，
     * 均按 ID 升序）内执行，冻结行数 &gt;0 写 SHARED_FREEZE 审计。幂等可重入。
     *
     * @return 实际冻结行数（0=末窗条件未成立或该组无共评行）
     */
    int freezeOnWindowClose(String cycleId, String groupId, String reason);

    /**
     * 强停周期定格：冻结该周期下所有持有共评行的共评组（逐组 freezeByCycleGroup，
     * 每组一条 SHARED_FREEZE 审计）。无共评行零操作。调用方须已完成窗口批量关闭与
     * 未交任务 1→4（N2 硬约束）。
     *
     * @return 各组合计冻结行数
     */
    int freezeOnCycleStop(String cycleId, String reason);

    /**
     * 考核表手动再关闭（reclose 4→5）补冻：按 sheet 冻结该表全部未冻共评行（跨组）。
     * 无共评行零操作、不写审计。调用方须已确认表内无 TSTATE=1 任务（N2 硬约束：原子推进
     * closeToCalibrationAtomic 成功即全表无待评任务，而保存硬要求 TSTATE=1，故不会误伤在写的人）。
     * 审计按 §4.6 锚 CYCLE/cycleId（after 内保留 sheet_id）。
     *
     * @return 实际冻结行数
     */
    int freezeOnSheetReclose(String sheetId, String cycleId, String reason);

    /**
     * 共评任务重开解冻（刀5b，§4.9）：按 sheet+group 解冻本组共评行（FREEZETIME 清空），
     * 共同锁（sheet→共评行 ID 序）内执行，解冻行数 &gt;0 写 SHARED_REOPEN 审计；
     * 无定格行零操作。只解本组——同表他组格子不受一次任务重开影响。
     * 审计按 §4.6 锚 ETASK/etaskId（after 内保留 sheet/group/行数）。
     *
     * @return 实际解冻行数
     */
    int unfreezeOnReopen(String etaskId, String sheetId, String groupId, String reason);

    /**
     * 删周期级联清理（刀5c）：先逐行注销该周期全部共评行的附件归属（cancelByApp，
     * 引用计数归零文件回临时态），再物理删共评行；无行零操作。必须在周期主表删除前同事务调用。
     */
    void cascadeDeleteCycle(String cycleId);

    /**
     * 移除考核表级联清理（刀5c）：先逐行注销该表全部共评行的附件归属，再物理删行；
     * 无行零操作。perf_shared_score 不计入老的零评分移除闸，本旁路负责其收口。
     */
    void cascadeDeleteSheet(String sheetId);
}
