package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 申诉历史恢复请求（端点 16 restore）。
 *
 * <p>恢复内容由服务端从版本 AFTERINPUT 快照与当前票行 diff 生成草稿，前端不传行内容；
 * 仅携带目标版本与草稿编辑版本（条件更新同句比对，ABA 防护）。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealRestoreRequest {

    /** 要恢复的结果版本 ID（必须属于本工单考核表，服务端强校验） */
    private String versionId;

    /** 客户端持有的草稿编辑版本，条件 UPDATE 同句比对，不匹配即中文冲突 */
    private Integer expectedDraftEditRev;
}
