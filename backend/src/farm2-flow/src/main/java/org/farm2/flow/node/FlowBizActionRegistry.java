package org.farm2.flow.node;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 业务动作注册表（M4.3）：Spring 自动收集全部 {@link FlowBizActionHandler} 实现。
 *
 * <p>actionKey 重复注册时启动即 fail-fast；无实现模块时注册表为空（清单端点返回空集）。
 *
 * @author SPL
 */
@Component
public class FlowBizActionRegistry {

    private final Map<String, FlowBizActionHandler> handlers = new LinkedHashMap<>();

    public FlowBizActionRegistry(List<FlowBizActionHandler> handlerList) {
        for (FlowBizActionHandler handler : handlerList) {
            FlowBizActionHandler old = handlers.put(handler.getActionKey(), handler);
            if (old != null) {
                throw new IllegalStateException("业务动作 actionKey 重复注册：「"
                        + handler.getActionKey() + "」，请检查同标识的 FlowBizActionHandler 实现");
            }
        }
    }

    /** 按 actionKey 取动作；未注册/空 key 返回 null */
    public FlowBizActionHandler get(String actionKey) {
        return actionKey == null ? null : handlers.get(actionKey);
    }

    /** 全部已注册动作（注册顺序） */
    public List<FlowBizActionHandler> listAll() {
        return List.copyOf(handlers.values());
    }
}
