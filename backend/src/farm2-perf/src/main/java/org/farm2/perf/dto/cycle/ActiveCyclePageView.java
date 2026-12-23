package org.farm2.perf.dto.cycle;

import lombok.Data;

import java.util.List;

/**
 * P6-4 门户 E4：进行中周期强类型分页结果；字段与通用 DataResult 分页结构一致。
 *
 * @author SPL
 */
@Data
public class ActiveCyclePageView {

    private final int totalSize;
    private final int totalPage;
    private final int page;
    private final int pageSize;
    private final List<ActiveCycleRowView> data;

    public ActiveCyclePageView(List<ActiveCycleRowView> data, int page, int pageSize, int totalSize) {
        this.data = data;
        this.page = page;
        this.pageSize = pageSize;
        this.totalSize = totalSize;
        this.totalPage = totalSize / pageSize + (totalSize % pageSize > 0 ? 1 : 0);
    }
}
