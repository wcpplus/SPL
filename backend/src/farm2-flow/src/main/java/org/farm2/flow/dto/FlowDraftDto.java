package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 流程草稿/版本图（设计器读写单元：图结构 FLOWJSON + 节点参数列表）
 *
 * @author SPL
 */
@Data
public class FlowDraftDto {
    /** 版本行 ID（flow_version.ID；新建草稿保存后回填） */
    private String id;
    /** 版本号（草稿 0，发布版 ≥1） */
    private Integer version;
    /** 图结构 JSON（vue-flow 序列化：nodes/edges/坐标/连线条件） */
    private String flowjson;
    /** 版本备注 */
    private String note;
    /** 节点业务参数列表（落 flow_node 表，VERSIONID+NODEID 唯一） */
    private List<FlowNodeDto> nodes;
}
