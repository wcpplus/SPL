package org.farm2.base.event.face;

import org.farm2.base.event.EventReceipt;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Farm2Events#emitWithReceipt} 回执口测试（P5-R4c）。
 *
 * <p>base 模块仅用纯 JUnit（无 mockito），审计写入器用手写 stub。
 * 队列满 REJECTED 的真实触发因队列是容量 10000 的静态 final 有界队列、不可注入，
 * 该分支与旧 {@code doEmit} 的 offer 判断同源，其状态机回写由 farm2-perf 派发器单测
 * （mock 发射组件返 REJECTED）覆盖，本类只钉事务边界、ACCEPTED 与审计前置写入。
 */
class Farm2EventsReceiptTest {

    @AfterEach
    void clearTransactionFlagAndDrainQueue() throws Exception {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        //排空本类入队事件，避免污染静态队列影响其他测试
        F2Event drained;
        do {
            drained = Farm2Events.takeEvent(50, TimeUnit.MILLISECONDS);
        } while (drained != null);
    }

    private F2Event normalEvent() {
        return Farm2Events.builder(F2EObjectT.SYSTEM, "obj-1", F2EActionT.NOTIFY)
                .subject("回执测试").build();
    }

    @Test
    void accepted_whenNoActiveTransactionAndQueued() {
        //ACCEPTED 即 offer 成功的充分证据（offer 失败必返 REJECTED）；常驻 dispatcher 会实时消费队列，
        //不在此 takeEvent 抢事件（静态 dispatcher 线程先取会导致偶发 null）
        EventReceipt receipt = Farm2Events.emitWithReceipt(normalEvent());

        assertTrue(receipt.isAccepted());
        assertEquals(EventReceipt.Status.ACCEPTED, receipt.status());
    }

    @Test
    void throws_whenCalledInsideActiveTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> Farm2Events.emitWithReceipt(normalEvent()));
        assertTrue(ex.getMessage().contains("禁止在活动事务内调用"));
    }

    @Test
    void auditEvent_writesAuditBeforeReturningAccepted() throws Exception {
        //USER.ADD 是已注册的 AUDIT 级事件；注入手写 stub 记录同步审计写入
        AtomicReference<F2Event> audited = new AtomicReference<>();
        Farm2Events.setAuditWriter(audited::set);
        try {
            F2Event event = Farm2Events.builder(F2EObjectT.USER, "u1", F2EActionT.ADD)
                    .subject("新增用户").build();
            EventReceipt receipt = Farm2Events.emitWithReceipt(event);

            assertTrue(receipt.isAccepted());
            assertEquals(event, audited.get(), "AUDIT 级事件必须先同步写审计再入队");
            assertTrue(event.isAuditWritten(), "事件须标记审计已写");
        } finally {
            Farm2Events.setAuditWriter(null);
        }
    }

    @Test
    void rejectedReason_isNullOnAccepted() {
        EventReceipt receipt = Farm2Events.emitWithReceipt(normalEvent());
        assertTrue(receipt.isAccepted());
        //noinspection ConstantConditions
        assertFalse(receipt.isAccepted() && receipt.reason() != null, "ACCEPTED 不应带原因");
    }
}
