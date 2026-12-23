package org.farm2.perf.dto.appeal;

import lombok.Data;

import java.util.List;

/**
 * 本人提交申诉请求（P5-R3a，端点 1 POST /api/perfappeal/）。
 * 周期/被考核人一律由服务端按 sheetId 反查，请求体不接受 cycleId/objkey，防篡改。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealCreateRequest {

    /** 本人考核表 ID（必填） */
    private String sheetId;

    /** 申诉理由（必填，服务端封顶 4000 字并 removeEmoji） */
    private String reason;

    /** 证据附件文件 ID 清单（可空；文件须先经 /attachment/upload 落临时态，提单事务内注册归属） */
    private List<String> evidenceFileIds;
}
