package org.farm2.perf.dto.sheet;

import lombok.Data;

/**
 * F7-S4-6 「立即取数」弹窗当前值预览入参：周期 + 共评组 + 单个 7 型单元定位。
 * 三参均必填；弹窗按单元接管槽渲染动态列，不支持组内全单元模式（unitId 空时前端不调用）。
 *
 * @author farm2-perf
 */
@Data
public class PerfExtractCurrentQuery {

    /** 周期 ID（必填） */
    private String cycleId;

    /** 共评组 ID（必填） */
    private String groupId;

    /** 数据提取单元 ID（必填，evaltype=7） */
    private String unitId;
}
