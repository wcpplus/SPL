package org.farm2.flow.dto;

import lombok.Data;

/**
 * 流程节点参数（随草稿/图一起保存；落 flow_node 表）
 *
 * @author SPL
 */
@Data
public class FlowNodeDto {
    /** 图内节点 ID（vue-flow node id） */
    private String nodeid;
    /** 节点类型（START/USER_FORM/AI_NODE/BIZ_ACTION/TIMER/END），冗余便于检索 */
    private String nodetype;
    /** 节点业务参数 JSON（绑表单/审批人规则/AI 应用/actionKey/定时配置等） */
    private String paras;
}
