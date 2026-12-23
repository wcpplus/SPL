package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 申诉历史恢复成功响应（端点 16）。恢复内容已覆盖当前逻辑草稿并分块落库，
 * 前端应重新拉取 handle-view 刷新工作台，字段与草稿保存响应同构另带来源版本信息。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealRestoreView {

    /** 申诉单 ID */
    private String appealId;
    /** 恢复后的草稿编辑版本（只增不复用） */
    private Integer draftEditRev;
    /** 续命后的基准全场结果版本 */
    private Integer draftRev;
    /** 草稿时间 yyyyMMddHHmmss */
    private String draftTime;
    /** 工单是否已在处理中（恢复使 2→3，恒 true） */
    private boolean handling;
    /** 实际恢复来源版本 ID */
    private String restoredVersionId;
    /** 实际恢复来源版本号（VERSIONNO） */
    private Integer restoredVersionNo;
}
