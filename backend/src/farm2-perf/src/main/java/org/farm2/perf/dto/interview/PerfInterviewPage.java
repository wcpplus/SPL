package org.farm2.perf.dto.interview;

import java.util.List;

/**
 * R4e 点评面谈管理分页。rows 与详情/本人端复用同一白名单视图；未创建记录的行 id=null。
 */
public record PerfInterviewPage(List<PerfInterviewView> rows, int totalSize, int totalPage,
                                int page, int pageSize) {

    public static PerfInterviewPage of(List<PerfInterviewView> rows, int totalSize, int page, int pageSize) {
        int totalPage = totalSize / pageSize + (totalSize % pageSize > 0 ? 1 : 0);
        return new PerfInterviewPage(rows, totalSize, totalPage, page, pageSize);
    }
}
