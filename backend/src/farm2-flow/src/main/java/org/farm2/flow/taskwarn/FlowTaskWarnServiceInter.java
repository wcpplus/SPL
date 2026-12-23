package org.farm2.flow.taskwarn;

import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.domain.FlowTaskWarn;
import org.farm2.flow.engine.model.NodeParas;

/**
 * 人工任务预警（v0.18.0 SLA）：派发事务内排队 + 扫描器到点认领发事件。
 *
 * @author SPL
 */
public interface FlowTaskWarnServiceInter {

    /**
     * 新任务排队：按节点 warnHours/dueHours 各插一行预警队列（FIRETIME=任务创建时刻+时长，
     * DEADLINE 冗余超期时刻；未配置的档位不插）。两档独立，可单配。
     * 调用点：引擎派发循环（普通+会签每人）、转交/追加派生任务（insertDerivedTodo）。
     * 试运行实例由调用方护栏（testRunnerKey）不进此方法。
     */
    void queueForNewTask(FlowRuntimeInstance instance, String nodeid, String nodeTitle,
                         NodeParas paras, FlowRuntimeTask task);

    /**
     * 实例异常终结（abort/markError）联动作废：该实例全部待发行 0→9。
     * （stopInstance 的同款作废由 FlowInstanceServiceImpl 直调 Dao，此方法供引擎侧使用。）
     */
    void cancelPendingByInstance(String instanceid);

    /**
     * 到点认领并发射事件（扫描器逐行调用，单事务）：
     * 条件 UPDATE 认领 0→1（多服务器互斥）→ 护栏（任务仍 STATE=1 且实例仍 STATE=1，
     * 失败置 9 不补发）→ 发 FLOW_TASK.WARN/DUE 事件（动作执行人=办理人）。
     *
     * @return true=认领成功（无论护栏是否通过）
     */
    boolean claimAndFire(FlowTaskWarn row);
}
