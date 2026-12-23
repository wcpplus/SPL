package org.farm2.flow.service;

import org.farm2.flow.dto.FlowAssigneeResolveDto;
import org.farm2.flow.dto.FlowAssigneeTestDto;
import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.flow.dto.FlowVarTreeDto;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程节点参数（VERSIONID+NODEID 维度；随草稿/发布整批重建与复制）
 *
 * @author SPL
 */
public interface FlowNodeServiceInter {

    /** 载入版本下全部节点参数 */
    List<FlowNodeDto> loadNodes(String versionid);

    /** 整批重建版本下节点参数（物理删旧插新） */
    void saveNodes(String versionid, List<FlowNodeDto> nodes);

    /** 把源版本节点参数整批复制到目标版本（发布/草稿复制用） */
    void copyNodes(String sourceVersionid, String targetVersionid);

    /**
     * 把源版本节点参数整批复制到目标版本，可按节点 ID 覆盖 PARAS
     * （流程复制时重映射内联表单绑定 formDefineId/formKey/formName 用）。
     */
    void copyNodes(String sourceVersionid, String targetVersionid, Map<String, String> parasOverrideByNodeid);

    /**
     * 节点类型清单（设计器左侧节点面板数据源）：
     * [{type,title,icon,className,enabled}]；enabled=false 的类型前端不渲染（后续里程碑放开）。
     */
    List<Map<String, Object>> getNodeTypes();

    /**
     * 变量树（变量树选择器/连线条件弹窗数据源；只读，不产生草稿）：
     * 草稿优先、无草稿取当前发布的节点参数聚合；
     * 分组=sys 系统变量 + 各绑表单节点字段（key=表单key.字段key，字段绑 bindKey 则用绑定值），
     * 叶节点带 label/vtype(S·N)/source(来源节点)。
     */
    List<Map<String, Object>> loadAllVars(String defineid);

    /**
     * 变量树（画布实时模式）：以请求携带的当前画布节点为输入聚合，保证变量树与画布一致
     * （节点参数弹窗确定即可见，不依赖保存草稿）；聚合规则与 {@link #loadAllVars(String)} 相同。
     */
    List<Map<String, Object>> loadAllVars(FlowVarTreeDto req);

    /**
     * 执行人规则测试（设计器「执行人测试」弹窗）：脱离实例，按显式入参调用运行时同一解析器，
     * 返回最终执行人（登录名 + 姓名）；空列表=无执行人。
     */
    FlowAssigneeResolveDto resolveAssignees(FlowAssigneeTestDto req);

    /**
     * 收集画布当前节点清单下全部可用上下文变量 key（发布/试运行校验变量存在性用）。
     */
    Set<String> collectVarKeys(String defineid, List<FlowNodeDto> nodes);

    /**
     * 收集变量树叶节点（含 vtype/multi/multiType）：发布校验 source↔target 类型兼容口径。
     */
    List<org.farm2.flow.dto.FlowVarLeaf> collectVarLeaves(String defineid,
                                                          List<FlowNodeDto> nodes);

    /**
     * 连线条件表达式试编译（设计器「公式构造」模式校验按钮）：委托
     * {@link org.farm2.flow.engine.FlowConditionEvaluator#validateSyntax(String)}，
     * 与流程发布闸（FlowPublishReview）共用同一沙箱实例，只查语法、不查变量存在性
     * （发布期对连线条件同口径：变量失效运行时按"条件不成立"容错，不阻断发布）。
     *
     * @param expr Aviator 表达式原文；null/空白=无条件边，直接通过
     * @return null=校验通过；非空=面向用户的中文错误消息（调用方回 200+valid=false，不抛全局错）
     */
    String checkConditionSyntax(String expr);
}
