package org.farm2.perf.dto.appeal;

import lombok.Data;

import java.util.List;

/**
 * 受理台批量作废请求（点码 132，逐单独立事务部分失败不连坐）。
 * 统一原因必填（512 字），仅 1/2/3 态单可作废，终态单在服务端逐条拒绝并回传原因。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealBatchVoidRequest {

    /** 申诉单 ID 清单（去重保序由服务层处理） */
    private List<String> ids;

    /** 统一作废原因（必填，512 字） */
    private String reason;
}
