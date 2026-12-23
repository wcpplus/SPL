package org.farm2.base.event.face;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.F2EventBuilder;
import org.farm2.base.event.EventLane;
import org.farm2.base.event.EventReceipt;
import org.farm2.base.event.Farm2EventRunner;
import org.farm2.base.event.EventKey;
import org.farm2.base.event.EventDefinition;
import org.farm2.base.event.EventLevel;
import org.farm2.base.event.registry.EventDefinitionRegistry;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.base.utils.FarmRequestContext;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.structure.ResourceInfo;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 事件总线入口
 * <p>
 * 运行时模型：
 * - 有界队列（{@link #QUEUE_CAPACITY}），队列满时新事件丢弃并计数告警；
 * - 常驻 dispatcher 线程阻塞抓取事件，按车道（{@link EventLane}）分发到各车道独立线程池，
 *   车道之间互不拖累；
 * - 处理器通过 {@link #register(Farm2EventHandle, EventLane)} 注册。
 * <p>
 * 事务语义：在活动事务中触发事件时，事件在事务提交（afterCommit）后才入队，事务回滚则不触发。
 */
@Slf4j
public class Farm2Events {

    /**
     * 队列容量（真实有界）
     */
    private static final int QUEUE_CAPACITY = 10000;

    /**
     * 队列告警阈值（队列使用率超过此百分比时打印 WARN）
     */
    private static final int WARN_PERCENT = 80;

    private static final LinkedBlockingQueue<F2Event> queue = new LinkedBlockingQueue<>(QUEUE_CAPACITY);

    /**
     * 累计丢弃的事件总数
     */
    private static final AtomicLong discardedCount = new AtomicLong(0);

    /**
     * 按车道分组的处理器
     */
    private static final Map<EventLane, List<Farm2EventHandle>> laneHandles = new EnumMap<>(EventLane.class);

    static {
        for (EventLane lane : EventLane.values()) {
            laneHandles.put(lane, new CopyOnWriteArrayList<>());
        }
        //启动常驻 dispatcher 与车道池
        Farm2EventRunner.start();
    }

    /**
     * 审计写入器（由 farm2-auth 实现并在启动时登记）
     */
    private static volatile F2AuditWriterFace auditWriter;

    /**
     * 可用于匹配任何对象ID
     */
    public static final String ANY = "any";

    /**
     * 登记审计写入器
     */
    public static void setAuditWriter(F2AuditWriterFace writer) {
        auditWriter = writer;
    }

    /**
     * 创建事件构造器
     */
    public static F2EventBuilder builder(F2EObjectT objectType, String objectId, F2EActionT actionType) {
        return new F2EventBuilder(objectType, objectId, actionType);
    }

    /**
     * 注册处理器到指定车道
     */
    public static void register(Farm2EventHandle handle, EventLane lane) {
        laneHandles.get(lane).add(handle);
    }

    /**
     * 获取指定车道的处理器
     */
    public static List<Farm2EventHandle> getHandles(EventLane lane) {
        return laneHandles.get(lane);
    }

    /**
     * 获取默认车道的处理器
     */
    public static List<Farm2EventHandle> getHandles() {
        return laneHandles.get(EventLane.DEFAULT);
    }

    /**
     * dispatcher 抓取事件（带超时的阻塞 poll，超时返回 null）
     */
    public static F2Event takeEvent(long timeout, TimeUnit unit) throws InterruptedException {
        return queue.poll(timeout, unit);
    }

    /**
     * 当前队列大小
     */
    public static int queueSize() {
        return queue.size();
    }

    /**
     * 错误事件
     */
    public static void emitError(String note) {
        builder(F2EObjectT.ERROR, F2EObjectT.ERROR.name(), F2EActionT.ERROR)
                .content(F2EObjectT.ERROR.getTitle() + ":" + note).emit();
    }

    /**
     * 触发事件：
     * - AUDIT 级事件：审计行先在当前事务内同步写入（事务回滚审计一起回滚），提交后再异步分发；
     * - 活动事务中副作用注册 afterCommit，事务提交后才入队；无事务则直接入队。
     *
     * @param event 事件
     */
    public static void emit(F2Event event) {
        EventDefinition definition = EventDefinitionRegistry.get(
                new EventKey(event.getObj().getType(), event.getAction().getType()));
        if (definition != null && definition.getLevel() == EventLevel.AUDIT && auditWriter != null) {
            auditWriter.writeAudit(event);
            event.setAuditWritten(true);
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doEmit(event);
                }
            });
        } else {
            doEmit(event);
        }
    }

    /**
     * 入队（在事务提交后或无事务时执行）
     *
     * @param event 事件
     */
    public static void doEmit(F2Event event) {
        enrichIp(event);
        int currentSize = queue.size();
        if (currentSize >= QUEUE_CAPACITY || !queue.offer(event)) {
            //队列已满：丢弃事件并告警
            long total = discardedCount.incrementAndGet();
            log.warn(I18n.msg("事件队列已满，事件被丢弃，累计丢弃总数：?，丢弃事件：?", total, event));
            return;
        }
        //队列使用率超过告警阈值时打印 WARN（不丢弃事件）
        int percent = currentSize * 100 / QUEUE_CAPACITY;
        if (percent >= WARN_PERCENT) {
            log.warn(I18n.msg("事件队列使用率已达 ?%，当前队列大小：?/?，请关注消费速度", percent, currentSize, QUEUE_CAPACITY));
        }
    }

    /**
     * 带显式回执的入队（P5-R4c 结果规则派发用）。与 {@link #emit(F2Event)} 的区别：
     * <ul>
     *   <li><b>禁止在活动事务内调用</b>：本口不做 afterCommit 注册，调用方必须在事务提交后的回调
     *       （或独立无事务上下文，如手工重试的"发射段"）中调用；活动事务内调用直接抛异常，
     *       避免"事务回滚但事件已入队"或"同事务内拿不到可靠回执"。</li>
     *   <li>队列满/入队失败显式返 {@link EventReceipt.Status#REJECTED}（带原因），不再静默丢弃；
     *       同时累计 {@link #discardedCount} 保持监控口径一致。</li>
     *   <li>AUDIT 级事件仍先同步写审计（无事务时由审计实现以独立事务提交），再入队。</li>
     * </ul>
     * 旧 {@link #emit} 行为完全不变，既有调用方零影响。
     *
     * @param event 已 build 的事件
     * @return 入队回执（ACCEPTED/REJECTED+原因）
     */
    public static EventReceipt emitWithReceipt(F2Event event) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "emitWithReceipt 禁止在活动事务内调用：请在事务提交后的 afterCommit 回调或无事务上下文中使用");
        }
        EventDefinition definition = EventDefinitionRegistry.get(
                new EventKey(event.getObj().getType(), event.getAction().getType()));
        if (definition != null && definition.getLevel() == EventLevel.AUDIT && auditWriter != null) {
            auditWriter.writeAudit(event);
            event.setAuditWritten(true);
        }
        enrichIp(event);
        int currentSize = queue.size();
        if (currentSize >= QUEUE_CAPACITY || !queue.offer(event)) {
            long total = discardedCount.incrementAndGet();
            String reason = I18n.msg("事件队列已满（容量 ?，当前 ?），事件入队被拒，累计拒绝：?",
                    QUEUE_CAPACITY, currentSize, total);
            log.warn("{}，事件：{}", reason, event);
            return EventReceipt.rejected(reason);
        }
        int percent = currentSize * 100 / QUEUE_CAPACITY;
        if (percent >= WARN_PERCENT) {
            log.warn(I18n.msg("事件队列使用率已达 ?%，当前队列大小：?/?，请关注消费速度", percent, currentSize, QUEUE_CAPACITY));
        }
        return EventReceipt.accepted();
    }

    /** 如果操作人没有带 IP，则从线程中抓取 ip（doEmit 与回执口共用，保证两路径行为一致）。 */
    private static void enrichIp(F2Event event) {
        if (event.getAction().getOperator() != null && (
                event.getAction().getOperator().getIp() == null
                        || event.getAction().getOperator().getIp().equals("NONE")
        )) {
            event.getAction().getOperator().setIp(FarmRequestContext.getClientIp());
        }
    }

    /**
     * 获取累计丢弃的事件总数
     */
    public static long getDiscardedCount() {
        return discardedCount.get();
    }

    public static ResourceInfo getResourceInfo() {
        return new ResourceInfo("业务事件", QUEUE_CAPACITY, queue.size());
    }
}
