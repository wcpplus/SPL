package org.farm2.flow.engine.model;

import lombok.Data;

/**
 * 流程节点（运行时视图：图拓扑 + 业务参数）。
 *
 * @author SPL
 */
@Data
public class FlowGraphNode {
    /** 图内节点 ID */
    private String id;
    /** 业务类型 START/USER_FORM/END… */
    private String type;
    /** 展示名（消息/留痕用；data.title→data.label→id） */
    private String title;
    /** 业务参数（START/USER_FORM 节点有；其余可能为 null） */
    private NodeParas paras;
}
