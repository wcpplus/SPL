package org.farm2.flow.node;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 业务动作执行上下文（引擎装配后传入 {@link FlowBizActionHandler#execute}）。
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class FlowBizActionContext {
    /** 流程实例 ID */
    private String instanceId;
    /** 流程标识 FLOWKEY */
    private String flowkey;
    /** 推进操作人 KEYID（审批通过人） */
    private String operatorKey;
    /** 已按 paramMap 从流程上下文装配的参数（必填缺失引擎已拦截） */
    private Map<String, Object> params;
    /** 本次执行凭证（jobId:stepNo；需去重的动作可据此写幂等键，非强制） */
    private String runToken;
    /** 动态字段映射的引擎解析结果（动作无 dynamicSchema 时为空列表） */
    private List<FlowDynamicArg> dynamicArgs;
}
