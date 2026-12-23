package org.farm2.perf.dto.appeal;

import lombok.Data;

import java.util.List;

/**
 * 受理台物理删除请求（点码 133 perfAppeal.purge，超管入口，不可恢复）。
 * 仅 1/5 态单允许物理删；2/3 处理中（草稿+WORKGUARD）与 4 已办结（关联结果版本）逐条拒绝。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealBatchPurgeRequest {

    /** 申诉单 ID 清单（去重保序由服务层处理） */
    private List<String> ids;
}
