package org.farm2.search.api.request;

import org.farm2.search.api.DocFilter;
import org.farm2.search.api.query.QueryClause;

import java.util.List;

/**
 * 全文检索请求。
 * <p>
 * 顶层 clauses 默认以 AND 语义组合（等价全部 MUST）；如需 OR/FILTER 组合请显式用 BoolClause。
 *
 * @param index               逻辑索引名（"main" / "rag"，由 SearchEngineManager 路由）
 * @param clauses             查询子句
 * @param page                分页与候选窗口
 * @param sorts               排序（空表示按相关度）
 * @param highlight           高亮选项
 * @param tagAggregationField 标签聚合的"显示名"字段（countTags），空表示不聚合
 * @param tagKeyField         标签聚合的"key"字段（与显示名字段按下标一一对应，如 tagKeys 对应 tagTitles）；
 *                            为空时 ResultTag.key 返回 null
 * @param postFilter          后置权限过滤器（兜底），空表示不过滤
 */
public record SearchRequest(String index,
                            List<QueryClause> clauses,
                            PageRequest page,
                            List<SortField> sorts,
                            HighlightOptions highlight,
                            String tagAggregationField,
                            String tagKeyField,
                            DocFilter postFilter) {

    public static Builder builder(String index) {
        return new Builder(index);
    }

    public static final class Builder {
        private final String index;
        private final List<QueryClause> clauses = new java.util.ArrayList<>();
        private PageRequest page = new PageRequest(1, 10);
        private List<SortField> sorts = List.of();
        private HighlightOptions highlight = HighlightOptions.none();
        private String tagAggregationField;
        private String tagKeyField;
        private DocFilter postFilter;

        private Builder(String index) {
            this.index = index;
        }

        public Builder clause(QueryClause clause) {
            this.clauses.add(clause);
            return this;
        }

        public Builder clauses(List<QueryClause> clauses) {
            this.clauses.addAll(clauses);
            return this;
        }

        public Builder page(PageRequest page) {
            this.page = page;
            return this;
        }

        public Builder page(int page, int pageSize) {
            this.page = new PageRequest(page, pageSize);
            return this;
        }

        public Builder sorts(List<SortField> sorts) {
            this.sorts = sorts;
            return this;
        }

        public Builder highlight(HighlightOptions highlight) {
            this.highlight = highlight;
            return this;
        }

        public Builder aggregateTags(String field) {
            this.tagAggregationField = field;
            return this;
        }

        /**
         * 设置标签聚合，并指定显示名字段与对应的 key 字段（按下标一一对应）。
         */
        public Builder aggregateTags(String titleField, String keyField) {
            this.tagAggregationField = titleField;
            this.tagKeyField = keyField;
            return this;
        }

        public Builder postFilter(DocFilter postFilter) {
            this.postFilter = postFilter;
            return this;
        }

        public SearchRequest build() {
            return new SearchRequest(index, List.copyOf(clauses), page, sorts, highlight,
                    tagAggregationField, tagKeyField, postFilter);
        }
    }
}
