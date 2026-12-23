package org.farm2.perf.dto.confirm;

import lombok.Data;

/**
 * 确认窗口卡片三胶囊+特殊处理计数（F1b D-71/D-73）。
 * 口径（与 countConfirmStats 聚合 SQL 严格对齐，保证胶囊数与下钻行数可对账）：
 * 正常表（EXEMPTTYPE=0）才进确认分母，特殊处理表另计。
 *
 * @author farm2-perf
 */
@Data
public class ConfirmStatsView {

    /** 应确认=正常表总数（不含特殊处理） */
    private int dueTotal;
    /** 已完成=双签齐的正常表（含已推进到执行中的） */
    private int doneCount;
    /** 待确认=仍在待确认态（SSTATE=1）的正常表 */
    private int pendingCount;
    /** 特殊处理人数（EXEMPTTYPE≠0，另计不进胶囊分母） */
    private int exemptCount;
}
