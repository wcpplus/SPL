package org.farm2.base.event;

import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F2EventBuilder.receiverKeys 名单能力单测（P8-1 框架批）：
 * 保序去重、null/空白过滤、不可变副本、10000 上限边界对、不进参数空间、
 * Builder 单次使用纪律、emitWithReceipt 不丢字段。
 * base 模块纯 JUnit，不依赖 Spring 容器。
 */
class F2EventBuilderReceiverKeysTest {

    @AfterEach
    void clearTransactionFlagAndDrainQueue() throws Exception {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        //仅回执用例入队，排空避免污染静态队列影响其他测试
        F2Event drained;
        do {
            drained = Farm2Events.takeEvent(50, TimeUnit.MILLISECONDS);
        } while (drained != null);
    }

    private F2EventBuilder builder() {
        //USER.ADD 是已登记的 AUDIT 级事件，顺带验证名单不触发注册表参数校验
        return Farm2Events.builder(F2EObjectT.USER, "obj-1", F2EActionT.ADD);
    }

    @Test
    void list入口_保序并按首次出现去重() {
        F2Event event = builder().receiverKeys(List.of("u1", "u2", "u1", "u3")).build();
        assertEquals(List.of("u1", "u2", "u3"), event.getReceiverKeys());
    }

    @Test
    void varargs入口_保序并去重() {
        F2Event event = builder().receiverKeys("u1", "u2", "u1").build();
        assertEquals(List.of("u1", "u2"), event.getReceiverKeys());
    }

    @Test
    void null元素与空白串_过滤不抛NPE() {
        //钉死过滤用 StringUtils.isBlank：null 元素不能进 List.copyOf（会 NPE）
        List<String> keys = new ArrayList<>();
        keys.add("u1");
        keys.add(null);
        keys.add("  ");
        keys.add("");
        keys.add("u2");
        F2Event event = builder().receiverKeys(keys).build();
        assertEquals(List.of("u1", "u2"), event.getReceiverKeys());
    }

    @Test
    void 空列表_全空白_null数组_归一为不携带() {
        assertNull(builder().receiverKeys(List.of()).build().getReceiverKeys());
        assertNull(builder().receiverKeys(List.of(" ", "")).build().getReceiverKeys());
        //varargs 运行期 null 数组防御：归一化为不携带，不 NPE
        String[] nullArray = null;
        assertNull(builder().receiverKeys(nullArray).build().getReceiverKeys());
    }

    @Test
    void 旧六参构造器_名单字段为null() {
        F2Event event = new F2Event(
                new F2EObject(F2EObjectT.USER, "obj-1"),
                new F2EAction(F2EActionT.ADD),
                "主题", "正文", null, null);
        assertNull(event.getReceiverKeys());
    }

    @Test
    void 不可变_外部改原List不影响事件_事件内名单只读() {
        List<String> source = new ArrayList<>(List.of("u1", "u2"));
        F2Event event = builder().receiverKeys(source).build();
        source.add("u3");
        assertEquals(List.of("u1", "u2"), event.getReceiverKeys(), "外部修改源名单不得影响已构造事件");
        assertThrows(UnsupportedOperationException.class, () -> event.getReceiverKeys().add("u4"));
    }

    @Test
    void 上限边界_整10000通过_10001拒绝() {
        List<String> atLimit = new ArrayList<>();
        for (int i = 0; i < F2EventBuilder.MAX_RECEIVER_KEYS; i++) {
            atLimit.add("u" + i);
        }
        assertEquals(F2EventBuilder.MAX_RECEIVER_KEYS,
                builder().receiverKeys(atLimit).build().getReceiverKeys().size());

        List<String> overLimit = new ArrayList<>(atLimit);
        overLimit.add("overflow");
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> builder().receiverKeys(overLimit));
        assertTrue(ex.getMessage().contains("上限"));
    }

    @Test
    void 名单不进params_不影响注册表参数校验() {
        F2Event event = builder().receiverKeys("u1", "u2").build();
        assertNull(event.getParams(), "名单是独立字段，不得出现在参数列表");
        assertNotNull(event.getReceiverKeys());
    }

    @Test
    void 带名单_重复build仍抛单次使用异常() {
        F2EventBuilder b = builder().receiverKeys("u1");
        b.build();
        assertThrows(IllegalStateException.class, b::build);
    }

    @Test
    void emitWithReceipt_携带名单不丢字段() {
        F2Event event = builder().subject("回执名单测试").receiverKeys("u1", "u2").build();
        EventReceipt receipt = Farm2Events.emitWithReceipt(event);
        assertTrue(receipt.isAccepted());
        assertEquals(List.of("u1", "u2"), event.getReceiverKeys());
    }
}
