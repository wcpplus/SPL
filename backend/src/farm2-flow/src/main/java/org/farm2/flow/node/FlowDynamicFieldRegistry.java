package org.farm2.flow.node;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 动态字段提供者注册表：Spring 自动收集全部 {@link FlowDynamicFieldProvider} 实现。
 * schemaKey 重复注册时启动即 fail-fast。
 *
 * @author SPL
 */
@Component
public class FlowDynamicFieldRegistry {

    private final Map<String, FlowDynamicFieldProvider> providers = new LinkedHashMap<>();

    public FlowDynamicFieldRegistry(List<FlowDynamicFieldProvider> providerList) {
        for (FlowDynamicFieldProvider provider : providerList == null ? List.<FlowDynamicFieldProvider>of() : providerList) {
            FlowDynamicFieldProvider old = providers.put(provider.getSchemaKey(), provider);
            if (old != null) {
                throw new IllegalStateException("动态字段 schemaKey 重复注册：「"
                        + provider.getSchemaKey() + "」，请检查同标识的 FlowDynamicFieldProvider 实现");
            }
        }
    }

    /** schemaKey 是否有提供者 */
    public boolean isRegistered(String schemaKey) {
        return schemaKey != null && providers.containsKey(schemaKey);
    }

    /**
     * 取 schema 字段清单。
     *
     * @return 字段清单；schemaKey 无提供者返回 null；有提供者但表单未发布返回空列表
     */
    public List<FlowDynamicField> getFields(String schemaKey) {
        FlowDynamicFieldProvider provider = schemaKey == null ? null : providers.get(schemaKey);
        return provider == null ? null : provider.getFields();
    }
}
