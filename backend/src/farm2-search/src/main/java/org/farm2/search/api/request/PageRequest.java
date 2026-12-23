package org.farm2.search.api.request;

/**
 * 分页请求。
 *
 * @param page            1-based 页码
 * @param pageSize        每页条数
 * @param candidateWindow 候选窗口：先从引擎取多少条再做后置过滤/排序；
 *                        从旧实现的 1000 提到默认 5000，降低"过滤后不足一页"概率。
 */
public record PageRequest(int page, int pageSize, int candidateWindow) {

    public static final int DEFAULT_CANDIDATE_WINDOW = 5000;

    public PageRequest(int page, int pageSize) {
        this(page, pageSize, DEFAULT_CANDIDATE_WINDOW);
    }

    public int offset() {
        return (page - 1) * pageSize;
    }
}
