package org.farm2.flow.engine.model;

import lombok.Data;

/**
 * 变量工具节点（VAR_SET）的单条赋值规则（flow_node.PARAS JSON；varRules 数组元素）。
 *
 * <p>三种模式：COPY=复制源变量当前值；TPL=模板渲染（{变量key} 占位）；
 * CONST=常量赋值（打标记给下游条件用）。
 *
 * @author SPL
 */
@Data
public class VarRule {
    /** 目标变量 key（字母开头的标识符/点号路径，含系统大写表单key；同键覆盖上下文） */
    private String targetKey;
    /** 目标变量值类型 S 文本 / N 数字 / B 布尔（空=S）；运行时按此转换写回，变量树按此挂出 */
    private String vtype;
    /** COPY / TPL / CONST */
    private String mode;
    /** COPY：源流程上下文变量 key */
    private String sourceKey;
    /** TPL：模板文本（{变量key} 占位） */
    private String tpl;
    /** CONST：常量值 */
    private String value;
}
