package org.farm2.aiflow.dto;

import lombok.Data;

/**
 * 组件被哪些流程节点引用（用于"从同类型组件复用"抽屉的节点名列展示）
 * 一个 aiflowappcomponent 可能被多个 aiflowapp 流程的多个节点引用，
 * 所以返回 List&lt;ComponentReferenceDto&gt;。
 */
@Data
public class ComponentReferenceDto {
    /** 引用此组件的流程（aiflowapp）id */
    private String appId;
    /** 引用此组件的流程名称（用于"节点名"tag 前缀展示） */
    private String appName;
    /** 节点在 flowjson 里的 id（用于定位） */
    private String nodeId;
    /** 节点 title（用户在画布里给节点起的名字） */
    private String nodeTitle;
}
