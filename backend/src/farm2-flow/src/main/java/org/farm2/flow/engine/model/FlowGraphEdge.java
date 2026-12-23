package org.farm2.flow.engine.model;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 流程连线（运行时视图）。
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class FlowGraphEdge {
    /** 边 ID */
    private String id;
    /** 来源节点 */
    private String source;
    /** 目标节点 */
    private String target;
    /** Aviator 条件表达式；空=无条件兜底边 */
    private String condition;
    /** 分支结果标记：error=失败分支（BIZ_ACTION 动作失败时走此边，忽略其上条件） */
    private String result;
    /**
     * 并行边（实线，v0.10.0）：true=满足条件的此类出边全部激活各开一路；
     * false=普通选择边（虚线，多条出边按条件只选一条）。存量图缺省 false。
     * 系统边（result=error/noassignee）不得标实线（发布校验拦截）。
     */
    private boolean parallel;

    /** 兼容构造（无并行标记=虚线选择边） */
    public FlowGraphEdge(String id, String source, String target, String condition, String result) {
        this(id, source, target, condition, result, false);
    }
}
