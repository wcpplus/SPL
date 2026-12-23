package org.farm2.perf.dto.cycle;

import lombok.Data;

/**
 * 驾驶舱考核表状态分布一行：某个 SSTATE 表态下的有效考核表数。
 * 只返回有行的状态，零值档由前端按 SSTATE_DICT 补齐。
 *
 * @author SPL
 */
@Data
public class PortalSheetStateCount {

    /** 考核表态 1~9（见前端 SSTATE_DICT） */
    private String sstate;
    private int count;
}
