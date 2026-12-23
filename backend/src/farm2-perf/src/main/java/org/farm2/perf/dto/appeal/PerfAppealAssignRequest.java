package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 申诉分派/改派请求（端点 9，点码 130 perfAppeal.assign）。
 * 目标人是否启用、是否仍持 perfAppeal.handle 由服务端锁内当前读硬校，不信前端下拉快照。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealAssignRequest {

    /** 目标处理人登录名（必填） */
    private String resolverKey;
}
