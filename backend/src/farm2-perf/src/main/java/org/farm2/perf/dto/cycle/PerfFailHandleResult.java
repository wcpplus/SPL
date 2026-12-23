package org.farm2.perf.dto.cycle;

import lombok.Data;

/**
 * 失败台账人工处置结果（F2a-3：指派/跳过/恢复）。
 * 计数供前端提示与 e2e 断言；处置后台账新态统一回传。
 *
 * @author farm2-perf
 */
@Data
public class PerfFailHandleResult {

    /** 台账行 ID */
    private String failId;
    /** 处置后台账处置态：1待处理/2已指派/3已跳过 */
    private String fstate;
    /** 本次新增真人评价任务数（指派；幂等已存在/已交不计） */
    private int etaskAdded;
    /** 关闭任务重开数（TSTATE 4→1） */
    private int etaskReopened;
    /** 本次新增 NONE 占位任务数（人工跳过） */
    private int placeholderAdded;
    /** 本次撤除任务数（跳过撤未交真人/恢复撤占位） */
    private int etaskRemoved;
    /** 考核表表态是否被推进（2→3） */
    private int sheetsAdvanced;
}
