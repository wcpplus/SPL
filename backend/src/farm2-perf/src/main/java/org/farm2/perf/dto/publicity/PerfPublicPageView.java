package org.farm2.perf.dto.publicity;

import lombok.Data;

import java.util.List;

/**
 * 绩效公示独立菜单的强类型分页结果；字段与通用 DataResult 分页结构一致。
 */
@Data
public class PerfPublicPageView {
    private final int totalSize;
    private final int totalPage;
    private final int page;
    private final int pageSize;
    private final List<PerfPublicRowView> data;

    public PerfPublicPageView(List<PerfPublicRowView> data, int page, int pageSize, int totalSize) {
        this.data = data;
        this.page = page;
        this.pageSize = pageSize;
        this.totalSize = totalSize;
        this.totalPage = totalSize / pageSize + (totalSize % pageSize > 0 ? 1 : 0);
    }
}
