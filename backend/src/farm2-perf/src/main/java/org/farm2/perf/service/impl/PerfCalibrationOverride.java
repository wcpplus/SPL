package org.farm2.perf.service.impl;

import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;

import java.math.BigDecimal;
import java.util.List;

/** 单次正式计算的目标人员内存草稿；不进入数据库，也不污染其他人员输入。 */
final class PerfCalibrationOverride {
    final String objkey;
    final BigDecimal coef;
    final List<PerfScore> scoreRows;
    final List<PerfSharedScore> sharedRows;
    /**
     * 草稿态动态行（含未提交的新增行与调序后的 SORTCODE）。预览不写库，
     * Provider 拿不到库里的新行，故由草稿直接提供行序权威，供票行按业务行序排序、
     * 跨单元回显打底按行序号对齐。非校准路径为 null，Provider 回落查库。
     */
    final List<PerfDynitem> dynRows;

    PerfCalibrationOverride(String objkey, BigDecimal coef,
                            List<PerfScore> scoreRows, List<PerfSharedScore> sharedRows,
                            List<PerfDynitem> dynRows) {
        this.objkey = objkey;
        this.coef = coef;
        this.scoreRows = scoreRows;
        this.sharedRows = sharedRows;
        this.dynRows = dynRows;
    }
}
