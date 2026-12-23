package org.farm2.flow.service;

import org.farm2.flow.domain.FlowTimer;

/**
 * 定时等待认领服务。
 *
 * @author SPL
 */
public interface FlowTimerServiceInter {

    /**
     * 认领到期 timer 并入段作业（单事务原子完成）。
     *
     * @return true=已认领入队；false=未抢到/实例护栏失败/存在活动段作业
     */
    boolean claimAndEnqueue(FlowTimer due);
}
