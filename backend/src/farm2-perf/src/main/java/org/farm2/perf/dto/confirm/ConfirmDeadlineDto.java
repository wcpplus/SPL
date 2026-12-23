package org.farm2.perf.dto.confirm;

import lombok.Data;

/**
 * 确认截止日改期入参（F1b D-72）：只改本周期，不回写项目模板。
 *
 * @author farm2-perf
 */
@Data
public class ConfirmDeadlineDto {

    /** 周期 ID */
    private String cycleId;
    /** 新截止日 yyyyMMdd（护栏：仅 CSTATE=2 可改、不得早于服务器当天） */
    private String deadline;
}
