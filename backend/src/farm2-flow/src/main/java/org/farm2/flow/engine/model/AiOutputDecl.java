package org.farm2.flow.engine.model;

import lombok.Data;

/**
 * AI 节点 TEXT 输出模式的动态输出声明（一行；flow_node.PARAS JSON）。
 *
 * <p>与动作节点 handler 代码静态声明不同，AI 节点输出由流程设计者在参数窗动态配置：
 * AI 的整段返回按 vtype 转换后写入 {@code ai.<节点id>.<name>}。
 *
 * @author SPL
 */
@Data
public class AiOutputDecl {
    /** 输出名（最终变量 ai.<节点id>.name 的末段；合法标识符） */
    private String name;
    /** 值类型 S文本/N数字/B布尔，口径见 FlowVariableType */
    private String vtype;
    /** 说明（变量树展示） */
    private String note;
}
