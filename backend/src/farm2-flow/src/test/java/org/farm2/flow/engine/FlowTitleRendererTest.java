package org.farm2.flow.engine;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 标题模板渲染：占位替换、缺失→空串、明细摘要、无模板 null。
 */
class FlowTitleRendererTest {

    private final FlowTitleRenderer renderer =
            new FlowTitleRenderer(new FlowExpressionEngine());

    @Test
    void placeholdersAreReplaced() {
        Map<String, Object> env = Map.of(
                "sys", Map.of("starterName", "张三"),
                "FLOW_LEAVE", Map.of("days", 3L));
        assertEquals("张三的请假申请-3天",
                renderer.render("{sys.starterName}的请假申请-{FLOW_LEAVE.days}天", env));
    }

    @Test
    void missingPlaceholderBecomesEmpty() {
        assertEquals("请假-", renderer.render("请假-{FLOW_X.missing}", Map.of()));
    }

    @Test
    void detailKeyRendersSummary() {
        Map<String, Object> env = Map.of("FLOW_X", Map.of("items", Map.of(
                "list", List.of(Map.of("a", 1)),
                "count", 1,
                "sum", Map.of("amount", 0L))));
        assertEquals("报销单（共 1 行）", renderer.render("报销单（{FLOW_X.items}）", env));
    }

    @Test
    void blankTemplateReturnsNull() {
        assertNull(renderer.render(null, Map.of()));
        assertNull(renderer.render("  ", Map.of()));
    }

    @Test
    void literalJsonBlockPreserved() {
        //提示词内嵌 JSON 结构示例（多行）：大括号块不得被当作占位符吞掉
        String prompt = "输出固定字段：\n"
                + "{\n  \"result\": \"1|0\",\n  \"reason\": \"一句话\"\n}\n"
                + "审核 {sys.starterName} 的申请";
        Map<String, Object> env = Map.of("sys", Map.of("starterName", "张三"));
        String out = renderer.render(prompt, env);
        assertTrue(out.contains("\"result\": \"1|0\""), "JSON 块应原样保留：" + out);
        assertTrue(out.contains("审核 张三 的申请"), "正常占位符仍应替换");
    }

    @Test
    void inlineSingleLineJsonPreserved() {
        //单行 JSON（含引号/冒号/空格）：同样不匹配占位符
        String out = renderer.render("格式：{\"result\": \"1|0\"} 结束", Map.of());
        assertEquals("格式：{\"result\": \"1|0\"} 结束", out);
    }

    @Test
    void placeholderWithSpacesStillWorks() {
        //占位符两端容忍空白（宽松写法兼容）
        Map<String, Object> env = Map.of("sys", Map.of("starterName", "张三"));
        assertEquals("张三的申请", renderer.render("{ sys.starterName }的申请", env));
    }
}
