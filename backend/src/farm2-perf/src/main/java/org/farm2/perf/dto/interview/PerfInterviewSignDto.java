package org.farm2.perf.dto.interview;

import lombok.Data;

/** P6-8 单方版：点评人确认提交，绑定当前页面版本；身份由服务层硬校。 */
@Data
public class PerfInterviewSignDto {
    private Integer expectedContentRev;
}
