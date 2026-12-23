package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 受理台作废请求（端点 10，点码 132 perfAppeal.void）。
 * 1/2/3 态均可作废，原因必填（512 字封顶）；不出版本、不重算、不碰 RESULTREV。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealVoidRequest {

    /** 作废原因（必填，512 字） */
    private String reason;
}
