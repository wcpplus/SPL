package org.farm2.perf.dto.sheet;

import lombok.Data;

/**
 * F6-5 重新采集结果视图：给管理员回显本次破冻结重取的实际影响面。
 * 数据口径与 SCORE_REFETCH 审计前后值同源，综合得分由 afterCommit 重算回写。
 *
 * @author farm2-perf
 */
@Data
public class PerfRefetchResult {

    /** 考核表 ID */
    private String sheetId;

    /** 实际处理的 7 型提取单元数 */
    private int unitsProcessed;

    /** 破冻结翻行数（FROZEN 1→0 的系统票行数） */
    private int unfrozenTickets;

    /** 重取前系统票行数合计 */
    private int ticketsBefore;

    /** 重取后系统票行数合计（撤票可能小于前值） */
    private int ticketsAfter;

    /** 本轮物理撤掉的陈旧系统票行数（block/skip 结局） */
    private int retracted;

    /** 新落的跳过台账行数（FAILTYPE=7） */
    private int skipLedgerAdded;

    /** 废弃的历史 SYSTEM 自动跳过台账行数（数据恢复） */
    private int skipLedgerRecovered;
}
