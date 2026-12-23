package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 申诉草稿保存成功响应（端点 13）。回传服务端落定的版本三件套，
 * 供前端刷新本地编辑版本，下一次保存/办结按新 expectedDraftEditRev 对齐。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealDraftView {

    /** 申诉单 ID */
    private String appealId;
    /** 保存后的草稿编辑版本（只增不复用，首存后=1） */
    private Integer draftEditRev;
    /** 本次保存续命后的基准全场结果版本（=保存时 cycle.RESULTREV） */
    private Integer draftRev;
    /** 最后草稿时间 yyyyMMddHHmmss */
    private String draftTime;
    /** 保存后工单是否已进入处理中（首存 2→3 翻转为 true） */
    private boolean handling;
}
