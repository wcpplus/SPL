package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 申诉退回受理请求（端点 17 return）。退回原因必填（512 字），
 * 处理意见可填；条件更新同句核对草稿编辑版本。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealReturnRequest {

    /** 退回原因（必填，512 字封顶） */
    private String reason;

    /** 处理意见（选填，512 字封顶） */
    private String opinion;

    /** 客户端持有的草稿编辑版本 */
    private Integer expectedDraftEditRev;
}
