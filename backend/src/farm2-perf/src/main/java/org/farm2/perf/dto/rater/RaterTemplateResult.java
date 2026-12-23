package org.farm2.perf.dto.rater;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 圈定模板预览/执行结果（F2b）：预览与执行同构返回，前端先预览确认再执行。
 *
 * @author farm2-perf
 */
@Data
public class RaterTemplateResult {

    /** 源被评人考核表 ID */
    private String sourceSheetId;
    /** 源圈选人数（模板携带的评价人集合大小） */
    private int sourcePickCount;
    /** 实际对齐的目标被评人数（源表与非法表已剔除） */
    private int targetCount;
    /** 合计圈入行数（待圈 → 选中） */
    private int pickRows;
    /** 合计移出行数（选中 → 待圈） */
    private int unpickRows;
    /** 合计跳过的回避行数（回避行一律不动） */
    private int skippedAvoidRows;
    /** F2b-2 同事务任务对账摘要（预览时为空摘要） */
    private ReconcileSummary reconcile = new ReconcileSummary();
    /** 逐被评人明细 */
    private List<SheetDelta> details = new ArrayList<>();

    @Data
    public static class SheetDelta {
        private String sheetid;
        private String objname;
        private int pick;
        private int unpick;
        private int skipped;
    }
}
