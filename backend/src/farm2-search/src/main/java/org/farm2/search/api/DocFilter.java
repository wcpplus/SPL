package org.farm2.search.api;

import java.util.Map;
import java.util.Set;

/**
 * 后置文档过滤器（权限兜底）。
 * <p>
 * 入参是字段名到字段值的 Map，而非某个检索库的 Document 对象，从而与 Lucene/ES 解耦。
 * 能下推引擎的过滤（model/typeIds/tagKeys/时间/权限集合）应优先用 {@code BoolClause.FILTER}
 * 或 {@link TermsClause}；本接口只用于无法下推、需要实时复杂判定的兜底。
 */
@FunctionalInterface
public interface DocFilter {

    /**
     * @param doc 命中文档的字段快照（KEYWORD/TEXT 为 String，多值为逗号拼接或 List，由实现约定）
     * @return true 表示保留该文档
     */
    boolean handle(Map<String, Object> doc);

    /**
     * 该过滤器判定所需的字段名集合。引擎据此在候选过滤阶段只加载这些字段，
     * 避免对窗口内每条候选全字段加载（正文等大字段的反序列化是主要开销）。
     *
     * <p>注意：声明后 {@link #handle(Map)} 的快照里只有这些字段（外加引擎追加的标签聚合字段），
     * 读取未声明字段将得到 null。
     *
     * @return 所需字段名集合；null 表示"不确定/需要全部字段"，引擎退化为全字段加载（行为同旧实现）
     */
    default Set<String> requiredFields() {
        return null;
    }
}
