package org.farm2.flow.segment;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 自动推进作业投递器：把作业提交到 flow 专属线程池，由 {@link FlowSegmentWorker} 执行。
 *
 * <p>线程池满抛 {@link RejectedExecutionException} 时仅忽略——作业已落库为待执行，
 * 扫描器 15s 内必然捞起重投。
 *
 * @author SPL
 */
@Component
public class FlowSegmentDispatcher {

    @Autowired
    @Qualifier("flowSegmentExecutor")
    private ThreadPoolExecutor executor;
    @Autowired
    private FlowSegmentWorker worker;

    public void dispatch(String jobId) {
        try {
            executor.submit(() -> worker.run(jobId));
        } catch (RejectedExecutionException e) {
            //池满：扫描器兜底，无需处理
        }
    }
}
