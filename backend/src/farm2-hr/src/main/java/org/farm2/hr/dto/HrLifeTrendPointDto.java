package org.farm2.hr.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 入职/离职月度趋势一个数据点（HR 门户近 6 月折线图）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class HrLifeTrendPointDto {

    /** 月份 yyyyMM */
    private String month;

    /** 当月入职事件数（EVENT=1） */
    private int entry;

    /** 当月离职/退休事件数（EVENT∈(3,4)） */
    private int leave;
}
