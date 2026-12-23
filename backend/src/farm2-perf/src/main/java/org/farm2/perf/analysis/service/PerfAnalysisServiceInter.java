package org.farm2.perf.analysis.service;

import org.farm2.perf.analysis.dto.PerfAnalysisAdjustment;
import org.farm2.perf.analysis.dto.PerfAnalysisDistribution;
import org.farm2.perf.analysis.dto.PerfAnalysisDrillQuery;
import org.farm2.perf.analysis.dto.PerfAnalysisDrillResult;
import org.farm2.perf.analysis.dto.PerfAnalysisOverview;
import org.farm2.perf.analysis.dto.PerfAnalysisTrend;
import org.farm2.perf.analysis.dto.PerfPersonHistoryView;
import org.farm2.perf.dto.result.PerfMineHistoryView;

/** P6-3 已发布周期只读分析。 */
public interface PerfAnalysisServiceInter {
    PerfAnalysisOverview overview(String cycleId);

    PerfAnalysisDistribution distribution(String cycleId, String segmentKey);

    PerfAnalysisAdjustment adjustment(String cycleId);

    PerfAnalysisTrend trend(String cycleId);

    PerfAnalysisDrillResult queryDrill(String cycleId, PerfAnalysisDrillQuery query);

    /**
     * 人员历次考核结果（按考核方案分组，用户详情「绩效考核」tab）。
     * 本人查询零门槛；查他人由控制器把 perfAnalysis.view 持有情况传入 canViewAnalysis，
     * 非本人且无权限直接拒绝，横向越权在服务层硬闸。
     *
     * @param targetLogin      被查人登录名
     * @param currentLogin     当前登录人
     * @param canViewAnalysis 当前登录人是否持 perfAnalysis.view
     */
    PerfPersonHistoryView personHistory(String targetLogin, String currentLogin, boolean canViewAnalysis);

    /**
     * 按考核表取该人员在同考核方案（项目）下的历次走势（他人结果窗折线图，147 权限在控制器层闸）。
     * 返回结构与本人 /api/perfresult/history 同构，前端直接复用双轴图。
     *
     * @param sheetId 考核表 ID
     */
    PerfMineHistoryView sheetHistory(String sheetId);
}
