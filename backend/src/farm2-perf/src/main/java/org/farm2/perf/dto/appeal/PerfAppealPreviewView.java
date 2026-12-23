package org.farm2.perf.dto.appeal;

import lombok.Data;
import org.farm2.perf.dto.cycle.PerfCalibrationPreview;

/**
 * 申诉草稿预览响应（端点 14 POST preview）。
 *
 * <p>内层 {@link #preview} 与校准预览同型（公共工作台 perf_result_workbench 直接消费，
 * 含 targetResult/impacts/validationErrors/warnings/留痕得分树）；外层承载申诉域语义：
 * 当前草稿编辑版本与全场结果版本过期标志。过期只警告不硬拒（详设 §20.5 第 2 条），
 * 警告文案同时并入 preview.warnings。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealPreviewView {

    /** 申诉单 ID */
    private String appealId;
    /** 当前工单草稿编辑版本（预览不变更，供前端办结时对齐） */
    private Integer draftEditRev;
    /** 草稿基准版本是否已落后于当前全场 RESULTREV（true=只警告，保存草稿可续命） */
    private boolean resultRevStale;
    /** 草稿基准全场版本（无草稿时为 null） */
    private Integer draftRev;
    /** 当前全场结果版本 */
    private Integer currentResultRev;
    /** 与校准预览同构的试算结果 */
    private PerfCalibrationPreview preview;
}
