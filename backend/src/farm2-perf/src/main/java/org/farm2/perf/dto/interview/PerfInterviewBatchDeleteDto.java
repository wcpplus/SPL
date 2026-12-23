package org.farm2.perf.dto.interview;

import lombok.Data;

import java.util.List;

/** 批量物理删除点评面谈任务；完成记录由服务层同事务还原考核表状态。 */
@Data
public class PerfInterviewBatchDeleteDto {
    private List<String> ids;
    private String reason;
}
