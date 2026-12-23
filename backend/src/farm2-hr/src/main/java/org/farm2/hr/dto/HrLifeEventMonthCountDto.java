package org.farm2.hr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 生命周期事件区间计数（HR 门户驾驶舱"本月人事变动"用）。
 * 口径：HR_EMP_LIFECYCLE STATE='1' 有效事件，EVENTDATE 落 [from, to] 闭区间；
 * entry=EVENT 1 入职、regular=EVENT 2 转正、leave=EVENT 3 离职 + 4 退休。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class HrLifeEventMonthCountDto {

    /** 入职事件数（EVENT=1） */
    private int entry;

    /** 转正事件数（EVENT=2） */
    private int regular;

    /** 离职/退休事件数（EVENT∈(3,4)） */
    private int leave;
}
