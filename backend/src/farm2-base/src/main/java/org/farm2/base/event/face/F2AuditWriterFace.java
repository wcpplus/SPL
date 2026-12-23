package org.farm2.base.event.face;

import org.farm2.base.event.F2Event;

/**
 * 审计写入接口（依赖倒置）：farm2-base 不依赖 farm2-auth，
 * 由 farm2-auth 提供实现，应用启动时经 {@link Farm2Events#setAuditWriter} 登记。
 * <p>
 * 实现在事件触发线程执行：当前存在活动事务时，审计行写入该事务（与业务同提交/回滚）；
 * 无事务时由实现自行以独立事务提交。
 */
public interface F2AuditWriterFace {

    /**
     * 同步写入事件审计行
     *
     * @param event 事件
     */
    void writeAudit(F2Event event);
}
