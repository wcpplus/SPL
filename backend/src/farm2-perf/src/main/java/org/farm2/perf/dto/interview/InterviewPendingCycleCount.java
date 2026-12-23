package org.farm2.perf.dto.interview;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * P6-9 HR 全局待办：单个周期内未完成点评面谈数（含点评人空缺的缺口记录）。
 * 仅已发布(7)非归档周期可能出现；无未完成记录的周期不下发，装配端按缺省 0 处理。
 *
 * @author farm2-perf
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InterviewPendingCycleCount {

    /** 周期 ID */
    private String cycleId;

    /** 该周期未完成点评面谈记录数 */
    private int count;
}
