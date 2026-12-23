package org.farm2.perf.dto;

import lombok.Data;

import java.util.List;

/**
 * 发布前校验报告（F6-1，POST /api/perfproject/{id}/validate 出参）。
 * P2 期纯报告：任何项目状态可跑，不阻断保存/复制；P4 周期启动时强制调用拦截。
 *
 * @author farm2-perf
 */
@Data
public class PerfValidateReport {

    /** 错误数（阻断启动） */
    private int errorCount;
    /** 提醒数（不阻断，建议优化） */
    private int warningCount;
    /** 错误发现项（E1~E12，按码+名称稳定排序） */
    private List<PerfValidateFinding> errors;
    /** 提醒发现项（W1~W8/W10；W9 推后未实现，W5 已被保存期 E8 硬校覆盖、W7 待 P4 真人数据） */
    private List<PerfValidateFinding> warnings;
}
