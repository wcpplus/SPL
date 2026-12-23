package org.farm2.flow.engine;

import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionResult;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 业务动作执行的事务隔离器（独立事务）。
 *
 * <p>为什么需要：引擎在 try/catch 中调 {@code handler.execute()}，动作内部的
 * {@code @Transactional} 服务（如 HR 调岗 transfer）一旦抛异常，穿过其事务代理时会把
 * 外层（发起/办理）事务标记为 rollback-only——引擎接住异常走失败边后，外层提交时报
 * UnexpectedRollbackException：真实失败原因被掩盖、失败边路由落空，且动作半写数据
 * 本会随外层提交落库。
 *
 * <p>独立事务语义：动作全成或全败——失败仅回滚动作自身数据，引擎照常走失败边并在外层
 * 事务落留痕；若外层事务后续回滚，已成功的动作效果保留（动作按幂等设计，重入安全）。
 *
 * @author SPL
 */
@Component
public class FlowBizActionTxRunner {

    /** 在独立事务中执行动作（异常向外抛，由引擎 catch 后路由失败边） */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public FlowBizActionResult execute(FlowBizActionHandler handler,
                                       FlowBizActionContext ctx) throws Exception {
        return handler.execute(ctx);
    }
}
