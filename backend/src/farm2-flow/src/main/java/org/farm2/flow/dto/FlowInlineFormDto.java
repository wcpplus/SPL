package org.farm2.flow.dto;

import lombok.Data;

/**
 * 节点专属表单创建请求（节点配置弹窗 / 保存草稿兜底 ensure 用）。
 * KEY 自动 = FLOW_<流程KEY>_<节点ID>（大写清洗）；同节点重复调用幂等返回已存在定义。
 *
 * @author SPL
 */
@Data
public class FlowInlineFormDto {
    /** 流程定义 ID */
    private String defineid;
    /** 图内节点 ID */
    private String nodeid;
    /** 节点标题（命名与分类路径用；空则用节点 ID） */
    private String nodeName;
}
