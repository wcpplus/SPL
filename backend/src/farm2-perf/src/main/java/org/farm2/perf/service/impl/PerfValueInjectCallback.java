package org.farm2.perf.service.impl;

import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfReceiveResult;

/**
 * 入池后通知接缝（A6）：接收服务在批次落账后调用，四通道共用（含手工录入）。
 *
 * <p>F6-2 仅交付 noop 实现（{@link NoopPerfValueInjectCallback}）；F6-4 接入异步刷新 bean
 * （按 sheet 合并、定格票跳过、拒绝任务补偿），替换 Spring 装配即可，接收链路零改动。
 * 实现方必须自行 try/catch 吞异常，不得让后处理失败污染已提交的入池结果。
 *
 * @author farm2-perf
 */
public interface PerfValueInjectCallback {

    /**
     * 批次数据已入池并落账后的通知（成功行可能为 0，实现方需容忍全败批次）。
     */
    void afterValuesCommitted(PerfPushCommand command, PerfReceiveResult result);
}
