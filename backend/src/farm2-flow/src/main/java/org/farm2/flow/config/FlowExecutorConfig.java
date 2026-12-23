package org.farm2.flow.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * flow 模块线程池配置：自动推进段的 worker 在此执行。
 *
 * <p>有界队列 + AbortPolicy：队列满仅告警（作业已在 flow_segment_job 落库为待执行，
 * 扫描器 15s 内必然捞起重投），数据库队列是最终缓冲，线程池满不影响提交用户、不丢作业。
 * 风格与 farm2-ai 的 AiExecutorConfig 一致。
 */
@Configuration
@Slf4j
public class FlowExecutorConfig {

    /**
     * 自动推进 worker 池：AI 调用为 60s 级长任务，并发上界受模型侧与 DB 约束，4 并发足够；
     * 队列 200 兜底突发（超出后由扫描器延迟兜底）。
     */
    @Bean(name = "flowSegmentExecutor", destroyMethod = "shutdown")
    public ThreadPoolExecutor flowSegmentExecutor() {
        AtomicInteger seq = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                4, 8,
                60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(200),
                runnable -> {
                    Thread t = new Thread(runnable);
                    t.setName("flow-segment-" + seq.incrementAndGet());
                    t.setDaemon(true); //守护线程：不阻止 JVM 退出
                    return t;
                },
                (runnable, pool) -> {
                    log.warn("flow 自动推进池已满（active={}/{}, queue={}），"
                                    + "本次投递改由扫描器稍后兜底",
                            pool.getActiveCount(), pool.getMaximumPoolSize(), pool.getQueue().size());
                    throw new java.util.concurrent.RejectedExecutionException(
                            "flow segment pool full, scanner will retry");
                });
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }
}
