package org.farm2.flow.taskwarn;

/**
 * 人工任务预警常量（v0.18.0 SLA）。
 *
 * @author SPL
 */
public final class FlowTaskWarnConstants {

    /** 档位：临期（warnHours 到点） */
    public static final String TIER_WARN = "WARN";
    /** 档位：超期（dueHours 到点） */
    public static final String TIER_DUE = "DUE";
    /** 单次扫描认领行数上限 */
    public static final int SCAN_BATCH = 50;

    private FlowTaskWarnConstants() {
    }
}
