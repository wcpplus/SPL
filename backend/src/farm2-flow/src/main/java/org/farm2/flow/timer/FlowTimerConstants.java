package org.farm2.flow.timer;

/**
 * 定时等待扫描常量。
 *
 * @author SPL
 */
public final class FlowTimerConstants {

    /** 到期认领/推进的合成操作人 KEY */
    public static final String SYSTEM_KEY = "SYSTEM";
    /** 合成操作人姓名 */
    public static final String SYSTEM_NAME = "系统";
    /** 段作业触发类型（flow_segment_job.TRIGGERTYPE；列注释已预留 TIMER） */
    public static final String TRIGGER_TIMER = "TIMER";
    /** 单次扫描认领行数上限 */
    public static final int SCAN_BATCH = 50;

    private FlowTimerConstants() {
    }
}
