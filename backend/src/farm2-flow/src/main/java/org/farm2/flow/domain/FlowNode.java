package org.farm2.flow.domain;

import lombok.Data;

/**
 * 流程节点参数（一行=一个版本下一个节点的业务参数；图结构本体在 flow_version.FLOWJSON）
 * 对应表 flow_node。VERSIONID+NODEID 唯一；运行时按节点精确取行不解析整图。
 *
 * @author SPL
 */
@Data
public class FlowNode {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 所属流程版本 flow_version.ID */
    private String versionid;
    /** 图内节点 ID（vue-flow node id） */
    private String nodeid;
    /** 节点类型冗余（START/USER_FORM/AI_NODE/BIZ_ACTION/TIMER/END），便于检索 */
    private String nodetype;
    /** 节点业务参数 JSON（绑表单/审批人规则/AI 应用/actionKey/定时配置等） */
    private String paras;
}
