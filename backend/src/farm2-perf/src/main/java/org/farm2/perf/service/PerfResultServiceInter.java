package org.farm2.perf.service;

import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;

/**
 * 本人结果域（P5-R2c）。与对外公示域分离：是否入选公示名单不影响本人读取结果。
 */
public interface PerfResultServiceInter {

    /**
     * 本人完整结果与算分依据：CSTATE∈(6,7) 且 OBJKEY=当前登录人双闸；
     * 白名单 DTO，匿名评价人身份在服务端脱敏，不返回校准原因与他人信息。
     *
     * @param cycleId   周期 ID
     * @param loginname 当前登录人（控制器从安全上下文取，不接受前端传值）
     */
    PerfMineResultView mine(String cycleId, String loginname);

    /**
     * 本人历次考核结果视图（结果窗双轴折线图）：跨全部已公示/已发布周期（含已归档），
     * 只取本人已落库总分的考核表，按考核期间升序；gradeScale 取最新周期冻结字典作统一等次标尺。
     * 登录名只从安全上下文取，不接受前端传值。
     *
     * @param loginname 当前登录人
     */
    PerfMineHistoryView history(String loginname);

    /**
     * 按考核表 ID 查看他人完整结果（分析钻取人员明细→姓名链接，147 权限在控制器层闸）。
     * 与 {@link #mine} 同算法、同白名单、同匿名脱敏，区别仅在不做"必须本人"属主硬条；
     * 周期阶段闸（仅 6/7 可读、强停/归档拒绝）保持一致。
     *
     * @param sheetId 考核表 ID
     */
    PerfMineResultView viewBySheetId(String sheetId);
}
