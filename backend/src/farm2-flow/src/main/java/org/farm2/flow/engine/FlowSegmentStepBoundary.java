package org.farm2.flow.engine;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 自动节点步协议的事务边界：把每个节点的 ENTER 与 FINISH 各放进一个独立短事务并立即提交。
 *
 * <p>段推进时：
 * <ul>
 *   <li>{@link #enter ENTER}：落游标（instance.CURRENTNODEID）+ 作业登记 ATTEMPTNODE/STEPNO/续租；
 *       提交后再执行 AI 调用/业务动作，慢调用期间不持有任何连接；</li>
 *   <li>{@link #finish FINISH}：落变量 upsert、留痕、快照、派单，以及作业推进/完成；
 *       作业更新 0 行（租约被回收）随 FINISH 整体回滚 ⇒ 不产生重复效果。</li>
 * </ul>
 *
 * <p>单元测试中直接 {@code new} 本类（非 Spring 代理），两方法退化为立即执行 Runnable，
 * 使旧的同步引擎用例行为不变。
 *
 * @author SPL
 */
@Component
public class FlowSegmentStepBoundary {

    /** ENTER 短事务：游标 + 作业步登记。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enter(Runnable work) {
        work.run();
    }

    /** FINISH 短事务：节点全部写入 + 作业推进/完成。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void finish(Runnable work) {
        work.run();
    }
}
