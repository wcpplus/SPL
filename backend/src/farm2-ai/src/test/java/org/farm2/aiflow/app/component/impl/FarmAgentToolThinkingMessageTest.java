package org.farm2.aiflow.app.component.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 工具思考提示：只留工具名+非空入参，不展示结果。
 */
class FarmAgentToolThinkingMessageTest {

    @Test
    void emptyArguments_hideArgumentLine() {
        assertTrue(FarmAppComponentAgentImpl.buildToolThinkingMessage("我的待办", null)
                .equals("调用工具：我的待办"));
        assertTrue(FarmAppComponentAgentImpl.buildToolThinkingMessage("我的待办", "")
                .equals("调用工具：我的待办"));
        assertTrue(FarmAppComponentAgentImpl.buildToolThinkingMessage("我的待办", " { } ")
                .equals("调用工具：我的待办"));
    }

    @Test
    void nonEmptyArguments_keptRaw() {
        String text = FarmAppComponentAgentImpl.buildToolThinkingMessage(
                "我的功能菜单", "{\"keyword\": \"用户\"}");
        assertTrue(text.startsWith("调用工具：我的功能菜单"));
        assertTrue(text.contains("入参：{\"keyword\": \"用户\"}"));
    }

    @Test
    void resultIsNeverIncluded() {
        String text = FarmAppComponentAgentImpl.buildToolThinkingMessage("我的待办", "{}");
        assertFalse(text.contains("结果："));
    }
}
