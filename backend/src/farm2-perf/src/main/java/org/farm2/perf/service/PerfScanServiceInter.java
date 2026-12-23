package org.farm2.perf.service;

/**
 * F5 周期状态扫描服务（扫描器业务内核）。
 *
 * <p>定时薄壳 {@code PerfCycleStateScanner} 只负责 SYSTEM 合成身份与叫醒，
 * 四车道逻辑全部收敛在本服务，时间以入参下传以便单测造时（不起真定时器）。
 *
 * @author farm2-perf
 */
public interface PerfScanServiceInter {

    /** 扫描器入口：取当前时刻跑四条车道 */
    void scanCycleLanes();

    /**
     * 可测入口：以指定时刻跑四条车道（顺序固定：确认兜底→到点开窗→到点关窗→催办）。
     *
     * @param now14 当前时刻 yyyyMMddHHmmss
     */
    void scanCycleLanesAt(String now14);
}
