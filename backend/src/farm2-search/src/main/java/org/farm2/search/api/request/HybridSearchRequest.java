package org.farm2.search.api.request;

import org.farm2.search.api.DocFilter;
import org.farm2.search.api.query.QueryClause;
import org.farm2.search.api.query.VectorClause;

import java.util.List;

/**
 * 混合检索请求：文本路 + 向量路，结果用 RRF 融合（用于 RAG 索引）。
 *
 * @param index         逻辑索引名（"rag"）
 * @param textClause    文本全文子句（可空，此时只走向量路）
 * @param vectorClause  向量近邻子句（可空，此时只走文本路）
 * @param filterClauses 结构化过滤条件，同时作用于文本路与向量路
 * @param page          分页
 * @param highlight     高亮
 * @param postFilter    后置权限兜底
 * @param rrf           RRF 参数
 */
public record HybridSearchRequest(String index,
                                  QueryClause textClause,
                                  VectorClause vectorClause,
                                  List<QueryClause> filterClauses,
                                  PageRequest page,
                                  HighlightOptions highlight,
                                  DocFilter postFilter,
                                  RrfOptions rrf) {

    public static Builder builder(String index) {
        return new Builder(index);
    }

    public static final class Builder {
        private final String index;
        private QueryClause textClause;
        private VectorClause vectorClause;
        private final List<QueryClause> filterClauses = new java.util.ArrayList<>();
        private PageRequest page = new PageRequest(1, 10);
        private HighlightOptions highlight = HighlightOptions.none();
        private DocFilter postFilter;
        private RrfOptions rrf = RrfOptions.defaults();

        private Builder(String index) {
            this.index = index;
        }

        public Builder text(QueryClause textClause) {
            this.textClause = textClause;
            return this;
        }

        public Builder vector(VectorClause vectorClause) {
            this.vectorClause = vectorClause;
            return this;
        }

        public Builder filter(QueryClause clause) {
            this.filterClauses.add(clause);
            return this;
        }

        public Builder filters(List<QueryClause> clauses) {
            this.filterClauses.addAll(clauses);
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

        public Builder highlight(HighlightOptions highlight) {
            this.highlight = highlight;
            return this;
        }

        public Builder postFilter(DocFilter postFilter) {
            this.postFilter = postFilter;
            return this;
        }

        public Builder rrf(RrfOptions rrf) {
            this.rrf = rrf;
            return this;
        }

        public HybridSearchRequest build() {
            return new HybridSearchRequest(index, textClause, vectorClause,
                    List.copyOf(filterClauses), page, highlight, postFilter, rrf);
        }
    }
}
