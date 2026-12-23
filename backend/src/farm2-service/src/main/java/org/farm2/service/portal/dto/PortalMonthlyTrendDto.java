package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 近 6 个自然月入职/离职趋势（末元素=当月，与本月 KPI 同口径）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalMonthlyTrendDto {

    /** 月份 yyyyMM（跨年不丢年份，前端坐标轴自行切片展示） */
    private List<String> months;
    /** 当月入职事件数，与 months 同位 */
    private List<Integer> entry;
    /** 当月离职/退休事件数，与 months 同位 */
    private List<Integer> leave;
}
