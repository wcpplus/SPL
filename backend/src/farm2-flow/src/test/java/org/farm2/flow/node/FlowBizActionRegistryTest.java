package org.farm2.flow.node;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 业务动作注册表单测：空表/收集/按 key 取/重复 key fail-fast。
 *
 * @author SPL
 */
class FlowBizActionRegistryTest {

    /** 最小动作桩 */
    private FlowBizActionHandler handler(String key) {
        return new FlowBizActionHandler() {
            @Override
            public String getActionKey() {
                return key;
            }

            @Override
            public String getTitle() {
                return key;
            }

            @Override
            public String getDescription() {
                return "";
            }

            @Override
            public List<FlowBizActionParam> getParams() {
                return List.of();
            }

            @Override
            public FlowBizActionResult execute(FlowBizActionContext ctx) {
                return FlowBizActionResult.ok("");
            }
        };
    }

    @Test
    void emptyWhenNoHandler() {
        FlowBizActionRegistry registry = new FlowBizActionRegistry(List.of());
        assertTrue(registry.listAll().isEmpty());
        assertNull(registry.get("ANY"));
        assertNull(registry.get(null));
    }

    @Test
    void registersAndGets() {
        FlowBizActionHandler h = handler("HR_TRANSFER");
        FlowBizActionRegistry registry = new FlowBizActionRegistry(List.of(h));
        assertTrue(registry.listAll().size() == 1);
        assertSame(h, registry.get("HR_TRANSFER"));
    }

    @Test
    void duplicateKeyFailsFast() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> new FlowBizActionRegistry(List.of(handler("DUP"), handler("DUP"))));
        assertTrue(e.getMessage().contains("重复注册"));
    }
}
