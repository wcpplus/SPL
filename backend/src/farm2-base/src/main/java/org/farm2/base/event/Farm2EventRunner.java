package org.farm2.base.event;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.tools.i18n.I18n;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 事件运行器：常驻 dispatcher + 车道线程池
 * <p>
 * - 单个 dispatcher 守护线程阻塞抓取队列，保证事件按入队顺序分发；
 * - 每个车道一个单线程守护池，事件在车道之间并行、车道内处理器串行；
 *   一个车道阻塞不影响其他车道；
 * - {@link #shutdown()} 由 Spring 容器关闭时（@PreDestroy）调用：停止接收新事件，
 *   等待已提交任务限时完成。
 */
@Slf4j
public class Farm2EventRunner {

    /**
     * 关闭时等待 dispatcher 退出的秒数
     */
    private static final long DISPATCHER_AWAIT_SECONDS = 5;

    /**
     * 关闭时等待车道已提交任务完成的秒数
     */
    private static final long LANE_AWAIT_SECONDS = 20;

    private static volatile boolean running = false;
    private static volatile boolean stopping = false;
    private static Thread dispatcher;
    private static final Map<EventLane, ExecutorService> lanePools = new EnumMap<>(EventLane.class);

    /**
     * 启动 dispatcher 与车道池（幂等）
     */
    public static synchronized void start() {
        if (running) {
            return;
        }
        stopping = false;
        for (EventLane lane : EventLane.values()) {
            lanePools.put(lane, Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "event-lane-" + lane.name().toLowerCase());
                t.setDaemon(true);
                return t;
            }));
        }
        dispatcher = new Thread(Farm2EventRunner::dispatchLoop, "event-dispatcher");
        dispatcher.setDaemon(true);
        dispatcher.start();
        running = true;
    }

    /**
     * dispatcher 循环：阻塞抓事件并按车道分发
     */
    private static void dispatchLoop() {
        log.info("Farm2EventRunner dispatcher 启动，开始分发事件...");
        while (!stopping) {
            F2Event event;
            try {
                event = Farm2Events.takeEvent(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            if (event != null) {
                dispatch(event);
            }
        }
        log.info("Farm2EventRunner dispatcher 退出。");
    }

    /**
     * 把一个事件分发到所有非空车道
     */
    private static void dispatch(F2Event event) {
        for (EventLane lane : EventLane.values()) {
            List<Farm2EventHandle> handles = Farm2Events.getHandles(lane);
            if (handles.isEmpty()) {
                continue;
            }
            lanePools.get(lane).submit(() -> runLaneHandles(lane, event, handles));
        }
    }

    /**
     * 在车道线程内依次执行该车道的全部处理器；单个处理器异常不影响同车道其他处理器
     */
    private static void runLaneHandles(EventLane lane, F2Event event, List<Farm2EventHandle> handles) {
        for (Farm2EventHandle handle : handles) {
            try {
                handle.handle(event);
            } catch (Exception e) {
                log.error(I18n.msg("车道[?]处理器[?]处理事件失败: ?",
                        lane.getTitle(), handle.getClass().getSimpleName(), event), e);
            }
        }
    }

    /**
     * 获取当前运行状态
     */
    public static boolean isRunning() {
        return running;
    }

    /**
     * 关闭：停止 dispatcher，等待各车道已提交任务限时完成
     */
    public static synchronized void shutdown() {
        if (!running) {
            return;
        }
        stopping = true;
        if (dispatcher != null) {
            dispatcher.interrupt();
            try {
                dispatcher.join(DISPATCHER_AWAIT_SECONDS * 1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        int queueLeft = Farm2Events.queueSize();
        if (queueLeft > 0) {
            log.warn(I18n.msg("应用关闭，事件队列中剩余 ? 个未分发事件被丢弃", queueLeft));
        }
        for (Map.Entry<EventLane, ExecutorService> entry : lanePools.entrySet()) {
            EventLane lane = entry.getKey();
            ExecutorService pool = entry.getValue();
            pool.shutdown();
            try {
                if (!pool.awaitTermination(LANE_AWAIT_SECONDS, TimeUnit.SECONDS)) {
                    log.warn(I18n.msg("车道[?]处理器在?秒内未结束，强制关闭", lane.getTitle(), LANE_AWAIT_SECONDS));
                    pool.shutdownNow();
                }
            } catch (InterruptedException e) {
                pool.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        lanePools.clear();
        running = false;
    }
}
