package org.farm2.flow.engine;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.Supplier;

/**
 * AI 节点调用的事务边界（M4.4 B.4）。
 *
 * <p>为什么需要：worker 在 ENTER 与 FINISH 两个独立短事务之间执行自动节点，AI 同步调用
 * 秒级~十秒级，期间不做任何 DB 访问、不应持有数据库连接——多个 AI 节点/并发段会迅速
 * 耗尽连接池。本边界以 {@link Propagation#NOT_SUPPORTED} <b>挂起可能存在的外层事务</b>
 * （连接归还连接池），在无事务状态下执行 AI 调用与 JSON 提取，返回后再由 FINISH
 * 短事务做变量 upsert 与留痕。
 *
 * <p>为什么不是 REQUIRES_NEW：AI 调用期间没有 DB 写入，开新事务等于白占一个连接；
 * NOT_SUPPORTED 只挂起、不新建，正是"释放连接、啥也不要"的语义。
 * （v0.8.9 异步化后 worker 线程本就无外层事务，本边界退化为无害透传，保留作防御。）
 *
 * <p>脱离 Spring 直接 new（单元测试）时，代理不生效，本类退化为直接执行 supplier，
 * 行为一致（测试里本来就没有真实事务）。
 *
 * @author SPL
 */
@Component
public class FlowAiCallTxBoundary {

    /** 挂起当前事务后执行；异常向外抛（事务拦截器同样会先恢复外层事务），由引擎走失败边 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public <T> T runWithoutTransaction(Supplier<T> action) {
        return action.get();
    }
}
