package org.farm2.perf.service.impl;

import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfReceiveResult;

/**
 * F6-2 接缝空操作实现（F6-4 起由 {@link PerfExtractionRefresher} 作为唯一 Spring bean 替换）。
 * 保留本类供单测显式装配与将来降级使用，不再注册为 Spring 组件，避免双实现冲突。
 *
 * @author farm2-perf
 */
public class NoopPerfValueInjectCallback implements PerfValueInjectCallback {

    @Override
    public void afterValuesCommitted(PerfPushCommand command, PerfReceiveResult result) {
        //空操作
    }
}
