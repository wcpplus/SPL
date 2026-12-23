package org.farm2.perf.dto.cycle;

import lombok.Data;

/**
 * 关窗定格结果（F2a-3 B 刀，POST /api/perfcycle/window/close 返回）。
 * closed=false 表示幂等重入（窗口已关，本次未重复执行任何扫尾）；各计数仅本次关窗有效。
 *
 * @author farm2-perf
 */
@Data
public class PerfWindowCloseResult {
    private String cycleId;
    /** F2c-2 起为主维度：评价人单元 ID */
    private String unitId;
    private String unitName;
    /** 冗余：单元所属评价组 */
    private String groupId;
    private String groupName;
    /** true=本次认领并定格；false=窗口已关，幂等返回当前态 */
    private boolean closed;
    /** 未交任务关闭数（TSTATE 1→4；已交/跳过占位/已关闭不动） */
    private int closedTasks;
    /** 活跃台账收口数（FSTATE 1/2→3 系统跳过，HANDLERKEY=SYSTEM） */
    private int failsClosed;
    /** 为收口台账补建的 NONE 占位数（同键已有占位则幂等不重补） */
    private int placeholdersAdded;
    /** 系统评分票定格数（FROZEN 0→1；F3/F6 上线前恒 0） */
    private int frozenScores;
    /** F7-S3 刀5a：共评组（GROUPTYPE=4）末窗定格行数（本组仍有在窗通道时为 0） */
    private int frozenSharedRows;
    /** 考核表 SSTATE 4→5 推进数（全周期无待评任务才推；F3 上线前恒 0） */
    private int advancedSheets;
}
