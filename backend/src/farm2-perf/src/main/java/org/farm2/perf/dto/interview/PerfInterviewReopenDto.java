package org.farm2.perf.dto.interview;

import lombok.Getter;
import lombok.Setter;

/** 已完成点评面谈显式重开请求；原因必填并进入审计。 */
@Getter
@Setter
public class PerfInterviewReopenDto extends PerfInterviewStrictRequest {
    private String reason;
}
