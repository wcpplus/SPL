package org.farm2.search.api;

import java.util.Map;
import java.util.Set;

/**
 * {@link DocFilter} 构造工具。
 */
public final class DocFilters {

    private DocFilters() {
    }

    /**
     * 给一个 lambda 实现的过滤器补充"判定所需字段"声明，供引擎按需加载字段、降低候选过滤开销。
     *
     * <p>等价于手写匿名类同时实现 {@link DocFilter#handle(Map)} 与 {@link DocFilter#requiredFields()}；
     * lambda 无法覆写 default 方法，所以用这个包装器。
     *
     * @param delegate 过滤逻辑（通常是一个 lambda）
     * @param fields   handle 判定中实际读取的字段名；漏声明的字段在快照中将为 null，务必列全
     */
    public static DocFilter withFields(DocFilter delegate, Set<String> fields) {
        Set<String> immutable = Set.copyOf(fields);
        return new DocFilter() {
            @Override
            public boolean handle(Map<String, Object> doc) {
                return delegate.handle(doc);
            }

            @Override
            public Set<String> requiredFields() {
                return immutable;
            }
        };
    }
}
