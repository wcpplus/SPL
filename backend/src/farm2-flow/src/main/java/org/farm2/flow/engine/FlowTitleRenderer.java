package org.farm2.flow.engine;

import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 模板渲染（M4.2；v0.9.2 起占位符支持 Aviator 表达式与函数，见 {@link FlowExpressionEngine}）。
 *
 * <p>对外口径不变：模板 null/空白 → 返回 null（调用方决定兜底，如标题用流程名）。
 *
 * @author SPL
 */
@Component
public class FlowTitleRenderer {

    private final FlowExpressionEngine expressionEngine;

    public FlowTitleRenderer(FlowExpressionEngine expressionEngine) {
        this.expressionEngine = expressionEngine;
    }

    public String render(String template, Map<String, Object> env) {
        if (template == null || template.isBlank()) {
            return null;
        }
        return expressionEngine.renderTemplate(template, env == null ? Map.of() : env);
    }
}
