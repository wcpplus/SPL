package org.farm2.search.api.response;

import org.farm2.search.api.request.PageRequest;

import java.util.List;

/**
 * 检索结果。
 *
 * @param totalSize     命中总数（受 {@link #totalRelation} 约束）
 * @param totalRelation totalSize 是精确值还是下界
 * @param page          当前页（1-based）
 * @param pageSize      每页条数
 * @param totalPage     总页数
 * @param hits          当前页命中
 * @param tags          标签聚合（countTags），无则空列表
 * @param searchType    检索类型标识（透传，兼容旧 DocumentResult.searchType）
 * @param searchTitle   检索标题（透传）
 */
public record SearchResponse(long totalSize,
                             TotalRelation totalRelation,
                             int page,
                             int pageSize,
                             int totalPage,
                             List<SearchHit> hits,
                             List<ResultTag> tags,
                             String searchType,
                             String searchTitle) {

    public static SearchResponse empty(PageRequest page) {
        return new SearchResponse(0, TotalRelation.EQUAL_TO, page.page(), page.pageSize(), 0,
                List.of(), List.of(), null, null);
    }
}
