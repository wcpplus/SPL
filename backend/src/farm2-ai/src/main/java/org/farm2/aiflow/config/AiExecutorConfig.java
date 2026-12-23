package org.farm2.aiflow.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * AI 模块线程池配置（集中管理，替代散落在 Controller 中的 newFixedThreadPool/new Thread）。
 * <p>两个池均为<b>有界队列</b>：无界队列在高并发下任务无限堆积有 OOM 风险。
 * 队列满时走 AbortPolicy 抛 RejectedExecutionException，由调用方转为对用户友好的"系统繁忙"应答，
 * 避免静默排队导致的请求长时间悬挂。
 */
@Configuration
@Slf4j
public class AiExecutorConfig {

    /**
     * 对话运行线程池：执行 SSE 对话的 run 任务（长任务，单次数十秒级）。
     * 30 线程沿用原规模；队列 100 兜底突发流量，打满即拒（用户收到"系统繁忙"可重试）。
     */
    @Bean(name = "aiTalkExecutor", destroyMethod = "shutdown")
    public ThreadPoolExecutor aiTalkExecutor() {
        return newExecutor("ai-talk-", 30, 30, 100);
    }

    /**
     * 工作流 AI 节点同步执行池：执行"无头"智能应用 run（工作流在 future.get 上等待整体超时）。
     * 独立于 aiTalkExecutor——工作流批量触发不应占满人工对话的线程。长任务、有界队列，打满即拒。
     */
    @Bean(name = "aiNodeSyncExecutor", destroyMethod = "shutdown")
    public ThreadPoolExecutor aiNodeSyncExecutor() {
        return newExecutor("ai-node-sync-", 4, 8, 50);
    }

    /**
     * 后台管理任务池：切片重建/索引重建/批量嵌入等一次性管理任务（替代裸 new Thread）。
     * 小池即可——这类任务串行执行更安全（重建索引本身有分片锁），队列满拒绝并提示稍后重试。
     */
    @Bean(name = "aiTaskExecutor", destroyMethod = "shutdown")
    public ThreadPoolExecutor aiTaskExecutor() {
        return newExecutor("ai-task-", 2, 5, 20);
    }

    private static ThreadPoolExecutor newExecutor(String namePrefix, int core, int max, int queueCapacity) {
        AtomicInteger seq = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                core, max,
                60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(queueCapacity),
                runnable -> {
                    Thread t = new Thread(runnable);
                    t.setName(namePrefix + seq.incrementAndGet());
                    t.setDaemon(true); // 守护线程：不阻止 JVM 退出，应用关闭时任务随之中断
                    return t;
                },
                (runnable, pool) -> {
                    log.warn("AI 线程池 {} 已满（active={}/{}, queue={}），拒绝新任务",
                            namePrefix, pool.getActiveCount(), pool.getMaximumPoolSize(), pool.getQueue().size());
                    throw new java.util.concurrent.RejectedExecutionException(
                            "AI 任务排队已满，请稍后重试（pool=" + namePrefix + "）");
                });
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }
}
