package org.farm2.flow.domain;

import lombok.Data;

/**
 * 流程版本（一行=一个版本：0草稿、1当前发布、9历史版本）
 * 对应表 flow_version。发布即冻结——实例锚定 VERSIONID 快照，办理语义绝对稳定。
 *
 * @author SPL
 */
@Data
public class FlowVersion {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 0草稿、1当前发布、9历史版本 */
    private String state;
    private String note;
    /** 所属流程定义 flow_define.ID */
    private String defineid;
    /** 发布版本号从 1 递增（定义内）；草稿为 0 */
    private Integer version;
    /** 图结构 JSON（vue-flow 序列化：nodes/edges/坐标/连线条件），节点业务参数另存 flow_node */
    private String flowjson;
    /** 发布时间 yyyyMMddHHmmss，草稿为空 */
    private String publishtime;
}
