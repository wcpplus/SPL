package org.farm2.flow.dto;

import lombok.Data;

/**
 * 连线条件表达式试编译请求（设计器「公式构造」模式校验按钮，2026-11-27）。
 *
 * <p>纯静态校验：后端只用流程引擎沙箱 Aviator 实例编译、不执行，不碰业务数据，
 * 也不需要 defineid/画布节点——语法编译与变量数据无关。
 *
 * @author SPL
 */
@Data
public class FlowExprCheckDto {

    /** 待校验 Aviator 表达式原文（空串/null=无条件边，直接通过） */
    private String expr;
}
