package org.farm2.flow.engine;

/**
 * 单次推进结果。
 *
 * @author SPL
 */
public enum FlowEngineResult {
    /** 进入人工节点，已派生待办，等待办理 */
    WAIT,
    /** 到达结束节点，实例办结 */
    COMPLETE,
    /** 推进异常，实例已置 STATE=5 并留痕 */
    ERROR
}
