package org.farm2.perf.dto.cycle;

import lombok.Data;

/** 强制发布入参：只允许携带必填原因，周期状态和发布结果均由服务端计算。 */
@Data
public class PerfCycleForcePublishDto {
    private String reason;
}
